package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.osrsplan.sync.collect.SnapshotGate.Step;
import org.junit.Test;

public class SnapshotGateTest
{
	private final SnapshotGate gate = new SnapshotGate();

	@Test
	public void snapshotWaitsForConsecutiveLoadedTicks()
	{
		assertEquals(Step.WAIT, gate.onTick(true));
		assertEquals(Step.WAIT, gate.onTick(true));
		assertEquals("an unloaded tick starts the count again", Step.WAIT, gate.onTick(false));
		assertEquals(Step.WAIT, gate.onTick(true));
		assertEquals(Step.WAIT, gate.onTick(true));
		assertEquals(Step.SNAPSHOT, gate.onTick(true));
		assertTrue(gate.hasSnapshot());
		assertFalse(gate.isVerified());
	}

	@Test
	public void checksRepeatUntilOneFindsNothingToCorrect()
	{
		while (gate.onTick(true) != Step.SNAPSHOT)
		{
		}
		for (int i = 1; i < SnapshotGate.VERIFY_DELAY_TICKS; i++)
		{
			assertEquals(Step.LIVE, gate.onTick(true));
		}
		assertEquals(Step.VERIFY, gate.onTick(true));
		assertFalse(gate.checked(3));
		assertFalse(gate.isVerified());
		for (int i = 1; i < SnapshotGate.VERIFY_DELAY_TICKS; i++)
		{
			assertEquals(Step.LIVE, gate.onTick(true));
		}
		assertEquals(Step.VERIFY, gate.onTick(true));
		gate.checked(0);
		assertTrue(gate.isVerified());
		for (int i = 0; i < 20; i++)
		{
			assertEquals(Step.LIVE, gate.onTick(false));
		}
	}

	@Test
	public void afterThreeCorrectingChecksInARowTheGateGoesLiveAnyway()
	{
		while (gate.onTick(true) != Step.SNAPSHOT)
		{
		}
		for (int check = 1; check <= 3; check++)
		{
			Step step;
			do
			{
				step = gate.onTick(true);
			}
			while (step == Step.LIVE);
			assertEquals(Step.VERIFY, step);
			boolean live = gate.checked(1);
			assertEquals("check " + check, check == 3, live);
			assertEquals(check == 3, gate.isVerified());
		}
		for (int i = 0; i < 20; i++)
		{
			assertEquals(Step.LIVE, gate.onTick(true));
		}
	}

	@Test
	public void theCapCountsOnlyChecksInARowAfterAReset()
	{
		while (gate.onTick(true) != Step.SNAPSHOT)
		{
		}
		gate.checked(1);
		gate.checked(1);
		gate.reset();
		while (gate.onTick(true) != Step.SNAPSHOT)
		{
		}
		assertFalse(gate.checked(1));
		assertFalse(gate.checked(1));
		assertTrue(gate.checked(1));
	}

	@Test
	public void resetStartsOver()
	{
		while (gate.onTick(true) != Step.SNAPSHOT)
		{
		}
		gate.reset();
		assertFalse(gate.hasSnapshot());
		assertEquals(Step.WAIT, gate.onTick(true));
	}
}
