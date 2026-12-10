package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.AdventureLogGuard;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.ScreenRow;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code screen}: the text and items of an interface the manifest's {@code screens} names, read two
 * ticks after it loads and again whenever what it shows changes, until it closes.
 *
 * <p>A group is read only when the manifest names it and it is not in {@link #NEVER_READ}, the
 * interfaces that list or name other players, and nothing is read while {@link AdventureLogGuard}
 * says the screens on show may be another player's.
 *
 * <p>Changes: while the group is open it is read once a tick, and sent only when its rows differ from
 * the rows last sent. A read walks the group's components in order and the children each one creates
 * at run time, skipping hidden ones (see {@code GameReader.screen}); it is bounded, so a tick's read
 * costs at most a few thousand widget lookups for the largest interface.
 */
public class ScreenCollector implements Collector
{
	/** Ticks between an interface loading and its first read, so its scripts have filled it in. */
	static final int FIRST_READ_DELAY = 2;

	/**
	 * Interfaces never read, whatever the manifest names, since they list, name or show other players,
	 * or hold text a player typed:
	 * <ul>
	 * <li>{@code FRIENDS}, {@code IGNORE}: the friends and ignore lists;</li>
	 * <li>{@code CHATBOX}, {@code PM_CHAT}: chat and private messages;</li>
	 * <li>{@code CHATCHANNEL_CURRENT}, {@code CHATCHANNEL_SETUP}, {@code SIDE_CHANNELS},
	 * {@code SIDE_CHANNELS_LARGE}: the friends chat and chat-channel tabs, which list members;</li>
	 * <li>every {@code CLANS_*} interface, {@code CLAN_CUP_HUD}: clan members, applicants, bans,
	 * ranks, events and the clan board;</li>
	 * <li>every {@code GIM_*} interface: the group's members and their actions;</li>
	 * <li>{@code TRADEMAIN}, {@code TRADESIDE}, {@code TRADECONFIRM}: the other player's name and
	 * offer;</li>
	 * <li>every {@code PVP_ARENA_*} and {@code _1V1ARENA_*} interface: opponents, challengers and
	 * shared loadouts;</li>
	 * <li>the party lists, lobbies, HUDs and summaries of the Chambers of Xeric, the Theatre of Blood,
	 * the Tombs of Amascut and the Fortis raid ({@code RAIDS_*}, {@code TOB_*}, {@code TOA_*},
	 * {@code TFA_*}), which name the party;</li>
	 * <li>scoreboards of content fought in a team ({@code TOB_SCOREBOARD}, {@code TOA_SCOREBOARD},
	 * {@code NEX_SCOREBOARD}, {@code NIGHTMARE_SCOREBOARD}, {@code ROYAL_TITANS_SCOREBOARD},
	 * {@code YAMA_SCOREBOARD}, {@code HUEY_SCOREBOARD}), which can name team-mates;</li>
	 * <li>{@code HISCORES}, {@code LEAGUE_RANKINGS}, {@code LEAGUE_FIRSTS}: other players' scores and
	 * names;</li>
	 * <li>{@code POH_BOARD}, {@code POH_VIEWER}: houses open to visitors, listed by owner;</li>
	 * <li>{@code MENU}, {@code MENU_NEW}: the adventure log's title names its owner;</li>
	 * <li>{@code REPORTABUSE}, {@code BUGREPORT}, {@code DISPLAYNAME_MENU},
	 * {@code TUTORIAL_DISPLAYNAME}: names and text the player types;</li>
	 * <li>the PvP, Deadman, Bounty Hunter, Last Man Standing, Clan Wars, Soul Wars and Barbarian
	 * Assault lobbies, targets, scoreboards and viewers ({@code TARGET}, {@code TARGET_STREAKS},
	 * {@code DEADMAN_TOURNAMENT_VIEWER}, {@code DEADMAN_SPECTATOR}, {@code TOPLEVEL_SPECTATOR},
	 * every {@code BR_*} group, {@code CLANWARS_*}, {@code SOUL_WARS_*}, {@code BARBASSAULT_OVER_RECRUIT*},
	 * {@code BARBASSAULT_PLAYERSTAT}, {@code TOURNAMENT_SIDEPANEL}, {@code ALLSTAR_TOURNAMENT_SIDEPANEL},
	 * {@code PVPTUT_SCOREBOARD_UI}), which name opponents and team-mates;</li>
	 * <li>{@code GIM_RAFFLE}, {@code GROUPING}: group raffles and the grouping tab's group finder;</li>
	 * <li>every {@code BOARDGAMES_*} interface: the challenge and the board name the opponent;</li>
	 * <li>{@code SAILING_CREW}, {@code SAILING_BT_STATISTICS}, {@code SAILING_BT_HUD}: a boat's crew
	 * and the trials, which can name other sailors;</li>
	 * <li>{@code NZONE_LOBBY}, {@code NZONE_LISTS}, {@code DREAM_PLAYER_STATS}: group dreams list the
	 * other dreamers;</li>
	 * <li>{@code POH_PETLIST}, {@code POH_MENAGERIE}, {@code POH_COSTUMES}, {@code POH_COSTUMES_SIDE},
	 * {@code POH_BOOKCASE}, {@code POH_JEWELLERY_BOX}, {@code POH_TROPHY_MENU}, {@code POH_TROPHY_SIDE},
	 * {@code POH_SCRYING_POOL}, {@code POH_HANGMAN}, {@code POH_RANGING}: in another player's house these
	 * show what that player owns, or the players in the combat room;</li>
	 * <li>{@code BUTLERS_BELL_COLLECTION_DISPLAY}: the butler's bell lists items held in a house;</li>
	 * <li>{@code TELENEXUS}, {@code TELENEXUS_TELEPORT}: the portal nexus lists the destinations its
	 * owner has set, in their house;</li>
	 * <li>{@code CHATMENU}, {@code CHAT_LEFT}, {@code CHAT_RIGHT}, {@code CHAT_BOTH}, {@code MESSAGEBOX},
	 * {@code MESSAGEBOX_TITLED}, {@code MESSAGEBOX_URL}, {@code OBJECTBOX}, {@code OBJECTBOX_DOUBLE}:
	 * dialogue and message boxes, whose text can name any player;</li>
	 * <li>{@code TELEPORT_OTHER}: names the player offering the teleport;</li>
	 * <li>{@code SLAYER_PARTNER}: names the Slayer partner;</li>
	 * <li>{@code PVPTUT_UI}, {@code PVP_TUT_2026_SETUP_INTERFACE}: the PvP tutorial's opponents;</li>
	 * <li>{@code TZHAAR_FIGHTPIT}, {@code TZHAAR_FIGHTPIT_ORB}: the Fight Pit names its champion and
	 * shows the players in it;</li>
	 * <li>{@code CASTLEWARS_SCORE}, {@code CASTLEWARS_WAITINGROOM}, {@code PEST_SCORES},
	 * {@code GNOMEBALL}, {@code BARBASSAULT_SCROLL_PL1}, {@code BARBASSAULT_SCROLL_PL2},
	 * {@code BARBASSAULT_WAVECOMPLETE}, {@code NTK_SCORES}, {@code MAGGOT_KING_SCOREBOARD},
	 * {@code VILLAGE_COMMUNITY_SCORE}, {@code CBA_PLAQUE}: team games' rosters and scores;</li>
	 * <li>{@code PARTYDROP_MAIN}, {@code PARTYDROP_SIDE}, {@code CLAN_HALL_PARTYDROP_MAIN},
	 * {@code SHARED_BANK}, {@code SHARED_BANK_SIDE}, {@code RAIDS_STORAGE_SHARED}, {@code RAIDS_REWARDS}:
	 * what a group put in or won together;</li>
	 * <li>{@code DEADMANLOOT}: the items taken from another player;</li>
	 * <li>{@code BOND_MANAGEMENT}: may list the other characters on the player's account, which count
	 * as other players; kept here until a game session shows what it lists.</li>
	 * </ul>
	 */
	static final Set<Integer> NEVER_READ = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		InterfaceID.FRIENDS, InterfaceID.IGNORE,
		InterfaceID.CHATBOX, InterfaceID.PM_CHAT,
		InterfaceID.CHATCHANNEL_CURRENT, InterfaceID.CHATCHANNEL_SETUP, InterfaceID.SIDE_CHANNELS,
		InterfaceID.SIDE_CHANNELS_LARGE,
		InterfaceID.CLANS_BANNED, InterfaceID.CLANS_INFO, InterfaceID.CLANS_INTERESTS, InterfaceID.CLANS_HALL,
		InterfaceID.CLANS_MEMBERS, InterfaceID.CLANS_OUTFIT, InterfaceID.CLANS_RANKTITLES,
		InterfaceID.CLANS_STORAGE_MAIN, InterfaceID.CLANS_STORAGE_SIDE, InterfaceID.CLANS_APPLICANTS,
		InterfaceID.CLANS_BOARD, InterfaceID.CLANS_SIDEPANEL, InterfaceID.CLANS_GUEST_SIDEPANEL,
		InterfaceID.CLANS_EVENTS, InterfaceID.CLANS_EVENTS_CREATE, InterfaceID.CLANS_CREATION_SIDEPANEL,
		InterfaceID.CLANS_PERMISSIONS, InterfaceID.CLAN_CUP_HUD,
		InterfaceID.GIM_LIMITED_SIDEPANEL, InterfaceID.GIM_LEAVING, InterfaceID.GIM_CREATION_SIDEPANEL,
		InterfaceID.GIM_SIDEPANEL, InterfaceID.GIM_SETTINGS, InterfaceID.GIM_SHARED_BANK_UNLOCKS,
		InterfaceID.GIM_OPTIONS,
		InterfaceID.TRADEMAIN, InterfaceID.TRADESIDE, InterfaceID.TRADECONFIRM,
		InterfaceID.PVP_ARENA_STAGINGAREA_SHARELOADOUT, InterfaceID.PVP_ARENA_LEGACYDUEL_OPTIONS,
		InterfaceID.PVP_ARENA_LEGACYDUEL_CONFIRM, InterfaceID.PVP_ARENA_UNRANKEDDUEL,
		InterfaceID.PVP_ARENA_STAGINGAREA_SUPPLIES, InterfaceID.PVP_ARENA_SIDEOPTIONS,
		InterfaceID.PVP_ARENA_APPLICANTS, InterfaceID.PVP_ARENA_HUD, InterfaceID.PVP_ARENA_SIDEPANEL,
		InterfaceID.PVP_ARENA_SPECTATOR, InterfaceID.PVP_ARENA_BOARD_OPTIONS, InterfaceID.PVP_ARENA_CHOOSEBUILD,
		InterfaceID.PVP_ARENA_STAGINGAREA_HUD, InterfaceID.PVP_ARENA_BOARD, InterfaceID.PVP_ARENA_SCOREBOARD,
		InterfaceID.PVP_ARENA_REWARDS, InterfaceID.PVP_ARENA_1V1_INFO, InterfaceID.PVP_ARENA_RUNEPOUCH,
		InterfaceID._1V1ARENA_HUD, InterfaceID._1V1ARENA_REVIEW, InterfaceID._1V1ARENA_RESULTS,
		InterfaceID.RAIDS_CHALLENGE, InterfaceID.RAIDS_LOBBY_PARTYLIST, InterfaceID.RAIDS_LOBBY_PARTYDETAILS,
		InterfaceID.RAIDS_SIDEPANEL, InterfaceID.RAIDS_OVERLAY,
		InterfaceID.TOB_PARTYDETAILS, InterfaceID.TOB_PARTYLIST, InterfaceID.TOB_HUD, InterfaceID.TOB_INFOBOARD,
		InterfaceID.TOA_HUD, InterfaceID.TOA_RAID_SUMMARY, InterfaceID.TOA_PARTYLIST, InterfaceID.TOA_LOBBY,
		InterfaceID.TOA_PARTYDETAILS,
		InterfaceID.TFA_HUD, InterfaceID.TFA_LOBBY, InterfaceID.TFA_PARTYDETAILS, InterfaceID.TFA_PARTYLIST,
		InterfaceID.TFA_SPECTATE_HUD_INV, InterfaceID.TFA_STATS,
		InterfaceID.TOB_SCOREBOARD, InterfaceID.TOA_SCOREBOARD, InterfaceID.NEX_SCOREBOARD,
		InterfaceID.NIGHTMARE_SCOREBOARD, InterfaceID.ROYAL_TITANS_SCOREBOARD, InterfaceID.YAMA_SCOREBOARD,
		InterfaceID.HUEY_SCOREBOARD,
		InterfaceID.HISCORES, InterfaceID.LEAGUE_RANKINGS, InterfaceID.LEAGUE_FIRSTS,
		InterfaceID.POH_BOARD, InterfaceID.POH_VIEWER,
		InterfaceID.MENU, InterfaceID.MENU_NEW,
		InterfaceID.REPORTABUSE, InterfaceID.BUGREPORT, InterfaceID.DISPLAYNAME_MENU,
		InterfaceID.TUTORIAL_DISPLAYNAME,
		InterfaceID.TARGET, InterfaceID.TARGET_STREAKS, InterfaceID.DEADMAN_TOURNAMENT_VIEWER,
		InterfaceID.DEADMAN_SPECTATOR, InterfaceID.TOPLEVEL_SPECTATOR,
		InterfaceID.BR_OVERLAY, InterfaceID.BR_LOBBYOVERLAY, InterfaceID.BR_TOURNAMENT_VIEWER,
		InterfaceID.BR_SCOREBOARD, InterfaceID.BR_REWARD, InterfaceID.BR_REWARD_SHOP, InterfaceID.BR_SETTINGS,
		InterfaceID.BR_LOADOUT,
		InterfaceID.CLANWARS_HUD, InterfaceID.CLANWARS_GAMEOVER, InterfaceID.CLANWARS_SETUP,
		InterfaceID.CLANWARS_CONFIRM, InterfaceID.CLANWARS_VIEW, InterfaceID.CLANWARS_FFA,
		InterfaceID.SOUL_WARS_LOBBY, InterfaceID.SOUL_WARS_GAME, InterfaceID.SOUL_WARS_GAME_END,
		InterfaceID.SOUL_WARS_STATS, InterfaceID.SOUL_WARS_CLAN_GAMES,
		InterfaceID.BARBASSAULT_OVER_RECRUIT, InterfaceID.BARBASSAULT_OVER_RECRUIT_PLAYER_NAMES,
		InterfaceID.BARBASSAULT_PLAYERSTAT,
		InterfaceID.TOURNAMENT_SIDEPANEL, InterfaceID.ALLSTAR_TOURNAMENT_SIDEPANEL,
		InterfaceID.PVPTUT_SCOREBOARD_UI,
		InterfaceID.GIM_RAFFLE, InterfaceID.GROUPING,
		InterfaceID.BOARDGAMES_CHALLENGE, InterfaceID.BOARDGAMES_DRAUGHTS, InterfaceID.BOARDGAMES_DRAUGHTS_OPTIONS,
		InterfaceID.BOARDGAMES_DRAUGHTS_OVERLAY, InterfaceID.BOARDGAMES_RUNELINK, InterfaceID.BOARDGAMES_RUNELINK_OPTIONS,
		InterfaceID.BOARDGAMES_RUNELINK_OVERLAY, InterfaceID.BOARDGAMES_RUNESQUARES,
		InterfaceID.BOARDGAMES_RUNESQUARES_OPTIONS, InterfaceID.BOARDGAMES_RUNESQUARES_OVERLAY,
		InterfaceID.BOARDGAMES_RUNEVERSI, InterfaceID.BOARDGAMES_RUNEVERSI_OPTIONS,
		InterfaceID.BOARDGAMES_RUNEVERSI_OVERLAY,
		InterfaceID.SAILING_CREW, InterfaceID.SAILING_BT_STATISTICS, InterfaceID.SAILING_BT_HUD,
		InterfaceID.NZONE_LOBBY, InterfaceID.NZONE_LISTS, InterfaceID.DREAM_PLAYER_STATS,
		InterfaceID.POH_PETLIST, InterfaceID.POH_MENAGERIE, InterfaceID.POH_COSTUMES, InterfaceID.POH_COSTUMES_SIDE,
		InterfaceID.POH_BOOKCASE, InterfaceID.POH_JEWELLERY_BOX, InterfaceID.POH_TROPHY_MENU,
		InterfaceID.POH_TROPHY_SIDE, InterfaceID.POH_SCRYING_POOL, InterfaceID.POH_HANGMAN, InterfaceID.POH_RANGING,
		InterfaceID.TELENEXUS, InterfaceID.TELENEXUS_TELEPORT, InterfaceID.BUTLERS_BELL_COLLECTION_DISPLAY,
		InterfaceID.CHATMENU, InterfaceID.CHAT_LEFT, InterfaceID.CHAT_RIGHT, InterfaceID.CHAT_BOTH,
		InterfaceID.MESSAGEBOX, InterfaceID.MESSAGEBOX_TITLED, InterfaceID.MESSAGEBOX_URL, InterfaceID.OBJECTBOX,
		InterfaceID.OBJECTBOX_DOUBLE,
		InterfaceID.TELEPORT_OTHER, InterfaceID.SLAYER_PARTNER,
		InterfaceID.PVPTUT_UI, InterfaceID.PVP_TUT_2026_SETUP_INTERFACE,
		InterfaceID.TZHAAR_FIGHTPIT, InterfaceID.TZHAAR_FIGHTPIT_ORB,
		InterfaceID.CASTLEWARS_SCORE, InterfaceID.CASTLEWARS_WAITINGROOM, InterfaceID.PEST_SCORES,
		InterfaceID.GNOMEBALL, InterfaceID.BARBASSAULT_SCROLL_PL1, InterfaceID.BARBASSAULT_SCROLL_PL2,
		InterfaceID.BARBASSAULT_WAVECOMPLETE, InterfaceID.NTK_SCORES, InterfaceID.MAGGOT_KING_SCOREBOARD,
		InterfaceID.VILLAGE_COMMUNITY_SCORE, InterfaceID.CBA_PLAQUE,
		InterfaceID.PARTYDROP_MAIN, InterfaceID.PARTYDROP_SIDE, InterfaceID.CLAN_HALL_PARTYDROP_MAIN,
		InterfaceID.SHARED_BANK, InterfaceID.SHARED_BANK_SIDE, InterfaceID.RAIDS_STORAGE_SHARED,
		InterfaceID.RAIDS_REWARDS,
		InterfaceID.DEADMANLOOT,
		InterfaceID.BOND_MANAGEMENT)));

	private final SyncContext ctx;
	private final AdventureLogGuard guard;
	/** Open groups being read, in the order they loaded. */
	private final Map<Integer, Open> open = new LinkedHashMap<>();

	public ScreenCollector(SyncContext ctx, AdventureLogGuard guard)
	{
		this.ctx = ctx;
		this.guard = guard;
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		loaded(e.getGroupId());
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed e)
	{
		open.remove(e.getGroupId());
	}

	void loaded(int group)
	{
		if (readable(group))
		{
			open.put(group, new Open(ctx.tick() + FIRST_READ_DELAY));
		}
	}

	/** A group is read only when the manifest names it and it lists no players. */
	boolean readable(int group)
	{
		return !NEVER_READ.contains(group) && ctx.manifest().getScreens().contains(group);
	}

	@Override
	public void onTick()
	{
		int tick = ctx.tick();
		for (Iterator<Map.Entry<Integer, Open>> it = open.entrySet().iterator(); it.hasNext(); )
		{
			Map.Entry<Integer, Open> e = it.next();
			int group = e.getKey();
			Open o = e.getValue();
			if (!readable(group))
			{
				it.remove();
				continue;
			}
			if (tick < o.due || guard.foreign())
			{
				continue;
			}
			List<ScreenRow> rows = ctx.game().screen(group);
			if (rows == null)
			{
				it.remove();
				continue;
			}
			if (!rows.equals(o.sent))
			{
				o.sent = rows;
				ctx.emit(Events.screen(ctx.now(), tick, group, rows));
			}
		}
	}

	@Override
	public void onLogin()
	{
		open.clear();
	}

	@Override
	public void onHop()
	{
		open.clear();
	}

	@Override
	public void onLogout()
	{
		open.clear();
	}

	private static final class Open
	{
		final int due;
		List<ScreenRow> sent;

		Open(int due)
		{
			this.due = due;
		}
	}
}
