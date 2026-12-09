package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.ClientGameReader;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.ScenePoint;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.GroundObject;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.DecorativeObjectSpawned;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.api.events.WorldEntityDespawned;
import net.runelite.api.events.WorldEntitySpawned;
import net.runelite.api.events.WorldViewLoaded;
import net.runelite.api.events.WorldViewUnloaded;
import net.runelite.client.game.NpcUtil;
import org.junit.Before;
import org.junit.Test;

public class ObjCollectorTest
{
	private static final Tile TREE = new Tile(3190, 3240, 0, false);
	/** The south-west tile of the local player's cannon area. */
	private static final Tile OWN = new Tile(3200, 3201, 0, false);

	private final Client client = mock(Client.class);
	private final WorldView top = mock(WorldView.class);
	private final WorldView boat = mock(WorldView.class);
	private final WorldEntity boatEntity = mock(WorldEntity.class);
	private final Harness h = new Harness().with(ObjCollector::new);
	private ObjCollector objs;

	@Before
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void setUp()
	{
		objs = h.get(ObjCollector.class);
		h.game.actors = new ClientGameReader(client, mock(NpcUtil.class));
		when(client.getWorldView(anyInt())).thenReturn(top);
		when(client.getTopLevelWorldView()).thenReturn(top);
		when(top.isTopLevel()).thenReturn(true);
		when(top.getId()).thenReturn(-1);
		when(boat.getId()).thenReturn(7);
		when(boatEntity.getWorldView()).thenReturn(boat);
		when(boatEntity.getOwnerType()).thenReturn(2);
		IndexedObjectSet<WorldEntity> entities = mock(IndexedObjectSet.class);
		when(entities.byIndex(7)).thenReturn(boatEntity);
		when((IndexedObjectSet) top.worldEntities()).thenReturn(entities);
		h.login();
		h.ticks(3);
	}

	private void state(GameState s)
	{
		GameStateChanged e = new GameStateChanged();
		e.setGameState(s);
		objs.onGameStateChanged(e);
	}

	private static ScenePoint top(Tile tile)
	{
		return new ScenePoint(tile, ActorRef.TOP_LEVEL);
	}

