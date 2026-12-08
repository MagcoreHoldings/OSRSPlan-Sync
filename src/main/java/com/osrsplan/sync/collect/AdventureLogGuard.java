package com.osrsplan.sync.collect;

import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.eventbus.Subscribe;

/**
 * Whether the screens on show may be another player's. In a player-owned house, the adventure log
 * ({@code MENU} or {@code MENU_NEW}, titled "The Exploits of" its owner) opens the owner's collection
 * log, boss kill log and personal bests, in the same interfaces as the local player's own.
 *
 * <p>From the moment either menu loads, this reports {@link #foreign()} until the next tick reads the
 * menu's title. A title that names the local player clears it; one that names anyone else keeps it,
 * and so does one whose fixed words ("The Exploits of") are there but whose owner cannot be read,
 * anywhere in either menu, even beside a read that names the local player.
 * The same two menus also serve other lists, so a menu without those words leaves the answer as it
 * was before the menu loaded. Once set, it stays set until the next scene load, world hop or
 * login, since leaving the house is a scene load. Collectors that read screens read nothing while it
 * is set.
 */
public class AdventureLogGuard implements Collector
{
	private final SyncContext ctx;
	private boolean foreign;
	private boolean before;
	private boolean check;

	public AdventureLogGuard(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	/** True while the screens on show may be another player's. */
	public boolean foreign()
	{
		return foreign;
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		loaded(e.getGroupId());
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState s = e.getGameState();
		if (s == GameState.LOADING || s == GameState.HOPPING || s == GameState.LOGIN_SCREEN)
		{
			reset();
		}
	}

	void loaded(int group)
	{
		if (group == InterfaceID.MENU || group == InterfaceID.MENU_NEW)
		{
			if (!check)
			{
				before = foreign;
			}
			foreign = true;
			check = true;
		}
	}

	@Override
	public void onTick()
	{
		if (check)
		{
			check = false;
			Boolean own = ctx.game().adventureLogIsOwn();
			foreign = own == null ? before : !own;
		}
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

	private void reset()
	{
		foreign = false;
		before = false;
		check = false;
	}
}
