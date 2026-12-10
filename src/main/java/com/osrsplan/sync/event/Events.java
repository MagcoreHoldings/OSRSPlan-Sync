package com.osrsplan.sync.event;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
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
import net.runelite.api.Skill;
import net.runelite.api.WorldView;

/**
 * Builds events with the field names of the protocol. Every event has {@code k}, {@code t} and
 * {@code tk}; a value that cannot be read is left out rather than sent as null.
 *
 * <p>To add a kind: add its name here, a builder that writes its fields, and a collector that
 * calls the builder and {@code SyncContext.emit}. Every string in an event passes the name scrub
 * except {@code k} and the kind's fields in {@link #UNSCRUBBED_FIELDS}. The batcher and the uploader never look inside
 * an event.
 */
public final class Events
{
	public static final String SESSION = "session";
	public static final String VARS = "vars";
	public static final String STATS = "stats";
	public static final String XP = "xp";
	public static final String POS = "pos";
	public static final String ANIM = "anim";
	public static final String ACT = "act";
	public static final String INV = "inv";
	public static final String LOOT = "loot";
	public static final String KILL = "kill";
	public static final String HIT = "hit";
	public static final String FIGHT = "fight";
	public static final String DEATH = "death";
	public static final String GE = "ge";
	public static final String MSG = "msg";
	public static final String SCREEN = "screen";
	public static final String CLOG = "clog";
	public static final String NPC = "npc";
	public static final String OBJ = "obj";
	public static final String GITEM = "gitem";
	public static final String VARC = "varc";

	/** {@code ev} of {@code npc}, {@code obj} and {@code gitem}. */
	public static final String EV_SPAWN = "spawn";
	public static final String EV_GONE = "gone";

	/** {@code obj.kind}. */
	public static final String OBJ_GAME = "game";
	public static final String OBJ_WALL = "wall";
	public static final String OBJ_DECO = "deco";
	public static final String OBJ_GROUND = "ground";

	public static final String LOOT_NPC = "npc";
	public static final String LOOT_SERVER = "server";
	public static final String LOOT_EVENT = "event";
	public static final String LOOT_PICKPOCKET = "pickpocket";
	public static final String LOOT_PLAYER = "player";
	public static final String LOOT_OTHER = "other";

	public static final String HIT_SELF = "self";
	public static final String HIT_NPC = "npc";

	/** How deep {@link #json(Object)} follows nested maps and lists. */
	private static final int MAX_META_DEPTH = 8;

	/**
	 * Top-level fields, by kind, whose values hold only ids, enum names and fixed tokens and so skip
	 * the name scrub; {@code k} skips it in every kind, and so do skill names in {@code stats.s} and
	 * {@code xp.s}. Every other string in an event, at any depth, values and nested object keys
	 * alike, is scrubbed by {@code SyncContext.emit}.
	 *
	 * <p>{@code msg.p} is the manifest's pattern id; the keys of {@code msg.g}, its group names, are
	 * kept too ({@link #UNSCRUBBED_KEYS}) while their values are scrubbed.
	 */
	public static final Map<String, Set<String>> UNSCRUBBED_FIELDS = unscrubbedFields();

	private static final String KIND_FIELD = "k";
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

	private static Map<String, Set<String>> unscrubbedFields()
	{
		Map<String, Set<String>> m = new HashMap<>();
		m.put(SESSION, set("state"));
		m.put(LOOT, set("src"));
		m.put(HIT, set("to", "type"));
		m.put(ACT, set("type"));
		m.put(GE, set("state"));
		m.put(NPC, set("ev"));
		m.put(OBJ, set("ev", "kind"));
		m.put(GITEM, set("ev"));
		m.put(MSG, set("p"));
		return Collections.unmodifiableMap(m);
	}

	/**
	 * Top-level object fields, by kind, whose keys come from the manifest and skip the scrub; their
	 * values are scrubbed as any other string.
	 */
	public static final Map<String, Set<String>> UNSCRUBBED_KEYS = Collections.singletonMap(MSG, set("g"));

