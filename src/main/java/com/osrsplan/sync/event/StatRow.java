package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * One skill in a {@code stats} event: {@code [skill, xp, level, boosted]}.
 */
@Getter
@EqualsAndHashCode
public final class StatRow
{
	private final String skill;
	private final int xp;
	private final int level;
	private final int boosted;

	public StatRow(String skill, int xp, int level, int boosted)
	{
		this.skill = skill;
		this.xp = xp;
		this.level = level;
		this.boosted = boosted;
	}

	public JsonArray toJson()
	{
		JsonArray a = new JsonArray();
		a.add(skill);
		a.add(xp);
		a.add(level);
		a.add(boosted);
		return a;
	}
}
