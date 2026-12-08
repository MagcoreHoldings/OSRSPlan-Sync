package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

/**
 * Builds events with the field names of the protocol. Every event has {@code k}, {@code t} and
 * {@code tk}; a value that cannot be read is left out rather than sent as null.
 *
 * <p>To add a kind: add its name here, a builder that writes its fields, and a collector that
 * calls the builder and {@code SyncContext.emit}. The batcher and the uploader never look inside
 * an event.
 */
public final class Events
{
	public static final String SESSION = "session";
	public static final String VARS = "vars";
	public static final String STATS = "stats";
	public static final String XP = "xp";
	public static final String POS = "pos";

	public static final String STATE_LOGIN = "login";
	public static final String STATE_LOGOUT = "logout";
	public static final String STATE_HOP = "hop";
	public static final String STATE_IDLE = "idle";
	public static final String STATE_ACTIVE = "active";
	public static final String STATE_SHUTDOWN = "shutdown";

	private Events()
	{
	}

	public static JsonObject base(String kind, long t, int tk)
	{
		JsonObject o = new JsonObject();
		o.addProperty("k", kind);
		o.addProperty("t", t);
		o.addProperty("tk", tk);
		return o;
	}

	/**
	 * Writes {@code tile} under {@code field} and marks the event {@code "inst": true} when the tile
	 * is an instance template tile. Writes nothing when the tile is unknown.
	 */
	public static void putTile(JsonObject event, String field, Tile tile)
	{
		if (tile == null)
		{
			return;
		}
		event.add(field, tile.toJson());
		if (tile.isInst())
		{
			event.addProperty("inst", true);
		}
	}

	public static JsonObject session(long t, int tk, String state, int world)
	{
		JsonObject o = base(SESSION, t, tk);
		o.addProperty("state", state);
		if (world > 0)
		{
			o.addProperty("world", world);
		}
		return o;
	}

	/**
	 * @param varps {@code [id, value]} pairs in the order they happened
	 */
	public static JsonObject vars(long t, int tk, boolean full, List<int[]> varps)
	{
		JsonObject o = base(VARS, t, tk);
		if (full)
		{
			o.addProperty("full", true);
		}
		JsonArray a = new JsonArray();
		for (int[] p : varps)
		{
			JsonArray pair = new JsonArray();
			pair.add(p[0]);
			pair.add(p[1]);
			a.add(pair);
		}
		o.add("varp", a);
		return o;
	}

	public static JsonObject stats(long t, int tk, boolean full, List<StatRow> rows)
	{
		JsonObject o = base(STATS, t, tk);
		JsonArray a = new JsonArray();
		for (StatRow r : rows)
		{
			a.add(r.toJson());
		}
		o.add("s", a);
		if (full)
		{
			o.addProperty("full", true);
		}
		return o;
	}

	public static JsonObject xp(long t, int tk, String skill, int xp, int gain, Tile tile)
	{
		JsonObject o = base(XP, t, tk);
		o.addProperty("s", skill);
		o.addProperty("xp", xp);
		o.addProperty("d", gain);
		putTile(o, "tile", tile);
		return o;
	}

	public static JsonObject pos(long t, int tk, Tile tile)
	{
		JsonObject o = base(POS, t, tk);
		putTile(o, "tile", tile);
		return o;
	}
}