	private List<String> sent()
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : h.events("obj"))
		{
			out.add(e.get("ev").getAsString() + " " + e.get("id") + " " + e.get("kind").getAsString() + " "
				+ e.get("tile") + (e.has("wv") ? " wv" + e.get("wv") : ""));
		}
		return out;
	}

	private void varp(int varp, int value)
	{
		VarbitChanged e = new VarbitChanged();
		e.setVarpId(varp);
		e.setVarbitId(-1);
		e.setValue(value);
		objs.onVarbitChanged(e);
	}

	/** The local player sets up a cannon at {@link #OWN} after the account has loaded. */
	private void setUpOwnCannon()
	{
		h.ticks(6);
		h.game.ownCannon = OWN;
		varp(4, (3200 << 14) | 3201);
		varp(2, 4);
	}

	private <T extends TileObject> T at(T o, int id, int x, int y)
	{
		return in(top, o, id, x, y);
	}

	private <T extends TileObject> T in(WorldView view, T o, int id, int x, int y)
	{
		int viewId = view.getId();
		when(o.getId()).thenReturn(id);
		when(o.getWorldView()).thenReturn(view);
		when(o.getLocalLocation()).thenReturn(new LocalPoint(6400, 6400, viewId));
		when(o.getWorldLocation()).thenReturn(new WorldPoint(x, y, 0));
		return o;
	}

	private void spawnOnBoat(int id)
	{
		GameObjectSpawned g = new GameObjectSpawned();
		g.setGameObject(in(boat, mock(GameObject.class), id, 3190, 3240));
		objs.onGameObjectSpawned(g);
	}

	@Test
	public void theEventIsTheProtocolRow()
	{
		objs.seen("spawn", "game", 1276, top(TREE));
		JsonObject e = Harness.wire(h.events("obj").get(0));
		assertEquals("no wv in the top-level world", Harness.sorted("k", "t", "tk", "ev", "id", "tile", "kind"),
			Harness.fields(e));
		assertEquals(Harness.list("spawn 1276 game [3190,3240,0]"), sent());
	}

	@Test
	public void eachKindOfObjectIsNamedFromItsEvent()
	{
		GameObjectSpawned g = new GameObjectSpawned();
		g.setGameObject(at(mock(GameObject.class), 1276, 3190, 3240));
		objs.onGameObjectSpawned(g);
		WallObjectSpawned w = new WallObjectSpawned();
		w.setWallObject(at(mock(WallObject.class), 1530, 3191, 3240));
		objs.onWallObjectSpawned(w);
		DecorativeObjectSpawned d = new DecorativeObjectSpawned();
		d.setDecorativeObject(at(mock(DecorativeObject.class), 2000, 3192, 3240));
		objs.onDecorativeObjectSpawned(d);
		GroundObjectSpawned gr = new GroundObjectSpawned();
		gr.setGroundObject(at(mock(GroundObject.class), 1700, 3193, 3240));
		objs.onGroundObjectSpawned(gr);
		GameObjectDespawned gone = new GameObjectDespawned();
		gone.setGameObject(at(mock(GameObject.class), 1276, 3190, 3240));
		objs.onGameObjectDespawned(gone);
		assertEquals(Harness.list("spawn 1276 game [3190,3240,0]", "spawn 1530 wall [3191,3240,0]",
			"spawn 2000 deco [3192,3240,0]", "spawn 1700 ground [3193,3240,0]", "gone 1276 game [3190,3240,0]"), sent());
	}

	@Test
	public void spawnsDuringASceneLoadAreSkipped()
	{
		h.game.loggedIn = false;
		GameObjectSpawned g = new GameObjectSpawned();
		g.setGameObject(at(mock(GameObject.class), 1276, 3190, 3240));
		objs.onGameObjectSpawned(g);
		objs.seen("spawn", "game", 1276, top(TREE));
		assertTrue(sent().isEmpty());
		h.game.loggedIn = true;
		objs.onGameObjectSpawned(g);
		assertEquals(1, sent().size());
	}

	@Test
	public void aRegionCrossingHoldsTheTopLevelSceneToTheEndOfTheSecondTickAfter()
	{
		state(GameState.LOADING);
		objs.seen("spawn", "game", 101, top(TREE));
		state(GameState.LOGGED_IN);
		objs.seen("spawn", "game", 102, top(TREE));
		objs.seen("gone", "game", 103, top(TREE));
		spawnOnBoat(104);
		h.tick();
		objs.seen("spawn", "game", 105, top(TREE));
		h.tick();
		objs.seen("spawn", "game", 106, top(TREE));
		h.tick();
		objs.seen("spawn", "game", 107, top(TREE));
		assertEquals("loading alone holds nothing, and a boat is not held",
			Harness.list("spawn 101 game [3190,3240,0]", "spawn 104 game [3190,3240,0] wv7", "spawn 107 game [3190,3240,0]"),
			sent());
	}

	@Test
	public void aLoginOrAHopHoldsTheTopLevelSceneToo()
	{
		h.hop(303);
		objs.seen("spawn", "game", 101, top(TREE));
		h.ticks(2);
		objs.seen("spawn", "game", 102, top(TREE));
		h.tick();
		objs.seen("spawn", "game", 103, top(TREE));
		h.logout();
		h.game.accountHash = 8402115936220170631L;
		h.game.loggedIn = true;
		h.login();
		objs.seen("spawn", "game", 104, top(TREE));
		h.ticks(3);
		objs.seen("spawn", "game", 105, top(TREE));
		assertEquals(Harness.list("spawn 103 game [3190,3240,0]", "spawn 105 game [3190,3240,0]"), sent());
	}

	@Test
	public void anObjectOnOurOwnBoatCarriesTheBoatsWorldView()
	{
		spawnOnBoat(1276);
		JsonObject e = Harness.wire(h.events("obj").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "ev", "id", "tile", "kind", "wv"), Harness.fields(e));
		assertEquals(Harness.list("spawn 1276 game [3190,3240,0] wv7"), sent());
	}

	@Test
	public void anObjectOnAnotherPlayersBoatIsSkipped()
	{
		when(boatEntity.getOwnerType()).thenReturn(1);
		spawnOnBoat(1276);
		GameObjectDespawned gone = new GameObjectDespawned();
		gone.setGameObject(in(boat, mock(GameObject.class), 1276, 3190, 3240));
		objs.onGameObjectDespawned(gone);
		assertTrue(sent().isEmpty());
	}

	@Test
	public void anObjectOnABoatWhoseOwnerCannotBeReadIsSkipped()
	{
		when(boat.getId()).thenReturn(8);
		spawnOnBoat(1276);
		assertTrue(sent().isEmpty());
	}

	@Test
	public void aBoatComingIntoViewIsASceneLoadUntilTheNextTickEnds()
	{
		objs.onWorldEntitySpawned(new WorldEntitySpawned(boatEntity));
		spawnOnBoat(1276);
		objs.seen("spawn", "game", 1278, top(TREE));
		h.tick();
		spawnOnBoat(1276);
		assertEquals("the top-level world is not held", Harness.list("spawn 1278 game [3190,3240,0]"), sent());
		h.tick();
		spawnOnBoat(1277);
		assertEquals(Harness.list("spawn 1278 game [3190,3240,0]", "spawn 1277 game [3190,3240,0] wv7"), sent());
	}

	@Test
	public void eachWayABoatsViewLoadsOrGoesHoldsItsObjects()
	{
		objs.onWorldViewLoaded(new WorldViewLoaded(boat));
		spawnOnBoat(1);
		h.ticks(2);
		objs.onWorldViewUnloaded(new WorldViewUnloaded(boat));
		spawnOnBoat(2);
		h.ticks(2);
		objs.onWorldEntityDespawned(new WorldEntityDespawned(boatEntity));
		spawnOnBoat(3);
		h.ticks(2);
		spawnOnBoat(4);
		assertEquals(Harness.list("spawn 4 game [3190,3240,0] wv7"), sent());
	}

	@Test
	public void aBoatLoadingDoesNotHoldAnotherBoat()
	{
		WorldView other = mock(WorldView.class);
		when(other.getId()).thenReturn(9);
		objs.onWorldViewLoaded(new WorldViewLoaded(other));
		spawnOnBoat(1276);
		assertEquals(1, sent().size());
	}

	@Test
	public void excludedIdsAreSkipped()
	{
		h.manifest("{\"version\":1,\"exclude\":{\"objects\":[1276]}}");
		objs.seen("spawn", "game", 1276, top(TREE));
		objs.seen("spawn", "game", 1278, top(TREE));
		assertEquals(Harness.list("spawn 1278 game [3190,3240,0]"), sent());
	}

	@Test
	public void objectsPlayersPutDownAreNeverSent()
	{
		for (int id : new int[]{9380, 9385, 721, 9343, 9345, 19217, 19333, 28827, 26185, 26186, 20001, 2980, 2988,
			1276})
		{
			objs.seen("spawn", "game", id, top(TREE));
		}
		h.tick();
		assertEquals("only the control, which nobody puts down", Harness.list("spawn 1276 game [3190,3240,0]"), sent());
	}

	@Test
	public void objectsPlayersPutDownOnOurBoatAreNeverSent()
	{
		spawnOnBoat(9380);
		spawnOnBoat(26185);
		spawnOnBoat(1276);
		assertEquals(Harness.list("spawn 1276 game [3190,3240,0] wv7"), sent());
	}

	@Test
	public void anotherPlayersCannonIsNotSentWhenWeHaveNone()
	{
		h.ticks(6);
		objs.seen("spawn", "game", 6, top(new Tile(3201, 3202, 0, false)));
		h.tick();
		assertTrue(sent().isEmpty());
	}

	@Test
	public void ourOwnCannonIsSentAtTheEndOfTheTick()
	{
		setUpOwnCannon();
		objs.seen("spawn", "game", 7, top(new Tile(3201, 3202, 0, false)));
		assertTrue("held until the tick ends", sent().isEmpty());
		h.tick();
		objs.seen("gone", "game", 7, top(new Tile(3201, 3202, 0, false)));
		assertEquals(Harness.list("spawn 7 game [3201,3202,0]", "gone 7 game [3201,3202,0]"), sent());
	}

	@Test
	public void aCannonOnABoatIsNeverSentEvenAtOurCannonsTile()
	{
		setUpOwnCannon();
		objs.seen("spawn", "game", 7, new ScenePoint(new Tile(3201, 3202, 0, false), 7));
		h.tick();
		objs.seen("gone", "game", 7, new ScenePoint(new Tile(3201, 3202, 0, false), 7));
		objs.seen("spawn", "game", 7, top(new Tile(3201, 3202, 0, false)));
		h.tick();
		assertEquals("only the control in the top-level world", Harness.list("spawn 7 game [3201,3202,0]"), sent());
	}

	@Test
	public void aCannonWhoseVarpsArriveJustAfterItIsStillOurs()
	{
		h.ticks(6);
		objs.seen("spawn", "game", 6, top(new Tile(3200, 3201, 0, false)));
		h.game.ownCannon = OWN;
		varp(2, 4);
		h.tick();
		assertEquals(1, sent().size());
	}

	@Test
	public void anotherPlayersCannonBesideOursIsNotSent()
	{
		setUpOwnCannon();
		objs.seen("spawn", "game", 6, top(new Tile(3203, 3201, 0, false)));
		objs.seen("spawn", "game", 6, top(new Tile(3200, 3204, 0, false)));
		objs.seen("spawn", "game", 6, top(new Tile(3199, 3201, 0, false)));
		objs.seen("spawn", "game", 6, top(new Tile(3201, 3202, 1, false)));
		h.tick();
		assertTrue(sent().isEmpty());
		objs.seen("spawn", "game", 6, top(new Tile(3202, 3203, 0, false)));
		h.tick();
		assertEquals("the far corner of our own area", 1, sent().size());
	}

	@Test
	public void aCannonOnAnotherWorldAtOurCannonsSpotIsNotOurs()
	{
		setUpOwnCannon();
		h.hop(303);
		h.ticks(6);
		objs.seen("spawn", "game", 6, top(new Tile(3201, 3202, 0, false)));
		h.tick();
		assertTrue(sent().isEmpty());
	}

	@Test
	public void cannonVarpsThatComeWithTheLoginDoNotPlaceTheCannonOnThisWorld()
	{
		h.game.ownCannon = OWN;
		varp(2, 4);
		h.ticks(6);
		objs.seen("spawn", "game", 6, top(new Tile(3201, 3202, 0, false)));
		h.tick();
		assertTrue(sent().isEmpty());
	}

	@Test
	public void aCannonLeavingIsSentOnlyWhenItsArrivalWas()
	{
		setUpOwnCannon();
		objs.seen("gone", "game", 6, top(new Tile(3201, 3202, 0, false)));
		h.game.ownCannon = null;
		objs.seen("spawn", "game", 6, top(new Tile(3203, 3203, 0, false)));
		h.tick();
		objs.seen("gone", "game", 6, top(new Tile(3203, 3203, 0, false)));
		assertTrue(sent().isEmpty());
	}

	@Test
	public void pickingUpTheCannonForgetsItsWorld()
	{
		setUpOwnCannon();
		varp(2, 0);
		h.game.ownCannon = OWN;
		objs.seen("spawn", "game", 6, top(new Tile(3201, 3202, 0, false)));
		h.tick();
		assertTrue(sent().isEmpty());
	}
}
