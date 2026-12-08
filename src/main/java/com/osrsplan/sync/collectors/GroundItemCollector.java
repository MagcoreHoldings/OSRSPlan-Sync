package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.ScenePoint;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import net.runelite.api.TileItem;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code gitem}: ground items that appear or go, in every world view, with id, quantity, tile and
 * {@code wv} off the top level. Who dropped an item is never sent.
 *
 * <p>An item the client marks as another player's, or as their group's, is never sent, since it lies
 * where that player dropped it or killed something: only items with no owner and the local player's own
 * are. Nothing on a boat another player owns is sent, nor on a boat whose owner cannot be read
 * ({@code GameReader.groundPoint} returns null for both).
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
		seen(ev, item.getId(), item.getQuantity(), ctx.game().groundPoint(at));
	}

	/**
	 * @param at null when the item is on another player's boat or cannot be placed
	 */
	void seen(String ev, int id, int qty, ScenePoint at)
	{
		if (at == null || ctx.manifest().getExcludeGroundItems().contains(id))
		{
			return;
		}
		ctx.emit(Events.gitem(ctx.now(), ctx.tick(), ev, id, qty, at.getTile(), at.getView()));
	}
}
