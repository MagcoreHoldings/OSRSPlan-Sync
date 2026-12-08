package com.osrsplan.sync;

import com.google.gson.Gson;
import com.google.inject.Provides;
import com.osrsplan.sync.batch.Batcher;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.IdentityTracker;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.collect.SyncSession;
import com.osrsplan.sync.collectors.PosCollector;
import com.osrsplan.sync.collectors.SessionCollector;
import com.osrsplan.sync.collectors.StatsCollector;
import com.osrsplan.sync.collectors.VarsCollector;
import com.osrsplan.sync.manifest.ManifestClient;
import com.osrsplan.sync.net.OkHttpTransport;
import com.osrsplan.sync.upload.ExecutorScheduler;
import com.osrsplan.sync.upload.Uploader;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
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

	private ScheduledExecutorService executor;
	private ScheduledFuture<?> manifestTask;
	private ManifestClient manifests;
	private Uploader uploader;
	private SyncSession session;
	private List<Collector> collectors = Collections.emptyList();
	private final AtomicInteger seq = new AtomicInteger();

	@Override
	protected void startUp() throws Exception
	{
		String installId = installId();
		seq.set(config.seq());

		executor = Executors.newSingleThreadScheduledExecutor(r ->
		{
			Thread t = new Thread(r, "osrsplan-sync");
			t.setDaemon(true);
			return t;
		});

		String base = Protocol.baseUrl();
		OkHttpTransport transport = new OkHttpTransport(okHttpClient);
		manifests = new ManifestClient(transport, gson, base + Protocol.MANIFEST_PATH);
		uploader = new Uploader(transport, new ExecutorScheduler(executor), gson, base + Protocol.SUBMIT_PATH,
			installId, System::currentTimeMillis, manifests::version, manifests::fetch);
		Batcher batcher = new Batcher(uploader::enqueue, this::nextSeq, manifests::version, System::currentTimeMillis,
			Protocol.BATCH_MAX_AGE_MS);
		IdentityTracker identity = new IdentityTracker(client);
		SyncContext context = new SyncContext(client, batcher, manifests, identity, System::currentTimeMillis);

		collectors = Arrays.asList(
			new SessionCollector(context),
			new VarsCollector(context),
			new StatsCollector(context),
			new PosCollector(context)
		);
		session = new SyncSession(context, identity, batcher, collectors, manifests::fetch);
		for (Collector c : collectors)
		{
			eventBus.register(c);
		}

		manifestTask = executor.scheduleWithFixedDelay(manifests::fetch, 0, Protocol.MANIFEST_REFRESH_MS,
			TimeUnit.MILLISECONDS);

		SyncSession s = session;
		clientThread.invoke(() -> s.onGameState(client.getGameState()));
		log.debug("OSRSPlan Sync started");
	}

	@Override
	protected void shutDown() throws Exception
	{
		for (Collector c : collectors)
		{
			eventBus.unregister(c);
		}
		collectors = Collections.emptyList();
		if (manifestTask != null)
		{
			manifestTask.cancel(false);
			manifestTask = null;
		}

		SyncSession s = session;
		Uploader u = uploader;
		session = null;
		uploader = null;
		manifests = null;
		if (s != null && u != null)
		{
			clientThread.invoke(() ->
			{
				s.shutdown();
				u.stop();
			});
		}

		if (executor != null)
		{
			executor.shutdownNow();
			executor = null;
		}
		log.debug("OSRSPlan Sync stopped");
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (session != null)
		{
			session.onGameState(e.getGameState());
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (session != null)
		{
			session.onTick();
		}
	}

	@Subscribe
	public void onAccountHashChanged(AccountHashChanged e)
	{
		if (session != null)
		{
			session.onIdentityChanged();
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged e)
	{
		if (session != null)
		{
			session.onIdentityChanged();
		}
	}

	@Subscribe
	public void onWorldChanged(WorldChanged e)
	{
		if (session != null)
		{
			session.onIdentityChanged();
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
