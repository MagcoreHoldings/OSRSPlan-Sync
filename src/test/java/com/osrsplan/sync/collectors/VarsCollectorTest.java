package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.SnapshotGate;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Skill;
import net.runelite.api.events.VarbitChanged;
import org.junit.Before;
import org.junit.Test;

public class VarsCollectorTest
{
	private final Harness h = new Harness().with(VarsCollector::new);
	private VarsCollector vars;

	@Before
	public void setUp()
	{
		vars = h.get(VarsCollector.class);
		h.login();
	}

	private void varp(int id, int value)
	{
		h.game.varps[id] = value;
		fire(id, -1, value);
	}

	private void fire(int varp, int varbit, int value)
	{
		VarbitChanged e = new VarbitChanged();
		e.setVarpId(varp);
		e.setVarbitId(varbit);
		e.setValue(value);
		vars.onVarbitChanged(e);
	}

	/** Each vars event as "full:" or "" followed by its varp pairs. */
	private List<String> sent()
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : h.events("vars"))
		{
			out.add((e.has("full") ? "full:" : "") + e.get("varp"));
		}
		return out;
	}

	@Test
	public void snapshotListsNonZeroVarpsByTheirIndex()
	{
		List<int[]> pairs = VarsCollector.nonZero(new int[]{0, 7, 0, 0, -1, 0});
		assertEquals(2, pairs.size());
		assertArrayEquals(new int[]{1, 7}, pairs.get(0));
		assertArrayEquals("negative values are not zero", new int[]{4, -1}, pairs.get(1));
	}

	@Test
	public void theSnapshotIsTakenOnlyAfterTheAccountHasLoadedForTheDelay()
	{
		h.game.skill(Skill.HITPOINTS, 0, 1, 1);
		h.ticks(20);
		assertTrue("not before Hitpoints has arrived", sent().isEmpty());

		h.game.skill(Skill.HITPOINTS, 1154, 10, 10);
		h.game.varps[3] = 42;
		h.ticks(SnapshotGate.SNAPSHOT_DELAY_TICKS);
		assertTrue(sent().isEmpty());
		h.tick();
		assertEquals(Harness.list("full:[[3,42]]"), sent());
	}

	@Test
	public void changesBeforeTheSnapshotAreCoveredByItAndNotSent()
	{
		h.tick();
		varp(7, 1);
		h.ticks(Harness.ticksToSnapshot());
		assertEquals(Harness.list("full:[[7,1]]"), sent());
	}

	@Test
	public void aVarbitEventIsNotAVarpChange()
	{
		h.ticks(Harness.ticksToSnapshot());
		fire(9, 1234, 5);
		h.tick();
		assertEquals(Harness.list("full:[]"), sent());
	}

	@Test
	public void changesAreGroupedOneEventPerTickInOrder()
	{
		h.ticks(Harness.ticksToSnapshot());
		varp(4, 2);
		varp(1, 9);
		h.tick();
		varp(4, 3);
		h.tick();
		assertEquals(Harness.list("full:[]", "[[4,2],[1,9]]", "[[4,3]]"), sent());
	}

	@Test
	public void theSnapshotIsCheckedAndCorrectedUntilACheckFindsNothing()
	{
		h.game.varps[2] = 1;
		h.ticks(Harness.ticksToSnapshot());

		h.game.varps[2] = 5;
		varp(4, 7);
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		assertEquals("only what the changes did not already tell",
			Harness.list("full:[[2,1]]", "[[4,7]]", "[[2,5]]"), sent());

		h.game.varps = new int[20];
		h.game.varps[2] = 5;
		h.game.varps[4] = 7;
		h.game.varps[19] = 6;
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		assertEquals("[[19,6]]", sent().get(3));

		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS);
		int afterClean = sent().size();
		assertEquals(4, afterClean);

		h.game.varps[11] = 1;
		h.ticks(SnapshotGate.VERIFY_DELAY_TICKS * 4);
		assertEquals("no checks once verified", afterClean, sent().size());
	}

	@Test
	public void aHopTakesANewSnapshot()
	{
		h.ticks(Harness.ticksToSnapshot());
		h.session.onGameState(net.runelite.api.GameState.HOPPING);
		h.session.onGameState(net.runelite.api.GameState.LOGGED_IN);
		varp(6, 1);
		h.ticks(Harness.ticksToSnapshot());
		List<String> s = sent();
		assertEquals(Harness.list("full:[]", "full:[[6,1]]"), s);
		assertFalse(s.contains("[[6,1]]"));
	}
}
