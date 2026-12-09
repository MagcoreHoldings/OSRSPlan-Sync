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
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.game.NpcUtil;
import org.junit.Before;
import org.junit.Test;

public class NpcCollectorTest
{
	private static final Tile TILE = new Tile(3224, 3218, 0, false);

	private final Client client = mock(Client.class);
	private final Player local = mock(Player.class);
	private final Player other = mock(Player.class);
	private final WorldView top = mock(WorldView.class);
	private final WorldView boat = mock(WorldView.class);
	private final WorldEntity boatEntity = mock(WorldEntity.class);

	private final Harness h = new Harness().with(NpcCollector::new);
	private NpcCollector npcs;

	@Before
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void setUp()
	{
		npcs = h.get(NpcCollector.class);
		h.game.actors = new ClientGameReader(client, mock(NpcUtil.class));
		when(client.getLocalPlayer()).thenReturn(local);
		when(client.getTopLevelWorldView()).thenReturn(top);
		when(client.getWorldView(anyInt())).thenReturn(top);
		when(top.isTopLevel()).thenReturn(true);
		when(top.getId()).thenReturn(-1);
		when(boat.isTopLevel()).thenReturn(false);
		when(boat.getId()).thenReturn(7);
		IndexedObjectSet<WorldEntity> entities = mock(IndexedObjectSet.class);
		when(entities.byIndex(7)).thenReturn(boatEntity);
		when((IndexedObjectSet) top.worldEntities()).thenReturn(entities);
		h.login();
	}

	private NPC npc(int id, int idx)
	{
		NPC n = mock(NPC.class);
		when(n.getId()).thenReturn(id);
		when(n.getIndex()).thenReturn(idx);
		when(n.getName()).thenReturn("Thing");
		when(n.getWorldView()).thenReturn(top);
		when(n.getComposition()).thenReturn(mock(NPCComposition.class));
		when(n.getLocalLocation()).thenReturn(new LocalPoint(6656, 6400, -1));
		when(n.getWorldLocation()).thenReturn(new WorldPoint(3224, 3218, 0));
		return n;
	}

	private NPC follower(int id, int idx)
	{
		NPC n = npc(id, idx);
		NPCComposition c = mock(NPCComposition.class);
		when(c.isFollower()).thenReturn(true);
		when(n.getComposition()).thenReturn(c);
		return n;
	}

