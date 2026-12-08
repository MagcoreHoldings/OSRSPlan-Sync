package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code inv}: item containers, any id. The first read of a container in a session (after a login
 * or a hop) is sent {@code full} with every slot; after that only the slots that changed since the
 * last read, as {@code [slot, itemId, qty]}. An emptied slot is {@code [slot, -1, 0]}, the value the
 * client itself holds for an empty slot, also when the container got shorter (the bank does). The
 * changes to one container within one tick go out as one event, at the end of the tick. Changes that
 * come before the account is known (as the game loads the containers at login) are held, as one net
 * change per container with the time of its first change, and sent once it is known. Held changes
 * are kept across the login or hop itself; only a logout drops them.
 *
 * <p>The other side of a trade (a container id with {@link #OTHER_PLAYER} set) is another player's
 * offer and is never read.
 */
public class InvCollector implements Collector
{
	/** The bit the client sets on the id of the other player's side of a trade. */
	static final int OTHER_PLAYER = 0x8000;
	private static final Item EMPTY = new Item(-1, 0);

	private final SyncContext ctx;
	/** What was last sent per container. */
	private final Map<Integer, Item[]> known = new HashMap<>();
	/** Containers that changed this tick, latest contents, in the order they first changed. */
	private final Map<Integer, Pending> pending = new LinkedHashMap<>();

	public InvCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		if ((e.getContainerId() & OTHER_PLAYER) != 0)
		{
			return;
		}
		ItemContainer c = e.getItemContainer();
		Item[] items = c == null ? null : c.getItems();
		changed(e.getContainerId(), items == null ? new Item[0] : items);
	}

	void changed(int container, Item[] items)
	{
		if ((container & OTHER_PLAYER) != 0)
		{
			return;
		}
		int tick = ctx.tick();
		Pending p = pending.get(container);
		if (p != null && p.tick != tick && ctx.identity() != null)
		{
			pending.remove(container);
			send(container, p);
			p = null;
		}
		if (p == null)
		{
			pending.put(container, new Pending(items.clone(), tick, ctx.now()));
		}
		else
		{
			p.items = items.clone();
		}
	}

	@Override
	public void onTick()
	{
		flush();
	}

	@Override
	public void flush()
	{
		if (pending.isEmpty() || ctx.identity() == null)
		{
			return;
		}
		List<Map.Entry<Integer, Pending>> all = new ArrayList<>(pending.entrySet());
		pending.clear();
		for (Map.Entry<Integer, Pending> e : all)
		{
			send(e.getKey(), e.getValue());
		}
	}

	@Override
	public void onLogin()
	{
		known.clear();
	}

	@Override
	public void onHop()
	{
		known.clear();
	}

	@Override
	public void onLogout()
	{
		reset();
	}

	private void reset()
	{
		known.clear();
		pending.clear();
	}

	private void send(int container, Pending p)
	{
		Item[] before = known.get(container);
		known.put(container, p.items);
		if (before == null)
		{
			ctx.emit(Events.inv(p.time, p.tick, container, true, rows(p.items)));
			return;
		}
		List<int[]> changes = differences(before, p.items);
		if (!changes.isEmpty())
		{
			ctx.emit(Events.inv(p.time, p.tick, container, false, changes));
		}
	}

	static List<int[]> rows(Item[] items)
	{
		List<int[]> out = new ArrayList<>(items.length);
		for (int i = 0; i < items.length; i++)
		{
			Item it = items[i] == null ? EMPTY : items[i];
			out.add(new int[]{i, it.getId(), it.getQuantity()});
		}
		return out;
	}

	/** {@code [slot, itemId, qty]} for every slot that differs; a slot past the end of a list is empty. */
	static List<int[]> differences(Item[] before, Item[] now)
	{
		List<int[]> out = new ArrayList<>();
		int n = Math.max(before.length, now.length);
		for (int i = 0; i < n; i++)
		{
			Item was = slot(before, i);
			Item is = slot(now, i);
			if (was.getId() != is.getId() || was.getQuantity() != is.getQuantity())
			{
				out.add(new int[]{i, is.getId(), is.getQuantity()});
			}
		}
		return out;
	}

	private static Item slot(Item[] items, int i)
	{
		return i < items.length && items[i] != null ? items[i] : EMPTY;
	}

	private static final class Pending
	{
		private Item[] items;
		private final int tick;
		private final long time;

		Pending(Item[] items, int tick, long time)
		{
			this.items = items;
			this.tick = tick;
			this.time = time;
		}
	}
}
