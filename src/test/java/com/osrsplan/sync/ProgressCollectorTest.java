package com.osrsplan.sync;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.runelite.api.GameState;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import org.junit.Test;
import static org.junit.Assert.*;

/** Progress goes out by itself at most once an hour, and when the player asks for it. */
public class ProgressCollectorTest extends Fixture
{
	private static final String BOTH = "ge:write progress:write";
	private static final String PROGRESS = "progress:write";
	private static final long NOW = 1800000000L;
	private static final long MINUTE = 60_000;
	private static final CharacterBindingGuard LOGIN_SCREEN = new CharacterBindingGuard(GameState.LOGIN_SCREEN, -1L, Set.of());
	private static final CharacterBindingGuard HOPPING = new CharacterBindingGuard(GameState.HOPPING, HASH, Set.of());
	private static final CharacterBindingGuard FIRST = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of());
	private static final CharacterBindingGuard SECOND = new CharacterBindingGuard(GameState.LOGGED_IN, HASH + 1, Set.of());
	private static final CharacterBindingGuard HARDCORE = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.HARDCORE_MAIN));

	/** The rules of OSRSPlan for turns, sequences and repeated uploads. One snapshot for the character, whichever computer sent it. */
	private static final class Site
	{
		private int fence = 5;
		private String sender, holder, content;
		private long sequence;
		final List<String> accepted = new ArrayList<>();

		/** Approving a link makes that computer the sender. */
		void link(String computer)
		{
			sender = computer;
			fence++;
		}

		/** What an opening state of offers does: the computer takes over for both permissions. */
		void offers(String computer)
		{
			if (!computer.equals(sender))
			{
				link(computer);
			}
		}

		private static String refused(String error, String more)
		{
			return "{\"ok\":false,\"error\":\"" + error + "\"" + more + "}";
		}

		void upload(String computer, Pending request)
		{
			JsonObject body = GSON.fromJson(request.body, JsonObject.class);
			long previous = computer.equals(holder) ? sequence : 0, number = body.get("sequence").getAsLong();
			if (!body.get("turn").getAsString().equals("" + fence))
			{
				request.respond(409, refused("turn", ",\"turn\":\"" + fence + "\",\"expectedSequence\":\"" + (previous + 1) + "\""));
				return;
			}
			offers(computer);
			body.remove("turn");
			body.remove("observedAt");
			if (number < previous || (number == previous && !body.toString().equals(content)))
			{
				request.respond(409, refused("sequence_conflict", ""));
				return;
			}
			if (number > previous + 1)
			{
				request.respond(409, refused("gap", ",\"expectedSequence\":\"" + (previous + 1) + "\""));
				return;
			}
			if (number > previous)
			{
				accepted.add(computer);
			}
			holder = computer;
			sequence = number;
			content = body.toString();
			request.respond(200, "{\"receivedAt\":" + NOW + ",\"sequence\":\"" + number + "\",\"turn\":\"" + fence + "\"}");
		}
	}

	private int xp = 82, skillReads, questReads;
	private boolean missing;
	private QuestState state = QuestState.FINISHED;
	private String scope = PROGRESS;
	private final Set<Pending> answered = new HashSet<>();
	private int renewals;
	private Site site;
	private String computer;

	private final ProgressCollector collector;

	public ProgressCollectorTest()
	{
		collector = attach();
	}

	/** RuneLite started again in the same folder. */
	private ProgressCollectorTest(Path folder)
	{
		super(folder);
		collector = attach();
	}

	private ProgressCollector attach()
	{
		Clock clock = new Clock()
		{
			@Override
			public ZoneId getZone()
			{
				return ZoneOffset.UTC;
			}
			@Override
			public Clock withZone(ZoneId zone)
			{
				return this;
			}
			@Override
			public Instant instant()
			{
				return Instant.ofEpochSecond(NOW + time / 1000);
			}
		};
		ProgressCollector made = new ProgressCollector(sync, this, Runnable::run, clock,
			s -> {
				skillReads++;
				if (missing && s == Skill.SAILING)
				{
					throw new IllegalStateException();
				}
				return s == Skill.ATTACK ? xp : 0;
			}, q -> {
				questReads++;
				return state;
			}, id -> 0, id -> 0);
		sync.attachProgress(made);
		return made;
	}

	private void link(String permissions)
	{
		scope = permissions;
		paired(permissions);
	}

	/** Approves a link for whoever is in the game. */
	private void linkAnother(String letter)
	{
		scope = BOTH;
		sync.connect();
		last().respond(200, CHALLENGE);
		advance(5000);
		last().respond(200, token(letter, letter.toLowerCase(), BOTH).replace("\"main\"", "\"" + local.market + "\""));
		assertEquals(PairingCoordinator.Status.CONNECTED, sync.view().status);
	}

	private static boolean isUpload(Pending call)
	{
		return call.request.url().encodedPath().equals("/api/progress/sync");
	}

	private List<Pending> uploads()
	{
		return calls.stream().filter(ProgressCollectorTest::isUpload).collect(Collectors.toList());
	}

	/** Renews keys, and answers uploads when a site stands behind this computer. */
	private void answer()
	{
		for (int i = 0; i < calls.size(); i++)
		{
			Pending call = calls.get(i);
			if (call.cancelled || answered.contains(call))
			{
				continue;
			}
			if (isUpload(call) && site != null)
			{
				answered.add(call);
				site.upload(computer, call);
			}
			else if (call.body.contains("grant_type=refresh_token"))
			{
				answered.add(call);
				String allowed = call.body.endsWith("&scope=progress%3Awrite") ? PROGRESS : call.body.endsWith("&scope=ge%3Awrite") ? "ge:write" : scope;
				scope = allowed;
				call.respond(200, token(++renewals % 2 == 0 ? "E" : "F", "?", allowed).replace("?".repeat(43), next(call))
					.replace("\"main\"", "\"" + local.market + "\""));
			}
		}
	}

	/** Time in the game, with a tick every five seconds. */
	private void play(long millis)
	{
		long end = time + millis;
		while (time < end)
		{
			advance(Math.min(5000, end - time));
			sync.gameTick();
			answer();
		}
	}

	private void settle()
	{
		answer();
		for (int i = 0; i < 5; i++)
		{
			sync.gameTick();
			answer();
		}
	}

	private void go(CharacterBindingGuard where)
	{
		local = where;
		sync.contextChanged();
		settle();
	}

	private void go(GameState game, long hash, WorldType... types)
	{
		local = new CharacterBindingGuard(game, hash, Set.of(types));
		sync.contextChanged();
	}

	private Pending upload()
	{
		return uploads().get(uploads().size() - 1);
	}

	private static JsonObject json(Pending upload)
	{
		return GSON.fromJson(upload.body, JsonObject.class);
	}

	private void posted(int uploads, int sequence, int value)
	{
		assertEquals(uploads, uploads().size());
		assertEquals("\"" + sequence + "\"", json(upload()).get("sequence").toString());
		assertEquals(value, json(upload()).getAsJsonArray("skills").get(0).getAsJsonObject().get("xp").getAsInt());
	}

	private String turn()
	{
		return json(upload()).get("turn").getAsString();
	}

	private void ack()
	{
		upload().respond(200, "{\"receivedAt\":" + (NOW + time / 1000) + ",\"sequence\":" + json(upload()).get("sequence") + ",\"turn\":\"3\"}");
	}

	/** Linked, settled and with the opening state accepted. */
	private void opened(String permissions)
	{
		link(permissions);
		settle();
		posted(1, 1, xp);
		ack();
	}

	@Test
	public void consentAndApprovalPrecedeEveryRead()
	{
		settle();
		select(false, true);
		settle();
		assertTrue(calls.isEmpty());
		start();
		settle();
		advance(5000);
		last().respond(200, token("A", "R", "ge:write"));
		settle();
		sync.syncProgress();
		settle();
		assertEquals(2, calls.size());
		assertEquals(0, skillReads + questReads);
	}

	@Test
	public void theFirstStateGoesOutOnceTheLoginHasSettled()
	{
		link(PROGRESS);
		sync.contextChanged();
		sync.gameTick();
		sync.gameTick();
		assertEquals(0, skillReads + questReads);
		assertTrue(uploads().isEmpty());
		sync.gameTick();
		posted(1, 1, 82);
		assertEquals("0", turn());
		assertEquals(NOW + 5, json(upload()).get("observedAt").getAsLong());
		assertEquals(24, skillReads);
		assertEquals(220, questReads);
		assertEquals(1, sync.view().pendingProgress);
		assertEquals("about to happen", 0, sync.view().nextProgress);
		ack();
		assertEquals(NOW + 5, sync.view().lastProgress);
		assertEquals(0, sync.view().pendingProgress);
		assertEquals(NOW + 5 + 3600, sync.view().nextProgress);
	}

	@Test
	public void changesWaitForTheHourAndTheGameIsNotReadBefore()
	{
		opened(PROGRESS);
		xp = 83;
		play(59 * MINUTE);
		assertEquals(1, uploads().size());
		assertEquals("read once, for the first upload", 24, skillReads);
		xp = 84;
		play(2 * MINUTE);
		posted(2, 2, 84);
		assertEquals("3", turn());
		assertEquals(48, skillReads);
		ack();
		xp = 85;
		play(59 * MINUTE);
		assertEquals(2, uploads().size());
		play(2 * MINUTE);
		posted(3, 3, 85);
	}

	@Test
	public void withoutAChangeNothingIsSentAndTheNextLookIsAnHourLater()
	{
		opened(PROGRESS);
		play(61 * MINUTE);
		assertEquals(48, skillReads);
		assertEquals(1, uploads().size());
		assertFalse("only a press of the button says so", sync.view().upToDate);
		xp = 83;
		play(58 * MINUTE);
		assertEquals(48, skillReads);
		assertEquals(1, uploads().size());
		play(2 * MINUTE);
		posted(2, 2, 83);
	}

	@Test
	public void hopsLoginsPausesAndProfilesDoNotStartTheHourAgain()
	{
		List<Consumer<ProgressCollectorTest>> breaks = List.of(
			f -> {
				f.go(HOPPING);
				f.go(FIRST);
			},
			f -> {
				f.go(LOGIN_SCREEN);
				f.play(MINUTE);
				f.go(FIRST);
			},
			f -> {
				f.go(GameState.LOADING, HASH);
				f.play(MINUTE);
				f.go(FIRST);
			},
			f -> {
				f.go(GameState.LOGGED_IN, HASH, WorldType.SEASONAL);
				f.play(MINUTE);
				f.go(FIRST);
			},
			f -> {
				f.sync.pause();
				f.play(MINUTE);
				f.sync.resume();
				f.settle();
			},
			f -> {
				f.store(OsrsplanSyncConfig.PROGRESS, false);
				f.play(MINUTE);
				f.store(OsrsplanSyncConfig.PROGRESS, true);
				f.settle();
			},
			f -> {
				f.store(OsrsplanSyncConfig.PROGRESS, false);
				f.store(OsrsplanSyncConfig.GE, false);
				f.store(OsrsplanSyncConfig.PROGRESS, true);
				f.settle();
			});
		for (int i = 0; i < breaks.size(); i++)
		{
			ProgressCollectorTest f = new ProgressCollectorTest();
			f.opened(BOTH);
			long accepted = f.time;
			for (int round = 0; round < 5; round++)
			{
				f.xp++;
				f.play(8 * MINUTE);
				breaks.get(i).accept(f);
				assertEquals("break " + i, PairingCoordinator.Status.CONNECTED, f.sync.view().status);
			}
			f.play(accepted + 59 * MINUTE - f.time);
			assertEquals("break " + i, 1, f.uploads().size());
			assertEquals("break " + i, 24, f.skillReads);
			assertEquals("break " + i, NOW + accepted / 1000 + 3600, f.sync.view().nextProgress);
			f.play(2 * MINUTE);
			f.posted(2, 2, f.xp);
		}
	}

	@Test
	public void afterTheHourALoginSendsAtOnce()
	{
		opened(PROGRESS);
		go(LOGIN_SCREEN);
		play(70 * MINUTE);
		assertEquals("not at the login screen", 1, uploads().size());
		xp = 90;
		go(FIRST);
		posted(2, 2, 90);
	}

	@Test
	public void eachCharacterAndMarketHasItsOwnHour()
	{
		for (CharacterBindingGuard another : List.of(SECOND, HARDCORE))
		{
			ProgressCollectorTest f = new ProgressCollectorTest();
			f.opened(BOTH);
			f.play(20 * MINUTE);
			f.xp = 83;
			f.go(another);
			assertEquals("no link, nothing sent", 1, f.uploads().size());
			f.linkAnother("X");
			f.settle();
			f.posted(2, 1, 83);
			f.ack();
			f.play(20 * MINUTE);
			f.go(FIRST);
			f.play(15 * MINUTE);
			f.go(another);
			f.go(FIRST);
			assertEquals(2, f.uploads().size());
			f.play(6 * MINUTE);
			f.posted(3, 2, 83);
			f.ack();
			f.xp = 84;
			f.go(another);
			f.play(10 * MINUTE);
			assertEquals("the other one's hour is not over", 3, f.uploads().size());
			f.play(11 * MINUTE);
			f.posted(4, 2, 84);
		}
	}

	@Test
	public void aRestartMaySendOnce()
	{
		opened(BOTH);
		ProgressCollectorTest f = new ProgressCollectorTest(folder);
		f.scope = BOTH;
		f.saved.putAll(saved);
		f.sync.configure(f.settings, false);
		f.settle();
		f.posted(1, 1, 82);
	}

	@Test
	public void aFailedUploadInsideTheHourIsRepeatedWordForWord()
	{
		opened(PROGRESS);
		play(20 * MINUTE);
		xp = 83;
		sync.syncProgress();
		sync.gameTick();
		posted(2, 2, 83);
		String first = upload().body;
		xp = 84;
		upload().respond(503, "");
		for (int delay : List.of(5, 10, 20, 40))
		{
			int before = uploads().size();
			advance(delay * 1000L - 1);
			assertEquals(before, uploads().size());
			advance(1);
			assertEquals(before + 1, uploads().size());
			assertEquals(first, upload().body);
			upload().respond(delay == 20 ? 0 : 503, "");
		}
		assertTrue(sync.view().progressFailed);
		assertEquals(0, sync.view().pendingProgress);
		assertEquals(NOW + time / 1000 + 600, sync.view().nextProgress);
		play(9 * MINUTE);
		assertEquals(6, uploads().size());
		play(MINUTE);
		posted(7, 2, 84);
		ack();
		assertFalse(sync.view().progressFailed);
		xp = 85;
		play(59 * MINUTE);
		assertEquals(7, uploads().size());
		play(2 * MINUTE);
		posted(8, 3, 85);
	}

	@Test
	public void aFailedUploadIsTriedAgainEvenWithoutAChange()
	{
		link(PROGRESS);
		settle();
		for (int i = 0; i < 5; i++)
		{
			upload().respond(0, "");
			advance(40_000);
		}
		assertEquals(5, uploads().size());
		play(11 * MINUTE);
		posted(6, 1, 82);
	}

	@Test
	public void aValueThatChangedBackAfterALostAnswerIsStillSent()
	{
		opened(PROGRESS);
		xp = 83;
		play(61 * MINUTE);
		posted(2, 2, 83);
		for (int i = 0; i < 5; i++)
		{
			upload().respond(0, "");
			advance(40_000);
		}
		assertEquals(6, uploads().size());
		// OSRSPlan may hold 83 by now, so 82 is news to it although it was the last state it confirmed.
		xp = 82;
		play(11 * MINUTE);
		posted(7, 2, 82);
	}

	@Test
	public void theButtonSendsAChangeAtOnceAndAgainAfterAMinute()
	{
		opened(PROGRESS);
		play(10 * MINUTE);
		assertTrue(sync.view().canSync);
		assertEquals(0, sync.view().askAgainAt);
		xp = 83;
		sync.syncProgress();
		assertFalse(sync.view().canSync);
		assertEquals(1, sync.view().pendingProgress);
		sync.gameTick();
		posted(2, 2, 83);
		ack();
		long pressed = NOW + time / 1000;
		assertEquals(pressed + 60, sync.view().askAgainAt);
		assertEquals("the hour runs from here", pressed + 3600, sync.view().nextProgress);
		xp = 84;
		play(59_000);
		assertFalse(sync.view().canSync);
		sync.syncProgress();
		settle();
		assertEquals("too early", 2, uploads().size());
		assertEquals(48, skillReads);
		advance(1000);
		assertTrue(sync.view().canSync);
		sync.syncProgress();
		sync.gameTick();
		posted(3, 3, 84);
		ack();
		xp = 85;
		play(59 * MINUTE);
		assertEquals(3, uploads().size());
		play(2 * MINUTE);
		posted(4, 4, 85);
	}

	@Test
	public void aHopDoesNotFreeTheButton()
	{
		opened(PROGRESS);
		xp = 83;
		sync.syncProgress();
		sync.gameTick();
		ack();
		xp = 84;
		go(HOPPING);
		go(FIRST);
		assertFalse(sync.view().canSync);
		sync.syncProgress();
		settle();
		assertEquals(2, uploads().size());
	}

	@Test
	public void theButtonWithNothingChangedSaysSo()
	{
		opened(PROGRESS);
		play(10 * MINUTE);
		long next = sync.view().nextProgress;
		sync.syncProgress();
		settle();
		assertEquals(1, uploads().size());
		assertTrue(sync.view().upToDate);
		assertEquals("the hour goes on", next, sync.view().nextProgress);
		assertEquals(0, sync.view().pendingProgress);
		play(MINUTE);
		xp = 83;
		sync.syncProgress();
		sync.gameTick();
		assertFalse(sync.view().upToDate);
		posted(2, 2, 83);
	}

	@Test
	public void aPressWhileAnUploadIsOutIsServedAfterIt()
	{
		link(PROGRESS);
		settle();
		xp = 83;
		sync.syncProgress();
		settle();
		posted(1, 1, 82);
		ack();
		sync.gameTick();
		posted(2, 2, 83);
	}

	@Test
	public void theButtonDoesNothingWhereNothingMayBeSent()
	{
		opened(BOTH);
		xp = 83;
		for (Runnable stop : List.<Runnable>of(() -> sync.pause(), () -> go(LOGIN_SCREEN), () -> go(GameState.LOGGED_IN, HASH, WorldType.DEADMAN),
			() -> go(SECOND)))
		{
			stop.run();
			assertFalse(sync.view().canSync);
			sync.syncProgress();
			sync.gameTick();
			assertEquals(1, uploads().size());
			sync.resume();
			go(FIRST);
			assertEquals(1, uploads().size());
			assertEquals(24, skillReads);
		}
	}

	private static ProgressCollectorTest at(Site site, String computer)
	{
		ProgressCollectorTest f = new ProgressCollectorTest();
		f.site = site;
		f.computer = computer;
		f.link(PROGRESS);
		site.link(computer);
		return f;
	}

	@Test
	public void anotherComputerTakesOverInsideTheHourAndBack()
	{
		Site site = new Site();
		ProgressCollectorTest a = at(site, "a");
		a.settle();
		assertEquals(List.of("a"), site.accepted);
		assertEquals("the first one only asked for the turn", 2, a.uploads().size());
		a.play(5 * MINUTE);
		a.go(LOGIN_SCREEN);

		ProgressCollectorTest b = at(site, "b");
		b.settle();
		assertEquals("at once, although the hour of the first computer runs", List.of("a", "b"), site.accepted);
		b.play(5 * MINUTE);
		b.go(LOGIN_SCREEN);

		// Back on the first computer. Its own last upload is ten minutes old, and what the other one sent stays in use meanwhile.
		a.play(5 * MINUTE);
		a.xp = 90;
		a.go(FIRST);
		a.play(49 * MINUTE);
		assertEquals(List.of("a", "b"), site.accepted);
		a.play(2 * MINUTE);
		assertEquals(List.of("a", "b", "a"), site.accepted);
		assertTrue(site.content.contains("\"attack\",\"xp\":90"));
		assertFalse(a.sync.view().elsewhere);
		assertEquals(PairingCoordinator.Status.CONNECTED, a.sync.view().status);

		// The button does not wait for the hour, whoever sent last.
		b.xp = 91;
		b.go(FIRST);
		b.sync.syncProgress();
		b.settle();
		assertEquals(List.of("a", "b", "a", "b"), site.accepted);
		assertTrue(site.content.contains("\"attack\",\"xp\":91"));
	}

	@Test
	public void offersOfThisComputerMayMoveTheTurnBeforeProgressIsDue()
	{
		Site site = new Site();
		ProgressCollectorTest a = at(site, "a");
		a.settle();
		site.link("b");
		a.go(LOGIN_SCREEN);
		a.go(FIRST);
		site.offers("a");
		a.xp = 90;
		a.play(61 * MINUTE);
		assertEquals(List.of("a", "a"), site.accepted);
	}

	@Test
	public void aNewLinkInsideTheHourSendsItsOpeningState()
	{
		Site site = new Site();
		ProgressCollectorTest a = at(site, "a");
		a.settle();
		a.play(10 * MINUTE);
		a.sync.disconnect();
		a.play(MINUTE);
		assertEquals(1, site.accepted.size());
		a.paired(PROGRESS);
		site.link("a again");
		a.computer = "a again";
		a.settle();
		assertEquals("although nothing changed", List.of("a", "a again"), site.accepted);
		a.xp = 90;
		a.play(59 * MINUTE);
		assertEquals(2, site.accepted.size());
		a.play(2 * MINUTE);
		assertEquals(3, site.accepted.size());
	}

	@Test
	public void anUploadCutOffByAHopThatHadArrivedCountsForTheHour()
	{
		Site site = new Site();
		ProgressCollectorTest a = at(site, "a");
		a.settle();
		a.play(59 * MINUTE);
		a.site = null;
		a.xp = 83;
		a.play(2 * MINUTE);
		long cut = a.time;
		Pending lost = a.upload();
		a.go(HOPPING);
		assertTrue(lost.cancelled);
		site.upload("a", lost);
		assertEquals(2, site.accepted.size());
		a.site = site;
		a.xp = 84;
		a.go(FIRST);
		assertEquals("asked once, found that it had arrived", 2, site.accepted.size());
		assertEquals(0, a.sync.view().pendingProgress);
		int uploads = a.uploads().size();
		a.play(cut + 58 * MINUTE - a.time);
		assertEquals(uploads, a.uploads().size());
		a.play(3 * MINUTE);
		assertEquals(3, site.accepted.size());
		assertTrue(site.content.contains("\"attack\",\"xp\":84"));
	}

	@Test
	public void anUploadCutOffByAHopThatNeverArrivedGoesOutAgain()
	{
		link(PROGRESS);
		settle();
		assertEquals(1, uploads().size());
		go(HOPPING);
		assertEquals(0, sync.view().pendingProgress);
		go(FIRST);
		posted(2, 1, 82);
	}

	@Test
	public void aCountThatIsWrongIsAskedFor()
	{
		// Another client on this computer sent over the same link, so the turn is right and the sequence is not.
		Site site = new Site();
		ProgressCollectorTest a = at(site, "a");
		a.settle();
		site.sequence = 9;
		a.xp = 83;
		a.play(61 * MINUTE);
		assertEquals(10, site.sequence);
		assertEquals(2, site.accepted.size());
		site.sequence = 4;
		a.xp = 84;
		a.play(61 * MINUTE);
		assertEquals(5, site.sequence);
	}

	@Test
	public void whileAnotherComputerSendsThisOneIsSilentUntilItsNextLogin()
	{
		opened(PROGRESS);
		xp = 83;
		play(61 * MINUTE);
		upload().respond(409, GeCollectorTest.turn("4", "2"));
		assertTrue(sync.view().elsewhere);
		assertFalse(sync.view().canSync);
		int count = uploads().size();
		xp = 84;
		sync.syncProgress();
		play(120 * MINUTE);
		assertEquals(count, uploads().size());
		go(LOGIN_SCREEN);
		go(FIRST);
		posted(count + 1, 2, 84);
		// The other one replaced the snapshot, and the count began again with it.
		upload().respond(409, GeCollectorTest.turn("4", "1"));
		sync.gameTick();
		posted(count + 2, 1, 84);
		assertEquals("4", turn());
		ack();
		assertFalse(sync.view().elsewhere);
	}

	@Test
	public void endlessTurnsStop()
	{
		link(PROGRESS);
		settle();
		for (int i = 0; i < 20; i++)
		{
			if (last().body.contains("skills"))
			{
				last().respond(409, GeCollectorTest.turn("" + (i + 1), "1"));
			}
			sync.gameTick();
		}
		assertEquals(1 + GeCollector.TURNS, uploads().size());
		assertTrue(sync.view().elsewhere);
	}

	private String coverage(String section)
	{
		return json(upload()).getAsJsonObject(section).get("coverage").getAsString();
	}

	@Test
	public void valuesNotYetLoadedAreWaitedForAndNeverSentAsNothingDone()
	{
		link(PROGRESS);
		state = QuestState.NOT_STARTED;
		settle();
		play(30_000);
		assertTrue(uploads().isEmpty());
		state = QuestState.FINISHED;
		play(5000);
		posted(1, 1, 82);
		assertEquals("complete", coverage("diaries"));
		assertEquals("complete", coverage("combat"));

		// A character that really has not begun anything.
		ProgressCollectorTest f = new ProgressCollectorTest();
		f.state = QuestState.NOT_STARTED;
		f.link(PROGRESS);
		f.settle();
		f.play(50_000);
		assertTrue(f.uploads().isEmpty());
		f.play(5000);
		f.posted(1, 1, 82);
		assertEquals("unknown", f.coverage("diaries"));
		assertEquals("unknown", f.coverage("combat"));
		assertEquals("unknown", f.coverage("facts"));
	}

	@Test
	public void allZeroNeverUploads()
	{
		link(PROGRESS);
		xp = 0;
		settle();
		assertEquals(24, skillReads);
		play(5 * MINUTE);
		assertTrue(uploads().isEmpty());
		assertEquals(0, questReads);
		assertEquals("not read for ever", 12 * 24, skillReads);
		xp = 1;
		play(10 * MINUTE);
		posted(1, 1, 1);
	}

	@Test
	public void invalidOrMissingSkillInvalidatesWholeSample()
	{
		link(PROGRESS);
		xp = -1;
		settle();
		xp = 200_000_001;
		play(5000);
		missing = true;
		xp = 1;
		play(5000);
		assertEquals(0, questReads);
		assertTrue(uploads().isEmpty());
		missing = false;
		xp = 200_000_000;
		play(5000);
		posted(1, 1, 200_000_000);
	}

	@Test
	public void loadingPreservesSettlementAndDefersRetry()
	{
		link(PROGRESS);
		settle();
		Pending upload = upload();
		go(GameState.LOADING, HASH);
		assertFalse(upload.cancelled);
		upload.respond(503, "");
		play(MINUTE);
		assertEquals(1, uploads().size());
		assertEquals(24, skillReads);
		local = FIRST;
		sync.gameTick();
		assertEquals(24, skillReads);
		assertEquals(2, uploads().size());
		assertEquals(upload.body, upload().body);
	}

	@Test
	public void invalidationDropsRetryAndLateCallback()
	{
		List<Consumer<ProgressCollectorTest>> stops = List.of(
			f -> f.go(GameState.LOGIN_SCREEN, HASH), f -> f.go(GameState.HOPPING, HASH),
			f -> f.go(GameState.LOGGED_IN, HASH + 1), f -> f.go(GameState.LOGGED_IN, -1),
			f -> f.go(GameState.LOGGED_IN, HASH, WorldType.HARDCORE_MAIN),
			f -> f.go(GameState.LOGGED_IN, HASH, WorldType.SEASONAL),
			f -> f.select(true, false), f -> f.sync.pause(), f -> f.sync.disconnect(), f -> f.sync.close());
		for (Consumer<ProgressCollectorTest> stop : stops)
		{
			for (boolean retry : List.of(true, false))
			{
				ProgressCollectorTest f = new ProgressCollectorTest();
				f.link(BOTH);
				f.settle();
				Pending upload = f.upload();
				assertEquals(1, f.sync.view().pendingProgress);
				if (retry)
				{
					upload.respond(503, "");
				}
				Task task = f.tasks.element();
				if (retry)
				{
					assertEquals(f.time + 5000, task.at);
				}
				stop.accept(f);
				if (retry)
				{
					assertFalse(f.tasks.contains(task));
				}
				else
				{
					assertTrue(upload.cancelled);
				}
				assertEquals(0, f.sync.view().pendingProgress);
				if (retry)
				{
					task.run.run();
				}
				upload.respond(503, "");
				f.play(2 * MINUTE);
				assertEquals(1, f.uploads().size());
				assertEquals(24, f.skillReads);
			}
		}
	}

	@Test
	public void retryAfterIsRespected()
	{
		link(PROGRESS);
		settle();
		String first = upload().body;
		upload().callback.accept(new Reply(429, "", "130"));
		advance(129_999);
		assertEquals(1, uploads().size());
		advance(1);
		assertEquals(2, uploads().size());
		assertEquals(first, upload().body);
	}

	@Test
	public void anAnswerForAnotherUploadConfirmsNothing()
	{
		link(PROGRESS);
		settle();
		upload().respond(200, "{\"receivedAt\":" + NOW + ",\"sequence\":\"9\",\"turn\":\"3\"}");
		assertEquals(0, sync.view().lastProgress);
		String first = upload().body;
		advance(5000);
		assertEquals(2, uploads().size());
		assertEquals(first, upload().body);
	}

	@Test
	public void aRefusedStateIsNotSentAgainByItself()
	{
		for (int status : List.of(400, 422, 401, 403))
		{
			ProgressCollectorTest f = new ProgressCollectorTest();
			f.link(PROGRESS);
			f.settle();
			f.upload().respond(status, "");
			if (status == 401 || status == 403)
			{
				f.answer();
				f.posted(2, 1, 82);
				f.upload().respond(status, "");
				assertEquals("a refused upload does not end the link", PairingCoordinator.Status.CONNECTED, f.sync.view().status);
			}
			assertTrue(f.sync.view().progressFailed);
			int count = f.uploads().size();
			f.play(61 * MINUTE);
			assertEquals(count, f.uploads().size());
			f.xp = 93;
			f.play(61 * MINUTE);
			f.posted(count + 1, 1, 93);
			f.upload().respond(status == 401 || status == 403 ? 422 : status, "");
			f.sync.syncProgress();
			f.settle();
			f.posted(count + 2, 1, 93);
		}
	}

	@Test
	public void aClockSetBackStopsNothing()
	{
		opened(PROGRESS);
		long first = json(upload()).get("observedAt").getAsLong();
		play(61 * MINUTE);
		xp = 83;
		play(61 * MINUTE);
		assertTrue(json(upload()).get("observedAt").getAsLong() > first);
	}
}
