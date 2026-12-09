package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.Definition;
import com.osrsplan.sync.collect.GameReader;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.scrub.NameScrubber;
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
 * <p>A target is sent only where it cannot name a player: an entry on an NPC, a game object or a
 * ground item ({@link #SCENE_ACTIONS}), or a widget entry ({@link #WIDGET_ACTIONS}) on an interface in
 * {@link #ITEM_INTERFACES}. Every other entry is sent with an empty target, and with no item: another
 * interface can show another player's items (the trade partner's offer, a shared PvP Arena loadout),
 * and another type can point at one. An entry another plugin adds ({@code RUNELITE_*}) carries no
 * option either, since it can hold a player's name from any list. Both lists are fixed here; nothing
 * outside the plugin changes them.
 *
 * <p>The menu entry's target text is never read, since another plugin can rewrite it. A kept target is
 * the name the game's own data gives the thing the entry points at ({@link #definition}): the NPC's
 * current form by its index, the object (through its impostor) or ground item by its id, and on an
 * interface the item's definition or else the component's own name. An item or spell used on
 * something is sent as {@code "<selected> -> <target>"}, both from the same sources. When the
 * definition cannot be read the target is empty. The option is sent only when it is one of that
 * definition's own actions or in {@link #FIXED_OPTIONS}; otherwise it is empty. On an entry whose
 * target is a player there is no definition: its option is kept when it is one of the client's options
 * for clicking players ({@code GameReader.playerOptions}, which says what that check guarantees), and its
 * target stays empty.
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

	/** Entries whose target is an NPC; the identifier is its index. */
	static final Set<MenuAction> NPC_TARGETS = Collections.unmodifiableSet(EnumSet.of(
		MenuAction.NPC_FIRST_OPTION, MenuAction.NPC_SECOND_OPTION, MenuAction.NPC_THIRD_OPTION,
		MenuAction.NPC_FOURTH_OPTION, MenuAction.NPC_FIFTH_OPTION, MenuAction.EXAMINE_NPC,
		MenuAction.WIDGET_TARGET_ON_NPC));

	/** Entries whose target is a game object; the identifier is its id. */
	static final Set<MenuAction> OBJECT_TARGETS = Collections.unmodifiableSet(EnumSet.of(
		MenuAction.GAME_OBJECT_FIRST_OPTION, MenuAction.GAME_OBJECT_SECOND_OPTION,
		MenuAction.GAME_OBJECT_THIRD_OPTION, MenuAction.GAME_OBJECT_FOURTH_OPTION,
		MenuAction.GAME_OBJECT_FIFTH_OPTION, MenuAction.EXAMINE_OBJECT, MenuAction.WIDGET_TARGET_ON_GAME_OBJECT));

	/** Entries whose target is a ground item; the identifier is its item id. */
	static final Set<MenuAction> GROUND_TARGETS = Collections.unmodifiableSet(EnumSet.of(
		MenuAction.GROUND_ITEM_FIRST_OPTION, MenuAction.GROUND_ITEM_SECOND_OPTION,
		MenuAction.GROUND_ITEM_THIRD_OPTION, MenuAction.GROUND_ITEM_FOURTH_OPTION,
		MenuAction.GROUND_ITEM_FIFTH_OPTION, MenuAction.EXAMINE_ITEM_GROUND, MenuAction.WIDGET_TARGET_ON_GROUND_ITEM));

	/** Entries that use the selected item or spell on their target. */
	static final Set<MenuAction> USE_ON = Collections.unmodifiableSet(EnumSet.of(
		MenuAction.WIDGET_TARGET_ON_NPC, MenuAction.WIDGET_TARGET_ON_GAME_OBJECT,
		MenuAction.WIDGET_TARGET_ON_GROUND_ITEM, MenuAction.WIDGET_TARGET_ON_WIDGET));

	/**
	 * Options the client builds itself rather than reading from a definition's actions, sent as they
	 * are; any other option that is not one of the target's own actions is sent empty:
	 * <ul>
	 * <li>{@code Walk here}: the client's own entry on any tile;</li>
	 * <li>{@code Examine}: the client adds it to every NPC, object and ground item;</li>
	 * <li>{@code Use}: an item selected and used on something;</li>
	 * <li>{@code Cast}: a spell selected and cast on something;</li>
	 * <li>{@code Cancel}: the client's entry that closes the menu;</li>
	 * <li>{@code Continue}: the client's entry on a dialogue's continue line;</li>
	 * <li>{@code Close}: the client's entry on an interface's close button;</li>
	 * <li>{@code Take}: a ground item's usual option; ground item actions are not readable through the
	 * client's item definitions;</li>
	 * <li>{@code Light}: logs on the ground, the other common ground item option, for the same reason.</li>
	 * </ul>
	 */
	static final Set<String> FIXED_OPTIONS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		"Walk here", "Examine", "Use", "Cast", "Cancel", "Continue", "Close", "Take", "Light")));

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
		click(e.getMenuOption(), e.getMenuAction(), e.getId(), e.getParam0(), e.getParam1(), e.getItemId(),
			entry == null ? null : ctx.game().actor(entry.getActor()));
	}

	/**
	 * @param opt the option as the menu shows it; sent only when {@link #keptOption} keeps it
	 * @param actor the entry's actor, or null when it has none
	 */
	void click(String opt, MenuAction type, int id, int p0, int p1, int item, ActorRef actor)
	{
		boolean player = targetsPlayer(type, actor);
		Definition def = player || isPlugin(type) ? null : definition(type, id, p0, p1, item, actor);
		String tgt = keepsTarget(type, p1, actor) && def != null && def.getName() != null ? def.getName() : "";
		Definition options = player ? new Definition(null, ctx.game().playerOptions().toArray(new String[0])) : def;
		ctx.emit(Events.act(ctx.now(), ctx.tick(), isPlugin(type) ? "" : keptOption(opt, options), tgt,
			type == null ? null : type.name(), player ? null : id, p0, p1, keepsItem(type, p1) ? item : -1));
	}

	/**
	 * What the entry points at, as the game's own data describes it, or null when the type points at
	 * nothing with a definition or the definition cannot be read. Never reads the entry's text.
	 */
	Definition definition(MenuAction type, int id, int p0, int p1, int item, ActorRef actor)
	{
		GameReader game = ctx.game();
		Definition def;
		if (NPC_TARGETS.contains(type))
		{
			def = actor != null && actor.isNpc() ? game.npcDefinition(actor.getView(), actor.getIdx())
				: game.npcDefinition(ActorRef.TOP_LEVEL, id);
		}
		else if (OBJECT_TARGETS.contains(type))
		{
			def = game.objectDefinition(id);
		}
		else if (GROUND_TARGETS.contains(type))
		{
			def = game.itemDefinition(id);
		}
		else if (isWidget(type))
		{
			def = game.widgetDefinition(p1, p0);
			Definition itemDef = item >= 0 && isItemInterface(type, p1) ? game.itemDefinition(item) : null;
			if (itemDef != null)
			{
				def = def == null ? itemDef : def.named(itemDef.getName());
			}
		}
		else
		{
			return null;
		}
		if (def != null && USE_ON.contains(type))
		{
			String selected = game.selectedName(ITEM_INTERFACES);
			if (selected != null && def.getName() != null)
			{
				def = def.named(selected + " -> " + def.getName());
			}
		}
		return def;
	}

	/**
	 * The option, when it is one of the definition's own actions (markup aside; the action's own text
	 * is what is sent) or in {@link #FIXED_OPTIONS}; otherwise empty. Null stays null.
	 */
	static String keptOption(String opt, Definition def)
	{
		if (opt == null)
		{
			return null;
		}
		String bare = NameScrubber.stripTags(opt).trim();
		if (def != null)
		{
			for (String action : def.getActions())
			{
				if (NameScrubber.stripTags(action).trim().equals(bare))
				{
					return action;
				}
			}
		}
		return FIXED_OPTIONS.contains(bare) ? bare : "";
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
