package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.event.Tile;
import java.util.List;
import net.runelite.api.HitsplatID;
import org.junit.Test;

public class CombatCollectorTest
{
	private static final Tile NPC_TILE = new Tile(3250, 3240, 0, false);

	private final Harness h = new Harness().with(CombatCollector::new).login();
	private final CombatCollector combat = h.get(CombatCollector.class);

	private static ActorRef goblin(int idx)
	{
		return ActorRef.npc(3029, idx, ActorRef.TOP_LEVEL, "Goblin", 2, -1);
	}

	@Test
	public void aHitOnAnNpcCarriesItsIdAndIndex()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 7, true);
		JsonObject e = Harness.wire(h.events("hit").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "to", "id", "idx", "amt", "type", "mine"), Harness.fields(e));
		assertEquals("npc", e.get("to").getAsString());
		assertEquals(3029, e.get("id").getAsInt());
		assertEquals(41, e.get("idx").getAsInt());
		assertEquals(7, e.get("amt").getAsInt());
		assertEquals(HitsplatID.DAMAGE_ME, e.get("type").getAsInt());
		assertTrue(e.get("mine").getAsBoolean());
	}

	@Test
	public void aHitOnTheLocalPlayerHasNoNpcFields()
	{
		combat.hit(ActorRef.self(-1), HitsplatID.DAMAGE_OTHER, 3, false);
		JsonObject e = Harness.wire(h.events("hit").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "to", "amt", "type", "mine"), Harness.fields(e));
		assertEquals("self", e.get("to").getAsString());
		assertFalse(e.get("mine").getAsBoolean());
	}

	@Test
	public void aHitOnAnotherPlayerIsNeverSent()
	{
		combat.hit(ActorRef.player(), HitsplatID.DAMAGE_ME, 30, true);
		combat.hit(null, HitsplatID.DAMAGE_ME, 30, true);
		assertTrue(h.events().isEmpty());
		combat.died(ActorRef.player(), () ->
		{
			fail("another player's tile is never read");
			return null;
		});
		assertTrue(h.events().isEmpty());
	}

	@Test
	public void otherPlayersHitsplatsOnAnNpcAreNotSent()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_OTHER, 9, false);
		combat.hit(goblin(41), HitsplatID.BLOCK_OTHER, 0, false);
		assertTrue(h.events("hit").isEmpty());
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 2, true);
		assertEquals(1, h.events("hit").size());
	}

	@Test
	public void anNpcOutsideTheTopLevelWorldCarriesItsWorldView()
	{
		ActorRef onBoat = ActorRef.npc(3029, 41, 7, "Goblin", 2, -1);
		combat.hit(onBoat, HitsplatID.DAMAGE_ME, 5, true);
		combat.died(onBoat, () -> NPC_TILE);
		JsonObject hit = Harness.wire(h.events("hit").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "to", "id", "idx", "wv", "amt", "type", "mine"), Harness.fields(hit));
		assertEquals(7, hit.get("wv").getAsInt());
		JsonObject kill = Harness.wire(h.events("kill").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "id", "idx", "wv", "tile", "hits", "dmg"), Harness.fields(kill));
		assertEquals(7, kill.get("wv").getAsInt());
	}

	@Test
	public void aKillIsSentForAnNpcThePlayerHitWithTheirOwnHitsAndDamage()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.hit(goblin(41), HitsplatID.BLOCK_ME, 0, true);
		combat.hit(goblin(41), HitsplatID.DAMAGE_OTHER, 9, false);
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 3, true);
		combat.died(goblin(41), () -> NPC_TILE);

		List<JsonObject> kills = h.events("kill");
		assertEquals(1, kills.size());
		JsonObject k = Harness.wire(kills.get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "id", "idx", "tile", "hits", "dmg"), Harness.fields(k));
		assertEquals(3029, k.get("id").getAsInt());
		assertEquals(41, k.get("idx").getAsInt());
		assertEquals("[3250,3240,0]", k.get("tile").toString());
		assertEquals("blocks count as hits; others' hitsplats do not", 3, k.get("hits").getAsInt());
		assertEquals(7, k.get("dmg").getAsInt());
	}

	@Test
	public void noKillForAnNpcOnlyOthersHit()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_OTHER, 9, false);
		combat.died(goblin(41), () -> NPC_TILE);
		combat.died(goblin(42), () -> NPC_TILE);
		assertTrue(h.events("kill").isEmpty());
	}

	@Test
	public void hitsAreCountedPerNpc()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.hit(goblin(42), HitsplatID.DAMAGE_ME, 6, true);
		combat.died(goblin(42), () -> NPC_TILE);
		assertEquals(6, h.events("kill").get(0).get("dmg").getAsInt());
		assertEquals(1, combat.tracked());
	}

	@Test
	public void npcsInAnotherWorldViewWithTheSameIndexAreKeptApart()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.hit(ActorRef.npc(3029, 41, 7, "Goblin", 2, -1), HitsplatID.DAMAGE_ME, 5, true);
		combat.died(goblin(41), () -> NPC_TILE);
		assertEquals(4, h.events("kill").get(0).get("dmg").getAsInt());
	}

	@Test
	public void trackingIsClearedOnSpawnAndDespawn()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.forget(goblin(41));
		combat.died(goblin(41), () -> NPC_TILE);
		assertTrue("despawned, then the index was reused", h.events("kill").isEmpty());
		assertEquals(0, combat.tracked());
	}

	@Test
	public void trackingIsClearedAtHopAndLogout()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		h.hop(330);
		assertEquals(0, combat.tracked());
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		h.logout();
		assertEquals(0, combat.tracked());
	}

	@Test
	public void theLocalPlayersDeathCarriesTheirTile()
	{
		h.game.tile = new Tile(3093, 3493, 0, false);
		combat.died(ActorRef.self(-1), () -> null);
		JsonObject d = Harness.wire(h.events("death").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "tile"), Harness.fields(d));
		assertEquals("[3093,3493,0]", d.get("tile").toString());
	}
}
