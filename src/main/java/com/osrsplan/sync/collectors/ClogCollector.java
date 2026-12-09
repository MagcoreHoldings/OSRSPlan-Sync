package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.AdventureLogGuard;
import com.osrsplan.sync.collect.CollectionPage;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import net.runelite.api.ScriptID;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code clog}: the page of the local player's collection log on screen, its title and the items
 * obtained on it, each time the game draws a page ({@code COLLECTION_DRAW_LIST}, script 2731, which
 * runs when the player opens the log or picks a page). Only what the player opens is read: nothing
 * turns pages.
 *
 * <p>The game shows another player's collection log through the adventure log in their house, in the
 * same interface; nothing is read while {@link AdventureLogGuard} says the screens on show may be
 * another player's. A page drawn again unchanged is not sent again until the log is next opened.
 */
public class ClogCollector implements Collector
{
	private final SyncContext ctx;
	private final AdventureLogGuard guard;
	private CollectionPage last;

	public ClogCollector(SyncContext ctx, AdventureLogGuard guard)
	{
		this.ctx = ctx;
		this.guard = guard;
	}

	@Subscribe
	public void onScriptPostFired(ScriptPostFired e)
	{
		if (e.getScriptId() == ScriptID.COLLECTION_DRAW_LIST)
		{
			drawn();
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		if (e.getGroupId() == InterfaceID.COLLECTION)
		{
			last = null;
		}
	}

	/** The game drew a page of the collection log. */
	void drawn()
	{
		if (guard.foreign())
		{
			return;
		}
		CollectionPage page = ctx.game().collectionLog();
		if (page == null || page.equals(last))
		{
			return;
		}
		last = page;
		ctx.emit(Events.clog(ctx.now(), ctx.tick(), page.getPage(), page.getObtained()));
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
}
