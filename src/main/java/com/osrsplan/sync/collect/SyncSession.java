package com.osrsplan.sync.collect;

import com.osrsplan.sync.batch.Batcher;
import com.osrsplan.sync.batch.Identity;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.GameState;

/**
 * Drives the collectors' hooks from game state and ticks, and closes the open batch at logout,
 * world hop, shutdown and on a change of account or profile.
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

	/** Client thread. */
	public void onGameState(GameState state)
	{
		refreshIdentity();
		switch (tracker.onState(state))
		{
			case LOGIN:
				each(Collector::onLogin);
				onLogin.run();
				break;
			case HOP_START:
				each(Collector::flush);
				batcher.close();
				break;
			case HOP_END:
				each(Collector::onHop);
				break;
			case LOGOUT:
				ctx.setClosing(true);
				try
				{
					each(Collector::flush);
					each(Collector::onLogout);
					batcher.close();
				}
				finally
				{
					ctx.setClosing(false);
				}
				break;
			default:
				break;
		}
	}

	/** Client thread: the account hash, the profile or the world may have changed. */
	public void onIdentityChanged()
	{
		refreshIdentity();
	}

	/** Client thread, every game tick. */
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

	/** Plugin shutdown; any thread. Does not touch the client. */
	public void shutdown()
	{
		if (tracker.isLoggedIn())
		{
			ctx.setClosing(true);
			each(Collector::flush);
			each(Collector::onShutdown);
		}
		batcher.close();
	}

	private void refreshIdentity()
	{
		Identity id = identity.refresh();
		if (id != null)
		{
			batcher.closeIfNotFor(id);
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
				log.warn("OSRSPlan Sync collector {} failed", c.getClass().getSimpleName(), e);
			}
		}
	}
}
