package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.collect.TickGroup;
import com.osrsplan.sync.event.Events;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code vars}: a full snapshot of every non-zero varp once the account has loaded after a login
 * or hop, then every varp change, one event per tick. Changes before the snapshot are covered by
 * it and not sent.
 */
public class VarsCollector implements Collector
{
	private final SyncContext ctx;
	private final TickGroup<int[]> changes = new TickGroup<>();
	private boolean snapshotTaken;

	public VarsCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Override
	public void onLogin()
	{
		reset();
	}

	@Override
	public void onHop()
	{
		reset();
	}

	@Override
	public void onLogout()
	{
		reset();
	}

	private void reset()
	{
		snapshotTaken = false;
		changes.clear();
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		if (!snapshotTaken || e.getVarbitId() != -1 || e.getVarpId() < 0)
		{
			return;
		}
		send(changes.add(new int[]{e.getVarpId(), e.getValue()}, ctx.tick(), ctx.now()));
	}

	@Override
	public void onTick()
	{
		if (!snapshotTaken)
		{
			if (ctx.accountLoaded())
			{
				ctx.emit(Events.vars(ctx.now(), ctx.tick(), true, nonZero(ctx.client().getVarps())));
				snapshotTaken = true;
				changes.clear();
			}
			return;
		}
		flush();
	}

	@Override
	public void flush()
	{
		send(changes.drain());
	}

	private void send(TickGroup.Group<int[]> group)
	{
		if (group != null)
		{
			ctx.emit(Events.vars(group.getTime(), group.getTick(), false, group.getItems()));
		}
	}

	static List<int[]> nonZero(int[] varps)
	{
		List<int[]> out = new ArrayList<>();
		if (varps == null)
		{
			return out;
		}
		for (int i = 0; i < varps.length; i++)
		{
			if (varps[i] != 0)
			{
				out.add(new int[]{i, varps[i]});
			}
		}
		return out;
	}
}
