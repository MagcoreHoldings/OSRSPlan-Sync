package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import com.osrsplan.sync.scrub.NameSource;
import java.util.List;
import net.runelite.api.Actor;
import net.runelite.api.Skill;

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
}
