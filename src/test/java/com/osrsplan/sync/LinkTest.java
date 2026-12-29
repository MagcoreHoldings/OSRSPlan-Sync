package com.osrsplan.sync;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import net.runelite.client.util.Filepath;
import org.junit.Test;
import static com.osrsplan.sync.PairingCoordinator.Status.*;
import static org.junit.Assert.*;
import static org.junit.Assume.*;

/** A link lasts until somebody ends it. */
public class LinkTest extends Fixture
{
	private static final String BOTH = "ge:write progress:write";
	private static final String FIRST = "R".repeat(43);
	private static final CharacterBindingGuard LOGIN_SCREEN = new CharacterBindingGuard(GameState.LOGIN_SCREEN, -1L, Set.of());
	private static final CharacterBindingGuard OTHER = new CharacterBindingGuard(GameState.LOGGED_IN, HASH + 1, Set.of());
	private static final CharacterBindingGuard HARDCORE = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.HARDCORE_MAIN));
	private static final String ENDED = "{\"error\":\"invalid_grant\"}";

	/** What one file holds once a renewal is through. */
	private static String settled(String key)
	{
		return "{\"version\":\"1\",\"key\":\"" + key + "\"}";
	}

	private static String asked(String key, String next)
	{
		return "{\"version\":\"1\",\"key\":\"" + key + "\",\"next\":\"" + next + "\"}";
	}

	private static void holds(Fixture f, String... contents)
	{
		List<String> files = f.files();
		assertEquals(files.toString(), contents.length, files.size());
		for (String content : contents)
		{
			assertTrue(content, files.stream().anyMatch(text -> text.endsWith(".json " + content)));
		}
	}

	private void meet(CharacterBindingGuard character)
	{
		local = character;
		sync.gameTick();
	}

	@Test
	public void restartKeepsTheLink()
	{
		paired(BOTH);
		holds(this, settled(FIRST));
		swing(link::refresh);
		swing(link::close);
		assertEquals("closing says nothing to the site", 2, calls.size());
		assertTrue(on(OsrsplanSyncConfig.LINK));
		String key = FIRST;
		Fixture before = this;
		for (String access : List.of("B", "C", "E"))
		{
			Fixture f = before.restarted();
			f.local = LOGIN_SCREEN;
			f.sync.gameTick();
			swing(f.link::refresh);
			assertTrue("ticked at the login screen", f.on(OsrsplanSyncConfig.LINK));
			assertTrue(f.calls.isEmpty());
			f.local = local;
			f.sync.gameTick();
			assertEquals(LINKED, f.sync.view().status);
			String next = next(f.last());
			holds(f, asked(key, next));
			f.last().respond(200, f.renewed(key, access, BOTH));
			holds(f, settled(next));
			assertEquals(CONNECTED, f.sync.view().status);
			assertTrue(f.sync.capture(Scope.GE).isPresent() && f.sync.capture(Scope.PROGRESS).isPresent());
			swing(f.link::refresh);
			assertTrue(f.on(OsrsplanSyncConfig.LINK));
			assertTrue("no browser and no panel", f.links.isEmpty() && f.opened == 0);
			assertEquals(1, f.calls.size());
			swing(f.link::close);
			key = next;
			before = f;
		}
	}

	@Test
	public void eachCharacterAndMarketHasItsOwnLink()
	{
		paired(BOTH);
		CharacterBindingGuard first = local;
		for (CharacterBindingGuard another : List.of(OTHER, HARDCORE))
		{
			meet(another);
			assertEquals(IDLE, sync.view().status);
			assertNull(sync.view().market);
			assertTrue(sync.capture(Scope.GE).isEmpty());
			swing(link::refresh);
			assertFalse("this one is not linked", on(OsrsplanSyncConfig.LINK));
			int before = calls.size();
			advance(2_000_000);
			sync.gameTick();
			assertEquals(before, calls.size());
		}
		meet(OTHER);
		sync.connect();
		last().respond(200, CHALLENGE);
		advance(5000);
		last().respond(200, token("X", "Y", BOTH));
		holds(this, settled(FIRST), settled("Y".repeat(43)));
		meet(first);
		assertEquals(LINKED, sync.view().status);
		String next = next(last());
		last().respond(200, renewed(FIRST, "B", BOTH));
		meet(LOGIN_SCREEN);
		meet(OTHER);
		last().respond(200, renewed("Y".repeat(43), "C", BOTH));
		assertEquals(CONNECTED, sync.view().status);
		swing(link::disconnect);
		assertTrue(last().body.contains("&token="));
		holds(this, settled(next));
		meet(first);
		assertEquals(LINKED, sync.view().status);
		assertTrue(last().body.contains(next));
	}

	@Test
	public void crashBetweenAskingAndSavingLosesNothing()
	{
		// Before the pair is on the disk nothing is asked.
		paired(BOTH);
		slowDisk = true;
		advance(840_000);
		assertEquals(2, calls.size());
		assertEquals(1, disk.size());
		Fixture early = restarted();
		early.sync.gameTick();
		early.last().respond(200, early.renewed(FIRST, "B", BOTH));
		assertEquals(CONNECTED, early.sync.view().status);

		// The question is out and the answer never comes, or comes and is not written down any more.
		for (boolean answered : new boolean[]{false, true})
		{
			Fixture f = new Fixture();
			f.paired(BOTH);
			f.advance(840_000);
			String question = f.last().body;
			String next = next(f.last());
			f.slowDisk = true;
			if (answered)
			{
				f.last().respond(200, f.renewed(FIRST, "B", BOTH));
			}
			holds(f, asked(FIRST, next));
			Fixture again = f.restarted();
			again.sync.gameTick();
			assertEquals("word for word", question, again.last().body);
			again.last().respond(200, again.renewed(FIRST, "C", BOTH));
			holds(again, settled(next));
			assertEquals(CONNECTED, again.sync.view().status);
		}
	}

	@Test
	public void aFullDiskStopsNoLinkAndSpendsNoKey() throws IOException
	{
		paired(BOTH);
		Path hidden = folder.resolveSibling(folder.getFileName() + "-away");
		Files.move(folder, hidden);
		Files.writeString(folder, "in the way");
		advance(840_000);
		assertEquals("not asked before it is saved", 2, calls.size());
		assertTrue(sync.view().note.contains("cannot be saved"));
		assertEquals(CONNECTED, sync.view().status);
		Files.delete(folder);
		Files.move(hidden, folder);
		advance(5000);
		last().respond(200, renewed(FIRST, "B", BOTH));
		assertEquals("", sync.view().note);
	}

	@Test
	public void linkEndedOnTheSiteIsWiped()
	{
		paired(BOTH);
		Fixture f = restarted();
		f.sync.gameTick();
		f.last().respond(400, ENDED);
		assertTrue(f.files().isEmpty());
		assertEquals(DISCONNECTED, f.sync.view().status);
		assertTrue(f.sync.view().note.contains("ended on OSRSPlan"));
		swing(f.link::refresh);
		assertFalse(f.on(OsrsplanSyncConfig.LINK));
		f.advance(3_600_000);
		f.sync.gameTick();
		f.local = LOGIN_SCREEN;
		f.sync.gameTick();
		f.local = local;
		f.sync.gameTick();
		assertEquals(1, f.calls.size());
		Fixture next = f.restarted();
		next.sync.gameTick();
		assertTrue(next.calls.isEmpty());
	}

	@Test
	public void disconnectTakesTheKeyOffThisComputer()
	{
		for (int reply : new int[]{200, 0, 503})
		{
			Fixture f = new Fixture();
			f.paired(BOTH);
			f.click(OsrsplanSyncConfig.LINK, false);
			assertTrue("before the site answers", f.files().isEmpty());
			assertEquals(CLIENT + "&token=" + FIRST, f.last().body);
			f.last().respond(reply, "");
			assertEquals(reply == 200, f.sync.view().note.isEmpty());
			f.sync.gameTick();
			assertEquals(3, f.calls.size());
			Fixture next = f.restarted();
			next.sync.gameTick();
			assertTrue(next.calls.isEmpty());
		}
		// While a renewal is out the old key still names the link, and its answer changes nothing any more.
		paired(BOTH);
		advance(840_000);
		Pending renewal = last();
		String answer = renewed(FIRST, "B", BOTH);
		sync.disconnect();
		assertTrue(renewal.cancelled);
		assertEquals(CLIENT + "&token=" + FIRST, last().body);
		renewal.respond(200, answer);
		assertTrue(files().isEmpty());
		assertEquals(DISCONNECTED, sync.view().status);
	}

	@Test
	public void atTheLoginScreenTheTickMeansEveryLinkOnThisComputer()
	{
		paired(BOTH);
		meet(OTHER);
		sync.connect();
		last().respond(200, CHALLENGE);
		advance(5000);
		last().respond(200, token("X", "Y", BOTH));
		Fixture f = restarted();
		f.local = LOGIN_SCREEN;
		f.sync.gameTick();
		swing(f.link::refresh);
		assertTrue(f.on(OsrsplanSyncConfig.LINK));
		// Asking to link another character and thinking better of it ends nothing.
		swing(f.link::connect);
		assertTrue(f.link.waiting());
		swing(f.link::cancel);
		assertEquals(2, f.files().size());
		f.click(OsrsplanSyncConfig.LINK, false);
		assertTrue(f.files().isEmpty());
		assertEquals(Set.of(CLIENT + "&token=" + FIRST, CLIENT + "&token=" + "Y".repeat(43)), Set.of(f.calls.get(0).body, f.calls.get(1).body));
		f.calls.get(0).respond(0, "");
		f.calls.get(1).respond(200, "");
		assertTrue(f.sync.view().note.contains("did not confirm"));
		swing(f.link::refresh);
		assertFalse(f.on(OsrsplanSyncConfig.LINK));
	}

	@Test
	public void connectingALinkedCharacterGoesOnWithItsLink()
	{
		paired(BOTH);
		Fixture f = restarted();
		f.sync.connect();
		assertEquals("no second link", "/api/oauth/token", f.last().request.url().encodedPath());
		f.last().respond(200, f.renewed(FIRST, "B", BOTH));
		assertEquals(CONNECTED, f.sync.view().status);
		assertTrue(f.links.isEmpty());
	}

	@Test
	public void twoClientsOnOneComputerShareTheFile()
	{
		paired(BOTH);
		CharacterBindingGuard character = local;
		meet(LOGIN_SCREEN);
		Fixture second = restarted();
		second.sync.gameTick();
		String next = next(second.last());
		second.last().respond(200, second.renewed(FIRST, "B", BOTH));
		second.local = LOGIN_SCREEN;
		second.sync.gameTick();
		meet(character);
		assertEquals(LINKED, sync.view().status);
		last().respond(200, renewed(next, "C", BOTH));
		assertEquals(CONNECTED, sync.view().status);
		meet(LOGIN_SCREEN);
		second.sync.gameTick();
		second.local = character;
		second.sync.gameTick();
		second.last().respond(200, second.renewed("D", BOTH));
		swing(second.link::disconnect);
		meet(character);
		assertEquals("ended in the other client", DISCONNECTED, sync.view().status);
	}

	@Test
	public void pauseStaysUntilResume()
	{
		paired(BOTH);
		CharacterBindingGuard character = local;
		sync.pause();
		meet(LOGIN_SCREEN);
		assertEquals(AWAY, sync.view().status);
		meet(character);
		assertEquals(PAUSED, sync.view().status);
		assertTrue(sync.view().resumeAllowed);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		sync.resume();
		assertEquals(CONNECTED, sync.view().status);
	}

	@Test
	public void onlyThePlayerTakesAPermissionFromTheLink()
	{
		paired(BOTH);
		int before = calls.size();
		// Another RuneLite profile with offers off: they stop here, and come back with the old profile.
		store(OsrsplanSyncConfig.GE, false);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		assertTrue(sync.capture(Scope.PROGRESS).isPresent());
		store(OsrsplanSyncConfig.PROGRESS, false);
		assertEquals(PAUSED, sync.view().status);
		assertFalse(sync.view().resumeAllowed);
		store(OsrsplanSyncConfig.GE, true);
		assertTrue(sync.capture(Scope.GE).isPresent());
		store(OsrsplanSyncConfig.PROGRESS, true);
		assertTrue(sync.capture(Scope.PROGRESS).isPresent());
		assertEquals(before, calls.size());
		holds(this, settled(FIRST));
		click(OsrsplanSyncConfig.GE, false);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		assertTrue(last().body.endsWith("&scope=progress%3Awrite"));
		last().respond(200, renewed(FIRST, "B", "progress:write"));
		click(OsrsplanSyncConfig.GE, true);
		assertTrue("not without a new approval", sync.capture(Scope.GE).isEmpty());
		click(OsrsplanSyncConfig.GE, false);
		assertEquals(CONNECTED, sync.view().status);
		click(OsrsplanSyncConfig.PROGRESS, false);
		assertEquals(DISCONNECTED, sync.view().status);
		assertTrue(files().isEmpty());
	}

	@Test
	public void settingsChangedAtTheLoginScreenWaitForTheCharacter()
	{
		paired(BOTH);
		CharacterBindingGuard character = local;
		meet(LOGIN_SCREEN);
		click(OsrsplanSyncConfig.GE, false);
		assertEquals(AWAY, sync.view().status);
		assertEquals(2, calls.size());
		meet(character);
		assertTrue(sync.capture(Scope.GE).isEmpty());
		assertTrue(last().body.endsWith("&scope=progress%3Awrite"));
	}

	@Test
	public void permissionTurnedOffWhileTheAnswerWasLost()
	{
		paired(BOTH);
		advance(840_000);
		last().respond(0, "");
		click(OsrsplanSyncConfig.GE, false);
		advance(5000);
		assertTrue(last().body.endsWith("&scope=progress%3Awrite"));
		String next = next(last());
		// The site had done the first one already and repeats that answer.
		last().respond(200, renewed(FIRST, "B", BOTH));
		assertTrue(sync.capture(Scope.GE).isEmpty());
		assertTrue(last().body.startsWith(CLIENT + "&grant_type=refresh_token&refresh_token=" + next));
		assertTrue(last().body.endsWith("&scope=progress%3Awrite"));
	}

	@Test
	public void permissionTakenAwayOnTheSite()
	{
		paired(BOTH);
		click(OsrsplanSyncConfig.PROGRESS, false);
		last().respond(400, "{\"error\":\"invalid_scope\"}");
		assertEquals(1, files().size());
		advance(5000);
		assertFalse(last().body.contains("&scope="));
		last().respond(200, renewed(FIRST, "B", "progress:write"));
		assertEquals("nothing is left that both sides allow", DISCONNECTED, sync.view().status);
		assertTrue(files().isEmpty());
	}

	@Test
	public void damagedFilesAreNoLink() throws IOException
	{
		paired(BOTH);
		Path file;
		try (Stream<Path> found = Files.list(folder))
		{
			file = found.findFirst().orElseThrow();
		}
		String good = Files.readString(file);
		for (String bad : List.of("", "{", good + "x", good.replace("\"1\"", "\"2\""), good.replace("RR", "R"), good.replace("\"key\"", "\"kex\""),
			good.replace("}", ",\"next\":\"short\"}"), good.replace("}", ",\"more\":\"1\"}"), "x".repeat(5000)))
		{
			Files.writeString(file, bad);
			Fixture f = restarted();
			f.sync.gameTick();
			swing(f.link::refresh);
			assertTrue(bad, f.calls.isEmpty());
			assertFalse(f.on(OsrsplanSyncConfig.LINK));
		}
		Files.writeString(file, good);
		Fixture f = restarted();
		f.sync.gameTick();
		assertEquals(1, f.calls.size());
	}

	@Test
	public void whatIsSavedAndWhere() throws IOException
	{
		paired(BOTH);
		advance(840_000);
		last().respond(200, renewed("B", BOTH));
		assertEquals("one file, no drafts left", 1, files().size());
		String file = files().get(0);
		assertTrue(file, file.matches("[0-9a-f]{64}\\.json \\{\"version\":\"1\",\"key\":\"[A-Za-z0-9_-]{43}\"}"));
		assertFalse(file.contains(Long.toString(HASH)));
		assertFalse("the access key is not saved", file.contains("B".repeat(43)));
		try (Stream<Path> found = Files.list(folder))
		{
			Path path = found.findFirst().orElseThrow();
			if (path.getFileSystem().supportedFileAttributeViews().contains("posix"))
			{
				assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(path)));
			}
		}
		assertEquals(Set.of("true"), Set.copyOf(saved.values()));
		assertFalse(new LinkStore.Link(FIRST, "S".repeat(43)).toString().contains("RR"));
	}

	@Test
	public void aFileThatVanishesWhileItIsReadIsNoLink() throws Exception
	{
		LinkStore store = new LinkStore(() -> Filepath.Unchecked.getRooted(folder), GSON);
		LinkStore.Link link = new LinkStore.Link(FIRST, null);
		int gone = 0;
		for (int i = 0; i < 3000; i++)
		{
			store.save("one", link);
			CyclicBarrier together = new CyclicBarrier(2);
			CompletableFuture<Void> other = CompletableFuture.runAsync(() -> {
				try
				{
					together.await();
					store.delete("one");
				}
				catch (Exception error)
				{
					throw new AssertionError(error);
				}
			});
			together.await();
			for (int read = 0; read < 3; read++)
			{
				LinkStore.Link found = store.load("one");
				if (found == null)
				{
					gone++;
				}
				else
				{
					assertEquals(link, found);
				}
			}
			other.get();
		}
		assertTrue(gone > 0);
	}

	@Test
	public void aFileThatCannotBeReadIsAnErrorAndNotAMissingLink() throws IOException
	{
		LinkStore store = new LinkStore(() -> Filepath.Unchecked.getRooted(folder), GSON);
		store.save("one", new LinkStore.Link(FIRST, null));
		Path file = folder.resolve("one.json");
		assumeTrue(file.getFileSystem().supportedFileAttributeViews().contains("posix"));
		Files.setPosixFilePermissions(file, Set.of());
		assumeFalse("this account may read everything", Files.isReadable(file));
		try
		{
			store.load("one");
			fail();
		}
		catch (IOException expected)
		{
		}
	}

	private static int count(String code, String pattern)
	{
		Matcher found = Pattern.compile(pattern).matcher(code);
		int count = 0;
		while (found.find())
		{
			count++;
		}
		return count;
	}

	/** RuneLite copies settings to other computers and players post their logs, so no key may reach either. */
	@Test
	public void noKeyInSettingsOrLog() throws IOException
	{
		StringBuilder all = new StringBuilder();
		try (Stream<Path> files = Files.walk(Path.of("src/main/java")))
		{
			for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator)
			{
				all.append(Files.readString(file));
			}
		}
		String code = all.toString();
		assertEquals("only the ticks are stored as settings", 1, count(code, "(?i)set\\w*Configuration\\("));
		assertTrue(code.contains("(key, on) -> settings.setConfiguration(OsrsplanSyncConfig.GROUP, key, on)"));
		assertEquals(1, count(code, "\\blog\\.\\w+\\("));
		assertTrue(code.contains("log.debug(\"OSRSPlan Sync started\")"));
		assertEquals(0, count(code, "System\\.(?:out|err)|printStackTrace|Filepath\\.Unchecked|java\\.nio\\.file\\.(?:Files|Path)\\b|java\\.io\\.File\\b"));
	}

	@Test
	public void nothingIsAskedAboutTheCharacterWithoutALink()
	{
		select(true, true);
		for (int i = 0; i < 10; i++)
		{
			sync.gameTick();
		}
		assertEquals(0, reads);
	}
}
