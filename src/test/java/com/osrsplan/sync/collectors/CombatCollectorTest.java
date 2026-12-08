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
import java.util.function.BooleanSupplier;
import net.runelite.api.HitsplatID;
import org.junit.Test;

public class CombatCollectorTest
{
	private static final Tile NPC_TILE = new Tile(3250, 3240, 0, false);
	private static final BooleanSupplier DYING = () -> true;
	private static final BooleanSupplier NOT_DYING = () -> false;
	private static final BooleanSupplier STILL_DEAD = () -> true;
	private static final BooleanSupplier NOT_DEAD = () -> false;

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
			fail("another player is never checked");
			return false;
		}, () ->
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
		combat.died(onBoat, DYING, () -> NPC_TILE);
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
		combat.died(goblin(41), DYING, () -> NPC_TILE);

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
		combat.died(goblin(41), DYING, () -> NPC_TILE);
		combat.died(goblin(42), DYING, () -> NPC_TILE);
		assertTrue(h.events("kill").isEmpty());
	}

	@Test
	public void hitsAreCountedPerNpc()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.hit(goblin(42), HitsplatID.DAMAGE_ME, 6, true);
		combat.died(goblin(42), DYING, () -> NPC_TILE);
		assertEquals(6, h.events("kill").get(0).get("dmg").getAsInt());
		assertEquals(1, combat.tracked());
	}

	@Test
	public void npcsInAnotherWorldViewWithTheSameIndexAreKeptApart()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.hit(ActorRef.npc(3029, 41, 7, "Goblin", 2, -1), HitsplatID.DAMAGE_ME, 5, true);
		combat.died(goblin(41), DYING, () -> NPC_TILE);
		assertEquals(4, h.events("kill").get(0).get("dmg").getAsInt());
	}

	@Test
	public void trackingIsClearedOnSpawnAndDespawn()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.forget(goblin(41));
		combat.died(goblin(41), DYING, () -> NPC_TILE);
		assertTrue("spawned again at the same index", h.events("kill").isEmpty());
		assertEquals(0, combat.tracked());

		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.despawned(goblin(41), STILL_DEAD, () -> NPC_TILE);
		combat.died(goblin(41), DYING, () -> NPC_TILE);
		assertTrue("despawned with no death first, then the index was reused", h.events("kill").isEmpty());
		assertEquals(0, combat.tracked());
	}

	@Test
	public void anNpcThatIsDyingAtItsDeathIsAKillThereAndNotAgainAtItsDespawn()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.died(goblin(41), DYING, () -> NPC_TILE);
		combat.despawned(goblin(41), STILL_DEAD, () -> NPC_TILE);
		assertEquals(1, h.events("kill").size());
	}

	@Test
	public void anNpcAtZeroHitpointsThatWaitsToBeFinishedIsAKillAtItsDespawn()
	{
		ActorRef gargoyle = ActorRef.npc(412, 41, ActorRef.TOP_LEVEL, "Gargoyle", 111, -1);
		combat.hit(gargoyle, HitsplatID.DAMAGE_ME, 30, true);
		combat.died(gargoyle, NOT_DYING, () -> NPC_TILE);
		assertTrue("at 0 hitpoints, not yet smashed", h.events("kill").isEmpty());
		combat.despawned(gargoyle, STILL_DEAD, () -> NPC_TILE);
		List<JsonObject> kills = h.events("kill");
		assertEquals(1, kills.size());
		assertEquals(412, kills.get(0).get("id").getAsInt());
		assertEquals(30, kills.get(0).get("dmg").getAsInt());
		assertEquals(0, combat.tracked());
	}

	@Test
	public void anNpcThatComesBackAsAnotherFormIsOneKillForTheLastForm()
	{
		combat.hit(ActorRef.npc(963, 41), HitsplatID.DAMAGE_ME, 50, true);
		combat.died(ActorRef.npc(963, 41), NOT_DYING, () -> NPC_TILE);
		combat.hit(ActorRef.npc(965, 41), HitsplatID.DAMAGE_ME, 40, true);
		assertTrue(h.events("kill").isEmpty());
		combat.died(ActorRef.npc(965, 41), DYING, () -> NPC_TILE);
		combat.despawned(ActorRef.npc(965, 41), STILL_DEAD, () -> NPC_TILE);
		List<JsonObject> kills = h.events("kill");
		assertEquals(1, kills.size());
		assertEquals("the last form", 965, kills.get(0).get("id").getAsInt());
		assertEquals("hits on both forms", 2, kills.get(0).get("hits").getAsInt());
		assertEquals(90, kills.get(0).get("dmg").getAsInt());
	}

	@Test
	public void aKillAtTheDespawnCarriesTheFormThatDied()
	{
		ActorRef ent = ActorRef.npc(6594, 41, ActorRef.TOP_LEVEL, "Ent", 86, -1);
		combat.hit(ent, HitsplatID.DAMAGE_ME, 60, true);
		combat.died(ent, NOT_DYING, () -> NPC_TILE);
		combat.despawned(ActorRef.npc(6595, 41), STILL_DEAD, () -> NPC_TILE);
		List<JsonObject> kills = h.events("kill");
		assertEquals(1, kills.size());
		assertEquals("the ent, not the trunk it left as", 6594, kills.get(0).get("id").getAsInt());
		assertEquals(60, kills.get(0).get("dmg").getAsInt());
	}

	@Test
	public void aNewSpawnAtTheSameIndexDropsTheMarkFromADeath()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.died(goblin(41), NOT_DYING, () -> NPC_TILE);
		combat.forget(goblin(41));
		combat.despawned(goblin(41), STILL_DEAD, () -> NPC_TILE);
		assertTrue(h.events("kill").isEmpty());
	}

	@Test
	public void noKillWhenAnNpcLeavesWithoutDying()
	{
		combat.hit(goblin(41), HitsplatID.DAMAGE_ME, 4, true);
		combat.despawned(goblin(41), STILL_DEAD, () -> NPC_TILE);
		combat.hit(goblin(42), HitsplatID.DAMAGE_ME, 4, true);
		combat.died(goblin(42), NOT_DYING, () -> NPC_TILE);
		combat.despawned(goblin(42), NOT_DEAD, () -> NPC_TILE);
		assertTrue(h.events("kill").isEmpty());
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
		combat.died(ActorRef.self(-1), DYING, () -> null);
		JsonObject d = Harness.wire(h.events("death").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "tile"), Harness.fields(d));
		assertEquals("[3093,3493,0]", d.get("tile").toString());
	}
}
