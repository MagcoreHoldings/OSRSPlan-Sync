package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import java.util.List;
import java.util.Set;
import net.runelite.api.Skill;

/**
 * The client reads the core collectors and the session layer make. {@link ClientGameReader}
 * reads them from the client on the client thread; tests supply their own.
 */
public interface GameReader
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

	/**
	 * Names of players the client knows of now: the scene, friends (with their previous names),
	 * the friends chat, the clan, the guest clan and the group.
	 */
	Set<String> knownNames();
}
