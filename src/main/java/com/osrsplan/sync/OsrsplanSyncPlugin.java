package com.osrsplan.sync;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GrandExchangeOfferChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.LinkBrowser;
import okhttp3.OkHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@PluginDescriptor(
	name = "OSRSPlan Sync",
	description = "Connect to OSRSPlan for private Grand Exchange and calculator sync",
	tags = {"grand exchange", "ge", "tracker", "calculators", "osrsplan"},
	internalName = "osrsplan-sync"
)
public class OsrsplanSyncPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(OsrsplanSyncPlugin.class);
	@Inject private Client client;
	@Inject private ClientThread clientThread;
	@Inject private OkHttpClient http;
	@Inject private Gson gson;
	@Inject private ClientToolbar toolbar;
	@Inject private OsrsplanSyncConfig config;
	@Inject private ConfigManager settings;
	private volatile PairingCoordinator coordinator;
	private volatile ProgressCollector progress;
	private volatile LinkSetting link;
	private ScheduledExecutorService executor;
	private ExecutorService disk;
	private NavigationButton navigation;
	private OsrsplanSyncPanel panel;

	@Provides
	OsrsplanSyncConfig provideConfig(ConfigManager manager)
	{
		return manager.getConfig(OsrsplanSyncConfig.class);
	}

	@Override
	protected void startUp()
	{
		executor = Executors.newSingleThreadScheduledExecutor(task -> daemon(task, "osrsplan-sync"));
		disk = Executors.newSingleThreadExecutor(task -> daemon(task, "osrsplan-sync-disk"));
		DeviceAuthClient api = new DeviceAuthClient(ApiOrigin.PRODUCTION, ApiTransport.using(http), gson);
		SyncTimer timer = SyncTimer.using(executor);
		Supplier<CharacterBindingGuard> context = () ->
			new CharacterBindingGuard(client.getGameState(), client.getAccountHash(), client.getWorldType());
		PairingCoordinator sync = new PairingCoordinator(api, LinkBrowser::browse, timer, clientThread::invoke, context,
			new LinkStore(this::getPluginDirectory, gson), disk);
		ProgressCollector collector = new ProgressCollector(sync, timer, clientThread::invoke, Clock.systemUTC(),
			client::getSkillExperience, quest -> quest.getState(client), client::getVarbitValue, client::getVarpValue);
		sync.attachProgress(collector);
		sync.attachGe(new GeCollector(sync, timer, clientThread::invoke, Clock.systemUTC(), client::getGrandExchangeOffers));
		progress = collector;
		coordinator = sync;
		sync.configure(config, false);
		sync.start();
		LinkSetting tick = new LinkSetting(sync, config, (key, on) -> settings.setConfiguration(OsrsplanSyncConfig.GROUP, key, on),
			this::openPanel, clientThread::invoke, context);
		link = tick;
		SwingUtilities.invokeLater(() -> {
			if (coordinator != sync) return;
			panel = new OsrsplanSyncPanel(sync, tick);
			navigation = NavigationButton.builder().tooltip("OSRSPlan Sync").priority(7)
				.icon(ImageUtil.loadImageResource(OsrsplanSyncPlugin.class, "icon.png")).panel(panel).build();
			toolbar.addNavigation(navigation);
		});
		log.debug("OSRSPlan Sync started");
	}

	private static Thread daemon(Runnable task, String name)
	{
		Thread thread = new Thread(task, name);
		thread.setDaemon(true);
		return thread;
	}

	private void openPanel()
	{
		// Let RuneLite finish with the settings page before it is replaced.
		SwingUtilities.invokeLater(() -> {
			if (navigation != null) toolbar.openPanel(navigation);
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		LinkSetting tick = link;
		if (tick != null && OsrsplanSyncConfig.GROUP.equals(event.getGroup())) tick.changed(event);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		PairingCoordinator sync = coordinator;
		if (sync != null) clientThread.invoke(sync::contextChanged);
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		PairingCoordinator sync = coordinator;
		LinkSetting tick = link;
		if (sync != null) clientThread.invoke(sync::gameTick);
		if (tick != null) clientThread.invoke(tick::startWhenInGame);
	}

	@Subscribe
	public void onGrandExchangeOfferChanged(GrandExchangeOfferChanged event)
	{
		PairingCoordinator sync = coordinator;
		if (sync != null) sync.offerChanged(event);
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		ProgressCollector collector = progress;
		if (collector != null) collector.onVarbitChanged(event.getVarbitId(), event.getVarpId());
	}

	@Override
	protected void shutDown()
	{
		LinkSetting tick = link;
		progress = null;
		coordinator = null;
		link = null;
		if (tick != null) tick.close();
		if (executor != null) executor.shutdownNow();
		// Not shutdownNow: a key that was just taken off this computer must really go. This does not wait for it.
		if (disk != null) disk.shutdown();
		SwingUtilities.invokeLater(() -> {
			if (navigation != null) toolbar.removeNavigation(navigation);
			if (panel != null) panel.close();
			navigation = null;
			panel = null;
		});
	}
}
