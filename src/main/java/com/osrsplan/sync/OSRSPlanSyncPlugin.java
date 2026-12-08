package com.osrsplan.sync;

import com.google.inject.Provides;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@Slf4j
@PluginDescriptor(
	name = "OSRSPlan Sync",
	description = "Syncs your account progress to osrsplan.com",
	tags = {"osrsplan", "sync", "quests", "diary", "collection", "xp", "tracker"}
)
public class OSRSPlanSyncPlugin extends Plugin
{
	@Override
	protected void startUp() throws Exception
	{
		log.debug("OSRSPlan Sync started");
	}

	@Override
	protected void shutDown() throws Exception
	{
		log.debug("OSRSPlan Sync stopped");
	}

	@Provides
	OSRSPlanSyncConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(OSRSPlanSyncConfig.class);
	}
}
