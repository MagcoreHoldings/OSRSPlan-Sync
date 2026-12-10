package com.osrsplan.sync;

import com.google.gson.Gson;
import com.google.inject.Provides;
import com.osrsplan.sync.batch.Batcher;
import com.osrsplan.sync.collect.AdventureLogGuard;
import com.osrsplan.sync.collect.ClientGameReader;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.GameReader;
import com.osrsplan.sync.collect.IdentityTracker;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.collect.SyncSession;
import com.osrsplan.sync.collectors.ActCollector;
import com.osrsplan.sync.collectors.AnimCollector;
import com.osrsplan.sync.collectors.ClogCollector;
import com.osrsplan.sync.collectors.CombatCollector;
import com.osrsplan.sync.collectors.FightCollector;
import com.osrsplan.sync.collectors.GeCollector;
import com.osrsplan.sync.collectors.GroundItemCollector;
import com.osrsplan.sync.collectors.InvCollector;
import com.osrsplan.sync.collectors.LootCollector;
import com.osrsplan.sync.collectors.MsgCollector;
import com.osrsplan.sync.collectors.NpcCollector;
import com.osrsplan.sync.collectors.ObjCollector;
import com.osrsplan.sync.collectors.PosCollector;
import com.osrsplan.sync.collectors.ScreenCollector;
import com.osrsplan.sync.collectors.SessionCollector;
import com.osrsplan.sync.collectors.StatsCollector;
import com.osrsplan.sync.collectors.VarcCollector;
import com.osrsplan.sync.collectors.VarsCollector;
import com.osrsplan.sync.manifest.ManifestClient;
import com.osrsplan.sync.net.OkHttpTransport;
import com.osrsplan.sync.scrub.RecentNames;
import com.osrsplan.sync.upload.ExecutorScheduler;
import com.osrsplan.sync.upload.Uploader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.events.AccountHashChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.WorldChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.NpcUtil;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import okhttp3.OkHttpClient;

@Slf4j
@PluginDescriptor(
	name = "OSRSPlan Sync",
	description = "Syncs your account progress to osrsplan.com",
	tags = {"osrsplan", "sync", "quests", "diary", "collection", "xp", "tracker"}
)
public class OSRSPlanSyncPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private EventBus eventBus;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OSRSPlanSyncConfig config;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private Gson gson;

	@Inject
	private NpcUtil npcUtil;

	private ScheduledThreadPoolExecutor executor;
	private ScheduledFuture<?> manifestTask;
	private Uploader uploader;
	private volatile SyncSession session;
	private List<Object> subscribers = Collections.emptyList();
	private final AtomicInteger seq = new AtomicInteger();

	@Override
	protected void startUp() throws Exception
	{
		String installId = installId();
		seq.set(config.seq());

		executor = new ScheduledThreadPoolExecutor(1, r ->
		{
			Thread t = new Thread(r, "osrsplan-sync");
			t.setDaemon(true);
			return t;
		});
		executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
		executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
		executor.setRemoveOnCancelPolicy(true);

		String base = Protocol.baseUrl();
		OkHttpTransport transport = new OkHttpTransport(okHttpClient);
		ManifestClient manifests = new ManifestClient(transport, gson, base + Protocol.MANIFEST_PATH);
		uploader = new Uploader(transport, new ExecutorScheduler(executor), gson, base + Protocol.SUBMIT_PATH,
			installId, System::currentTimeMillis, manifests::version, manifests::fetch);
		Batcher batcher = new Batcher(uploader::enqueue, this::nextSeq, manifests::version, System::currentTimeMillis,
			Protocol.BATCH_MAX_AGE_MS);
		GameReader game = new ClientGameReader(client, npcUtil);
		IdentityTracker identity = new IdentityTracker(game);
		RecentNames recentNames = new RecentNames(System::currentTimeMillis);
		SyncContext context = new SyncContext(game, batcher, manifests, identity, recentNames,
			System::currentTimeMillis, clientThread::invoke);

		AdventureLogGuard adventureLog = new AdventureLogGuard(context);
		List<Collector> collectors = Arrays.asList(
			new SessionCollector(context),
			new VarsCollector(context),
			new StatsCollector(context),
			new PosCollector(context),
			new AnimCollector(context),
			new ActCollector(context),
			new InvCollector(context),
			new LootCollector(context),
			new CombatCollector(context),
			new FightCollector(context),
			new GeCollector(context),
			adventureLog,
			new MsgCollector(context),
			new ScreenCollector(context, adventureLog),
			new ClogCollector(context, adventureLog),
			new NpcCollector(context),
			new ObjCollector(context),
			new GroundItemCollector(context),
			new VarcCollector(context)
		);
		SyncSession s = new SyncSession(context, identity, batcher, collectors, manifests::fetch);
		session = s;

		subscribers = new ArrayList<>(collectors);
		subscribers.add(recentNames);
		for (Object o : subscribers)
		{
			eventBus.register(o);
		}

		manifestTask = executor.scheduleWithFixedDelay(manifests::fetch, 0, Protocol.MANIFEST_REFRESH_MS,
			TimeUnit.MILLISECONDS);

		clientThread.invoke(() -> s.onGameState(client.getGameState()));
		log.debug("OSRSPlan Sync started");
	}

	@Override
	protected void shutDown() throws Exception
	{
		for (Object o : subscribers)
		{
			eventBus.unregister(o);
		}
		subscribers = Collections.emptyList();
		if (manifestTask != null)
		{
			manifestTask.cancel(false);
			manifestTask = null;
		}

		SyncSession s = session;
		Uploader u = uploader;
		ScheduledThreadPoolExecutor ex = executor;
		session = null;
		uploader = null;
		executor = null;

		// The open batch is closed on the client thread, where collector state lives. The uploader
		// then hands its final pass to the executor, and only after that is the executor shut down:
		// shutdown() lets that last queued task run and accepts nothing new, without blocking.
		// Delayed and periodic tasks were set not to run after shutdown.
		clientThread.invoke(() ->
		{
			try
			{
				if (s != null)
				{
					s.shutdown();
				}
				if (u != null)
				{
					u.stop();
				}
			}
			finally
			{
				if (ex != null)
				{
					ex.shutdown();
				}
			}
		});
		log.debug("OSRSPlan Sync stopped");
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		SyncSession s = session;
		if (s != null)
		{
			s.onGameState(e.getGameState());
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		SyncSession s = session;
		if (s != null)
		{
			s.onTick();
		}
	}

	@Subscribe
	public void onAccountHashChanged(AccountHashChanged e)
	{
		SyncSession s = session;
		if (s != null)
		{
			s.onIdentityChanged();
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged e)
	{
		SyncSession s = session;
		if (s != null)
		{
			s.onIdentityChanged();
		}
	}

	@Subscribe
	public void onWorldChanged(WorldChanged e)
	{
		SyncSession s = session;
		if (s != null)
		{
			s.onIdentityChanged();
		}
	}

	private String installId()
	{
		String id = config.installId();
		if (id == null || id.isEmpty())
		{
			id = UUID.randomUUID().toString();
			configManager.setConfiguration(OSRSPlanSyncConfig.GROUP, OSRSPlanSyncConfig.INSTALL_ID, id);
		}
		return id;
	}

	private int nextSeq()
	{
		int n = seq.incrementAndGet();
		configManager.setConfiguration(OSRSPlanSyncConfig.GROUP, OSRSPlanSyncConfig.SEQ, n);
		return n;
	}

	@Provides
	OSRSPlanSyncConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(OSRSPlanSyncConfig.class);
	}
}
