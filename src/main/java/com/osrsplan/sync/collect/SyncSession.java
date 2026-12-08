package com.osrsplan.sync.collect;

import com.osrsplan.sync.batch.Batcher;
import com.osrsplan.sync.batch.Identity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.GameState;

/**
 * Drives the collectors' hooks from game state and ticks, and closes the open batch at logout,
 * world hop, shutdown and on a change of world, account or profile. Client thread only.
 */
@Slf4j
public class SyncSession
{
	private final SyncContext ctx;
	private final IdentityTracker identity;
	private final Batcher batcher;
	private final List<Collector> collectors;
	private final Runnable onLogin;
	private final SessionTracker tracker = new SessionTracker();
	private final Set<Collector> warned = new HashSet<>();

	/**
	 * @param onLogin runs after each login (not after a hop)
	 */
	public SyncSession(SyncContext ctx, IdentityTracker identity, Batcher batcher, List<Collector> collectors, Runnable onLogin)
	{
		this.ctx = ctx;
		this.identity = identity;
		this.batcher = batcher;
		this.collectors = new ArrayList<>(collectors);
		this.onLogin = onLogin;
	}

	public void onGameState(GameState state)
	{
		refreshIdentity();
		switch (tracker.onState(state))
		{
			case LOGIN:
				warned.clear();
				each(Collector::onLogin);
				onLogin.run();
				break;
			case HOP_START:
				closeBatch(identity.current() != null ? identity.current() : identity.last(), null);
				break;
			case HOP_END:
				each(Collector::onHop);
				break;
			case LOGOUT:
				closeBatch(identity.last(), Collector::onLogout);
				break;
			default:
				break;
		}
	}

	/** The account hash, the profile or the world may have changed. */
	public void onIdentityChanged()
	{
		refreshIdentity();
	}

	/** Every game tick. */
	public void onTick()
	{
		if (!tracker.isLoggedIn())
		{
			return;
		}
		refreshIdentity();
		ctx.onTick();
		each(Collector::onTick);
		batcher.tick();
	}

	/** Plugin shutdown; on the client thread. */
	public void shutdown()
	{
		if (tracker.isLoggedIn())
		{
			closeBatch(identity.current() != null ? identity.current() : identity.last(), Collector::onShutdown);
		}
		else
		{
			batcher.close();
		}
	}

	/**
	 * Re-reads the identity. When the world, account or profile moved on, the open batch is closed
	 * first under the identity its events happened under.
	 */
	private void refreshIdentity()
	{
		Identity before = identity.current();
		Identity after = identity.refresh();
		if (before != null && after != null && !after.sameBatchAs(before))
		{
			closeBatch(before, null);
		}
	}

	/** Flushes the collectors, runs {@code hook}, and closes the batch, all as {@code who}. */
	private void closeBatch(Identity who, Consumer<Collector> hook)
	{
		ctx.pin(who);
		try
		{
			each(Collector::flush);
			if (hook != null)
			{
				each(hook);
			}
			batcher.close();
		}
		finally
		{
			ctx.unpin();
		}
	}

	private void each(Consumer<Collector> hook)
	{
		for (Collector c : collectors)
		{
			try
			{
				hook.accept(c);
			}
			catch (RuntimeException e)
			{
				if (warned.add(c))
				{
					log.warn("OSRSPlan Sync collector {} failed", c.getClass().getSimpleName(), e);
				}
				else
				{
					log.debug("OSRSPlan Sync collector {} failed again", c.getClass().getSimpleName(), e);
				}
			}
		}
	}

	boolean isLoggedIn()
	{
		return tracker.isLoggedIn();
	}
}
