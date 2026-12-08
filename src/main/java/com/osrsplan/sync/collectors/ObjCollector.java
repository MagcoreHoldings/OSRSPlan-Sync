package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.ScenePoint;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.runelite.api.TileObject;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.events.DecorativeObjectDespawned;
import net.runelite.api.events.DecorativeObjectSpawned;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GroundObjectDespawned;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.api.events.WorldEntityDespawned;
import net.runelite.api.events.WorldEntitySpawned;
import net.runelite.api.events.WorldViewLoaded;
import net.runelite.api.events.WorldViewUnloaded;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code obj}: game, wall, decorative and ground objects that appear or go once the scene has
 * loaded, in every world view, with id, tile, kind and {@code wv} off the top level.
 *
 * <p>Scene loads are skipped. The top-level scene is built while the game state is {@code LOADING},
 * firing a spawn for every object in it; those, and anything else while not {@code LOGGED_IN}, are
 * skipped. A boat's world view is built while logged in, when the boat comes into view, and torn down
 * when it leaves: from its world entity's spawn or despawn, or its view's load or unload, until the end
 * of the next tick ({@link #SETTLE_TICKS}), nothing in that view is sent.
 *
 * <p>Nothing on a boat another player owns is sent, nor on a boat whose owner cannot be read
 * ({@code GameReader.objectPoint} returns null for both). An object a player put down marks where
 * that player stood, so these are never sent either:
 * <ul>
 * <li>every object in {@link #PLAYER_PLACED}, whose owner the client does not tell apart;</li>
 * <li>a dwarf multicannon ({@link #CANNON}) unless it is the local player's own: it stands in the
 * area the cannon varps give, on the world where those varps were set while this plugin watched.
 * The answer waits for the end of the tick, so a varp that arrives just after its object counts. A
 * cannon leaving is sent only when its arrival was. The varps give a tile in the top-level world, so
 * a cannon part in any other view is never sent.</li>
 * </ul>
 */
public class ObjCollector implements Collector
{
	/**
	 * Objects players put down, own included, since the client does not say whose they are:
	 * <ul>
	 * <li>hunter traps: box traps, imp boxes, bird snares, rabbit snares, deadfalls, monkey traps and
	 * net traps, in every state (the ids RuneLite's hunter plugin follows). Its own traps are told
	 * apart only by where the local player stood, which another player can share;</li>
	 * <li>fires lit with logs, in every colour;</li>
	 * <li>flowers grown from mithril seeds.</li>
	 * </ul>
	 */
	static final Set<Integer> PLAYER_PLACED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		ObjectID.HUNTING_BOXTRAP_EMPTY, ObjectID.HUNTING_BOXTRAP_FAILED, ObjectID.HUNTING_BOXTRAP_FAILING,
		ObjectID.HUNTING_BOXTRAP_FULL_CHINCHOMPA, ObjectID.HUNTING_BOXTRAP_FULL_CHINCHOMPA_BIG,
		ObjectID.HUNTING_BOXTRAP_FULL_CHINCHOMPA_BLACK, ObjectID.HUNTING_BOXTRAP_FULL_FERRET,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_N, ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_E,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_S, ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_W,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BIG_N, ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BIG_E,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BIG_S, ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BIG_W,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BLACK_N, ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BLACK_E,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BLACK_S, ObjectID.HUNTING_BOXTRAP_TRAPPING_CHINCHOMPA_BLACK_W,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_FERRET_N, ObjectID.HUNTING_BOXTRAP_TRAPPING_FERRET_E,
		ObjectID.HUNTING_BOXTRAP_TRAPPING_FERRET_S, ObjectID.HUNTING_BOXTRAP_TRAPPING_FERRET_W,
		ObjectID.HUNTING_IMPTRAP_EMPTY, ObjectID.HUNTING_IMPTRAP_FAILED, ObjectID.HUNTING_IMPTRAP_FULL,
		ObjectID.HUNTING_IMPTRAP_TRAPPING,
		ObjectID.HUNTING_OJIBWAY_TRAP, ObjectID.HUNTING_OJIBWAY_TRAP_BROKEN, ObjectID.HUNTING_OJIBWAY_TRAP_FAILING,
		ObjectID.HUNTING_OJIBWAY_TRAP_FULL_COLOURED, ObjectID.HUNTING_OJIBWAY_TRAP_FULL_DESERT,
		ObjectID.HUNTING_OJIBWAY_TRAP_FULL_JUNGLE, ObjectID.HUNTING_OJIBWAY_TRAP_FULL_POLAR,
		ObjectID.HUNTING_OJIBWAY_TRAP_FULL_WOODLAND, ObjectID.HUNTING_OJIBWAY_TRAP_TRAPPING_COLOURED,
		ObjectID.HUNTING_OJIBWAY_TRAP_TRAPPING_DESERT, ObjectID.HUNTING_OJIBWAY_TRAP_TRAPPING_JUNGLE,
		ObjectID.HUNTING_OJIBWAY_TRAP_TRAPPING_POLAR, ObjectID.HUNTING_OJIBWAY_TRAP_TRAPPING_WOODLAND,
		ObjectID.HUNTING_SNARE, ObjectID.HUNTING_SNARE_FAILED, ObjectID.HUNTING_SNARE_RABBIT,
		ObjectID.HUNTING_SNARE_RABBIT_M,
		ObjectID.HUNTING_DEADFALL_TRAP, ObjectID.HUNTING_DEADFALL_FULL_BARBED, ObjectID.HUNTING_DEADFALL_FULL_CLAW,
		ObjectID.HUNTING_DEADFALL_FULL_SABRE, ObjectID.HUNTING_DEADFALL_FULL_SPIKE,
		ObjectID.HUNTING_DEADFALL_TRAPPING_BARBED, ObjectID.HUNTING_DEADFALL_TRAPPING_BARBED_M,
		ObjectID.HUNTING_DEADFALL_TRAPPING_CLAW, ObjectID.HUNTING_DEADFALL_TRAPPING_SABRE,
		ObjectID.HUNTING_DEADFALL_TRAPPING_SABRE_M, ObjectID.HUNTING_DEADFALL_TRAPPING_SPIKE,
		ObjectID.HUNTING_DEADFALL_TRAPPING_SPIKE_M,
		ObjectID.HUNTING_MONKEYTRAP_SET, ObjectID.HUNTING_MONKEYTRAP_FULL_0, ObjectID.HUNTING_MONKEYTRAP_FULL_1,
		ObjectID.HUNTING_MONKEYTRAP_TRAPPING_0, ObjectID.HUNTING_MONKEYTRAP_TRAPPING_1,
		ObjectID.HUNTING_SAPLING_NET_SET_SWAMP, ObjectID.HUNTING_SAPLING_NET_SET_ORANGE,
		ObjectID.HUNTING_SAPLING_NET_SET_RED, ObjectID.HUNTING_SAPLING_NET_SET_BLACK,
		ObjectID.HUNTING_SAPLING_CATCHING_GREEN, ObjectID.HUNTING_SAPLING_CATCHING_ORANGE,
		ObjectID.HUNTING_SAPLING_CATCHING_RED, ObjectID.HUNTING_SAPLING_CATCHING_BLACK,
		ObjectID.HUNTING_SAPLING_FULL_GREEN, ObjectID.HUNTING_SAPLING_FULL_ORANGE,
		ObjectID.HUNTING_SAPLING_FULL_RED, ObjectID.HUNTING_SAPLING_FULL_BLACK,
		ObjectID.HUNTING_SAPLING_FAILING_SWAMP, ObjectID.HUNTING_SAPLING_FAILING_ORANGE,
		ObjectID.HUNTING_SAPLING_FAILING_RED, ObjectID.HUNTING_SAPLING_FAILING_BLACK,
		ObjectID.HUNTING_SAPLING_FAILED_SWAMP, ObjectID.HUNTING_SAPLING_FAILED_ORANGE,
		ObjectID.HUNTING_SAPLING_FAILED_RED, ObjectID.HUNTING_SAPLING_FAILED_BLACK,
		ObjectID.FIRE, ObjectID.RED_FIRE, ObjectID.GREEN_FIRE, ObjectID.BLUE_FIRE, ObjectID.TRAIL_WHITE_FIRE,
		ObjectID.TRAIL_PURPLE_FIRE,
		ObjectID.FLOWER_WATERFALL_QUEST, ObjectID.FLOWER_WATERFALL_QUEST_RED, ObjectID.FLOWER_WATERFALL_QUEST_BLUE,
		ObjectID.FLOWER_WATERFALL_QUEST_YELLOW, ObjectID.FLOWER_WATERFALL_QUEST_PURPLE,
		ObjectID.FLOWER_WATERFALL_QUEST_ORANGE, ObjectID.FLOWER_WATERFALL_QUEST_MIXED,
		ObjectID.FLOWER_WATERFALL_QUEST_WHITE, ObjectID.FLOWER_WATERFALL_QUEST_BLACK)));

	/** A player's dwarf multicannon at each stage of setting up, set up, and broken down. */
	static final Set<Integer> CANNON = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		ObjectID.MULTICANNON_BASE, ObjectID.MULTICANNON_STAND, ObjectID.MULTICANNON_BARRELS,
		ObjectID.DWARF_MULTICANNON1, ObjectID.BROKEN_MULTICANNON, ObjectID.DWARF_MULTICANNON1_BROKEN)));

	/** A cannon covers 3 by 3 tiles from the south-west tile the varps give. */
	static final int CANNON_SIZE = 3;
	/** Ticks after the account loads before a cannon varp change counts as this world's cannon. */
	static final int LOGIN_SETTLE_TICKS = 5;
	/** Ticks after the one a boat's view loads or unloads in, during which nothing in it is sent. */
	static final int SETTLE_TICKS = 1;

	private final SyncContext ctx;
	/** Boat views being built or torn down, with the last tick nothing in them is sent. */
	private final Map<Integer, Integer> settling = new HashMap<>();
	private final List<Seen> pendingCannon = new ArrayList<>();
	/** Cannon parts whose arrival was sent. */
	private final Set<Seen> sentCannon = new HashSet<>();
	/** The world the local player's cannon was set up on, or -1 when not known. */
	private int cannonWorld = -1;
	private int loadedTicks;

	public ObjCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned e)
	{
		event(Events.EV_SPAWN, Events.OBJ_GAME, e.getGameObject());
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned e)
	{
		event(Events.EV_GONE, Events.OBJ_GAME, e.getGameObject());
	}

	@Subscribe
	public void onWallObjectSpawned(WallObjectSpawned e)
	{
		event(Events.EV_SPAWN, Events.OBJ_WALL, e.getWallObject());
	}

	@Subscribe
	public void onWallObjectDespawned(WallObjectDespawned e)
	{
		event(Events.EV_GONE, Events.OBJ_WALL, e.getWallObject());
	}

	@Subscribe
	public void onDecorativeObjectSpawned(DecorativeObjectSpawned e)
	{
		event(Events.EV_SPAWN, Events.OBJ_DECO, e.getDecorativeObject());
	}

	@Subscribe
	public void onDecorativeObjectDespawned(DecorativeObjectDespawned e)
	{
		event(Events.EV_GONE, Events.OBJ_DECO, e.getDecorativeObject());
	}

	@Subscribe
	public void onGroundObjectSpawned(GroundObjectSpawned e)
	{
		event(Events.EV_SPAWN, Events.OBJ_GROUND, e.getGroundObject());
	}

	@Subscribe
	public void onGroundObjectDespawned(GroundObjectDespawned e)
	{
		event(Events.EV_GONE, Events.OBJ_GROUND, e.getGroundObject());
	}

	private void event(String ev, String kind, TileObject o)
	{
		if (o != null && ctx.game().loggedIn())
		{
			seen(ev, kind, o.getId(), ctx.game().objectPoint(o));
		}
	}

	@Subscribe
	public void onWorldEntitySpawned(WorldEntitySpawned e)
	{
		settle(e.getWorldEntity());
	}

	@Subscribe
	public void onWorldEntityDespawned(WorldEntityDespawned e)
	{
		settle(e.getWorldEntity());
	}

	@Subscribe
	public void onWorldViewLoaded(WorldViewLoaded e)
	{
		settle(e.getWorldView());
	}

	@Subscribe
	public void onWorldViewUnloaded(WorldViewUnloaded e)
	{
		settle(e.getWorldView());
	}

	private void settle(WorldEntity entity)
	{
		if (entity != null)
		{
			settle(entity.getWorldView());
		}
	}

	private void settle(WorldView view)
	{
		if (view != null && !view.isTopLevel())
		{
			settling(view.getId());
		}
	}

	/** A boat's view is being built or torn down: nothing in it is sent until the end of the next tick. */
	private void settling(int view)
	{
		settling.put(view, ctx.tick() + SETTLE_TICKS);
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		if (e.getVarbitId() == -1 && (e.getVarpId() == VarPlayerID.DROPCANNON || e.getVarpId() == VarPlayerID.OWNEDMCANNON))
		{
			cannonVarpChanged(e.getValue());
		}
	}

	/** A cannon varp changed: the cannon, if any, is on this world, unless the change came with the login. */
	void cannonVarpChanged(int value)
	{
		if (value == 0)
		{
			cannonWorld = -1;
		}
		else if (loadedTicks >= LOGIN_SETTLE_TICKS)
		{
			cannonWorld = ctx.game().world();
		}
	}

	/**
	 * @param at null when the object is on another player's boat or cannot be placed
	 */
	void seen(String ev, String kind, int id, ScenePoint at)
	{
		if (at == null || !ctx.game().loggedIn() || isSettling(at.getView()) || PLAYER_PLACED.contains(id)
			|| ctx.manifest().getExcludeObjects().contains(id))
		{
			return;
		}
		if (CANNON.contains(id))
		{
			if (at.isTopLevel())
			{
				cannon(new Seen(ev, kind, id, at.getTile(), ctx.now(), ctx.tick()));
			}
			return;
		}
		ctx.emit(Events.obj(ctx.now(), ctx.tick(), ev, id, at.getTile(), at.getView(), kind));
	}

	private boolean isSettling(int view)
	{
		Integer until = settling.get(view);
		return until != null && ctx.tick() <= until;
	}

	private void cannon(Seen s)
	{
		if (Events.EV_SPAWN.equals(s.ev))
		{
			pendingCannon.add(s);
		}
		else if (sentCannon.remove(s.part()))
		{
			ctx.emit(Events.obj(s.t, s.tk, s.ev, s.id, s.tile, ActorRef.TOP_LEVEL, s.kind));
		}
	}

	@Override
	public void onTick()
	{
		if (ctx.accountLoaded())
		{
			loadedTicks++;
		}
		int tick = ctx.tick();
		settling.values().removeIf(until -> until < tick);
		if (pendingCannon.isEmpty())
		{
			return;
		}
		Tile own = ctx.game().ownCannon();
		boolean here = own != null && cannonWorld == ctx.game().world();
		for (Seen s : pendingCannon)
		{
			if (here && within(own, s.tile))
			{
				sentCannon.add(s.part());
				ctx.emit(Events.obj(s.t, s.tk, s.ev, s.id, s.tile, ActorRef.TOP_LEVEL, s.kind));
			}
		}
		pendingCannon.clear();
	}

	/** Whether {@code tile} is in the cannon's 3 by 3 area that starts at {@code corner}. */
	static boolean within(Tile corner, Tile tile)
	{
		return tile.getPlane() == corner.getPlane()
			&& tile.getX() >= corner.getX() && tile.getX() < corner.getX() + CANNON_SIZE
			&& tile.getY() >= corner.getY() && tile.getY() < corner.getY() + CANNON_SIZE;
	}

	@Override
	public void flush()
	{
		pendingCannon.clear();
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
		pendingCannon.clear();
		sentCannon.clear();
		settling.clear();
		cannonWorld = -1;
		loadedTicks = 0;
	}

	private static final class Seen
	{
		final String ev;
		final String kind;
		final int id;
		final Tile tile;
		final long t;
		final int tk;

		Seen(String ev, String kind, int id, Tile tile, long t, int tk)
		{
			this.ev = ev;
			this.kind = kind;
			this.id = id;
			this.tile = tile;
			this.t = t;
			this.tk = tk;
		}

		/** The part as a key: id, tile and kind, without the event and its time. */
		Seen part()
		{
			return new Seen("", kind, id, tile, 0, 0);
		}

		@Override
		public boolean equals(Object o)
		{
			if (!(o instanceof Seen))
			{
				return false;
			}
			Seen s = (Seen) o;
			return id == s.id && t == s.t && tk == s.tk && ev.equals(s.ev) && kind.equals(s.kind)
				&& Objects.equals(tile, s.tile);
		}

		@Override
		public int hashCode()
		{
			return Objects.hash(ev, kind, id, tile, t, tk);
		}
	}
}
