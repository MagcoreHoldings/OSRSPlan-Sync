package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code gitem}: ground items that appear or go in the top-level world view, with id, quantity and
 * tile. Who dropped an item is never sent.
 *
 * <p>An item the client marks as another player's, or as their group's, is never sent, since it lies
 * where that player dropped it or killed something: only items with no owner and the local player's own
 * are. Items on a boat are left out too: the event carries no world view to place them.
 */
public class GroundItemCollector implements Collector
{
	private final SyncContext ctx;

	public GroundItemCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned e)
	{
		event(Events.EV_SPAWN, e.getItem(), e.getTile());
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned e)
	{
		event(Events.EV_GONE, e.getItem(), e.getTile());
	}

	private void event(String ev, TileItem item, net.runelite.api.Tile at)
	{
		if (item == null || at == null || ctx.game().othersItem(item))
		{
			return;
		}
		seen(ev, item.getId(), item.getQuantity(), ctx.game().groundTile(at));
	}

	/**
	 * @param tile null when the item is outside the top-level world view
	 */
	void seen(String ev, int id, int qty, Tile tile)
	{
		if (tile == null || ctx.manifest().getExcludeGroundItems().contains(id))
		{
			return;
		}
		ctx.emit(Events.gitem(ctx.now(), ctx.tick(), ev, id, qty, tile));
	}
}
