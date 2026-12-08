package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code act}: every menu option the player clicks, with its option, target, action, identifier,
 * params and item.
 *
 * <p>When the target is another player the target text is blank and the identifier (the player's
 * index) is left out: any action naming a player ({@code PLAYER_*_OPTION}, a spell or item used on
 * a player, RuneLite's player entries), an entry whose actor is another player, and an entry on an
 * interface that lists players by name (chat, private chat, friends, ignore, chat channel, clan and
 * group lists), whose target text is a player's name.
 */
public class ActCollector implements Collector
{
	/** Interfaces whose menu targets are player names. */
	static final Set<Integer> PLAYER_LISTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		InterfaceID.CHATBOX,
		InterfaceID.PM_CHAT,
		InterfaceID.FRIENDS,
		InterfaceID.IGNORE,
		InterfaceID.CHATCHANNEL_CURRENT,
		InterfaceID.CHATCHANNEL_SETUP,
		InterfaceID.CLANS_SIDEPANEL,
		InterfaceID.CLANS_GUEST_SIDEPANEL,
		InterfaceID.CLANS_MEMBERS,
		InterfaceID.CLANS_BANNED,
		InterfaceID.CLANS_APPLICANTS,
		InterfaceID.GIM_SIDEPANEL,
		InterfaceID.REPORTABUSE
	)));

	private final SyncContext ctx;

	public ActCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		MenuEntry entry = e.getMenuEntry();
		click(e.getMenuOption(), e.getMenuTarget(), e.getMenuAction(), e.getId(), e.getParam0(), e.getParam1(),
			e.getItemId(), entry == null ? null : ctx.game().actor(entry.getActor()));
	}

	/**
	 * @param actor the entry's actor, or null when it has none
	 */
	void click(String opt, String tgt, MenuAction type, int id, int p0, int p1, int item, ActorRef actor)
	{
		boolean player = targetsPlayer(type, p1, actor);
		ctx.emit(Events.act(ctx.now(), ctx.tick(), opt, player ? "" : tgt, type == null ? null : type.name(),
			player ? null : id, p0, p1, item));
	}

	static boolean targetsPlayer(MenuAction type, int p1, ActorRef actor)
	{
		if (type != null && type.name().contains("PLAYER"))
		{
			return true;
		}
		if (actor != null && actor.isPlayer())
		{
			return true;
		}
		return PLAYER_LISTS.contains(p1 >>> 16);
	}
}
