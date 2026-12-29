package com.osrsplan.sync;

import java.net.URI;
import java.util.List;
import java.util.Set;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import org.junit.Test;
import static com.osrsplan.sync.PairingCoordinator.Status.*;
import static org.junit.Assert.*;

public class PairingTest extends Fixture
{
	@Test
	public void nothingBeforeConnect()
	{
		OsrsplanSyncConfig defaults = new OsrsplanSyncConfig()
		{
		};
		assertFalse(defaults.enableGeSync());
		assertFalse(defaults.enableProgressSync());
		sync.configure(defaults, true);
		sync.connect();
		sync.contextChanged();
		select(true, false);
		sync.contextChanged();
		sync.openBrowser();
		sync.openExchange();
		assertTrue(sync.capture(Scope.GE).isEmpty());
		advance(1_000_000);
		assertEquals(0, reads);
		assertTrue(calls.isEmpty());
		assertTrue(links.isEmpty());
		sync.connect();
		assertEquals(1, calls.size());
		assertEquals(CLIENT + "&scope=ge%3Awrite&consent_version=offers-xp24-v2", last().body);
	}

	@Test
	public void exactFormsAndOneChallenge()
	{
		start();
		assertEquals(CLIENT + "&scope=ge%3Awrite%20progress%3Awrite&consent_version=offers-xp24-v2", last().body);
		assertEquals("/api/oauth/device/code", last().request.url().encodedPath());
		assertEquals(List.of(LINK), links);
		assertEquals("ABCD-EFGH", sync.view().code);
		assertEquals(LINK, sync.view().uri);
		assertEquals(600, sync.view().seconds);
		sync.connect();
		sync.openBrowser();
		assertEquals(List.of(LINK, LINK), links);
		assertTrue(sync.capture(Scope.PROGRESS).isEmpty());
		advance(4999);
		assertEquals(1, calls.size());
		advance(1);
		assertEquals("/api/oauth/token", last().request.url().encodedPath());
		assertEquals(CLIENT + "&grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code&device_code=" + DEVICE, last().body);
		advance(50000);
		assertEquals(2, calls.size());
	}

	@Test
	public void loopbackOnly()
	{
		assertEquals("https://osrsplan.com", ApiOrigin.PRODUCTION.base);
		assertEquals("https://127.0.0.1:9000", ApiOrigin.forLocalTest(URI.create("https://127.0.0.1:9000")).base);
		for (String uri : List.of("http://localhost:80", "https://localhost", "https://localhost:0", "https://localhost:65536",
			"https://user@localhost:443", "https://osrsplan.com:8443", "https://127.0.0.2:81", BASE + "/", BASE + "?x", BASE + "#"))
		{
			try
			{
				ApiOrigin.forLocalTest(URI.create(uri));
				fail(uri);
			}
			catch (IllegalArgumentException expected)
			{
			}
		}
	}

	private static void invalid(String payload)
	{
		Fixture f = new Fixture();
		f.select(false, true);
		f.sync.connect();
		f.last().respond(200, payload);
		assertTrue(f.links.isEmpty());
		assertNull(f.sync.view().uri);
		assertNull(f.sync.view().code);
		assertEquals(DISCONNECTED, f.sync.view().status);
		f.advance(610_000);
		assertEquals(1, f.calls.size());
	}

	@Test
	public void rejectsUntrustedLinks()
	{
		for (String value : List.of(LINK.replace("localhost", "localhost.invalid"), LINK.replace("https:", "http:"),
			LINK.replace("8443", "8444"), LINK.replace("localhost", "user@localhost"), LINK.replace("#", "/#"),
			LINK.replace("#", "?foo#"), LINK.replace("runelite", "%72unelite"), LINK.replace("ABCD", "DCBA"), LINK + "#more",
			LINK.replace(BASE, "https://osrsplan.com"), LINK.replace("localhost", "127.0.0.1")))
		{
			invalid(CHALLENGE.replace(LINK, value));
		}
		invalid(CHALLENGE.replace(BASE + "/connect\"", BASE + "/connect/\""));
		invalid(CHALLENGE.replace(BASE, "https://osrsplan.com"));
		invalid(CHALLENGE.replace("ABCD", "IO01"));
		invalid(CHALLENGE.replace("ABCD", "abcd"));
		invalid(CHALLENGE.replace("600", "601"));
		invalid(CHALLENGE.replace(":5}", ":4}"));
		invalid(CHALLENGE.replace(":5}", ":\"5\"}"));
		invalid(CHALLENGE.replace("{", "{\"user_code\":\"X\","));
		invalid(CHALLENGE.replace(DEVICE, "short"));
	}

