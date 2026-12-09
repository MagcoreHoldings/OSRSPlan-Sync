package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.collect.TickGroup;
import com.osrsplan.sync.event.Events;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.events.VarClientIntChanged;
import net.runelite.api.events.VarClientStrChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code varc}: changes of the client variables the manifest lists, one event per tick holding that
 * tick's changes in order.
 *
 * <p>An int var is read when the manifest's {@code varcInts} names it. A string var is read only when
 * its id is on {@link #READABLE_STRINGS} and the manifest's {@code varcStrs} names it too: the list
 * is checked first, so a manifest naming any other string var has no effect and the var is never
 * read.
 */
public class VarcCollector implements Collector
{
	/**
	 * String client vars that cannot hold text a player typed or a player's name. Empty: the string
	 * vars hold the chatbox input, the private message target, the last friends chat joined, input
	 * dialog text and notification text, and none has been shown to be safe and worth reading. An id
	 * joins only with a reason written next to it.
	 */
	static final Set<Integer> READABLE_STRINGS = Collections.emptySet();

	private final SyncContext ctx;
	private final TickGroup<Change> changes = new TickGroup<>();

	public VarcCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onVarClientIntChanged(VarClientIntChanged e)
	{
		intChanged(e.getIndex());
	}

	@Subscribe
	public void onVarClientStrChanged(VarClientStrChanged e)
	{
		strChanged(e.getIndex());
	}

	void intChanged(int id)
	{
		if (!ctx.manifest().getVarcInts().contains(id))
		{
			return;
		}
		add(new Change(id, ctx.game().varcInt(id), null, false));
	}

	void strChanged(int id)
	{
		if (!READABLE_STRINGS.contains(id) || !ctx.manifest().getVarcStrs().contains(id))
		{
			return;
		}
		add(new Change(id, 0, ctx.game().varcStr(id), true));
	}

	private void add(Change c)
	{
		send(changes.add(c, ctx.tick(), ctx.now()));
	}

	@Override
	public void onTick()
	{
		flush();
	}

	@Override
	public void flush()
	{
		send(changes.drain());
	}

	@Override
	public void onLogin()
	{
		changes.clear();
	}

	@Override
	public void onHop()
	{
		changes.clear();
	}

	private void send(TickGroup.Group<Change> group)
	{
		if (group == null)
		{
			return;
		}
		List<int[]> ints = new ArrayList<>();
		List<Map.Entry<Integer, String>> strs = new ArrayList<>();
		for (Change c : group.getItems())
		{
			if (c.str)
			{
				strs.add(new AbstractMap.SimpleImmutableEntry<>(c.id, c.text));
			}
			else
			{
				ints.add(new int[]{c.id, c.value});
			}
		}
		ctx.emit(Events.varc(group.getTime(), group.getTick(), ints, strs));
	}

	private static final class Change
	{
		final int id;
		final int value;
		final String text;
		final boolean str;

		Change(int id, int value, String text, boolean str)
		{
			this.id = id;
			this.value = value;
			this.text = text;
			this.str = str;
		}
	}
}
