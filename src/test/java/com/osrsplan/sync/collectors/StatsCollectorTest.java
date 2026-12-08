package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.SnapshotGate;
import com.osrsplan.sync.event.Tile;
import java.util.List;
import net.runelite.api.Skill;
import net.runelite.api.events.StatChanged;
import org.junit.Before;
import org.junit.Test;

public class StatsCollectorTest
{
	private final Harness h = new Harness().with(StatsCollector::new);
	private StatsCollector stats;

	@Before
	public void setUp()
	{
		stats = h.get(StatsCollector.class);
		h.login();
	}

	/** The game's value changes and the client reports it. */
	private void stat(Skill skill, int xp, int level, int boosted)
	{
		h.game.skill(skill, xp, level, boosted);
		stats.onStatChanged(new StatChanged(skill, xp, level, boosted));
	}

	private void verified()
	{
		h.ticks(Harness.ticksToSnapshot() + SnapshotGate.VERIFY_DELAY_TICKS);
	}

	@Test
	public void theSnapshotHoldsEverySkillOnce()
	{
		h.ticks(Harness.ticksToSnapshot());
		List<JsonObject> s = h.events("stats");
		assertEquals(1, s.size());
		assertTrue(s.get(0).get("full").getAsBoolean());
		assertEquals(StatsCollector.SKILLS.size(), s.get(0).getAsJsonArray("s").size());
		assertFalse(s.get(0).toString().contains("OVERALL"));
	}

	@Test
	public void xpBeforeTheCheckIsHeldAndSentWhenItComesBackClean()
	{
		h.ticks(Harness.ticksToSnapshot());
		h.game.tick = 1000;
		stat(Skill.ATTACK, 500, 5, 5);
		h.tick();
		assertTrue("held until the check", h.events("xp").isEmpty());
		assertEquals("[[\"ATTACK\",500,5,5]]", h.events("stats").get(1).get("s").toString());

		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS - 1);
		List<JsonObject> xp = h.events("xp");
		assertEquals(1, xp.size());
		assertEquals(500, xp.get(0).get("d").getAsInt());
		assertEquals("keeps the tick it happened on", 1000, xp.get(0).get("tk").getAsInt());
	}

	@Test
	public void aLateLoginValueOnAnUnloadedSnapshotRowIsNotReleasedAsAGain()
	{
		h.ticks(Harness.ticksToSnapshot());
		stat(Skill.ATTACK, 13_034_431, 99, 99);
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);

		assertTrue(h.events("xp").isEmpty());
		assertEquals("the total still arrives as a stats row", "[[\"ATTACK\",13034431,99,99]]",
			h.events("stats").get(1).get("s").toString());
	}

	@Test
	public void heldGainsUpToFiftyThousandAreReleased()
	{
		h.ticks(Harness.ticksToSnapshot());
		stat(Skill.MINING, 50_000, 49, 49);
		stat(Skill.FISHING, 50_001, 49, 49);
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);

		List<JsonObject> xp = h.events("xp");
		assertEquals(1, xp.size());
		assertEquals("MINING", xp.get(0).get("s").getAsString());
		assertEquals(50_000, xp.get(0).get("d").getAsInt());

		stat(Skill.FISHING, 150_001, 70, 70);
		assertEquals("live gains are not capped", 100_000, h.events("xp").get(1).get("d").getAsInt());
	}

	@Test
	public void heldXpOnASkillTheCheckCorrectedIsDropped()
	{
		h.ticks(Harness.ticksToSnapshot());
		stat(Skill.ATTACK, 500, 5, 5);
		stat(Skill.MINING, 300, 4, 4);
		h.game.skill(Skill.MINING, 1000, 9, 9);
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		assertTrue("not released while a check corrects something", h.events("xp").isEmpty());

		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		List<JsonObject> xp = h.events("xp");
		assertEquals(1, xp.size());
		assertEquals("ATTACK", xp.get(0).get("s").getAsString());
	}

	@Test
	public void aSnapshotThatKeepsChangingGoesLiveAfterThreeChecks()
	{
		h.ticks(Harness.ticksToSnapshot());
		stat(Skill.ATTACK, 500, 5, 5);
		for (int check = 1; check <= SnapshotGate.MAX_CORRECTING_CHECKS; check++)
		{
			h.game.skill(Skill.MINING, 1000 * check, 9, 9);
			h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		}
		assertEquals("held gains are released, minus the corrected skill", 1, h.events("xp").size());

		stat(Skill.FISHING, 40, 1, 1);
		assertEquals("live after the cap", 2, h.events("xp").size());
		h.game.skill(Skill.COOKING, 999, 9, 9);
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS * 3);
		assertFalse("no more checks", h.events("stats").toString().contains("[\"COOKING\",999,"));
	}

	@Test
	public void heldXpIsDroppedWhenTheSessionEndsFirst()
	{
		h.ticks(Harness.ticksToSnapshot());
		stat(Skill.ATTACK, 500, 5, 5);
		h.session.onGameState(net.runelite.api.GameState.LOGIN_SCREEN);
		h.session.onGameState(net.runelite.api.GameState.LOGGED_IN);
		h.ticks(Harness.ticksToSnapshot() + SnapshotGate.VERIFY_DELAY_TICKS);
		assertTrue(h.events("xp").isEmpty());
	}

	@Test
	public void xpIsSentWithTheGainOnceVerified()
	{
		verified();
		h.game.tile = new Tile(3200, 3200, 0, false);
		stat(Skill.ATTACK, 500, 5, 5);
		List<JsonObject> xp = h.events("xp");
		assertEquals(1, xp.size());
		assertEquals("ATTACK", xp.get(0).get("s").getAsString());
		assertEquals(500, xp.get(0).get("xp").getAsInt());
		assertEquals(500, xp.get(0).get("d").getAsInt());
		assertEquals("[3200,3200,0]", xp.get(0).get("tile").toString());
	}

	@Test
	public void aLevelOrBoostChangeWithoutXpIsNotAnXpEvent()
	{
		verified();
		stat(Skill.HITPOINTS, 1154, 10, 4);
		stat(Skill.ATTACK, 0, 1, 6);
		h.tick();
		assertTrue(h.events("xp").isEmpty());
		assertEquals("[[\"HITPOINTS\",1154,10,4],[\"ATTACK\",0,1,6]]", h.events("stats").get(1).get("s").toString());
	}

	@Test
	public void aRepeatedValueIsNotSentAgain()
	{
		verified();
		stat(Skill.ATTACK, 500, 5, 5);
		stat(Skill.ATTACK, 500, 5, 5);
		h.tick();
		assertEquals(1, h.events("xp").size());
		assertEquals(1, h.events("stats").get(1).getAsJsonArray("s").size());
	}

	@Test
	public void theCheckCorrectsSkillsThatChangedSilentlyAndHoldsXpUntilClean()
	{
		h.ticks(Harness.ticksToSnapshot());
		h.game.skill(Skill.MINING, 1000, 9, 9);
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		List<JsonObject> s = h.events("stats");
		assertEquals(2, s.size());
		assertFalse(s.get(1).has("full"));
		assertEquals("[[\"MINING\",1000,9,9]]", s.get(1).get("s").toString());

		stat(Skill.MINING, 1100, 9, 9);
		assertTrue("not verified until a check finds nothing", h.events("xp").isEmpty());

		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		assertTrue("the held gain was on a corrected skill", h.events("xp").isEmpty());
		stat(Skill.MINING, 1150, 9, 9);
		assertEquals(50, h.events("xp").get(0).get("d").getAsInt());
	}
}
