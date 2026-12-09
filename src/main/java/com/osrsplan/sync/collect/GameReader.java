package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.ScreenRow;
import com.osrsplan.sync.event.Tile;
import com.osrsplan.sync.scrub.NameSource;
import java.util.List;
import java.util.Set;
import net.runelite.api.Actor;
import net.runelite.api.Skill;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;

/**
 * The client reads the collectors, the session layer and the name scrub make.
 * {@link ClientGameReader} reads them from the client on the client thread; tests supply their
 * own.
 */
public interface GameReader extends NameSource
{
	/** {@code client.getAccountHash()}: -1 until logged in. */
	long accountHash();

	/** The current {@code RuneScapeProfileType} name. */
	String profile();

	int world();

	/** The current world's {@code WorldType} names. */
	List<String> worldTypes();

	/** The local player's name as the client holds it, or null when unknown. */
	String localName();

	int tickCount();

	int[] varps();

	int experience(Skill skill);

	int realLevel(Skill skill);

	int boostedLevel(Skill skill);

	/** Client ticks (20 ms) since the last mouse input. */
	int mouseIdleTicks();

	/** Client ticks (20 ms) since the last keyboard input. */
	int keyboardIdleTicks();

	/** The local player's tile (the template tile inside an instance), or null when unknown. */
	Tile localTile();

	/** Whether the game state is {@code LOGGED_IN}. */
	boolean loggedIn();

	/**
	 * What may be known about an actor from a game event: the local player, an NPC, or another
	 * player with nothing about them. Null for null.
	 */
	ActorRef actor(Actor actor);

	/**
	 * An NPC's or the local player's tile (the template tile inside an instance). Always null for
	 * another player.
	 */
	Tile tile(Actor actor);

	/** The NPC at {@code idx} in world view {@code view}, or null when there is none. */
	NpcView npc(int view, int idx);

	/** The actor the local player is interacting with, or null. */
	ActorRef localTarget();

	/**
	 * The NPC at {@code idx} in world view {@code view} as its definition describes it: the name and
	 * actions of its current form (the transformed composition). Null when there is no such NPC or its
	 * definition cannot be read.
	 */
	Definition npcDefinition(int view, int idx);

	/**
	 * NPC type {@code id}'s definition as the client's own cache holds it ({@code client.getNpcDefinition}),
	 * or null when it cannot be read.
	 */
	Definition npcTypeDefinition(int id);

	/**
	 * Object {@code id}'s definition, through its impostor when it has one (the form the player sees),
	 * or null when it cannot be read.
	 */
	Definition objectDefinition(int id);

	/** Item {@code id}'s definition: its name and inventory actions, or null when it cannot be read. */
	Definition itemDefinition(int id);

	/**
	 * Interface component {@code component} (the child {@code child} it created at run time when
	 * {@code child} is 0 or more) as the interface itself names it: the component's own name and
	 * actions, which the game's interface scripts set. Null when the component is not loaded.
	 */
	Definition widgetDefinition(int component, int child);

	/**
	 * The options the client holds for clicking another player ("Attack", "Trade with", "Follow", ...), in
	 * slot order, empty slots left out. The game server sets them and the API has no setter, but
	 * {@code client.getPlayerOptions()} hands out the client's own array, which any plugin can write to. So an
	 * option checked against this list is one of the client's player-option slots, never the menu entry's
	 * text, and is what the server set only as long as no plugin has written into that array.
	 */
	List<String> playerOptions();

	/**
	 * The name of the item or spell the player has selected to use on something, from the item's
	 * definition or the spell component's own name (never its text); null when nothing is selected, it
	 * cannot be read, or the selected component is on an interface outside {@code interfaces}.
	 */
	String selectedName(Set<Integer> interfaces);

	/**
	 * The definition name of an NPC in the scene (the top-level world view and every world view in it)
	 * whose name equals {@code text}, ignoring case, markup and a trailing combat level such as
	 * {@code "  (level-2)"}. Null when no NPC in the scene has that name. The answer is always a
	 * definition's own text, never {@code text}.
	 */
	String sceneNpcName(String text);

	/** The conversation open in the chatbox, or null when none is. */
	Dialogue dialogue();

	/**
	 * Whether an NPC is really dying, by RuneLite's own rule ({@code NpcUtil.isDying}): false for one
	 * at 0 hitpoints that waits to be finished off or that comes back as another form. False for
	 * anything that is not an NPC.
	 */
	boolean isDying(Actor actor);

	/**
	 * Whether an NPC is still dead as it despawns: {@link #isDying}, or {@code isDead()}, or a health
	 * bar at 0. The second and third cover the NPCs RuneLite never counts as dying (rockslugs, chompy
	 * birds, ents and others). False for anything that is not an NPC.
	 */
	boolean stillDead(Actor actor);

	/**
	 * How many players other than the local one are in the scene: the top-level world view and every
	 * world view inside it (every boat, the local player's own included), as the name scrub reads
	 * them. A count only; nothing about them is read.
	 */
	int otherPlayers();

	/** Every projectile in flight, with tiles in the top-level world view. */
	List<ProjectileView> projectiles();

	/** The varbit ids of the active prayers. */
	List<Integer> activePrayers();

	/** Special attack energy as the client holds it: varp {@code SA_ENERGY}, tenths of a percent (0 to 1000). */
	int specEnergy();

	/**
	 * Whether an NPC belongs to another player, so it marks where they are: it is in a world view
	 * (a boat) another player owns, or it is a follower that is not the local player's, or it is
	 * interacting with a player other than the local one. Nothing about that player is read; the
	 * answer only leaves the NPC out. True for anything that is not an NPC.
	 */
	boolean othersNpc(Actor npc);

	/**
	 * Where the local player's own dwarf multicannon stands, from the cannon varps: the south-west
	 * tile of its 3 by 3 area, or null when the varps say none is placed or the placed one has decayed
	 * (the build stage stays set after decay; RuneLite's cannon plugin reads the same decay varbit).
	 */
	Tile ownCannon();

	/**
	 * Where a scene object is, in any world view: its tile (the template tile inside an instance)
	 * and view. Null when it is on a boat another player owns (or whose owner cannot be read), or
	 * when its view or tile is unknown.
	 */
	ScenePoint objectPoint(TileObject object);

	/**
	 * Where a ground item's tile is, in any world view, on the same terms as
	 * {@link #objectPoint}.
	 */
	ScenePoint groundPoint(net.runelite.api.Tile tile);

	/**
	 * Whether a ground item is marked as anything but unowned or the local player's own (another
	 * player's or their group's). The flag is read only to leave the item out.
	 */
	boolean othersItem(TileItem item);

	int varcInt(int id);

	String varcStr(int id);

	/**
	 * The shown components of an interface group that hold text or an item, and the shown children
	 * the game created inside them, in order; null when the group is not loaded. Interfaces mounted
	 * inside the group are other groups and are not read.
	 */
	List<ScreenRow> screen(int group);

	/** The collection log page on screen, or null when the log's item list is not shown. */
	CollectionPage collectionLog();

	/**
	 * Whether the adventure log on screen is the local player's own: true when every text that carries
	 * the title's words names them, in either menu and any child; false when any such text names anyone
	 * else or has no name that can be read after the words, whatever the others say, or when the local
	 * player's name is unknown; and null when no menu on screen carries the
	 * title's words "The Exploits of" (the same menus serve other lists). The name in the title is
	 * never handed out.
	 */
	Boolean adventureLogIsOwn();
}
