package com.osrsplan.sync.collectors;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.Definition;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.NpcLootReceived;
import net.runelite.client.events.PlayerLootReceived;
import net.runelite.client.events.ServerNpcLoot;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.http.api.loottracker.LootRecordType;

/**
 * {@code loot}, from four sources, told apart by {@code src}:
 * <ul>
 * <li>{@code npc}: {@code NpcLootReceived}, the items the client saw land under an NPC that died,
 * with the NPC's id, name, combat level and tile.</li>
 * <li>{@code server}: {@code ServerNpcLoot}, the loot list the game itself sends for a kill, with
 * the NPC's id, name and level. The client builds both from different signals (ground items and
 * the game's loot script), so one kill can produce both; both are sent.</li>
 * <li>{@code event}, {@code pickpocket}, {@code other}: the Loot Tracker's {@code LootReceived} of
 * those types, with its level, {@code amount} when the items add up more than one loot (opening
 * several caskets at once), its name only when {@link #trackerName} keeps it and its metadata as
 * {@code meta} only when {@link #fixedMeta} keeps it: any plugin can post such a record with any name
 * and metadata, so neither is sent as given. The Loot Tracker's own
 * {@code NPC} and {@code PLAYER} records are skipped: they repeat the {@code server} and
 * {@code player} sources.</li>
 * <li>{@code player}: {@code PlayerLootReceived}, the items only. Nothing about the player who
 * dropped them, not even where they died: the tile is the local player's own.</li>
 * </ul>
 * Every source but {@code npc} carries the local player's tile.
 */
public class LootCollector implements Collector
{
	/**
	 * The names a Loot Tracker record keeps as they are: the fixed event names RuneLite's Loot Tracker
	 * gives the activities, chests and containers it records, each paired here with what it is. A
	 * record under any other name keeps it only when it is the name of an NPC in the scene (a
	 * pickpocket); otherwise its name is null.
	 */
	static final Set<String> EVENT_NAMES = names(
		"Barrows", "the Barrows chest",
		"Chambers of Xeric", "the Chambers of Xeric reward chest",
		"Theatre of Blood", "the Theatre of Blood reward chest",
		"Tombs of Amascut", "the Tombs of Amascut reward chest",
		"Fractured Archive", "the Fractured Archive reward chest",
		"Fortis Colosseum", "the Colosseum's reward chest",
		"Lunar Chest", "the Moons of Peril reward chest",
		"Doom of Mokhaiotl", "the Doom of Mokhaiotl's rewards",
		"Maggot King", "the Maggot King's eggs",
		"Herbiboar", "a Herbiboar's herbs",
		"Hallowed Sack", "the Hallowed Sepulchre's sack",
		"Guardians of the Rift", "the Guardians of the Rift reward guardian",
		"Reward pool (Tempoross)", "Tempoross's reward pool",
		"Casket (Tempoross)", "a casket from Tempoross's reward pool",
		"Reward cart (Wintertodt)", "Wintertodt's reward cart",
		"Supply crate (Wintertodt)", "a Wintertodt supply crate",
		"Supply crate (Mahogany Homes)", "a Mahogany Homes supply crate",
		"Ore Pack (Volcanic Mine)", "a Volcanic Mine ore pack",
		"Spoils of war", "the Soul Wars spoils of war",
		"Seed pack", "a Tithe Farm or farming contract seed pack",
		"Bird nest", "a bird nest searched",
		"Kingdom of Miscellania", "the Miscellania kingdom's resources",
		"Fishing Trawler", "the Fishing Trawler's net",
		"Drift Net", "the drift net's catch",
		"Golem Crafting", "a gem from a crafting golem",
		"Courier tasks", "a Port Task courier reward",
		"Barbarian Assault high gamble", "Barbarian Assault's high gamble",
		"Bag full of gems (Belona)", "a gem bag bought from Belona",
		"Bag full of gems (Dusuri)", "a gem bag bought from Dusuri",
		"Bag full of gems (Percy)", "a gem bag bought from Percy",
		"Clue Scroll (Beginner)", "a beginner clue casket",
		"Clue Scroll (Easy)", "an easy clue casket",
		"Clue Scroll (Medium)", "a medium clue casket",
		"Clue Scroll (Hard)", "a hard clue casket",
		"Clue Scroll (Elite)", "an elite clue casket",
		"Clue Scroll (Master)", "a master clue casket",
		"Casket", "a casket opened",
		"Unsired", "an unsired offered to the Font of Consumption",
		"Brimstone Chest", "the brimstone chest",
		"Crystal Chest", "the crystal chest",
		"Elven Crystal Chest", "the elven crystal chest",
		"Larran's big chest", "Larran's big chest",
		"Larran's small chest", "Larran's small chest",
		"Dorgesh-Kaan Chest", "a Dorgesh-Kaan chest",
		"Grubby Chest", "the grubby chest",
		"Muddy Chest", "the muddy chest",
		"Dark Chest", "the dark chest",
		"Rogues' Chest", "the Rogues' Den chest",
		"Stone chest", "the stone chest",
		"Isle of Souls Chest", "the Isle of Souls chest",
		"Chest (Alchemist's signet)", "a chest opened with the alchemist's signet",
		"Chest (Aldarin Villas)", "an Aldarin villa chest",
		"Chest (Ancient Vault)", "the ancient vault chest",
		"Chest (Moon key)", "a chest opened with a moon key",
		"Loot Chest", "a loot chest",
		"Reinforced chest", "a reinforced chest",
		"Rusty chest", "a rusty chest",
		"Tarnished chest", "a tarnished chest",
		"Zombie Pirate's Locker", "the zombie pirate's locker",
		"H.A.M. chest (bronze)", "a H.A.M. store room chest opened with a bronze key",
		"H.A.M. chest (iron)", "a H.A.M. store room chest opened with an iron key",
		"H.A.M. chest (steel)", "a H.A.M. store room chest opened with a steel key",
		"H.A.M. chest (silver)", "a H.A.M. store room chest opened with a silver key",
		"Regular Bird House", "a regular bird house",
		"Oak Bird House", "an oak bird house",
		"Willow Bird House", "a willow bird house",
		"Teak Bird House", "a teak bird house",
		"Maple Bird House", "a maple bird house",
		"Mahogany Bird House", "a mahogany bird house",
		"Yew Bird House", "a yew bird house",
		"Magic Bird House", "a magic bird house",
		"Redwood Bird House", "a redwood bird house");

