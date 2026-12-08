package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * A world tile. Inside an instance it is the template tile and {@code inst} is set.
 */
@Getter
@EqualsAndHashCode
public final class Tile
{
	private final int x;
	private final int y;
	private final int plane;
	private final boolean inst;

	public Tile(int x, int y, int plane, boolean inst)
	{
		this.x = x;
		this.y = y;
		this.plane = plane;
		this.inst = inst;
	}

	/** {@code [x, y, plane]} */
	public JsonArray toJson()
	{
		JsonArray a = new JsonArray();
		a.add(x);
		a.add(y);
		a.add(plane);
		return a;
	}
}
