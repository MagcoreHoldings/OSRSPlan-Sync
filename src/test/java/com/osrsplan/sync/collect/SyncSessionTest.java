package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.batch.ClosedBatch;
import com.osrsplan.sync.collectors.PosCollector;
import com.osrsplan.sync.collectors.SessionCollector;
import com.osrsplan.sync.collectors.VarsCollector;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.GameState;
import net.runelite.api.events.VarbitChanged;
import org.junit.Test;

public class SyncSessionTest
{
	private final Harness h = new Harness().with(SessionCollector::new, PosCollector::new, VarsCollector::new);

	private static List<String> states(List<JsonObject> events)
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : events)
		{
			if ("session".equals(e.get("k").getAsString()))
			{
				out.add(e.get("state").getAsString() + "@" + (e.has("world") ? e.get("world").getAsInt() : 0));
			}
		}
		return out;
	}

	private ClosedBatch lastClosed()
	{
		return h.closed.get(h.closed.size() - 1);
	}

	@Test
	public void loginIsSentOnTheFirstTickWithTheWorld()
	{
		h.login();
		assertTrue(h.closed.isEmpty());
		h.tick();
		assertEquals(Harness.list("login@302"), states(h.events()));
	}

	@Test
	public void loginWaitsForAValidAccountHash()
	{
		h.game.accountHash = -1;
		h.login();
		h.ticks(4);
		assertTrue("nothing is collected without an account", h.events().isEmpty());

		h.game.accountHash = 99;
		h.tick();
		assertEquals(Harness.list("login@302"), states(h.events()));
		assertEquals("99", lastClosed().getIdentity().getAccount());
	}

	@Test
	public void logoutIsSentUnderTheLastAccountAfterTheHashIsGone()
	{
		h.login();
		h.ticks(2);
		h.game.accountHash = -1;
		h.session.onGameState(GameState.LOGIN_SCREEN);

		ClosedBatch batch = lastClosed();
		assertEquals("8402115936220170631", batch.getIdentity().getAccount());
		List<String> s = states(batch.getEvents());
		assertEquals("logout@302", s.get(s.size() - 1));
	}

	@Test
	public void shutdownWhileLoggedInIsSentAndClosesTheBatch()
	{
		h.login();
		h.tick();
		h.session.shutdown();

		ClosedBatch batch = lastClosed();
		assertEquals(Harness.list("login@302", "shutdown@302"), states(batch.getEvents()));
	}

	@Test
	public void shutdownAfterTheHashIsGoneStillReachesTheAccount()
	{
		h.login();
		h.tick();
		h.game.accountHash = -1;
		h.session.onIdentityChanged();
		h.session.shutdown();

		assertEquals("8402115936220170631", lastClosed().getIdentity().getAccount());
		assertEquals(Harness.list("login@302", "shutdown@302"), states(h.events()));
	}

	@Test
	public void nothingIsSentWhileLoggedOut()
	{
		h.login();
		h.tick();
		h.session.onGameState(GameState.LOGIN_SCREEN);
		int before = h.events().size();
		h.ticks(10);
		h.session.shutdown();
		assertEquals(before, h.events().size());
		assertFalse(states(h.events()).contains("shutdown@302"));
	}

	@Test
	public void aRegionLoadIsNotALogout()
	{
		h.login();
		h.tick();
		h.session.onGameState(GameState.LOADING);
		h.session.onGameState(GameState.LOGGED_IN);
		h.tick();
		assertEquals(Harness.list("login@302"), states(h.events()));
	}

	@Test
	public void atAHopTheClosedBatchKeepsTheWorldItsEventsHappenedOn()
	{
		h.login();
		h.ticks(Harness.ticksToSnapshot() + 1);
		VarbitChanged v = new VarbitChanged();
		v.setVarpId(5);
		v.setVarbitId(-1);
		v.setValue(8);
		h.game.varps[5] = 8;
		h.get(VarsCollector.class).onVarbitChanged(v);

		h.game.world = 330;
		h.game.worldTypes.clear();
		h.session.onIdentityChanged();
		h.session.onGameState(GameState.HOPPING);
		h.game.tile = new Tile(3000, 3000, 0, false);
		h.session.onGameState(GameState.LOGGED_IN);
		h.tick();
		h.batcher.close();

		assertEquals(2, h.closed.size());
		ClosedBatch old = h.closed.get(0);
		assertEquals(302, old.getIdentity().getWorld());
		assertEquals(Harness.list("MEMBERS"), old.getIdentity().getWorldTypes());
		assertEquals(Harness.list("login@302"), states(old.getEvents()));
		JsonObject lastOld = old.getEvents().get(old.getEvents().size() - 1);
		assertEquals("the tick's held changes went to the old world", "vars", lastOld.get("k").getAsString());
		assertEquals("[[5,8]]", lastOld.get("varp").toString());

		ClosedBatch hop = h.closed.get(1);
		assertEquals(330, hop.getIdentity().getWorld());
		assertEquals(Harness.list("hop@330"), states(hop.getEvents()));
	}

	@Test
	public void aFailingCollectorDoesNotStopTheOthers()
	{
		Harness broken = new Harness().with(c -> new Collector()
		{
			@Override
			public void onTick()
			{
				throw new IllegalStateException("boom");
			}
		}, SessionCollector::new);
		broken.login();
		broken.ticks(3);
		assertEquals(Harness.list("login@302"), states(broken.events()));
	}
}