	private List<String> sent()
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : h.events("npc"))
		{
			out.add(e.get("ev").getAsString() + " " + e.get("id") + " " + e.get("idx") + (e.has("wv") ? " wv" + e.get("wv") : ""));
		}
		return out;
	}

	/** To the end of the tick after the arrival's, where a held arrival is decided. */
	private void decide()
	{
		h.ticks(2);
	}

	@Test
	public void theEventIsTheProtocolRow()
	{
		npcs.spawned(ActorRef.npc(3029, 41), TILE, false);
		decide();
		JsonObject e = Harness.wire(h.events("npc").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "ev", "id", "idx", "tile"), Harness.fields(e));
		assertEquals("spawn", e.get("ev").getAsString());
		assertEquals(3029, e.get("id").getAsInt());
		assertEquals(41, e.get("idx").getAsInt());
		assertEquals("[3224,3218,0]", e.get("tile").toString());
	}

	@Test
	public void anArrivalIsDecidedAtTheEndOfTheNextTickWithTheTimeItCameIn()
	{
		int tick = h.game.tick;
		long t = h.now;
		npcs.spawned(ActorRef.npc(3029, 41), TILE, false);
		h.tick();
		assertTrue("still held at the end of its own tick", sent().isEmpty());
		h.tick();
		JsonObject e = h.events("npc").get(0);
		assertEquals(tick, e.get("tk").getAsInt());
		assertEquals(t, e.get("t").getAsLong());
	}

	@Test
	public void anNpcOnABoatCarriesItsWorldView()
	{
		NPC n = npc(3029, 3);
		when(n.getWorldView()).thenReturn(boat);
		when(boatEntity.getOwnerType()).thenReturn(2);
		npcs.onNpcSpawned(new NpcSpawned(n));
		decide();
		npcs.onNpcDespawned(new NpcDespawned(n));
		assertEquals(Harness.list("spawn 3029 3 wv7", "gone 3029 3 wv7"), sent());
	}

	@Test
	public void anNpcOnAnotherPlayersBoatIsNotSentArrivingOrLeaving()
	{
		NPC n = npc(3029, 3);
		when(n.getWorldView()).thenReturn(boat);
		when(boatEntity.getOwnerType()).thenReturn(1);
		npcs.onNpcSpawned(new NpcSpawned(n));
		decide();
		npcs.onNpcDespawned(new NpcDespawned(n));
		assertTrue(sent().isEmpty());
	}

	@Test
	public void anotherPlayersFollowerOrPetIsNotSentAndOurOwnIs()
	{
		NPC theirs = follower(8492, 10);
		NPC ours = follower(8492, 11);
		when(client.getFollower()).thenReturn(ours);
		npcs.onNpcSpawned(new NpcSpawned(theirs));
		npcs.onNpcSpawned(new NpcSpawned(ours));
		decide();
		npcs.onNpcDespawned(new NpcDespawned(theirs));
		npcs.onNpcDespawned(new NpcDespawned(ours));
		assertEquals(Harness.list("spawn 8492 11", "gone 8492 11"), sent());
	}

	@Test
	public void anNpcThatAppearsAttackingAnotherPlayerIsNotSent()
	{
		NPC summoned = npc(7393, 12);
		when(summoned.getInteracting()).thenReturn(other);
		NPC mine = npc(7393, 13);
		when(mine.getInteracting()).thenReturn(local);
		npcs.onNpcSpawned(new NpcSpawned(summoned));
		npcs.onNpcSpawned(new NpcSpawned(mine));
		decide();
		assertEquals(Harness.list("spawn 7393 13"), sent());
	}

	@Test
	public void aTargetSetATickLateStillKeepsTheNpcOut()
	{
		NPC summoned = npc(7393, 12);
		npcs.onNpcSpawned(new NpcSpawned(summoned));
		h.tick();
		when(summoned.getInteracting()).thenReturn(other);
		npcs.onInteractingChanged(new InteractingChanged(summoned, other));
		h.tick();
		h.ticks(3);
		assertTrue(sent().isEmpty());
	}

	@Test
	public void aTargetReadOnlyAtTheDecisionKeepsTheNpcOut()
	{
		NPC summoned = npc(7393, 12);
		npcs.onNpcSpawned(new NpcSpawned(summoned));
		h.tick();
		when(summoned.getInteracting()).thenReturn(other);
		h.tick();
		assertTrue(sent().isEmpty());
	}

	@Test
	public void anNpcThatTurnedToAnotherPlayerWhileHeldIsNotSentEvenWhenItTurnsAway()
	{
		NPC summoned = npc(7393, 12);
		npcs.onNpcSpawned(new NpcSpawned(summoned));
		npcs.onInteractingChanged(new InteractingChanged(summoned, other));
		npcs.onInteractingChanged(new InteractingChanged(summoned, local));
		when(summoned.getInteracting()).thenReturn(local);
		decide();
		npcs.onNpcDespawned(new NpcDespawned(summoned));
		assertTrue(sent().isEmpty());
	}

	@Test
	public void anNpcThatTurnsToTheLocalPlayerOrToAnotherNpcIsSent()
	{
		NPC a = npc(7393, 12);
		NPC b = npc(3029, 13);
		npcs.onNpcSpawned(new NpcSpawned(a));
		npcs.onNpcSpawned(new NpcSpawned(b));
		npcs.onInteractingChanged(new InteractingChanged(a, local));
		npcs.onInteractingChanged(new InteractingChanged(b, a));
		decide();
		assertEquals(Harness.list("spawn 7393 12", "spawn 3029 13"), sent());
	}

	@Test
	public void aTurnAfterTheDecisionChangesNothing()
	{
		NPC n = npc(7393, 12);
		npcs.onNpcSpawned(new NpcSpawned(n));
		decide();
		npcs.onInteractingChanged(new InteractingChanged(n, other));
		npcs.onNpcDespawned(new NpcDespawned(n));
		assertEquals(Harness.list("spawn 7393 12", "gone 7393 12"), sent());
	}

	@Test
	public void anNpcThatLeavesWhileHeldIsSentNeitherWay()
	{
		NPC n = npc(3029, 14);
		npcs.onNpcSpawned(new NpcSpawned(n));
		h.tick();
		npcs.onNpcDespawned(new NpcDespawned(n));
		h.ticks(3);
		assertTrue(sent().isEmpty());
	}

	@Test
	public void heldArrivalsAreDroppedAtAHopOrALogout()
	{
		npcs.spawned(ActorRef.npc(3029, 15), TILE, false);
		h.hop(303);
		decide();
		npcs.spawned(ActorRef.npc(3029, 18), TILE, false);
		decide();
		assertEquals("only the control after the hop", Harness.list("spawn 3029 18"), sent());
		npcs.spawned(ActorRef.npc(3029, 16), TILE, false);
		h.logout();
		h.game.accountHash = 8402115936220170631L;
		h.game.loggedIn = true;
		h.login();
		decide();
		npcs.spawned(ActorRef.npc(3029, 17), TILE, false);
		decide();
		assertEquals("only the control after the new login", Harness.list("spawn 3029 18", "spawn 3029 17"), sent());
	}

	@Test
	public void thrallsAreNeverSentWhoeverOwnsThem()
	{
		for (int id : NpcCollector.THRALLS)
		{
			npcs.spawned(ActorRef.npc(id, 20), TILE, false);
			decide();
		}
		assertTrue(sent().isEmpty());
	}

	@Test
	public void randomEventsAndGravesAreNeverSent()
	{
		npcs.spawned(ActorRef.npc(326, 21), TILE, false);
		npcs.spawned(ActorRef.npc(9856, 22), TILE, false);
		npcs.spawned(ActorRef.npc(10367, 23), TILE, false);
		decide();
		assertTrue(sent().isEmpty());
		npcs.spawned(ActorRef.npc(9855, 24), TILE, false);
		npcs.spawned(ActorRef.npc(10368, 25), TILE, false);
		decide();
		assertEquals("the ids either side of the graves", 2, sent().size());
	}

	@Test
	public void aLeavingIsSentOnlyWhenTheArrivalWas()
	{
		npcs.gone(ActorRef.npc(3029, 30), TILE);
		npcs.spawned(ActorRef.npc(3029, 31), TILE, true);
		decide();
		npcs.gone(ActorRef.npc(3029, 31), TILE);
		assertTrue(sent().isEmpty());
	}

	@Test
	public void excludedIdsAreNotSent()
	{
		h.manifest("{\"version\":1,\"exclude\":{\"npcs\":[3029]}}");
		npcs.spawned(ActorRef.npc(3029, 40), TILE, false);
		npcs.spawned(ActorRef.npc(2005, 41), TILE, false);
		decide();
		npcs.gone(ActorRef.npc(2005, 41), TILE);
		assertEquals(Harness.list("spawn 2005 41", "gone 2005 41"), sent());
	}

	@Test
	public void anIdExcludedWhileHeldIsNotSent()
	{
		npcs.spawned(ActorRef.npc(3029, 40), TILE, false);
		h.manifest("{\"version\":2,\"exclude\":{\"npcs\":[3029]}}");
		decide();
		assertTrue(sent().isEmpty());
	}

	@Test
	public void aNewSpawnAtTheSameIndexForgetsTheOldOne()
	{
		npcs.spawned(ActorRef.npc(3029, 50), TILE, false);
		decide();
		npcs.spawned(ActorRef.npc(8492, 50), TILE, true);
		decide();
		npcs.gone(ActorRef.npc(8492, 50), TILE);
		assertEquals(Harness.list("spawn 3029 50"), sent());
	}

	@Test
	public void aNewSpawnAtAHeldIndexReplacesTheHeldOne()
	{
		npcs.spawned(ActorRef.npc(3029, 51), TILE, false);
		npcs.spawned(ActorRef.npc(8492, 51), TILE, false);
		decide();
		assertEquals(Harness.list("spawn 8492 51"), sent());
	}
}
