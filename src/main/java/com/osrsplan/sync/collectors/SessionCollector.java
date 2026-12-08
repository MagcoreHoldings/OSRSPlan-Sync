package com.osrsplan.sync.collectors;

import com.osrsplan.sync.batch.Identity;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.IdleTracker;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;

/**
 * {@code session}: login, logout, hop, idle, active and shutdown, each with the world.
 *
 * <p>Login and hop are sent on the first tick after them, once the account hash is valid, so the
 * event lands in the new batch with the new world.
 */
public class SessionCollector implements Collector
{
	private final SyncContext ctx;
	private final IdleTracker idle = new IdleTracker();
	private String pending;

	public SessionCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Override
	public void onLogin()
	{
		pending = Events.STATE_LOGIN;
		idle.reset();
	}

	@Override
	public void onHop()
	{
		pending = Events.STATE_HOP;
	}

	@Override
	public void onTick()
	{
		if (pending != null && ctx.identity() != null)
		{
			send(pending);
			pending = null;
		}
		IdleTracker.Change change = idle.update(ctx.client().getMouseIdleTicks(), ctx.client().getKeyboardIdleTicks());
		if (change == IdleTracker.Change.IDLE)
		{
			send(Events.STATE_IDLE);
		}
		else if (change == IdleTracker.Change.ACTIVE)
		{
			send(Events.STATE_ACTIVE);
		}
	}

	@Override
	public void onLogout()
	{
		pending = null;
		idle.reset();
		send(Events.STATE_LOGOUT);
	}

	@Override
	public void onShutdown()
	{
		send(Events.STATE_SHUTDOWN);
	}

	private void send(String state)
	{
		Identity who = ctx.identity();
		ctx.emit(Events.session(ctx.now(), ctx.tick(), state, who == null ? 0 : who.getWorld()));
	}
}