	private final SyncContext ctx;

	public LootCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onNpcLootReceived(NpcLootReceived e)
	{
		NPC npc = e.getNpc();
		npcLoot(ctx.game().actor(npc), ctx.game().tile(npc), e.getItems());
	}

	@Subscribe
	public void onServerNpcLoot(ServerNpcLoot e)
	{
		NPCComposition npc = e.getComposition();
		if (npc != null)
		{
			serverLoot(npc.getId(), npc.getName(), npc.getCombatLevel(), e.getItems());
		}
	}

	@Subscribe
	public void onLootReceived(LootReceived e)
	{
		trackerLoot(e.getType(), e.getName(), e.getCombatLevel(), e.getItems(), e.getAmount(), e.getMetadata());
	}

	@Subscribe
	public void onPlayerLootReceived(PlayerLootReceived e)
	{
		playerLoot(e.getItems());
	}

	void npcLoot(ActorRef npc, Tile tile, Collection<ItemStack> items)
	{
		if (npc == null || !npc.isNpc())
		{
			return;
		}
		send(Events.LOOT_NPC, npc.getId(), npc.getName(), npc.getLevel(), items, tile, null, 1);
	}

	void serverLoot(int id, String name, int level, Collection<ItemStack> items)
	{
		send(Events.LOOT_SERVER, id, name, level, items, ctx.localTile(), null, 1);
	}

	void trackerLoot(LootRecordType type, String name, int level, Collection<ItemStack> items, int amount, Object meta)
	{
		String src = trackerSource(type);
		if (src != null)
		{
			send(src, -1, trackerName(name), level, items, ctx.localTile(), fixedMeta(meta), amount);
		}
	}

	/**
	 * A Loot Tracker record's name as sent: the name when it is in {@link #EVENT_NAMES}, else the
	 * definition name of an NPC in the scene it names (a pickpocket's target), else null. Any plugin can
	 * post such a record under any name, so no other text is sent.
	 */
	String trackerName(String name)
	{
		if (name == null)
		{
			return null;
		}
		return EVENT_NAMES.contains(name) ? name : ctx.game().sceneNpcName(name);
	}

	/**
	 * A Loot Tracker record's metadata as sent: only a whole number (the Loot Tracker's own records carry
	 * a skill level, a world or an NPC id this way), which holds no text. Anything else (text, maps, lists,
	 * objects) is dropped, since any plugin can attach any value.
	 */
	static JsonElement fixedMeta(Object meta)
	{
		if (meta instanceof Integer || meta instanceof Long || meta instanceof Short || meta instanceof Byte)
		{
			return new JsonPrimitive((Number) meta);
		}
		return null;
	}

	void playerLoot(Collection<ItemStack> items)
	{
		send(Events.LOOT_PLAYER, -1, null, -1, items, ctx.localTile(), null, 1);
	}

	/** The {@code src} for a Loot Tracker record, or null for the types other sources already send. */
	static String trackerSource(LootRecordType type)
	{
		if (type == null)
		{
			return Events.LOOT_OTHER;
		}
		switch (type)
		{
			case NPC:
			case PLAYER:
				return null;
			case EVENT:
				return Events.LOOT_EVENT;
			case PICKPOCKET:
				return Events.LOOT_PICKPOCKET;
			default:
				return Events.LOOT_OTHER;
		}
	}

	private void send(String src, int id, String name, int level, Collection<ItemStack> items, Tile tile,
		JsonElement meta, int amount)
	{
		ctx.emit(Events.loot(ctx.now(), ctx.tick(), src, id, Definition.name(name), level, rows(items), tile, meta,
			amount));
	}

	/** The names of {@code (name, what it is)} pairs. */
	private static Set<String> names(String... nameThenWhat)
	{
		if (nameThenWhat.length % 2 != 0)
		{
			throw new IllegalArgumentException("every name needs what it is");
		}
		Set<String> out = new LinkedHashSet<>();
		for (int i = 0; i < nameThenWhat.length; i += 2)
		{
			out.add(nameThenWhat[i]);
		}
		return Collections.unmodifiableSet(out);
	}

	private static List<int[]> rows(Collection<ItemStack> items)
	{
		List<int[]> out = new ArrayList<>();
		if (items != null)
		{
			for (ItemStack s : items)
			{
				if (s != null)
				{
					out.add(new int[]{s.getId(), s.getQuantity()});
				}
			}
		}
		return out;
	}
}