	private static Set<String> set(String... fields)
	{
		return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(fields)));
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
	 * Applies {@code scrub}, in place, to every string in the event at any depth, values and nested
	 * object keys alike, except {@code k}, the kind's {@link #UNSCRUBBED_FIELDS} and skill names in
	 * {@code stats.s} and {@code xp.s}. The event's own field names are the protocol's and are kept.
	 */
	public static void scrubStrings(JsonObject event, UnaryOperator<String> scrub)
	{
		JsonElement k = event.get(KIND_FIELD);
		String kind = k != null && k.isJsonPrimitive() ? k.getAsString() : "";
		Set<String> keep = UNSCRUBBED_FIELDS.getOrDefault(kind, Collections.emptySet());
		Set<String> keepKeys = UNSCRUBBED_KEYS.getOrDefault(kind, Collections.emptySet());
		boolean skills = STATS.equals(kind) || XP.equals(kind);
		for (Map.Entry<String, JsonElement> entry : event.entrySet())
		{
			String field = entry.getKey();
			if (KIND_FIELD.equals(field) || keep.contains(field))
			{
				continue;
			}
			JsonElement value = entry.getValue();
			if (keepKeys.contains(field) && value.isJsonObject())
			{
				JsonObject out = new JsonObject();
				for (Map.Entry<String, JsonElement> e : value.getAsJsonObject().entrySet())
				{
					out.add(e.getKey(), scrubbed(e.getValue(), scrub, false));
				}
				entry.setValue(out);
			}
			else
			{
				entry.setValue(scrubbed(value, scrub, skills && SKILL_FIELD.equals(field)));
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
				out.add(scrub.apply(entry.getKey()), scrubbed(entry.getValue(), scrub, keepSkills));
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

	public static JsonObject anim(long t, int tk, int id)
	{
		JsonObject o = base(ANIM, t, tk);
		o.addProperty("id", id);
		return o;
	}

	/**
	 * @param tgt the target text, already blanked when the target is a player
	 * @param id the entry's identifier, or null to leave it out
	 * @param item the item id, or -1 when the entry has none
	 */
	public static JsonObject act(long t, int tk, String opt, String tgt, String type, Integer id, int p0, int p1, int item)
	{
		JsonObject o = base(ACT, t, tk);
		if (opt != null)
		{
			o.addProperty("opt", opt);
		}
		if (tgt != null)
		{
			o.addProperty("tgt", tgt);
		}
		if (type != null)
		{
			o.addProperty("type", type);
		}
		if (id != null)
		{
			o.addProperty("id", id);
		}
		o.addProperty("p0", p0);
		o.addProperty("p1", p1);
		if (item >= 0)
		{
			o.addProperty("item", item);
		}
		return o;
	}

	/**
	 * @param changes {@code [slot, itemId, qty]} rows
	 */
	public static JsonObject inv(long t, int tk, int container, boolean full, List<int[]> changes)
	{
		JsonObject o = base(INV, t, tk);
		o.addProperty("c", container);
		o.add("ch", rows(changes));
		if (full)
		{
			o.addProperty("full", true);
		}
		return o;
	}

	/**
	 * @param id NPC id, or -1 when unknown
	 * @param name source name, or null (always null for {@code player})
	 * @param lvl combat level, or -1 when unknown
	 * @param items {@code [id, qty]} rows
	 * @param meta the Loot Tracker's metadata as JSON, or null
	 * @param amount how many loots the items add up, sent only when it is not 1
	 */
	public static JsonObject loot(long t, int tk, String src, int id, String name, int lvl, List<int[]> items, Tile tile,
		JsonElement meta, int amount)
	{
		JsonObject o = base(LOOT, t, tk);
		o.addProperty("src", src);
		if (id >= 0)
		{
			o.addProperty("id", id);
		}
		if (name != null)
		{
			o.addProperty("name", name);
		}
		if (lvl >= 0)
		{
			o.addProperty("lvl", lvl);
		}
		o.add("items", rows(items));
		putTile(o, "tile", tile);
		if (meta != null && !meta.isJsonNull())
		{
			o.add("meta", meta);
		}
		if (amount != 1)
		{
			o.addProperty("amount", amount);
		}
		return o;
	}

	/**
	 * Writes an NPC reference: {@code id}, {@code idx}, and {@code wv} when the NPC is outside the
	 * top-level world view ({@code idx} is only unique within its view). Every kind that names an
	 * NPC by index uses this.
	 */
	public static void putNpc(JsonObject o, int id, int idx, int view)
	{
		o.addProperty("id", id);
		o.addProperty("idx", idx);
		putView(o, view);
	}

	public static JsonObject kill(long t, int tk, int id, int idx, int view, Tile tile, int hits, int dmg)
	{
		JsonObject o = base(KILL, t, tk);
		putNpc(o, id, idx, view);
		putTile(o, "tile", tile);
		o.addProperty("hits", hits);
		o.addProperty("dmg", dmg);
		return o;
	}

	/** A hitsplat on the local player. */
	public static JsonObject hitSelf(long t, int tk, int amt, int type, boolean mine)
	{
		JsonObject o = base(HIT, t, tk);
		o.addProperty("to", HIT_SELF);
		o.addProperty("amt", amt);
		o.addProperty("type", type);
		o.addProperty("mine", mine);
		return o;
	}

	/** A hitsplat on an NPC. */
	public static JsonObject hitNpc(long t, int tk, int id, int idx, int view, int amt, int type, boolean mine)
	{
		JsonObject o = base(HIT, t, tk);
		o.addProperty("to", HIT_NPC);
		putNpc(o, id, idx, view);
		o.addProperty("amt", amt);
		o.addProperty("type", type);
		o.addProperty("mine", mine);
		return o;
	}

	/**
	 * One {@code fight.npc} row: {@code [idx, id, anim, gfx, tile, wv]}. {@code gfx} lists every spot
	 * animation on the NPC; {@code tile} is null when unknown, since {@code wv} follows it; {@code wv}
	 * is -1 for the top-level world view.
	 */
	public static JsonArray fightNpc(int idx, int id, int anim, List<Integer> gfx, Tile tile, int view)
	{
		JsonArray a = new JsonArray();
		a.add(idx);
		a.add(id);
		a.add(anim);
		JsonArray g = new JsonArray();
		for (Integer s : gfx)
		{
			g.add(s);
		}
		a.add(g);
		a.add(tile == null ? JsonNull.INSTANCE : tile.toJson());
		a.add(view == WorldView.TOPLEVEL ? -1 : view);
		return a;
	}

	/** One {@code fight.proj} row: {@code [id, srcTile, dstTile]}. */
	public static JsonArray projectile(int id, Tile src, Tile dst)
	{
		JsonArray a = new JsonArray();
		a.add(id);
		a.add(src.toJson());
		a.add(dst.toJson());
		return a;
	}

	/**
	 * @param npc {@link #fightNpc} rows
	 * @param proj {@link #projectile} rows
	 * @param inst whether any tile in the rows is an instance template tile
	 */
	public static JsonObject fight(long t, int tk, JsonArray npc, JsonArray proj, List<Integer> prayers, int spec, boolean inst)
	{
		JsonObject o = base(FIGHT, t, tk);
		o.add("npc", npc);
		o.add("proj", proj);
		JsonArray p = new JsonArray();
		for (Integer id : prayers)
		{
			p.add(id);
		}
		o.add("prayers", p);
		o.addProperty("spec", spec);
		if (inst)
		{
			o.addProperty("inst", true);
		}
		return o;
	}

	public static JsonObject death(long t, int tk, Tile tile)
	{
		JsonObject o = base(DEATH, t, tk);
		putTile(o, "tile", tile);
		return o;
	}

	public static JsonObject ge(long t, int tk, int slot, int item, long price, int qty, int filled, long spent, String state)
	{
		JsonObject o = base(GE, t, tk);
		o.addProperty("slot", slot);
		o.addProperty("item", item);
		o.addProperty("price", price);
		o.addProperty("qty", qty);
		o.addProperty("filled", filled);
		o.addProperty("spent", spent);
		if (state != null)
		{
			o.addProperty("state", state);
		}
		return o;
	}

	/**
	 * @param pattern the manifest pattern's id
	 * @param groups the named groups that took part in the match, by name, in the pattern's order
	 * @param text the message as the game sent it; the scrub removes its markup. Null leaves {@code text} out
	 */
	public static JsonObject msg(long t, int tk, String pattern, Map<String, String> groups, String text)
	{
		JsonObject o = base(MSG, t, tk);
		o.addProperty("p", pattern);
		JsonObject g = new JsonObject();
		for (Map.Entry<String, String> e : groups.entrySet())
		{
			if (e.getValue() != null)
			{
				g.addProperty(e.getKey(), e.getValue());
			}
		}
		o.add("g", g);
		if (text != null)
		{
			o.addProperty("text", text);
		}
		return o;
	}

	public static JsonObject screen(long t, int tk, int group, List<ScreenRow> rows)
	{
		JsonObject o = base(SCREEN, t, tk);
		o.addProperty("group", group);
		JsonArray w = new JsonArray();
		for (ScreenRow r : rows)
		{
			w.add(r.toJson());
		}
		o.add("w", w);
		return o;
	}

	/**
	 * @param page the page title, or null when it cannot be read
	 * @param obtained {@code [itemId, count]} rows
	 */
	public static JsonObject clog(long t, int tk, String page, List<int[]> obtained)
	{
		JsonObject o = base(CLOG, t, tk);
		o.add("obtained", rows(obtained));
		if (page != null)
		{
			o.addProperty("page", page);
		}
		return o;
	}

	/** @param ev {@link #EV_SPAWN} or {@link #EV_GONE} */
	public static JsonObject npc(long t, int tk, String ev, int id, int idx, int view, Tile tile)
	{
		JsonObject o = base(NPC, t, tk);
		o.addProperty("ev", ev);
		putNpc(o, id, idx, view);
		putTile(o, "tile", tile);
		return o;
	}

	/**
	 * @param ev {@link #EV_SPAWN} or {@link #EV_GONE}
	 * @param kind {@link #OBJ_GAME}, {@link #OBJ_WALL}, {@link #OBJ_DECO} or {@link #OBJ_GROUND}
	 */
	public static JsonObject obj(long t, int tk, String ev, int id, Tile tile, int view, String kind)
	{
		JsonObject o = base(OBJ, t, tk);
		o.addProperty("ev", ev);
		o.addProperty("id", id);
		putTile(o, "tile", tile);
		putView(o, view);
		o.addProperty("kind", kind);
		return o;
	}

	/** @param ev {@link #EV_SPAWN} or {@link #EV_GONE} */
	public static JsonObject gitem(long t, int tk, String ev, int id, int qty, Tile tile, int view)
	{
		JsonObject o = base(GITEM, t, tk);
		o.addProperty("ev", ev);
		o.addProperty("id", id);
		o.addProperty("qty", qty);
		putTile(o, "tile", tile);
		putView(o, view);
		return o;
	}

	/** Writes {@code wv} for a world view other than the top-level one, where it is absent. */
	public static void putView(JsonObject o, int view)
	{
		if (view != WorldView.TOPLEVEL)
		{
			o.addProperty("wv", view);
		}
	}

	/**
	 * @param ints {@code [id, value]} client int changes, in order; left out when empty
	 * @param strs {@code [id, value]} client string changes, in order; left out when empty
	 */
	public static JsonObject varc(long t, int tk, List<int[]> ints, List<Map.Entry<Integer, String>> strs)
	{
		JsonObject o = base(VARC, t, tk);
		if (!ints.isEmpty())
		{
			o.add("int", rows(ints));
		}
		if (!strs.isEmpty())
		{
			JsonArray a = new JsonArray();
			for (Map.Entry<Integer, String> e : strs)
			{
				JsonArray pair = new JsonArray();
				pair.add(e.getKey());
				pair.add(e.getValue());
				a.add(pair);
			}
			o.add("str", a);
		}
		return o;
	}

	private static JsonArray rows(List<int[]> rows)
	{
		JsonArray a = new JsonArray();
		for (int[] r : rows)
		{
			JsonArray row = new JsonArray();
			for (int v : r)
			{
				row.add(v);
			}
			a.add(row);
		}
		return a;
	}

	/**
	 * A plain value as JSON without reflection: strings, numbers, booleans, characters and enums as
	 * themselves, maps as objects (keys as text), lists and arrays of objects as arrays, anything else
	 * as its text. Null for null; nesting deeper than a few levels is cut off as null.
	 */
	public static JsonElement json(Object value)
	{
		return json(value, 0);
	}

	private static JsonElement json(Object value, int depth)
	{
		if (value == null || depth > MAX_META_DEPTH)
		{
			return JsonNull.INSTANCE;
		}
		if (value instanceof JsonElement)
		{
			return (JsonElement) value;
		}
		if (value instanceof Number)
		{
			return new JsonPrimitive((Number) value);
		}
		if (value instanceof Boolean)
		{
			return new JsonPrimitive((Boolean) value);
		}
		if (value instanceof Enum)
		{
			return new JsonPrimitive(((Enum<?>) value).name());
		}
		if (value instanceof Map)
		{
			JsonObject o = new JsonObject();
			for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet())
			{
				o.add(String.valueOf(e.getKey()), json(e.getValue(), depth + 1));
			}
			return o;
		}
		if (value instanceof Iterable)
		{
			JsonArray a = new JsonArray();
			for (Object item : (Iterable<?>) value)
			{
				a.add(json(item, depth + 1));
			}
			return a;
		}
		if (value instanceof Object[])
		{
			JsonArray a = new JsonArray();
			for (Object item : (Object[]) value)
			{
				a.add(json(item, depth + 1));
			}
			return a;
		}
		return new JsonPrimitive(String.valueOf(value));
	}
}
