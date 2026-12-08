package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.runelite.api.Skill;

/**
 * Builds events with the field names of the protocol. Every event has {@code k}, {@code t} and
 * {@code tk}; a value that cannot be read is left out rather than sent as null.
 *
 * <p>To add a kind: add its name here, a builder that writes its fields, and a collector that
 * calls the builder and {@code SyncContext.emit}. Every string in an event passes the name scrub
 * except the fields in {@link #UNSCRUBBED_FIELDS}. The batcher and the uploader never look inside
 * an event.
 */
public final class Events
{
	public static final String SESSION = "session";
	public static final String VARS = "vars";
	public static final String STATS = "stats";
	public static final String XP = "xp";
	public static final String POS = "pos";

	/**
	 * Top-level fields whose values hold only ids, enum names and fixed tokens and so skip the name
	 * scrub. In {@code s}, only skill names are skipped. Every other string in an event, at any
	 * depth, is scrubbed by {@code SyncContext.emit}.
	 */
	public static final Set<String> UNSCRUBBED_FIELDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		"k", "state", "src", "ev", "kind", "type", "worldTypes")));

	private static final String SKILL_FIELD = "s";
	private static final Set<String> SKILL_NAMES = skillNames();

	public static final String STATE_LOGIN = "login";
	public static final String STATE_LOGOUT = "logout";
	public static final String STATE_HOP = "hop";
	public static final String STATE_IDLE = "idle";
	public static final String STATE_ACTIVE = "active";
	public static final String STATE_SHUTDOWN = "shutdown";

	private Events()
	{
	}

	private static Set<String> skillNames()
	{
		Set<String> names = new HashSet<>();
		for (Skill s : Skill.values())
		{
			names.add(s.name());
		}
		return Collections.unmodifiableSet(names);
	}

	/**
	 * Applies {@code scrub}, in place, to every string in the event at any depth, except the values
	 * of {@link #UNSCRUBBED_FIELDS} and skill names in {@code s}.
	 */
	public static void scrubStrings(JsonObject event, UnaryOperator<String> scrub)
	{
		for (Map.Entry<String, JsonElement> entry : event.entrySet())
		{
			String field = entry.getKey();
			if (!UNSCRUBBED_FIELDS.contains(field))
			{
				entry.setValue(scrubbed(entry.getValue(), scrub, SKILL_FIELD.equals(field)));
			}
		}
	}

	private static JsonElement scrubbed(JsonElement e, UnaryOperator<String> scrub, boolean keepSkills)
	{
		if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString())
		{
			String s = e.getAsString();
			return keepSkills && SKILL_NAMES.contains(s) ? e : new JsonPrimitive(scrub.apply(s));
		}
		if (e.isJsonArray())
		{
			JsonArray out = new JsonArray();
			for (JsonElement item : e.getAsJsonArray())
			{
				out.add(scrubbed(item, scrub, keepSkills));
			}
			return out;
		}
		if (e.isJsonObject())
		{
			JsonObject out = new JsonObject();
			for (Map.Entry<String, JsonElement> entry : e.getAsJsonObject().entrySet())
			{
				out.add(entry.getKey(), scrubbed(entry.getValue(), scrub, keepSkills));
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
