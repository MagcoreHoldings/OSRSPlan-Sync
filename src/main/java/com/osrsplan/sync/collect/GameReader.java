package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import com.osrsplan.sync.scrub.NameSource;
import java.util.List;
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
}
