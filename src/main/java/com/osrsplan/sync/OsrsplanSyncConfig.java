package com.osrsplan.sync;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(OsrsplanSyncConfig.GROUP)
public interface OsrsplanSyncConfig extends Config
{
	String GROUP = "osrsplan-sync";
	String LINK = "linkToOsrsplan";
	String GE = "enableGeSync";
	String PROGRESS = "enableProgressSync";
	String WARNING = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers";

	@ConfigItem(
		keyName = LINK, name = "Link to OSRSPlan", position = 0,
		description = "Opens the OSRSPlan panel and your browser to link this character. The link stays until you untick this or remove it on OSRSPlan. If neither option below is on, both are turned on, and you choose what to share on the approval page.",
		warning = WARNING
	)
	default boolean linkToOsrsplan()
	{
		return false;
	}

	@ConfigItem(
		keyName = GE, name = "Sync Grand Exchange offers", position = 1,
		description = "Share slot, state, item ID, unit price, total and filled quantity, cumulative coins, observation time, marker, schema and sequence with OSRSPlan.",
		warning = WARNING
	)
	default boolean enableGeSync()
	{
		return false;
	}

	@ConfigItem(
		keyName = PROGRESS, name = "Sync calculator progress", position = 2,
		description = "Share current XP for all 24 skills, quests, miniquests, Achievement Diary and Combat Achievement tasks, and the account facts calculators ask for, such as account type, points, kill counts and unlocks. Sent at most once an hour by itself, or when you choose Sync now in the panel. No bank, inventory, worn items or XP history.",
		warning = WARNING
	)
	default boolean enableProgressSync()
	{
		return false;
	}
}
