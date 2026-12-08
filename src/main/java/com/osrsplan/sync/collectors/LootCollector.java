package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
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
 * those types, with its name, level, metadata as {@code meta}, and {@code amount} when the items
 * add up more than one loot (opening several caskets at once). The Loot Tracker's own
 * {@code NPC} and {@code PLAYER} records are skipped: they repeat the {@code server} and
 * {@code player} sources.</li>
 * <li>{@code player}: {@code PlayerLootReceived}, the items only. Nothing about the player who
 * dropped them, not even where they died: the tile is the local player's own.</li>
 * </ul>
 * Every source but {@code npc} carries the local player's tile.
 */
public class LootCollector implements Collector
{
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
			send(src, -1, name, level, items, ctx.localTile(), meta, amount);
		}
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

	private void send(String src, int id, String name, int level, Collection<ItemStack> items, Tile tile, Object meta,
		int amount)
	{
		ctx.emit(Events.loot(ctx.now(), ctx.tick(), src, id, name, level, rows(items), tile,
			meta == null ? null : Events.json(meta), amount));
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
