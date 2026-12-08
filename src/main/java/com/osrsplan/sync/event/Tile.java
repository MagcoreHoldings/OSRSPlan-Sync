package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import net.runelite.api.coords.WorldPoint;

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

	/**
	 * @param point the world point, already the template point when {@code instance} is set
	 * @param instance whether the point was read inside an instance
	 * @return the tile, or null when the point is unknown
	 */
	public static Tile of(WorldPoint point, boolean instance)
	{
		if (point == null)
		{
			return null;
		}
		return new Tile(point.getX(), point.getY(), point.getPlane(), instance);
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
