package com.osrsplan.sync;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import org.junit.Test;
import static com.osrsplan.sync.PairingCoordinator.Status.*;
import static org.junit.Assert.*;

public class SessionTest extends Fixture
{
	private static final String BOTH = "ge:write progress:write";
	private final List<Integer> replies = new ArrayList<>();

	private void post(Scope scope)
	{
		sync.post(sync.capture(scope).orElseThrow(), scope, "{}", (code, text) -> replies.add(code));
	}

	@Test
	public void serializedRotationAndServerNarrowing()
	{
		paired(BOTH);
		post(Scope.GE);
		Pending ge = last();
		assertEquals("/api/ge/sync", ge.request.url().encodedPath());
		post(Scope.PROGRESS);
		Pending progress = last();
		assertEquals("/api/progress/sync", progress.request.url().encodedPath());
		assertEquals("Bearer " + "A".repeat(43), progress.request.header("Authorization"));
		CompletableFuture.allOf(CompletableFuture.runAsync(() -> ge.respond(401, "")),
			CompletableFuture.runAsync(() -> progress.respond(401, ""))).join();
		assertEquals(5, calls.size());
		String second = next(last());
		last().respond(200, renewed("R".repeat(43), "B", "progress:write"));
		assertEquals(List.of(Set.of(Scope.PROGRESS)), narrowed);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		assertEquals(6, calls.size());
		assertEquals("Bearer " + "B".repeat(43), last().request.header("Authorization"));
		last().respond(200, "{}");
		assertEquals(List.of(200), replies);
		advance(840_000);
		last().respond(200, renewed(second, "C", BOTH));
		assertTrue("an answer that allows more than before counts for nothing", sync.capture(Scope.GE).isEmpty());
		assertEquals(Set.of(Scope.PROGRESS), sync.view().approved);
		advance(5000);
		last().respond(200, renewed(second, "D", "progress:write"));
		assertEquals("", sync.view().note);
		assertEquals(CONNECTED, sync.view().status);
	}

	@Test
	public void lateUnauthorizedDoesNotRotateNewTokenAgain()
	{
		paired(BOTH);
		post(Scope.GE);
		Pending first = last();
		post(Scope.PROGRESS);
		Pending second = last();
		first.respond(401, "");
		last().respond(200, renewed("B", BOTH));
		second.respond(401, "");
		assertEquals(7, calls.size());
		assertEquals("Bearer " + "B".repeat(43), last().request.header("Authorization"));
		last().respond(401, "");
		assertEquals("the collector hears of it, the link stays", List.of(401), replies);
		assertEquals(CONNECTED, sync.view().status);
	}

	@Test
	public void localNarrowingIsImmediateAndNeverReversibleByToggle()
	{
		paired(BOTH);
		post(Scope.GE);
		Pending old = last();
		select(false, true);
		assertTrue(old.cancelled);
		assertEquals(List.of(Set.of(Scope.PROGRESS)), narrowed);
		assertTrue(last().body.endsWith("&scope=progress%3Awrite"));
		select(true, true);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		post(Scope.PROGRESS);
		assertEquals(4, calls.size());
		String second = next(last());
		last().respond(200, renewed("B", "progress:write"));
		assertEquals("/api/progress/sync", last().request.url().encodedPath());
		assertEquals(5, calls.size());
		old.respond(200, "{}");
		assertTrue(replies.isEmpty());
		select(false, false);
		assertEquals(DISCONNECTED, sync.view().status);
		assertEquals(CLIENT + "&token=" + second, last().body);
	}

	@Test
	public void onlyTheSitesOwnWordEndsALink()
	{
		for (int status : new int[]{400, 401, 403, 0, 503, 200})
		{
			Fixture f = new Fixture();
			f.paired(BOTH);
			f.advance(840_000);
			List<Integer> sent = new ArrayList<>();
			f.sync.post(f.sync.capture(Scope.GE).orElseThrow(), Scope.GE, "{}", (s, body) -> sent.add(s));
			String asked = f.last().body;
			f.last().respond(status, status == 400 ? "{\"error\":\"invalid_request\"}" : "{\"error\":\"invalid_grant\"}");
			assertEquals(CONNECTED, f.sync.view().status);
			assertTrue(f.sync.view().note.contains("Trying again"));
			assertEquals(3, f.calls.size());
			f.advance(4999);
			assertEquals(3, f.calls.size());
			f.advance(1);
			assertEquals("the same question, word for word", asked, f.last().body);
			f.last().respond(503, "");
			f.advance(9999);
			assertEquals(4, f.calls.size());
			f.advance(1);
			assertEquals(asked, f.last().body);
			f.last().respond(200, f.renewed("B", BOTH));
			assertEquals("", f.sync.view().note);
			assertEquals("/api/ge/sync", f.last().request.url().encodedPath());
			f.last().respond(200, "{}");
			assertEquals(List.of(200), sent);
		}
	}