	private void next(int seconds)
	{
		int count = calls.size();
		advance(seconds * 1000L - 1);
		assertEquals(count, calls.size());
		advance(1);
		assertEquals(count + 1, calls.size());
	}

	@Test
	public void slowDownAndTimeoutBackoff()
	{
		start();
		next(5);
		last().respond(400, PENDING);
		next(5);
		last().respond(400, "{\"error\":\"slow_down\"}");
		next(10);
		last().respond(400, "{\"error\":\"slow_down\",\"interval\":20}");
		next(20);
		last().respond(400, PENDING);
		next(20);
		last().respond(0, "");
		next(40);
		last().respond(0, "");
		next(80);
		last().callback.accept(new Reply(429, "", "90"));
		next(90);
		last().callback.accept(new Reply(503, "", "1"));
		next(20);
		last().respond(503, "");
		next(40);
		last().callback.accept(new Reply(503, "", "5000"));
		int before = calls.size();
		advance(600_000 - time - 1);
		assertEquals(WAITING, sync.view().status);
		advance(1);
		assertEquals(DISCONNECTED, sync.view().status);
		assertEquals(before, calls.size());
	}

	@Test
	public void deadlineStartsWithRequestAndFencesLateApproval()
	{
		select(false, true);
		sync.connect();
		advance(10_000);
		last().respond(200, CHALLENGE);
		assertEquals(590, sync.view().seconds);
		next(5);
		Pending poll = last();
		advance(585_000);
		assertTrue(poll.cancelled);
		poll.respond(200, token("A", "R", "progress:write"));
		assertEquals(DISCONNECTED, sync.view().status);
		assertTrue(tasks.isEmpty());
	}

	@Test
	public void terminalErrorsNeverRestart()
	{
		for (String error : List.of("access_denied", "expired_token", "invalid_grant", "invalid_client", "invalid_scope", "other"))
		{
			Fixture f = new Fixture();
			f.start();
			f.advance(5000);
			f.last().respond(400, "{\"error\":\"" + error + "\"}");
			assertEquals(DISCONNECTED, f.sync.view().status);
			assertNull(f.sync.view().code);
			f.advance(900_000);
			assertEquals(2, f.calls.size());
		}
	}

	@Test
	public void cancelFencesLateCallbacksAcrossReconnect()
	{
		start();
		next(5);
		Pending poll = last();
		sync.disconnect();
		assertTrue(poll.cancelled);
		assertEquals("/api/oauth/revoke", last().request.url().encodedPath());
		assertEquals(CLIENT + "&device_code=" + DEVICE, last().body);
		Pending cancel = last();
		sync.connect();
		poll.respond(200, token("A", "R", "ge:write"));
		cancel.respond(0, "");
		assertEquals(STARTING, sync.view().status);
		assertEquals("", sync.view().note);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		sync.close();
		last().respond(200, CHALLENGE);
		assertEquals(1, links.size());
		assertTrue(tasks.isEmpty());
	}

