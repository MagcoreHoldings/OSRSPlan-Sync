package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Builds events with the field names of the protocol. Every event has {@code k}, {@code t} and
 * {@code tk}; a value that cannot be read is left out rather than sent as null.
 *
 * <p>To add a kind: add its name here, a builder that writes its fields, and a collector that
 * calls the builder and {@code SyncContext.emit}. If the kind carries text read from the game,
 * its fields belong in {@link #TEXT_FIELDS}. The batcher and the uploader never look inside an
 * event.
 */
public final class Events
{
	public static final String SESSION = "session";
	public static final String VARS = "vars";
	public static final String STATS = "stats";
	public static final String XP = "xp";
	public static final String POS = "pos";
	public static final String ACT = "act";
	public static final String LOOT = "loot";
	public static final String MSG = "msg";
	public static final String SCREEN = "screen";

	/**
	 * Fields that carry text read from the game, by kind. {@code SyncContext.emit} passes every
	 * string inside these fields (at any depth) through the name scrub before the event is queued,
	 * so a collector cannot send them unscrubbed. A new kind that carries game text adds its fields
	 * here.
	 */
	public static final Map<String, Set<String>> TEXT_FIELDS = textFields();

	public static final String STATE_LOGIN = "login";
	public static final String STATE_LOGOUT = "logout";
	public static final String STATE_HOP = "hop";
	public static final String STATE_IDLE = "idle";
	public static final String STATE_ACTIVE = "active";
	public static final String STATE_SHUTDOWN = "shutdown";

	private Events()
	{
	}

	private static Map<String, Set<String>> textFields()
	{
		Map<String, Set<String>> m = new HashMap<>();
		m.put(ACT, set("tgt"));
		m.put(LOOT, set("name"));
		m.put(MSG, set("text", "g"));
		m.put(SCREEN, set("w"));
		return Collections.unmodifiableMap(m);
	}

	private static Set<String> set(String... fields)
	{
		return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(fields)));
	}

	/**
	 * Applies {@code scrub} to every string inside the event's {@link #TEXT_FIELDS}, in place.
	 */
	public static void scrubText(JsonObject event, UnaryOperator<String> scrub)
	{
		JsonElement k = event.get("k");
		Set<String> fields = k != null && k.isJsonPrimitive() ? TEXT_FIELDS.get(k.getAsString()) : null;
		if (fields == null)
		{
			return;
		}
		for (String field : fields)
		{
			JsonElement value = event.get(field);
			if (value != null)
			{
				event.add(field, scrubbed(value, scrub));
			}
		}
	}

	private static JsonElement scrubbed(JsonElement e, UnaryOperator<String> scrub)
	{
		if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString())
		{
			return new JsonPrimitive(scrub.apply(e.getAsString()));
		}
		if (e.isJsonArray())
		{
			JsonArray out = new JsonArray();
			for (JsonElement item : e.getAsJsonArray())
			{
				out.add(scrubbed(item, scrub));
			}
			return out;
		}
		if (e.isJsonObject())
		{
			JsonObject out = new JsonObject();
			for (Map.Entry<String, JsonElement> entry : e.getAsJsonObject().entrySet())
			{
				out.add(entry.getKey(), scrubbed(entry.getValue(), scrub));
			}
			return out;
		}
		return e;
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