	@Test
	public void disconnectRevokesAndReportsOffline()
	{
		paired("progress:write");
		sync.openExchange();
		assertEquals(BASE + "/ge", links.get(1));
		advance(840_000);
		Pending refresh = last();
		sync.disconnect();
		assertTrue(refresh.cancelled);
		assertEquals(1, disconnected);
		assertTrue(sync.capture(Scope.PROGRESS).isEmpty());
		assertEquals("/api/oauth/revoke", last().request.url().encodedPath());
		assertEquals(CLIENT + "&token=" + "R".repeat(43), last().body);
		last().respond(0, "");
		refresh.respond(200, token("B", "S", "progress:write"));
		assertTrue(sync.view().note.contains("did not confirm"));
		assertTrue(files().isEmpty());
		assertEquals(DISCONNECTED, sync.view().status);
		assertTrue(tasks.isEmpty());
	}

	@Test
	public void refusesWrongMarketScopeConsentAndMalformedSecrets()
	{
		String valid = token("A", "R", "ge:write");
		for (String response : List.of(valid.replace("main", "hardcore"), valid.replace("xp24", "xp23"),
			valid.replace("900", "999"), valid.replace("ge:write", BOTH), valid.replace("R".repeat(43), "short"),
			valid.replace("R".repeat(43), "A".repeat(43))))
		{
			Fixture f = new Fixture();
			f.select(true, false);
			f.sync.connect();
			f.last().respond(200, CHALLENGE);
			f.advance(5000);
			f.last().respond(200, response);
			assertEquals(DISCONNECTED, f.sync.view().status);
			assertTrue(f.sync.capture(Scope.GE).isEmpty());
		}
	}

	@Test
	public void pauseCancelsUploadsAndRefreshAndInvalidatesOldBatches()
	{
		paired(BOTH);
		SyncSessionState old = sync.capture(Scope.GE).orElseThrow();
		post(Scope.GE);
		sync.pause();
		assertEquals(List.of(Reason.PAUSE), invalid);
		assertTrue(last().cancelled);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		advance(950_000);
		assertEquals(3, calls.size());
		sync.resume();
		assertEquals(4, calls.size());
		last().respond(200, renewed("B", BOTH));
		sync.post(old, Scope.GE, "{}", (s, body) -> fail());
		assertEquals(4, calls.size());
		post(Scope.GE);
		assertEquals(5, calls.size());
		sync.close();
		assertTrue(tasks.isEmpty());
		assertEquals(1, disconnected);
	}

	@Test
	public void invalidContextBlocksEachSendEvenBeforeTickAndGoesOnByItself()
	{
		paired(BOTH);
		CharacterBindingGuard original = local;
		String key = files().get(0);
		for (CharacterBindingGuard changed : List.of(new CharacterBindingGuard(GameState.LOGIN_SCREEN, HASH, Set.of()),
			new CharacterBindingGuard(GameState.HOPPING, HASH, Set.of()),
			new CharacterBindingGuard(GameState.LOGGED_IN, -1L, Set.of()), new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.DEADMAN))))
		{
			SyncSessionState before = sync.capture(Scope.GE).orElseThrow();
			local = changed;
			sync.post(before, Scope.GE, "{}", (status, body) -> fail());
			assertEquals(AWAY, sync.view().status);
			sync.resume();
			assertTrue(sync.capture(Scope.GE).isEmpty());
			local = original;
			sync.contextChanged();
			assertEquals(CONNECTED, sync.view().status);
			sync.post(before, Scope.GE, "{}", (status, body) -> fail());
			assertEquals(2, calls.size());
		}
		assertEquals(List.of(Reason.LOGOUT, Reason.HOP, Reason.UNKNOWN, Reason.ECONOMY), invalid);
		assertEquals(List.of(key), files());
	}

	@Test
	public void everyWorldFlagCombination()
	{
		WorldType[] all = WorldType.values();
		Set<WorldType> special = EnumSet.of(WorldType.PVP_ARENA, WorldType.QUEST_SPEEDRUNNING,
			WorldType.LAST_MAN_STANDING, WorldType.BETA_WORLD, WorldType.LEGACY_ONLY, WorldType.EOC_ONLY,
			WorldType.NOSAVE_MODE, WorldType.TOURNAMENT_WORLD, WorldType.FRESH_START_WORLD, WorldType.DEADMAN, WorldType.SEASONAL);
		for (int mask = 0; mask < (1 << all.length); mask++)
		{
			EnumSet<WorldType> types = EnumSet.noneOf(WorldType.class);
			for (int bit = 0; bit < all.length; bit++)
			{
				if ((mask & (1 << bit)) != 0)
				{
					types.add(all[bit]);
				}
			}
			String expected = types.stream().anyMatch(special::contains) ? null : types.contains(WorldType.HARDCORE_MAIN) ? "hardcore" : "main";
			assertEquals(expected, new CharacterBindingGuard(GameState.LOGGED_IN, HASH, types).market);
		}
	}

	@Test
	public void hardcoreRequiresMatchingGrant()
	{
		local = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.MEMBERS, WorldType.HARDCORE_MAIN));
		start();
		advance(5000);
		last().respond(200, token("A", "R", BOTH).replace("main", "hardcore"));
		assertEquals("hardcore", sync.capture(Scope.GE).orElseThrow().market);
		local = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.MEMBERS));
		assertTrue(sync.capture(Scope.PROGRESS).isEmpty());
		sync.contextChanged();
		assertEquals(IDLE, sync.view().status);
		assertTrue(sync.capture(Scope.PROGRESS).isEmpty());
	}
}
