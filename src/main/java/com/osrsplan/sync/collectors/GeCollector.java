package com.osrsplan.sync.collectors;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.events.GrandExchangeOfferChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code ge}: every Grand Exchange offer change, including the offers the game sends as the
 * account logs in.
 *
 * <p>An offer that arrives before the account hash is known is held and sent, with its own time,
 * on the first tick that has one. While the game is not logged in the client empties every slot
 * itself (at logout, during a hop and while logging in); those {@code EMPTY} offers describe no
 * change on the account and are not sent.
 */
public class GeCollector implements Collector
{
	/** More than the slots could produce while logging in; the rest is dropped. */
	static final int MAX_HELD = 64;

	private final SyncContext ctx;
	private final List<JsonObject> held = new ArrayList<>();

	public GeCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onGrandExchangeOfferChanged(GrandExchangeOfferChanged e)
	{
		GrandExchangeOffer o = e.getOffer();
		if (o == null)
		{
			return;
		}
		GrandExchangeOfferState state = o.getState();
		if (state == GrandExchangeOfferState.EMPTY && !ctx.game().loggedIn())
		{
			return;
		}
		JsonObject event = Events.ge(ctx.now(), ctx.tick(), e.getSlot(), o.getItemId(), o.getPrice(),
			o.getTotalQuantity(), o.getQuantitySold(), o.getSpent(), state == null ? null : state.name());
		if (ctx.identity() == null)
		{
			if (held.size() < MAX_HELD)
			{
				held.add(event);
			}
			return;
		}
		release();
		ctx.emit(event);
	}

	@Override
	public void onTick()
	{
		release();
	}

	private void release()
	{
		if (held.isEmpty() || ctx.identity() == null)
		{
			return;
		}
		for (JsonObject e : held)
		{
			ctx.emit(e);
		}
		held.clear();
	}

	@Override
	public void onLogout()
	{
		held.clear();
	}
}