	@Test
	public void contextChangesCancelChallenges()
	{
		for (CharacterBindingGuard changed : List.of(new CharacterBindingGuard(GameState.HOPPING, HASH, Set.of()),
			new CharacterBindingGuard(GameState.LOGIN_SCREEN, HASH, Set.of()), new CharacterBindingGuard(GameState.LOGGED_IN, HASH + 1, Set.of()),
			new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.HARDCORE_MAIN))))
		{
			Fixture f = new Fixture();
			f.start();
			f.advance(5000);
			Pending late = f.last();
			f.local = changed;
			f.sync.contextChanged();
			assertEquals(CLIENT + "&device_code=" + DEVICE, f.last().body);
			late.respond(200, token("A", "R", "ge:write"));
			assertEquals(DISCONNECTED, f.sync.view().status);
			assertEquals(1, f.invalid.size());
		}
	}

	private static final String LINK_KEY = OsrsplanSyncConfig.LINK;
	private static final CharacterBindingGuard LOGGED_OUT = new CharacterBindingGuard(GameState.LOGIN_SCREEN, -1L, Set.of());

	private void refresh()
	{
		swing(link::refresh);
	}

	@Test
	public void tickOpensPanelTurnsBothOnAndConnects()
	{
		click(LINK_KEY, true);
		assertEquals(1, opened);
		assertTrue(settings.enableGeSync() && settings.enableProgressSync());
		assertEquals(1, calls.size());
		assertTrue(last().body.contains("&scope=ge%3Awrite%20progress%3Awrite&"));
		last().respond(200, CHALLENGE);
		assertEquals(List.of(LINK), links);
		assertTrue(on(LINK_KEY));
		refresh();
		assertTrue(on(LINK_KEY));
		assertEquals(2, writes);
	}

	@Test
	public void tickAsksOnlyForTheOptionAlreadyOn()
	{
		for (String key : List.of(OsrsplanSyncConfig.GE, OsrsplanSyncConfig.PROGRESS))
		{
			Fixture f = new Fixture();
			f.click(key, true);
			assertEquals(1, f.opened);
			assertTrue(f.calls.isEmpty());
			f.click(LINK_KEY, true);
			assertEquals(2, f.opened);
			assertEquals(0, f.writes);
			assertTrue(f.last().body.contains("&scope=" + (key.equals(OsrsplanSyncConfig.GE) ? "ge" : "progress") + "%3Awrite&"));
		}
	}

	@Test
	public void optionOpensThePanelOnlyWhenTurnedOnWithoutALink()
	{
		click(OsrsplanSyncConfig.GE, true);
		click(OsrsplanSyncConfig.GE, false);
		assertEquals(1, opened);
		click(OsrsplanSyncConfig.GE, true);
		click(LINK_KEY, true);
		last().respond(200, CHALLENGE);
		advance(5000);
		last().respond(200, token("A", "R", "ge:write"));
		assertEquals(3, opened);
		click(OsrsplanSyncConfig.PROGRESS, true);
		assertEquals(3, opened);
		assertEquals(CONNECTED, sync.view().status);
	}

	@Test
	public void tickBeforeLoginStartsOnceInGame()
	{
		CharacterBindingGuard inGame = local;
		local = LOGGED_OUT;
		click(LINK_KEY, true);
		assertEquals(1, opened);
		assertTrue(link.waiting());
		assertTrue(calls.isEmpty());
		refresh();
		assertTrue(on(LINK_KEY));
		for (CharacterBindingGuard early : List.of(new CharacterBindingGuard(GameState.LOADING, HASH, Set.of()),
			new CharacterBindingGuard(GameState.LOGGED_IN, -1L, Set.of()), new CharacterBindingGuard(GameState.LOGGING_IN, HASH, Set.of())))
		{
			local = early;
			link.startWhenInGame();
			assertTrue(calls.isEmpty());
		}
		local = inGame;
		link.startWhenInGame();
		link.startWhenInGame();
		assertEquals(1, calls.size());
		assertFalse(link.waiting());
		last().respond(200, CHALLENGE);
		assertEquals(1, links.size());
	}

	@Test
	public void waitingForLoginEndsWithTheTickCancelOrOptions()
	{
		for (int way = 0; way < 3; way++)
		{
			Fixture f = new Fixture();
			CharacterBindingGuard inGame = f.local;
			f.local = LOGGED_OUT;
			f.click(LINK_KEY, true);
			if (way == 0)
			{
				f.click(LINK_KEY, false);
			}
			else if (way == 1)
			{
				swing(f.link::disconnect);
			}
			else
			{
				f.click(OsrsplanSyncConfig.GE, false);
				f.click(OsrsplanSyncConfig.PROGRESS, false);
				swing(f.link::refresh);
			}
			assertFalse(f.on(LINK_KEY));
			f.local = inGame;
			f.link.startWhenInGame();
			assertTrue(f.calls.isEmpty());
		}
	}

	@Test
	public void untickingDisconnectsOnce()
	{
		click(LINK_KEY, true);
		last().respond(200, CHALLENGE);
		advance(5000);
		last().respond(200, token("A", "R", "ge:write progress:write"));
		int before = writes;
		click(LINK_KEY, false);
		assertEquals(DISCONNECTED, sync.view().status);
		assertEquals(CLIENT + "&token=" + "R".repeat(43), last().body);
		assertEquals(3, calls.size());
		assertEquals(1, disconnected);
		refresh();
		assertEquals(before, writes);
		assertEquals(3, calls.size());
	}

	private Fixture ticked(String reply, int status)
	{
		Fixture f = new Fixture();
		f.click(LINK_KEY, true);
		f.last().respond(200, CHALLENGE);
		if (reply != null)
		{
			f.advance(5000);
			f.last().respond(status, reply);
		}
		assertTrue(f.on(LINK_KEY));
		return f;
	}

	private static void assertTickCleared(Fixture f)
	{
		int calls = f.calls.size(), opened = f.opened, links = f.links.size();
		swing(f.link::refresh);
		assertFalse(f.on(LINK_KEY));
		assertEquals(DISCONNECTED, f.sync.view().status);
		assertEquals(calls, f.calls.size());
		assertEquals(opened, f.opened);
		assertEquals(links, f.links.size());
	}

	@Test
	public void tickGoesOffWhenTheLinkEnds()
	{
		assertTickCleared(ticked("{\"error\":\"access_denied\"}", 400));
		assertTickCleared(ticked("{\"error\":\"expired_token\"}", 400));
		Fixture expired = ticked(PENDING, 400);
		expired.advance(600_000);
		assertTickCleared(expired);
		Fixture cancelled = ticked(null, 0);
		swing(cancelled.link::disconnect);
		assertTickCleared(cancelled);
		String linked = token("A", "R", "ge:write progress:write");
		Fixture disconnect = ticked(linked, 200);
		swing(disconnect.link::disconnect);
		assertTickCleared(disconnect);
		Fixture revoked = ticked(linked, 200);
		revoked.sync.post(revoked.sync.capture(Scope.GE).orElseThrow(), Scope.GE, "{}", (status, body) -> fail());
		revoked.last().respond(401, "");
		revoked.last().respond(400, "{\"error\":\"invalid_grant\"}");
		assertTickCleared(revoked);
		Fixture optionsOff = ticked(linked, 200);
		optionsOff.click(OsrsplanSyncConfig.GE, false);
		optionsOff.click(OsrsplanSyncConfig.PROGRESS, false);
		assertTickCleared(optionsOff);
		Fixture closed = ticked(null, 0);
		swing(closed.link::close);
		assertTickCleared(closed);
	}

	@Test
	public void pausedLinkKeepsTheTick()
	{
		Fixture f = ticked(token("A", "R", "ge:write progress:write"), 200);
		f.sync.pause();
		swing(f.link::refresh);
		assertTrue(f.on(LINK_KEY));
		f.local = LOGGED_OUT;
		f.sync.contextChanged();
		swing(f.link::refresh);
		assertTrue(f.on(LINK_KEY));
	}

	@Test
	public void savedTickNeverStartsAnything()
	{
		for (boolean options : new boolean[]{false, true})
		{
			Fixture start = new Fixture();
			start.saved.put(LINK_KEY, "true");
			start.select(options, options);
			swing(start.link::refresh);
			assertFalse(start.on(LINK_KEY));
			start.link.startWhenInGame();
			assertTrue(start.calls.isEmpty() && start.links.isEmpty());
			assertEquals(0, start.opened);
			// RuneLite applies another profile's values away from the Swing thread.
			start.store(OsrsplanSyncConfig.PROGRESS, true);
			start.store(LINK_KEY, true);
			start.link.startWhenInGame();
			assertTrue(start.calls.isEmpty() && start.links.isEmpty());
			assertEquals(0, start.opened);
			swing(start.link::refresh);
			assertFalse(start.on(LINK_KEY));
		}
		// Nor does a tick that is off in another profile end a link.
		Fixture linked = ticked(token("A", "R", "ge:write progress:write"), 200);
		linked.store(LINK_KEY, false);
		swing(linked.link::refresh);
		assertTrue(linked.on(LINK_KEY));
		assertEquals(CONNECTED, linked.sync.view().status);
	}

	@Test
	public void unsupportedWorldEndsTheTickWithAReason()
	{
		local = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.SEASONAL));
		click(LINK_KEY, true);
		assertTrue(calls.isEmpty());
		assertFalse(on(LINK_KEY));
		assertTrue(sync.view().note.contains("supported world"));
	}
}
