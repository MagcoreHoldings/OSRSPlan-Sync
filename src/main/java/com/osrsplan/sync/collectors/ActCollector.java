package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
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
 * <p>The target text is kept only where it cannot name a player: an entry on an NPC, a game object
 * or a ground item ({@link #SCENE_ACTIONS}), or a widget entry ({@link #WIDGET_ACTIONS}) on an
 * interface in {@link #ITEM_INTERFACES}. Every other entry is sent with an empty target, and with no
 * item: another interface can show another player's items (the trade partner's offer, a shared PvP
 * Arena loadout), and another type can point at one. An entry another plugin adds
 * ({@code RUNELITE_*}) carries no option either, since it can hold a player's name from any list. Both lists are fixed here; nothing outside the plugin changes them.
 *
 * <p>When the target is a player ({@code PLAYER_*_OPTION}, a spell or item used on a player,
 * RuneLite's player entries, or an entry whose actor is another player) the identifier, which is
 * the player's index, is left out too.
 */
public class ActCollector implements Collector
{
	/**
	 * Entries on an NPC, a game object or a ground item: the target is that thing's name. An item or
	 * spell used on one is a {@code WIDGET_TARGET_ON_*} entry; the older {@code ITEM_USE_ON_*} types
	 * are deprecated and not listed, so one would be sent with an empty target.
	 */
	static final Set<MenuAction> SCENE_ACTIONS = Collections.unmodifiableSet(EnumSet.of(
		MenuAction.NPC_FIRST_OPTION, MenuAction.NPC_SECOND_OPTION, MenuAction.NPC_THIRD_OPTION,
		MenuAction.NPC_FOURTH_OPTION, MenuAction.NPC_FIFTH_OPTION, MenuAction.EXAMINE_NPC,
		MenuAction.WIDGET_TARGET_ON_NPC,
		MenuAction.GAME_OBJECT_FIRST_OPTION, MenuAction.GAME_OBJECT_SECOND_OPTION,
		MenuAction.GAME_OBJECT_THIRD_OPTION, MenuAction.GAME_OBJECT_FOURTH_OPTION,
		MenuAction.GAME_OBJECT_FIFTH_OPTION, MenuAction.EXAMINE_OBJECT,
		MenuAction.WIDGET_TARGET_ON_GAME_OBJECT,
		MenuAction.GROUND_ITEM_FIRST_OPTION, MenuAction.GROUND_ITEM_SECOND_OPTION,
		MenuAction.GROUND_ITEM_THIRD_OPTION, MenuAction.GROUND_ITEM_FOURTH_OPTION,
		MenuAction.GROUND_ITEM_FIFTH_OPTION, MenuAction.EXAMINE_ITEM_GROUND,
		MenuAction.WIDGET_TARGET_ON_GROUND_ITEM));

	/**
	 * The game's own widget entries; {@code p1} is the component, so the interface is known.
	 * Inventory items use {@code CC_OP} and the {@code WIDGET_TARGET} types; the deprecated
	 * {@code ITEM_*} types are not listed.
	 */
	static final Set<MenuAction> WIDGET_ACTIONS = Collections.unmodifiableSet(EnumSet.of(
		MenuAction.CC_OP, MenuAction.CC_OP_LOW_PRIORITY, MenuAction.WIDGET_TARGET,
		MenuAction.WIDGET_TARGET_ON_WIDGET, MenuAction.WIDGET_TYPE_1, MenuAction.WIDGET_TYPE_4,
		MenuAction.WIDGET_TYPE_5, MenuAction.WIDGET_CLOSE, MenuAction.WIDGET_CONTINUE,
		MenuAction.WIDGET_FIRST_OPTION, MenuAction.WIDGET_SECOND_OPTION, MenuAction.WIDGET_THIRD_OPTION,
		MenuAction.WIDGET_FOURTH_OPTION, MenuAction.WIDGET_FIFTH_OPTION));

	/**
	 * Interfaces whose menu targets are items, spells, prayers, skills or combat options, never a
	 * player's name:
	 * <ul>
	 * <li>{@code INVENTORY}, {@code WORNITEMS}: the player's own items and worn equipment;</li>
	 * <li>{@code EQUIPMENT}, {@code EQUIPMENT_SIDE}: the equipment stats screen and the inventory beside it;</li>
	 * <li>{@code BANKMAIN}, {@code BANKSIDE}, {@code BANK_DEPOSITBOX}: bank items and tabs, the inventory
	 * beside the bank, the deposit box;</li>
	 * <li>{@code SEED_VAULT}, {@code SEED_VAULT_DEPOSIT}: seeds stored and the inventory beside them;</li>
	 * <li>{@code SHOPMAIN}, {@code SHOPSIDE}: a shop's stock (shops are run by NPCs) and the inventory;</li>
	 * <li>{@code GE_OFFERS}, {@code GE_OFFERS_SIDE}: the player's own offer slots, by item, and the
	 * inventory;</li>
	 * <li>{@code SKILLMULTI}, {@code SMITHING}: the "make" choices, which list products;</li>
	 * <li>{@code MAGIC_SPELLBOOK}: spells, on every spellbook;</li>
	 * <li>{@code PRAYERBOOK}, {@code QUICKPRAYER}: prayers;</li>
	 * <li>{@code STATS}: skills;</li>
	 * <li>{@code COMBAT_INTERFACE}: attack styles, auto-retaliate and the special attack.</li>
	 * </ul>
	 */
	static final Set<Integer> ITEM_INTERFACES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		InterfaceID.INVENTORY,
		InterfaceID.WORNITEMS,
		InterfaceID.EQUIPMENT,
		InterfaceID.EQUIPMENT_SIDE,
		InterfaceID.BANKMAIN,
		InterfaceID.BANKSIDE,
		InterfaceID.BANK_DEPOSITBOX,
		InterfaceID.SEED_VAULT,
		InterfaceID.SEED_VAULT_DEPOSIT,
		InterfaceID.SHOPMAIN,
		InterfaceID.SHOPSIDE,
		InterfaceID.GE_OFFERS,
		InterfaceID.GE_OFFERS_SIDE,
		InterfaceID.SKILLMULTI,
		InterfaceID.SMITHING,
		InterfaceID.MAGIC_SPELLBOOK,
		InterfaceID.PRAYERBOOK,
		InterfaceID.QUICKPRAYER,
		InterfaceID.STATS,
		InterfaceID.COMBAT_INTERFACE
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
		boolean player = targetsPlayer(type, actor);
		ctx.emit(Events.act(ctx.now(), ctx.tick(), isPlugin(type) ? "" : opt, keepsTarget(type, p1, actor) ? tgt : "",
			type == null ? null : type.name(), player ? null : id, p0, p1, keepsItem(type, p1) ? item : -1));
	}

	/**
	 * Whether the item can be sent: only for an entry on an NPC, object or ground item, or a widget
	 * entry on an interface in {@link #ITEM_INTERFACES}. Every other type, a plugin's own entries
	 * included, may carry another player's item.
	 */
	static boolean keepsItem(MenuAction type, int p1)
	{
		return type != null && (SCENE_ACTIONS.contains(type) || isItemInterface(type, p1));
	}

	private static boolean isItemInterface(MenuAction type, int p1)
	{
		return isWidget(type) && ITEM_INTERFACES.contains(p1 >>> 16);
	}

	/** An entry another plugin added: its option and target are that plugin's own text. */
	static boolean isPlugin(MenuAction type)
	{
		return type != null && type.name().startsWith("RUNELITE");
	}

	/** Whether the target text can be sent: it names an NPC, object, ground item, or an item-like widget. */
	static boolean keepsTarget(MenuAction type, int p1, ActorRef actor)
	{
		if (type == null || (actor != null && actor.isPlayer()))
		{
			return false;
		}
		if (SCENE_ACTIONS.contains(type))
		{
			return true;
		}
		return isItemInterface(type, p1);
	}

	private static boolean isWidget(MenuAction type)
	{
		return type != null && WIDGET_ACTIONS.contains(type);
	}

	/** Whether the entry's target is another player, so the identifier is their index. */
	static boolean targetsPlayer(MenuAction type, ActorRef actor)
	{
		return (type != null && type.name().contains("PLAYER")) || (actor != null && actor.isPlayer());
	}
}
