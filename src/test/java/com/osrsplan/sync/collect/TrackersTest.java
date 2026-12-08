package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.osrsplan.sync.collect.SessionTracker.Transition;
import com.osrsplan.sync.event.StatRow;
import java.util.Arrays;
import net.runelite.api.GameState;
import org.junit.Test;

public class TrackersTest
{
	@Test
	public void regionLoadsAndLostConnectionsAreNotLogouts()
	{
		SessionTracker s = new SessionTracker();
		assertEquals(Transition.NONE, s.onState(GameState.LOGIN_SCREEN));
		assertEquals(Transition.NONE, s.onState(GameState.LOGGING_IN));
		assertEquals(Transition.NONE, s.onState(GameState.LOADING));
		assertEquals(Transition.LOGIN, s.onState(GameState.LOGGED_IN));
		assertEquals(Transition.NONE, s.onState(GameState.LOADING));
		assertEquals(Transition.NONE, s.onState(GameState.LOGGED_IN));
		assertEquals(Transition.NONE, s.onState(GameState.CONNECTION_LOST));
		assertEquals(Transition.NONE, s.onState(GameState.LOGGED_IN));
		assertEquals(Transition.LOGOUT, s.onState(GameState.LOGIN_SCREEN));
		assertEquals(Transition.NONE, s.onState(GameState.LOGIN_SCREEN));
	}

	@Test
	public void aHopIsNotALogin()
	{
		SessionTracker s = new SessionTracker();
		s.onState(GameState.LOGGED_IN);
		assertEquals(Transition.HOP_START, s.onState(GameState.HOPPING));
		assertEquals(Transition.NONE, s.onState(GameState.LOADING));
		assertEquals(Transition.HOP_END, s.onState(GameState.LOGGED_IN));
		assertEquals(Transition.NONE, s.onState(GameState.LOGGED_IN));
	}

	@Test
	public void idleIsFiveMinutesOfClientTicksWithoutMouseOrKeyboard()
	{
		IdleTracker idle = new IdleTracker();
		assertEquals(15_000, IdleTracker.IDLE_CLIENT_TICKS);
		assertEquals(IdleTracker.Change.NONE, idle.update(14_999, 20_000));
		assertEquals("keyboard use keeps it active", IdleTracker.Change.NONE, idle.update(20_000, 10));
		assertEquals(IdleTracker.Change.IDLE, idle.update(15_000, 15_000));
		assertEquals(IdleTracker.Change.NONE, idle.update(16_000, 16_000));
		assertEquals(IdleTracker.Change.ACTIVE, idle.update(0, 16_000));
		assertEquals(IdleTracker.Change.NONE, idle.update(1, 1));
	}

	@Test
	public void loginBurstRepeatingTheSnapshotIsNotAChange()
	{
		StatTracker t = new StatTracker();
		assertNull("nothing counts before the snapshot", t.apply(new StatRow("ATTACK", 100, 2, 2)));

		t.snapshot(Arrays.asList(new StatRow("ATTACK", 1000, 9, 9), new StatRow("HITPOINTS", 1154, 10, 10)));
		assertNull(t.apply(new StatRow("ATTACK", 1000, 9, 9)));
		assertNull(t.apply(new StatRow("HITPOINTS", 1154, 10, 10)));

		StatTracker.Change gain = t.apply(new StatRow("ATTACK", 1040, 9, 9));
		assertNotNull(gain);
		assertEquals(40, gain.getXpGain());
		assertNull("the same values twice is one change", t.apply(new StatRow("ATTACK", 1040, 9, 9)));

		StatTracker.Change boost = t.apply(new StatRow("HITPOINTS", 1154, 10, 9));
		assertNotNull("a boosted level change counts", boost);
		assertEquals(0, boost.getXpGain());
	}

	@Test
	public void changesAreGroupedPerTickInOrder()
	{
		TickGroup<String> g = new TickGroup<>();
		assertNull(g.add("a", 5, 100L));
		assertNull(g.add("b", 5, 110L));
		TickGroup.Group<String> done = g.add("c", 6, 700L);
		assertEquals(5, done.getTick());
		assertEquals(100L, done.getTime());
		assertEquals(Arrays.asList("a", "b"), done.getItems());

		TickGroup.Group<String> rest = g.drain();
		assertEquals(6, rest.getTick());
		assertEquals(Arrays.asList("c"), rest.getItems());
		assertNull(g.drain());
	}
}
