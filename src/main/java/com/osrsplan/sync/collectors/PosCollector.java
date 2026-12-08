package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;

/**
 * {@code pos}: the local player's tile on every tick it differs from the previous tick's. The
 * first tick after a login or hop always sends.
 */
public class PosCollector implements Collector
{
	private final SyncContext ctx;
	private Tile last;

	public PosCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Override
	public void onLogin()
	{
		last = null;
	}

	@Override
	public void onHop()
	{
		last = null;
	}

	@Override
	public void onLogout()
	{
		last = null;
	}

	@Override
	public void onTick()
	{
		if (ctx.identity() == null)
		{
			return;
		}
		Tile now = ctx.localTile();
		if (now != null && !now.equals(last))
		{
			ctx.emit(Events.pos(ctx.now(), ctx.tick(), now));
			last = now;
		}
	}
}
