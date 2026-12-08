package com.osrsplan.sync;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;

@ConfigGroup(OSRSPlanSyncConfig.GROUP)
public interface OSRSPlanSyncConfig extends Config
{
	String GROUP = "osrsplansync";
}
