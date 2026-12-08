package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Dialogue;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.ProjectileView;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class FightCollectorTest
{
	private static final Tile ME = new Tile(3222, 3218, 0, false);
	private static final Tile NPC_TILE = new Tile(3225, 3218, 0, false);
	private static final Tile ELSEWHERE = new Tile(3230, 3230, 0, false);

	private final Harness h = new Harness().with(FightCollector::new).login();
	private final FightCollector fight = h.get(FightCollector.class);

	private static ActorRef npc(int idx)
	{
		return ActorRef.npc(2042, idx);
	}

	/** The ticks of the fight events sent so far. */
	private List<Integer> ticks()
	{
		List<Integer> out = new ArrayList<>();
		for (JsonObject e : h.events("fight"))
		{
			out.add(e.get("tk").getAsInt());
		}
		return out;
	}

	private JsonObject last()
	{
		List<JsonObject> all = h.events("fight");
		return Harness.wire(all.get(all.size() - 1));
	}

	@Test
	public void nothingIsSentOutOfCombat()
	{
		h.ticks(20);
		assertTrue(h.events("fight").isEmpty());
		assertEquals("the chatbox is read only for an NPC targeting the player", 0, h.game.dialogueReads);
	}

	@Test
	public void aFightStartsOnTheFirstSignalAndStopsTenTicksAfterTheLast()
	{
		h.ticks(3);
		fight.hitsplat(ActorRef.self(-1), false);
		int start = h.game.tick;
		h.ticks(15);
		List<Integer> expected = new ArrayList<>();
		for (int t = start + 1; t <= start + 10; t++)
		{
			expected.add(t);
		}
		assertEquals("one event a tick, the last ten ticks after the signal", expected, ticks());
	}

	@Test
	public void aLaterSignalExtendsTheFight()
	{
		fight.hitsplat(ActorRef.self(-1), false);
		h.ticks(5);
		fight.hitsplat(npc(5), true);
		int again = h.game.tick;
		h.ticks(20);
		List<Integer> t = ticks();
		assertEquals(again + 10, (int) t.get(t.size() - 1));
		assertEquals(5 + 10, t.size());
	}

	@Test
	public void onlyTheLocalPlayersOwnHitsOnAnNpcAndHitsTakenAreSignals()
	{
		fight.hitsplat(npc(5), false);
		fight.hitsplat(ActorRef.player(), true);
		fight.hitsplat(null, true);
		h.ticks(3);
		assertTrue(h.events("fight").isEmpty());
	}

	@Test
	public void anNpcTargetingThePlayerIsASignalAndIsListed()
	{
		h.game.npc(5, 2042, 5069, 1046, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.self(-1));
		h.tick();
		JsonObject e = last();
		assertEquals(Harness.sorted("k", "t", "tk", "npc", "proj", "prayers", "spec"), Harness.fields(e));
		assertEquals("[[5,2042,5069,[1046],[3225,3218,0],-1]]", e.get("npc").toString());
	}

	@Test
	public void theNpcThePlayerAttacksIsListedWithoutTargetingThem()
	{
		h.game.npc(7, 3029, -1, -1, NPC_TILE, false);
		h.game.localTarget = npc(7);
		fight.hitsplat(npc(7), true);
		h.tick();
		assertEquals("gfx empty when none", "[[7,3029,-1,[],[3225,3218,0],-1]]", last().get("npc").toString());
	}

	@Test
	public void theLocalPlayersTargetAloneIsNoSignal()
	{
		h.game.npc(7, 3029, -1, -1, NPC_TILE, false);
		h.game.localTarget = npc(7);
		h.ticks(3);
		assertTrue(h.events("fight").isEmpty());
	}

	@Test
	public void anNpcThatStopsTargetingOrDespawnsLeavesTheList()
	{
		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		h.game.npc(6, 2042, -1, -1, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.self(-1));
		fight.interacting(npc(6), ActorRef.self(-1));
		h.tick();
		assertEquals(2, last().getAsJsonArray("npc").size());

		h.game.npc(5, 2042, -1, -1, NPC_TILE, false);
		h.game.npcs.remove(ActorRef.key(ActorRef.TOP_LEVEL, 6));
		h.tick();
		assertEquals(0, last().getAsJsonArray("npc").size());

		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		h.tick();
		assertEquals("dropped once it stopped; it is learnt again from the next interaction", 0,
			last().getAsJsonArray("npc").size());
	}

	@Test
	public void onlyNpcsThatTargetTheLocalPlayerAreLearnt()
	{
		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.player());
		fight.interacting(npc(5), null);
		fight.interacting(ActorRef.player(), ActorRef.self(-1));
		h.ticks(3);
		assertTrue(h.events("fight").isEmpty());
	}

	@Test
	public void everySpotAnimationAndTheWorldViewAreListed()
	{
		h.game.npc(7, 5, 2042, 5069, Arrays.asList(1046, 2141), null, true);
		fight.interacting(ActorRef.npc(2042, 5, 7, null, -1, -1), ActorRef.self(-1));
		h.tick();
		assertEquals("an unknown tile is null, so wv keeps its place", "[[5,2042,5069,[1046,2141],null,7]]",
			last().get("npc").toString());
	}

	@Test
	public void anNpcTalkingToThePlayerOpensNoFight()
	{
		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.self(-1));
		h.game.localTarget = npc(5);
		h.game.dialogue = Dialogue.OPEN;
		h.ticks(3);
		assertTrue("the player is talking to it", h.events("fight").isEmpty());

		h.game.localTarget = null;
		h.game.dialogue = new Dialogue(2042, -1);
		h.ticks(3);
		assertTrue("its chat head is shown", h.events("fight").isEmpty());

		h.game.dialogue = new Dialogue(-1, 5);
		h.ticks(3);
		assertTrue("its chat head is shown by index", h.events("fight").isEmpty());

		h.game.dialogue = null;
		h.tick();
		assertEquals("still targeting the player once the conversation closes", 1, h.events("fight").size());
	}

	@Test
	public void anNpcTalkingToThePlayerDoesNotExtendAFight()
	{
		fight.hitsplat(ActorRef.self(-1), false);
		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.self(-1));
		h.game.localTarget = npc(5);
		h.game.dialogue = Dialogue.OPEN;
		h.ticks(20);
		assertEquals(10, h.events("fight").size());
		assertEquals("listed as the player's target while the fight lasts", "[[5,2042,-1,[],[3225,3218,0],-1]]",
			last().get("npc").toString());
	}

	@Test
	public void anotherNpcAttackingDuringAConversationIsASignal()
	{
		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		h.game.npc(6, 3029, -1, -1, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.self(-1));
		fight.interacting(ActorRef.npc(3029, 6), ActorRef.self(-1));
		h.game.localTarget = npc(5);
		h.game.dialogue = new Dialogue(2042, -1);
		h.tick();
		assertEquals("[[5,2042,-1,[],[3225,3218,0],-1],[6,3029,-1,[],[3225,3218,0],-1]]",
			last().get("npc").toString());
		h.game.npc(6, 3029, -1, -1, NPC_TILE, false);
		h.ticks(10 + 3);
		assertEquals(10 + 1, h.events("fight").size());
	}

	private int nextProjectile = 1;

	/**
	 * Whether a projectile from {@code src} at {@code dst} is listed on the next fight tick. NPCs 5
	 * and 6 attack the player and are listed; NPC 9 is outside the fight.
	 */
	private boolean listed(ActorRef src, ActorRef dst)
	{
		return listed(new ProjectileView(nextProjectile++, src, dst, NPC_TILE, ELSEWHERE, 100));
	}

	private boolean listed(ProjectileView p)
	{
		for (int idx : new int[]{5, 6})
		{
			h.game.npc(idx, 2042, -1, -1, NPC_TILE, true);
			fight.interacting(npc(idx), ActorRef.self(-1));
		}
		h.game.projectiles = Arrays.asList(p);
		int before = h.events("fight").size();
		h.tick();
		assertEquals("a fight event on this tick", before + 1, h.events("fight").size());
		return last().getAsJsonArray("proj").size() == 1;
	}

	@Test
	public void aProjectileAtThePlayerIsListedFromThePlayerAnyNpcOrNothing()
	{
		ActorRef me = ActorRef.self(-1);
		assertTrue("a listed NPC", listed(npc(5), me));
		assertTrue("an NPC outside the fight", listed(npc(9), me));
		assertTrue("no source", listed(null, me));
		assertTrue("the player", listed(me, me));
		assertFalse("another player", listed(ActorRef.player(), me));
	}

	@Test
	public void aProjectileAtAListedNpcIsListedFromThePlayerOrAListedNpc()
	{
		assertTrue("the player", listed(ActorRef.self(-1), npc(5)));
		assertTrue("another listed NPC", listed(npc(6), npc(5)));
		assertFalse("an NPC outside the fight, such as another player's thrall", listed(npc(9), npc(5)));
		assertFalse("no source, such as another player's cannon", listed(null, npc(5)));
		assertFalse("another player", listed(ActorRef.player(), npc(5)));
		assertEquals("the player count is read only for a listed NPC's tile attack", 0, h.game.otherPlayerReads);
	}

	@Test
	public void aProjectileAtAnNpcOutsideTheFightIsNeverListed()
	{
		assertFalse("from the player", listed(ActorRef.self(-1), npc(9)));
		assertFalse("from a listed NPC", listed(npc(5), npc(9)));
		assertFalse("from nothing", listed(null, npc(9)));
	}

	@Test
	public void aProjectileAtAnotherPlayerIsNeverListed()
	{
		assertFalse("from the player", listed(ActorRef.self(-1), ActorRef.player()));
		assertFalse("from a listed NPC", listed(npc(5), ActorRef.player()));
		assertFalse("from nothing", listed(null, ActorRef.player()));
	}

	@Test
	public void thePlayersOwnTileAttackIsListedWithOthersAround()
	{
		h.game.others = 3;
		assertTrue(listed(ActorRef.self(-1), null));
	}

	@Test
	public void aBossTileAttackIsListedOnlyWhenNoOtherPlayerIsInTheScene()
	{
		h.game.others = 0;
		assertTrue("solo", listed(npc(5), null));
		h.game.others = 1;
		assertFalse("it would show where a teammate stands", listed(npc(5), null));
	}

	@Test
	public void aTileAttackFromAnyoneElseIsNeverListed()
	{
		h.game.others = 0;
		assertFalse("an NPC outside the fight", listed(npc(9), null));
		assertFalse("nothing", listed(null, null));
		assertFalse("another player", listed(ActorRef.player(), null));
	}

	@Test
	public void aProjectileWithAnUnknownTileIsNotListed()
	{
		assertFalse(listed(new ProjectileView(1, npc(5), ActorRef.self(-1), null, ME, 100)));
		assertFalse(listed(new ProjectileView(2, npc(5), ActorRef.self(-1), NPC_TILE, null, 100)));
		assertTrue("as a control", listed(new ProjectileView(3, npc(5), ActorRef.self(-1), NPC_TILE, ME, 100)));
	}

	@Test
	public void eachProjectileIsSentOnceOnTheFirstTickItIsSeen()
	{
		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.self(-1));
		ProjectileView p = new ProjectileView(1, npc(5), ActorRef.self(-1), NPC_TILE, ME, 100);
		h.game.projectiles = Arrays.asList(p);
		h.tick();
		h.game.projectiles = Arrays.asList(new ProjectileView(1, npc(5), ActorRef.self(-1), NPC_TILE,
			new Tile(3221, 3218, 0, false), 100));
		h.tick();
		h.game.projectiles = Arrays.asList(p, new ProjectileView(1, npc(5), ActorRef.self(-1), NPC_TILE, ME, 130));
		h.tick();
		List<JsonObject> all = h.events("fight");
		assertEquals(1, all.get(0).getAsJsonArray("proj").size());
		assertEquals("the same projectile, moved", 0, all.get(1).getAsJsonArray("proj").size());
		assertEquals("a new one fired later", 1, all.get(2).getAsJsonArray("proj").size());
	}

	@Test
	public void prayersAndSpecialEnergyAreRead()
	{
		h.game.prayers = Arrays.asList(4118, 4116);
		h.game.spec = 550;
		fight.hitsplat(ActorRef.self(-1), false);
		h.tick();
		JsonObject e = last();
		assertEquals("[4118,4116]", e.get("prayers").toString());
		assertEquals(550, e.get("spec").getAsInt());
		assertFalse(e.has("inst"));
	}

	@Test
	public void anInstanceTileMarksTheEvent()
	{
		h.game.npc(5, 2042, -1, -1, new Tile(2266, 3072, 0, true), true);
		fight.interacting(npc(5), ActorRef.self(-1));
		h.tick();
		assertTrue(last().get("inst").getAsBoolean());
	}

	@Test
	public void aProjectileInAnInstanceMarksTheEvent()
	{
		fight.hitsplat(ActorRef.self(-1), false);
		h.game.projectiles = Arrays.asList(new ProjectileView(1, null, ActorRef.self(-1), new Tile(1, 2, 0, true),
			new Tile(1, 3, 0, true), 100));
		h.tick();
		assertTrue(last().get("inst").getAsBoolean());
	}

	@Test
	public void aHopOrLogoutEndsTheFight()
	{
		fight.hitsplat(ActorRef.self(-1), false);
		h.tick();
		h.hop(330);
		h.ticks(3);
		assertEquals(1, h.events("fight").size());
		h.game.npc(5, 2042, -1, -1, NPC_TILE, true);
		fight.interacting(npc(5), ActorRef.self(-1));
		h.logout();
		h.game.accountHash = 8402115936220170631L;
		h.game.loggedIn = true;
		h.login();
		h.ticks(3);
		assertEquals("the attacker learnt before logout is forgotten", 1, h.events("fight").size());
	}
}
