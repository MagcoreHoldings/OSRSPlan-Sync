package com.osrsplan.sync;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

/**
 * No visible settings: installing the plugin is the opt-in. Two hidden values are kept.
 */
@ConfigGroup(OSRSPlanSyncConfig.GROUP)
public interface OSRSPlanSyncConfig extends Config
{
	String GROUP = "osrsplansync";
	String INSTALL_ID = "installId";
	String SEQ = "seq";

	@ConfigItem(
		keyName = INSTALL_ID,
		name = "Install id",
		description = "Random id made on first start",
		hidden = true
	)
	default String installId()
	{
		return "";
	}

	@ConfigItem(
		keyName = SEQ,
		name = "Batch sequence",
		description = "The last batch sequence number used",
		hidden = true
	)
	default int seq()
	{
		return 0;
	}
}
