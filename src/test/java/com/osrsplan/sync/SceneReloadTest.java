package com.osrsplan.sync;

import java.util.List;
import java.util.Set;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import org.junit.Test;
import static com.osrsplan.sync.PairingCoordinator.Status.*;
import static org.junit.Assert.*;

public class SceneReloadTest extends Fixture
{
	private static CharacterBindingGuard loading(long hash, WorldType... types)
	{
		return new CharacterBindingGuard(GameState.LOADING, hash, Set.of(types));
	}

	@Test
	public void connectedReloadRetainsSessionAndPendingWorkWithoutSampling()
	{
		paired("ge:write progress:write");
		CharacterBindingGuard stable = local;
		SyncSessionState before = sync.capture(Scope.GE).orElseThrow();
		sync.post(before, Scope.GE, "{}", (status, body) -> assertEquals(200, status.intValue()));
		Pending pending = last();
		local = loading(HASH);
		sync.contextChanged();
		assertEquals(CONNECTED, sync.view().status);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		assertTrue(sync.capture(Scope.PROGRESS).isEmpty());
		assertFalse(pending.cancelled);
		local = stable;
		sync.contextChanged();
		assertSame(before, sync.capture(Scope.GE).orElseThrow());
		assertEquals(CONNECTED, sync.view().status);
		assertTrue(invalid.isEmpty());
		assertEquals(0, disconnected);
		assertEquals(3, calls.size());
		pending.respond(200, "{}");
	}

	@Test
	public void waitingReloadKeepsOriginalCodeDeadlineAndPollLoop()
	{
		start();
		CharacterBindingGuard stable = local;
		local = loading(HASH);
		sync.contextChanged();
		assertEquals(WAITING, sync.view().status);
		advance(5000);
		assertEquals("/api/oauth/token", last().request.url().encodedPath());
		last().respond(400, PENDING);
		local = stable;
		sync.contextChanged();
		assertEquals(WAITING, sync.view().status);
		assertEquals("ABCD-EFGH", sync.view().code);
		assertEquals(595, sync.view().seconds);
		assertEquals(2, calls.size());
		assertTrue(invalid.isEmpty());
		assertEquals(0, disconnected);
		advance(5000);
		last().respond(200, token("A", "R", "progress:write"));
		assertEquals(CONNECTED, sync.view().status);
	}

	@Test
	public void reloadCannotStartPairing()
	{
		local = loading(HASH);
		select(true, false);
		sync.connect();
		assertTrue(calls.isEmpty());
		assertTrue(tasks.isEmpty());
		assertEquals(DISCONNECTED, sync.view().status);
	}

	private static void invalidatesBoth(CharacterBindingGuard changed, Reason reason)
	{
		Fixture active = new Fixture();
		active.paired("ge:write");
		active.local = changed;
		active.sync.contextChanged();
		assertEquals(changed.ready() ? IDLE : AWAY, active.sync.view().status);
		assertTrue(active.sync.capture(Scope.GE).isEmpty());
		assertEquals(List.of(reason), active.invalid);
		Fixture waiting = new Fixture();
		waiting.start();
		waiting.local = changed;
		waiting.sync.contextChanged();
		assertEquals(DISCONNECTED, waiting.sync.view().status);
		assertEquals(List.of(reason), waiting.invalid);
		assertEquals("/api/oauth/revoke", waiting.last().request.url().encodedPath());
		assertEquals(CLIENT + "&device_code=" + DEVICE, waiting.last().body);
		assertTrue(waiting.tasks.isEmpty());
	}

	@Test
	public void reloadCannotMaskLostIdentityOrMarketChange()
	{
		invalidatesBoth(loading(-1L), Reason.UNKNOWN);
		invalidatesBoth(loading(HASH + 1), Reason.CHARACTER);
		invalidatesBoth(loading(HASH, WorldType.HARDCORE_MAIN), Reason.ECONOMY);
		invalidatesBoth(loading(HASH, WorldType.SEASONAL), Reason.ECONOMY);
	}

	@Test
	public void allOtherUnstableStatesStillInvalidate()
	{
		for (GameState state : GameState.values())
		{
			if (state == GameState.LOGGED_IN || state == GameState.LOADING)
			{
				continue;
			}
			Reason reason = state == GameState.LOGIN_SCREEN ? Reason.LOGOUT : state == GameState.HOPPING ? Reason.HOP : Reason.UNKNOWN;
			invalidatesBoth(new CharacterBindingGuard(state, HASH, Set.of()), reason);
		}
	}

	@Test
	public void wrongMarketRevokesUnusedGrantWithoutBinding()
	{
		start();
		advance(5000);
		last().respond(200, token("A", "R", "ge:write").replace("main", "hardcore"));
		assertEquals(DISCONNECTED, sync.view().status);
		assertTrue(sync.view().approved.isEmpty());
		assertNull(sync.view().market);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		assertTrue(tasks.isEmpty());
		assertEquals("/api/oauth/revoke", last().request.url().encodedPath());
		assertEquals(CLIENT + "&token=" + "R".repeat(43), last().body);
		last().respond(0, "");
		sync.disconnect();
		advance(900_000);
		assertEquals(3, calls.size());
	}

	@Test
	public void wrongMarketDoesNotForwardMalformedRefreshProof()
	{
		start();
		advance(5000);
		last().respond(200, token("A", "!", "ge:write").replace("main", "hardcore"));
		assertEquals(DISCONNECTED, sync.view().status);
		assertEquals(2, calls.size());
	}
}
