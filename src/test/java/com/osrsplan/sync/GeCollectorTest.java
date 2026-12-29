package com.osrsplan.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import net.runelite.api.GameState;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.QuestState;
import net.runelite.api.WorldType;
import net.runelite.api.events.GrandExchangeOfferChanged;
import org.junit.Test;
import static net.runelite.api.GrandExchangeOfferState.*;
import static org.junit.Assert.*;

public class GeCollectorTest extends Fixture
{
	private static final String BOTH = "ge:write progress:write";
	private static final String GE = "ge:write";
	private static final String CONFLICT = "{\"ok\":false,\"error\":\"sequence_conflict\"}";
	private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(1700000000), ZoneOffset.UTC);
	private final GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
	private int samples;
	private long seconds = CLOCK.instant().getEpochSecond();

	public GeCollectorTest()
	{
		Arrays.fill(offers, offer(EMPTY, 0, 0));
		Clock clock = new Clock()
		{
			@Override
			public ZoneOffset getZone()
			{
				return ZoneOffset.UTC;
			}
			@Override
			public Clock withZone(java.time.ZoneId zone)
			{
				return Clock.fixed(instant(), zone);
			}
			@Override
			public Instant instant()
			{
				return Instant.ofEpochSecond(seconds);
			}
		};
		sync.attachGe(new GeCollector(sync, this, Runnable::run, clock, () -> {
			samples++;
			return offers;
		}));
	}

	private static GrandExchangeOffer offer(GrandExchangeOfferState state, int filled, long coins)
	{
		return new GrandExchangeOffer()
		{
			@Override
			public GrandExchangeOfferState getState()
			{
				return state;
			}
			@Override
			public int getItemId()
			{
				return 4151;
			}
			@Override
			public long getPrice()
			{
				return 3000000000L;
			}
			@Override
			public int getTotalQuantity()
			{
				return 10;
			}
			@Override
			public int getQuantitySold()
			{
				return filled;
			}
			@Override
			public long getSpent()
			{
				return coins;
			}
		};
	}

	private void event(int slot, GrandExchangeOffer offer)
	{
		GrandExchangeOfferChanged change = new GrandExchangeOfferChanged();
		change.setSlot(slot);
		change.setOffer(offer);
		sync.offerChanged(change);
	}

	private void change(int slot, GrandExchangeOfferState state, int filled, long coins)
	{
		offers[slot] = offer(state, filled, coins);
		event(slot, offers[slot]);
	}

	private void settle()
	{
		for (int i = 0; i < 3; i++)
		{
			sync.gameTick();
		}
	}

	private JsonArray batch(String first, int size)
	{
		assertEquals("/api/ge/sync", last().request.url().encodedPath());
		assertTrue(last().request.header("Authorization").startsWith("Bearer "));
		assertEquals("application/json", last().request.body().contentType().type() + "/" + last().request.body().contentType().subtype());
		JsonObject body = GSON.fromJson(last().body, JsonObject.class);
		assertEquals(2, body.size());
		assertTrue(body.getAsJsonPrimitive("turn").isString());
		JsonArray rows = body.getAsJsonArray("observations");
		assertEquals(size, rows.size());
		assertTrue(size > 0 && size <= 64);
		BigInteger seq = new BigInteger(first);
		for (JsonElement entry : rows)
		{
			JsonObject row = entry.getAsJsonObject();
			assertTrue(row.getAsJsonPrimitive("sequence").isString());
			assertEquals(seq.toString(), row.get("sequence").getAsString());
			seq = seq.add(BigInteger.ONE);
			assertEquals(1, row.get("schema").getAsInt());
			assertEquals(1700000000, row.get("observedAt").getAsLong());
			if (row.get("marker").getAsString().equals("gap"))
			{
				assertFalse(row.has("offer"));
				assertEquals(4, row.size());
				continue;
			}
			assertEquals(5, row.size());
			JsonObject value = row.getAsJsonObject("offer");
			if (value.get("state").getAsString().equals("EMPTY"))
			{
				assertEquals(2, value.size());
			}
			else
			{
				assertEquals(7, value.size());
				for (String key : List.of("itemId", "unitPrice", "total", "filled", "getSpent"))
				{
					assertTrue(value.getAsJsonPrimitive(key).isString());
				}
				assertEquals("4151", value.get("itemId").getAsString());
				assertEquals("3000000000", value.get("unitPrice").getAsString());
				assertEquals("10", value.get("total").getAsString());
				boolean running = value.get("state").getAsString().endsWith("ING");
				assertFalse("the server refuses a full running offer", running && value.get("filled").getAsString().equals("10"));
			}
		}
		return rows;
	}

	private static JsonObject slot(JsonArray rows, int i)
	{
		return rows.get(i).getAsJsonObject().getAsJsonObject("offer");
	}

	private JsonArray opening(String sequence, boolean gap)
	{
		JsonArray rows = batch(sequence, gap ? 9 : 8);
		if (gap)
		{
			assertEquals("gap", rows.get(0).getAsJsonObject().get("marker").getAsString());
		}
		for (int i = 0; i < 8; i++)
		{
			int index = gap ? i + 1 : i;
			assertEquals("baseline", rows.get(index).getAsJsonObject().get("marker").getAsString());
			assertEquals(i, slot(rows, index).get("slot").getAsInt());
		}
		return rows;
	}

	private void ack(String through, boolean review)
	{
		last().respond(200, "{\"reconcile\":" + review + ",\"acceptedThrough\":\"" + through + "\",\"receivedAt\":1700000001,\"turn\":\"3\"}");
	}

	private void startOffers()
	{
		paired(GE);
		settle();
		opening("1", false);
		ack("8", false);
		advance(GeCollector.FILLING);
	}

	@Test
	public void openingFillsAndClear()
	{
		paired(GE);
		change(0, BUYING, 0, 0);
		change(1, SELLING, 2, 6100000000L);
		offers[1] = null;
		sync.gameTick();
		sync.gameTick();
		assertEquals(0, samples);
		assertEquals(2, calls.size());
		sync.gameTick();
		JsonArray initial = opening("1", false);
		assertEquals("BUYING", slot(initial, 0).get("state").getAsString());
		assertEquals("6100000000", slot(initial, 1).get("getSpent").getAsString());
		assertEquals(8, sync.view().pendingGe);
		ack("8", true);
		assertTrue(sync.view().reconcileNeeded);
		assertEquals(1700000001, sync.view().lastGeAt);
		change(0, BUYING, 3, 8980000000L);
		change(0, BUYING, 3, 8980000000L);
		change(1, SELLING, 5, 15200000000L);
		change(0, BUYING, 7, 20980000000L);
		change(0, BOUGHT, 10, 29980000000L);
		change(1, CANCELLED_SELL, 6, 18210000000L);
		change(0, EMPTY, 0, 0);
		change(0, BUYING, 0, 0);
		sync.gameTick();
		JsonArray changes = batch("9", 7);
		String[] states = {"BUYING", "SELLING", "BUYING", "BOUGHT", "CANCELLED_SELL", "EMPTY", "BUYING"};
		long[] amounts = {8980000000L, 15200000000L, 20980000000L, 29980000000L, 18210000000L, 0, 0};
		int[] fills = {3, 5, 7, 10, 6, 0, 0};
		for (int i = 0; i < states.length; i++)
		{
			assertEquals("change", changes.get(i).getAsJsonObject().get("marker").getAsString());
			assertEquals(states[i], slot(changes, i).get("state").getAsString());
			if (i == 5)
			{
				continue;
			}
			assertEquals(amounts[i], slot(changes, i).get("getSpent").getAsLong());
			assertEquals(fills[i], slot(changes, i).get("filled").getAsInt());
		}
		ack("15", false);
		assertFalse(sync.view().reconcileNeeded);
		change(0, BUYING, 0, 0);
		settle();
		assertEquals(4, calls.size());
		assertEquals(1, samples);
	}

	@Test
	public void batchesAreContiguousAndOnlyAdvanceOnExactReceipt()
	{
		startOffers();
		for (int i = 0; i < 130; i++)
		{
			seconds--;
			change(0, i % 2 == 0 ? BUYING : EMPTY, 0, 0);
		}
		sync.gameTick();
		batch("9", 64);
		String sent = last().body;
		ack("71", false);
		advance(6000);
		assertEquals(sent, last().body);
		assertEquals(130, sync.view().pendingGe);
		ack("72", false);
		batch("73", 64);
		ack("136", false);
		batch("137", 2);
		ack("138", false);
		assertEquals(0, sync.view().pendingGe);
	}

	@Test
	public void logoutHopUnknownAndPauseRequireFreshOpening()
	{
		for (Reason reason : List.of(Reason.LOGOUT, Reason.HOP, Reason.UNKNOWN, Reason.PAUSE))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.startOffers();
			f.change(3, BUYING, 1, 200);
			f.sync.gameTick();
			f.ack("9", false);
			f.change(3, BUYING, 2, 350);
			CharacterBindingGuard stable = f.local;
			if (reason == Reason.PAUSE)
			{
				f.sync.pause();
			}
			else
			{
				f.local = new CharacterBindingGuard(reason == Reason.LOGOUT ? GameState.LOGIN_SCREEN :
					reason == Reason.HOP ? GameState.HOPPING : GameState.LOGGED_IN, reason == Reason.UNKNOWN ? -1L : HASH, Set.of());
			}
			f.event(3, offer(EMPTY, 0, 0));
			assertEquals(List.of(reason), f.invalid);
			assertEquals(0, f.sync.view().pendingGe);
			f.change(3, BUYING, 7, 1100);
			f.settle();
			assertEquals(1, f.samples);
			assertEquals(4, f.calls.size());
			f.local = stable;
			f.sync.contextChanged();
			f.sync.resume();
			f.settle();
			assertEquals("7", slot(f.opening("10", true), 4).get("filled").getAsString());
			f.ack("18", true);
			f.change(3, BOUGHT, 10, 1500);
			f.sync.gameTick();
			f.batch("19", 1);
		}
	}

	/** The game reports every part of an offer. They keep their own times, but go out together. */
	@Test
	public void anOfferThatOnlyFillsSendsOnceInTenSeconds()
	{
		startOffers();
		change(0, BUYING, 1, 10);
		sync.gameTick();
		batch("9", 1);
		ack("9", false);
		change(0, BUYING, 2, 20);
		change(1, SELLING, 1, 10);
		change(0, BUYING, 3, 30);
		advance(GeCollector.FILLING - 1);
		sync.gameTick();
		assertEquals("they wait", 4, calls.size());
		assertEquals(3, sync.view().pendingGe);
		advance(1);
		sync.gameTick();
		JsonArray rows = batch("10", 3);
		assertChange(rows, 0, 0, BUYING, 2);
		assertChange(rows, 1, 1, SELLING, 1);
		assertChange(rows, 2, 0, BUYING, 3);
		ack("12", false);
		assertEquals("nothing is left to send", 5, calls.size());
		advance(3 * GeCollector.FILLING);
		change(0, BUYING, 4, 40);
		sync.gameTick();
		assertEquals("the first part after a quiet time goes at once", 6, calls.size());
	}

	@Test
	public void aFillWaitsForNothingElse()
	{
		// Each of these is what the player did or waited for, so it goes out at once and takes the waiting parts with it.
		for (GrandExchangeOffer other : List.of(offer(BUYING, 0, 0), offer(SELLING, 0, 0), offer(BOUGHT, 10, 100), offer(SOLD, 10, 100),
			offer(CANCELLED_BUY, 4, 40), offer(CANCELLED_SELL, 0, 0)))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.startOffers();
			f.change(0, BUYING, 1, 10);
			f.sync.gameTick();
			f.ack("9", false);
			f.change(0, BUYING, 2, 20);
			f.sync.gameTick();
			assertEquals(4, f.calls.size());
			f.offers[3] = other;
			f.event(3, other);
			f.sync.gameTick();
			JsonArray rows = f.batch("10", 2);
			f.assertChange(rows, 0, 0, BUYING, 2);
			assertEquals(other.getState().name(), slot(rows, 1).get("state").getAsString());
		}
		GeCollectorTest emptied = new GeCollectorTest();
		emptied.running(BUYING, 2);
		emptied.change(0, BUYING, 3, 30);
		emptied.change(0, EMPTY, 0, 0);
		emptied.sync.gameTick();
		emptied.batch("10", 2);
	}

	@Test
	public void waitingFillsAreReadAgainAfterAHop()
	{
		startOffers();
		change(0, BUYING, 1, 10);
		sync.gameTick();
		ack("9", false);
		change(0, BUYING, 2, 20);
		sync.gameTick();
		CharacterBindingGuard character = local;
		local = new CharacterBindingGuard(GameState.HOPPING, HASH, Set.of());
		sync.contextChanged();
		local = character;
		settle();
		settle();
		assertEquals("2", slot(opening("10", true), 1).get("filled").getAsString());
	}

	@Test
	public void switchPurgesFlightAndQueue()
	{
		for (CharacterBindingGuard other : List.of(new CharacterBindingGuard(GameState.LOGGED_IN, HASH + 1, Set.of()),
			new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.HARDCORE_MAIN)),
			new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.DEADMAN)),
			new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.PVP)),
			new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of(WorldType.BETA_WORLD)),
			new CharacterBindingGuard(GameState.LOADING, -1L, Set.of())))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.startOffers();
			f.change(0, BUYING, 1, 11);
			f.sync.gameTick();
			Pending prior = f.last();
			f.change(0, BUYING, 2, 22);
			assertEquals(2, f.sync.view().pendingGe);
			f.local = other;
			f.event(0, offer(BUYING, 3, 33));
			assertTrue(prior.cancelled);
			assertEquals(0, f.sync.view().pendingGe);
			assertTrue(f.sync.capture(Scope.GE).isEmpty());
			prior.respond(503, "");
			f.advance(60000);
			f.settle();
			assertEquals(1, f.samples);
			assertEquals(4, f.calls.size());
		}
	}

	@Test
	public void cancelledFlightCanHaveCommittedBeforeResume()
	{
		startOffers();
		change(0, BUYING, 1, 30);
		change(0, BUYING, 2, 60);
		sync.gameTick();
		Pending uncertain = last();
		sync.pause();
		sync.resume();
		settle();
		opening("9", true);
		uncertain.respond(200, "{}");
		last().respond(409, CONFLICT);
		sync.gameTick();
		opening("11", true);
		ack("19", false);
		assertEquals(0, sync.view().pendingGe);
	}

	@Test
	public void outageOverflowAndRecovery()
	{
		startOffers();
		change(0, BUYING, 1, 50);
		sync.gameTick();
		String sent = last().body;
		last().callback.accept(new Reply(503, "", "17"));
		for (int i = 0; i < 256; i++)
		{
			change(0, i % 2 == 0 ? EMPTY : SELLING, 0, 0);
			assertTrue(sync.view().pendingGe <= 256);
		}
		settle();
		advance(16999);
		assertEquals(4, calls.size());
		advance(1001);
		assertEquals(5, calls.size());
		assertEquals(sent, last().body);
		last().respond(0, "");
		advance(9999);
		assertEquals(5, calls.size());
		advance(1001);
		assertEquals(6, calls.size());
		assertEquals(sent, last().body);
		ack("9", false);
		assertEquals("SELLING", slot(opening("10", true), 1).get("state").getAsString());
		ack("18", true);
		assertEquals(0, sync.view().pendingGe);
	}

	@Test
	public void boundedAttemptsHoldUncertainRequestUntilManualRetry()
	{
		paired(GE);
		settle();
		String original = last().body;
		for (int status : List.of(429, 503, 0))
		{
			last().respond(status, "");
			advance(11000);
		}
		sync.retryGe();
		assertEquals(5, calls.size());
		settle();
		advance(60000);
		assertTrue(sync.view().retryGe);
		assertEquals(5, calls.size());
		sync.retryGe();
		assertEquals(6, calls.size());
		assertEquals(original, last().body);
		ack("8", true);
		opening("9", true);
	}

	private static String gap(String sequence)
	{
		return "{\"ok\":false,\"error\":\"gap\",\"expectedSequence\":\"" + sequence + "\"}";
	}

	@Test
	public void serverCursorRequiresExplicitBoundedRecovery()
	{
		paired(GE);
		settle();
		last().respond(409, gap("9223372036854775808"));
		change(4, SOLD, 10, 32000000000L);
		sync.gameTick();
		assertEquals("SOLD", slot(opening("9223372036854775808", true), 5).get("state").getAsString());
		ack("9223372036854775816", true);
		change(4, EMPTY, 0, 0);
		sync.gameTick();
		batch("9223372036854775817", 1);
		for (int i = 0; i < 3; i++)
		{
			last().respond(409, gap("92233720368547759" + (10 + i * 10)));
			sync.gameTick();
		}
		assertTrue(sync.view().geStopped);
		assertEquals(7, calls.size());
	}

	@Test
	public void cursorCannotBeGuessedOrRewound()
	{
		for (String body : List.of(CONFLICT, gap("1"), gap("009"), gap("0"), gap("9"), gap("9999999999999999999"),
			gap("14").replace("\"14\"", "14"), gap("14").replace("false", "true")))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.startOffers();
			f.change(1, SELLING, 0, 0);
			f.sync.gameTick();
			f.last().respond(409, body);
			f.settle();
			assertTrue(f.sync.view().geStopped);
			assertEquals(4, f.calls.size());
		}
	}

	@Test
	public void mapReloadPreservesFlightAndChecksSlotsBeforeSendingChanges()
	{
		startOffers();
		CharacterBindingGuard stable = local;
		change(4, BUYING, 1, 35);
		sync.gameTick();
		String sent = last().body;
		last().respond(0, "");
		local = new CharacterBindingGuard(GameState.LOADING, HASH, Set.of());
		sync.contextChanged();
		event(4, offer(EMPTY, 0, 0));
		advance(7000);
		settle();
		assertEquals(4, calls.size());
		assertEquals(1, samples);
		local = stable;
		sync.gameTick();
		assertEquals(sent, last().body);
		ack("9", false);
		assertEquals(5, calls.size());
		advance(GeCollector.FILLING);
		local = new CharacterBindingGuard(GameState.LOADING, HASH, Set.of());
		sync.contextChanged();
		offers[4] = offer(BUYING, 4, 140);
		local = stable;
		sync.gameTick();
		JsonArray rows = batch("10", 1);
		assertEquals("change", rows.get(0).getAsJsonObject().get("marker").getAsString());
		assertEquals("4", slot(rows, 0).get("filled").getAsString());
		assertTrue(invalid.isEmpty());
	}

	@Test
	public void loadingDefersUploadReleasedByRefresh()
	{
		paired(BOTH);
		select(true, false);
		Pending refresh = last();
		settle();
		CharacterBindingGuard stable = local;
		local = new CharacterBindingGuard(GameState.LOADING, HASH, Set.of());
		refresh.respond(200, renewed("B", GE));
		assertSame(refresh, last());
		local = stable;
		sync.contextChanged();
		opening("1", false);
	}

	@Test
	public void impossibleTransitionsCannotEnterTheWire()
	{
		for (GrandExchangeOffer invalid : List.of(offer(BUYING, 10, 10), offer(BOUGHT, 9, 9), offer(SELLING, 0, 1),
			offer(SOLD, 11, 40), offer(CANCELLED_BUY, -1, 0), offer(SELLING, 2, -1)))
		{
			assertNull(GeWire.snapshot(0, invalid));
		}
		assertNull(GeWire.snapshot(8, offers[0]));
		assertNull(GeWire.snapshot(-1, offers[0]));
		offers[5] = null;
		paired(GE);
		settle();
		assertEquals(2, calls.size());
		change(5, CANCELLED_BUY, 2, 30);
		sync.gameTick();
		opening("1", false);
		ack("8", false);
		change(5, BUYING, 10, 30);
		sync.gameTick();
		assertEquals(3, calls.size());
		change(5, BOUGHT, 10, 90);
		sync.gameTick();
		opening("9", true);
	}

	private void withProgress()
	{
		sync.attachProgress(new ProgressCollector(sync, this, Runnable::run, CLOCK, s -> 42,
			q -> QuestState.FINISHED, id -> 0, id -> 0));
		paired(BOTH);
		settle();
		assertEquals(1, sync.view().pendingProgress);
		assertEquals(8, sync.view().pendingGe);
	}

	@Test
	public void scopeNarrowingCancelsOnlyRemovedStream()
	{
		withProgress();
		Pending progress = calls.get(2), ge = calls.get(3);
		select(false, true);
		assertTrue(ge.cancelled);
		assertFalse(progress.cancelled);
		assertEquals(0, sync.view().pendingGe);
		progress.respond(200, "{\"sequence\":\"1\",\"receivedAt\":1700000001,\"turn\":\"3\"}");
		assertEquals(1700000001, sync.view().lastProgress);
		change(0, SELLING, 0, 0);
		settle();
		assertEquals(1, samples);
		GeCollectorTest reverse = new GeCollectorTest();
		reverse.withProgress();
		Pending kept = reverse.last();
		reverse.select(true, false);
		assertTrue(reverse.calls.get(2).cancelled);
		assertFalse(kept.cancelled);
		assertEquals(8, reverse.sync.view().pendingGe);
		assertEquals(0, reverse.sync.view().pendingProgress);
		kept.respond(200, "{\"acceptedThrough\":\"8\",\"receivedAt\":1700000001,\"reconcile\":true,\"turn\":\"3\"}");
		assertTrue(reverse.sync.view().reconcileNeeded);
	}

	@Test
	public void noSamplingWithoutOptInAndApproval()
	{
		change(1, SELLING, 0, 0);
		settle();
		assertEquals(0, reads);
		paired("progress:write");
		event(0, null);
		settle();
		assertEquals(0, samples);
		assertEquals(2, calls.size());
		assertEquals(0, sync.view().pendingGe);
	}

	@Test
	public void refusalAndRevocationDoNotRetryOldAccess()
	{
		for (int status : List.of(401, 403))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.paired(GE);
			f.settle();
			f.last().respond(status, "");
			assertEquals("/api/oauth/token", f.last().request.url().encodedPath());
			f.last().respond(400, "{\"error\":\"invalid_grant\"}");
			f.advance(60000);
			assertEquals(0, f.sync.view().pendingGe);
			assertEquals(4, f.calls.size());
			assertTrue(f.files().isEmpty());
		}
	}

	@Test
	public void realGapCanCorrectAnUnconfirmedRangeButNotAnAcknowledgedOne()
	{
		startOffers();
		change(1, BUYING, 0, 0);
		sync.gameTick();
		sync.pause();
		sync.resume();
		settle();
		opening("9", true);
		sync.pause();
		sync.resume();
		settle();
		last().respond(409, CONFLICT);
		sync.gameTick();
		opening("18", true);
		last().respond(409, gap("10"));
		sync.gameTick();
		opening("10", true);
		ack("18", false);
		assertEquals(0, sync.view().pendingGe);
	}

	@Test
	public void malformedReceiptsCannotAdvanceOrChangeReviewStatus()
	{
		String valid = "{\"acceptedThrough\":\"8\",\"receivedAt\":1,\"reconcile\":true,\"turn\":\"3\"}";
		assertNotNull(GeWire.parse(200, valid));
		for (String invalid : List.of(valid.replace("\"8\"", "8"), valid.replace("true", "1"), valid + "{}",
			valid.replace(":1,", ":1.0,"), valid.replace(":1,", ":-1,"), valid.replace(":1,", ":253402300800,"),
			valid.replace("true", "true,\"reconcile\":true"), valid.replace("true", "true,\"x\":false"),
			valid.replace(",\"turn\":\"3\"", ""), valid.replace("\"3\"", "3"), valid.replace("\"3\"", "\"0\"")))
		{
			assertNull(GeWire.parse(200, invalid));
		}
		paired(GE);
		settle();
		String sent = last().body;
		last().respond(200, valid.replace("true", "\"true\""));
		assertFalse(sync.view().reconcileNeeded);
		assertEquals(8, sync.view().pendingGe);
		advance(6000);
		assertEquals(sent, last().body);
	}

	@Test
	public void longRetryAfterIsNotShortenedToThePairingDeadline()
	{
		paired(GE);
		settle();
		last().callback.accept(new Reply(429, "", "Tue, 14 Nov 2023 22:24:20 GMT"));
		advance(659999);
		assertEquals(3, calls.size());
		advance(1001);
		assertEquals(4, calls.size());
	}

	@Test
	public void shutdownCancelsTimerAndFencesQueuedCallback()
	{
		paired(GE);
		settle();
		last().respond(503, "");
		assertEquals(2, tasks.size());
		Runnable late = tasks.peek().run;
		sync.close();
		assertTrue(tasks.isEmpty());
		late.run();
		advance(1000000);
		settle();
		assertEquals(0, sync.view().pendingGe);
		assertEquals("the link stays for the next start", 3, calls.size());
		assertEquals(1, files().size());
	}

	static String turn(String turn, String sequence)
	{
		return "{\"ok\":false,\"error\":\"turn\",\"turn\":\"" + turn + "\",\"expectedSequence\":\"" + sequence + "\"}";
	}

	private String turn()
	{
		return GSON.fromJson(last().body, JsonObject.class).get("turn").getAsString();
	}

	@Test
	public void aNewStartAsksWhoseTurnItIsAndOpensAllSlots()
	{
		paired(GE);
		change(2, BUYING, 1, 10);
		settle();
		opening("1", false);
		assertEquals("0", turn());
		last().respond(409, turn("12", "41"));
		change(2, BUYING, 4, 40);
		sync.gameTick();
		assertEquals("read again, not sent again", "4", slot(opening("41", true), 3).get("filled").getAsString());
		assertEquals("12", turn());
		ack("49", false);
		advance(GeCollector.FILLING);
		change(2, BUYING, 5, 50);
		sync.gameTick();
		batch("50", 1);
		assertEquals("the turn of the last answer", "3", turn());
		// The levels can take over first, which moves the turn once more.
		GeCollectorTest f = new GeCollectorTest();
		f.paired(GE);
		f.settle();
		for (int i = 0; i < 3; i++)
		{
			f.last().respond(409, turn("2" + i, "1"));
			f.sync.gameTick();
			f.opening("1", false);
			assertEquals("2" + i, f.turn());
		}
		f.ack("8", false);
		assertFalse(f.sync.view().elsewhere);
	}

	@Test
	public void whileAnotherComputerSendsThisOneIsSilentUntilItsNextLogin()
	{
		startOffers();
		change(0, BUYING, 1, 30);
		sync.gameTick();
		batch("9", 1);
		change(0, BUYING, 2, 60);
		last().respond(409, turn("4", "9"));
		assertTrue(sync.view().elsewhere);
		assertEquals("the link is not touched", PairingCoordinator.Status.CONNECTED, sync.view().status);
		change(0, BUYING, 3, 90);
		settle();
		advance(600_000);
		sync.gameTick();
		assertEquals(4, calls.size());
		assertEquals(0, sync.view().pendingGe);
		CharacterBindingGuard character = local;
		local = new CharacterBindingGuard(GameState.LOGIN_SCREEN, HASH, Set.of());
		sync.contextChanged();
		local = character;
		settle();
		settle();
		opening("9", true);
		assertEquals("3", turn());
		last().respond(409, turn("4", "9"));
		sync.gameTick();
		assertEquals("3", slot(opening("9", true), 1).get("filled").getAsString());
		assertEquals("4", turn());
		ack("17", false);
		assertFalse(sync.view().elsewhere);
	}

	@Test
	public void endlessTurnsStop()
	{
		paired(GE);
		settle();
		for (int i = 0; i < 20; i++)
		{
			if (last().body.contains("observations"))
			{
				last().respond(409, turn("" + (i + 1), "1"));
			}
			sync.gameTick();
		}
		assertEquals(2 + 1 + GeCollector.TURNS, calls.size());
		assertTrue(sync.view().elsewhere);
		for (String bad : List.of(turn("0", "1"), turn("5", "0"), turn("5", "1").replace("\"5\"", "5"), turn("5", "1").replace(",\"turn\":\"5\"", ""),
			turn("5", "1").replace("false", "true"), gap("4").replace("}", ",\"turn\":\"5\"}")))
		{
			assertNull(bad, GeWire.parse(409, bad));
		}
		assertNotNull(GeWire.parse(409, turn("5", "1")));
	}

	@Test
	public void aStoppedStreamStartsAgainAtTheNextLogin()
	{
		startOffers();
		change(0, BUYING, 1, 30);
		sync.gameTick();
		last().respond(422, "");
		assertTrue(sync.view().geStopped);
		sync.pause();
		sync.resume();
		settle();
		assertFalse(sync.view().geStopped);
		opening("9", true);
	}

	private void assertChange(JsonArray rows, int index, int slot)
	{
		assertEquals("change", rows.get(index).getAsJsonObject().get("marker").getAsString());
		assertEquals(slot, slot(rows, index).get("slot").getAsInt());
	}

	private void assertChange(JsonArray rows, int index, int slot, GrandExchangeOfferState state, int filled)
	{
		assertChange(rows, index, slot);
		assertEquals(state.name(), slot(rows, index).get("state").getAsString());
		assertEquals(filled, slot(rows, index).get("filled").getAsInt());
	}

	/** An offer placed and confirmed in slot 0 as sequence 9. */
	private void running(GrandExchangeOfferState state, int filled)
	{
		startOffers();
		change(0, state, filled, filled * 100L);
		sync.gameTick();
		assertChange(batch("9", 1), 0, 0, state, filled);
		ack("9", false);
	}

	@Test
	public void lastFillThenFinishedStateIsOneOrdinaryChange()
	{
		for (GrandExchangeOfferState side : List.of(BUYING, SELLING))
		{
			for (int before : new int[]{0, 4})
			{
				GeCollectorTest f = new GeCollectorTest();
				f.running(side, before);
				f.change(0, side, 10, 1000);
				assertEquals(0, f.sync.view().pendingGe);
				f.sync.gameTick();
				assertEquals(4, f.calls.size());
				f.change(0, side == BUYING ? BOUGHT : SOLD, 10, 1000);
				f.sync.gameTick();
				f.assertChange(f.batch("10", 1), 0, 0, side == BUYING ? BOUGHT : SOLD, 10);
				f.ack("10", false);
				f.change(0, EMPTY, 0, 0);
				for (int i = 0; i < 20; i++)
				{
					f.sync.gameTick();
				}
				f.batch("11", 1);
				assertEquals(1, f.samples);
			}
		}
	}

	@Test
	public void tradeFilledBeforeItsFirstEventFollowsTheEmptySlot()
	{
		startOffers();
		change(3, SELLING, 10, 900);
		change(3, SOLD, 10, 900);
		sync.gameTick();
		assertChange(batch("9", 1), 0, 3, SOLD, 10);
	}

	@Test
	public void twoSlotsFinishInTheSameTick()
	{
		startOffers();
		change(0, BUYING, 0, 0);
		change(6, SELLING, 3, 300);
		change(0, BUYING, 10, 1000);
		change(6, SELLING, 10, 990);
		change(6, SOLD, 10, 990);
		change(0, BOUGHT, 10, 1000);
		sync.gameTick();
		JsonArray rows = batch("9", 4);
		assertChange(rows, 0, 0, BUYING, 0);
		assertChange(rows, 1, 6, SELLING, 3);
		assertChange(rows, 2, 6, SOLD, 10);
		assertChange(rows, 3, 0, BOUGHT, 10);
	}

	@Test
	public void finishingDuringAnUploadWaitsForThatUploadAndItsRetry()
	{
		startOffers();
		change(0, BUYING, 0, 0);
		sync.gameTick();
		String sent = last().body;
		change(0, BUYING, 10, 1000);
		last().respond(503, "");
		advance(6000);
		assertEquals(sent, last().body);
		change(0, BOUGHT, 10, 1000);
		sync.gameTick();
		assertEquals(5, calls.size());
		ack("9", false);
		assertChange(batch("10", 1), 0, 0, BOUGHT, 10);
	}

	private void reload(Runnable during)
	{
		CharacterBindingGuard stable = local;
		local = new CharacterBindingGuard(GameState.LOADING, HASH, Set.of());
		sync.contextChanged();
		during.run();
		settle();
		local = stable;
	}

	@Test
	public void finishingAcrossAMapReload()
	{
		GeCollectorTest missed = new GeCollectorTest();
		missed.running(BUYING, 0);
		missed.change(0, BUYING, 10, 1000);
		missed.reload(() -> missed.change(0, BOUGHT, 10, 1000));
		missed.sync.gameTick();
		missed.assertChange(missed.batch("10", 1), 0, 0, BOUGHT, 10);

		GeCollectorTest between = new GeCollectorTest();
		between.running(SELLING, 2);
		between.reload(() -> between.change(0, SELLING, 10, 1000));
		between.sync.gameTick();
		assertEquals(2, between.samples);
		assertEquals(4, between.calls.size());
		between.change(0, SOLD, 10, 1000);
		between.sync.gameTick();
		between.assertChange(between.batch("10", 1), 0, 0, SOLD, 10);

		GeCollectorTest collected = new GeCollectorTest();
		collected.running(BUYING, 0);
		collected.change(0, BUYING, 10, 1000);
		collected.reload(() -> collected.change(0, EMPTY, 0, 0));
		collected.sync.gameTick();
		collected.sync.gameTick();
		collected.opening("10", true);
	}

	@Test
	public void openingWaitsForAFinishingSlot()
	{
		offers[2] = offer(SELLING, 10, 1000);
		paired(GE);
		settle();
		settle();
		assertEquals(2, calls.size());
		change(2, SOLD, 10, 1000);
		sync.gameTick();
		assertEquals("SOLD", slot(opening("1", false), 2).get("state").getAsString());
	}

	@Test
	public void leavingWhileFinishingReopensWithAGap()
	{
		for (Reason reason : List.of(Reason.LOGOUT, Reason.HOP, Reason.PAUSE))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.running(BUYING, 0);
			f.change(0, BUYING, 10, 1000);
			CharacterBindingGuard stable = f.local;
			if (reason == Reason.PAUSE)
			{
				f.sync.pause();
			}
			else
			{
				f.local = new CharacterBindingGuard(reason == Reason.HOP ? GameState.HOPPING : GameState.LOGIN_SCREEN, HASH, Set.of());
			}
			f.event(0, offer(EMPTY, 0, 0));
			assertEquals(List.of(reason), f.invalid);
			f.local = stable;
			f.sync.contextChanged();
			f.sync.resume();
			f.settle();
			assertEquals(4, f.calls.size());
			f.change(0, BOUGHT, 10, 1000);
			f.sync.gameTick();
			assertEquals("BOUGHT", slot(f.opening("10", true), 1).get("state").getAsString());
			f.ack("18", false);
			f.change(0, EMPTY, 0, 0);
			f.sync.gameTick();
			f.assertChange(f.batch("19", 1), 0, 0);
		}
	}

	@Test
	public void fullQueueWhileFinishingKeepsTheFillAsAChange()
	{
		running(BUYING, 0);
		change(0, BUYING, 10, 1000);
		for (int i = 0; i < 257; i++)
		{
			change(1, i % 2 == 0 ? SELLING : EMPTY, 0, 0);
		}
		assertEquals(9, sync.view().pendingGe);
		change(0, BOUGHT, 10, 1000);
		sync.gameTick();
		JsonArray rows = batch("10", 10);
		assertEquals("gap", rows.get(0).getAsJsonObject().get("marker").getAsString());
		assertEquals("BUYING", slot(rows, 1).get("state").getAsString());
		assertChange(rows, 9, 0, BOUGHT, 10);
	}

	@Test
	public void uploadGivenUpWhileFinishingReopensWithAGap()
	{
		startOffers();
		change(0, BUYING, 0, 0);
		sync.gameTick();
		change(0, BUYING, 10, 1000);
		for (int i = 0; i < 3; i++)
		{
			last().respond(503, "");
			advance(21000);
		}
		change(0, BOUGHT, 10, 1000);
		sync.retryGe();
		ack("9", false);
		sync.gameTick();
		assertEquals("BOUGHT", slot(opening("10", true), 1).get("state").getAsString());
	}

	@Test
	public void finishedStateThatNeverComesIsReadAgainAndEndsInAGap()
	{
		GeCollectorTest lostEvent = new GeCollectorTest();
		lostEvent.running(BUYING, 0);
		lostEvent.change(0, BUYING, 10, 1000);
		lostEvent.offers[0] = offer(BOUGHT, 10, 1000);
		for (int i = 0; i < 4; i++)
		{
			lostEvent.sync.gameTick();
		}
		assertEquals(4, lostEvent.calls.size());
		lostEvent.sync.gameTick();
		lostEvent.assertChange(lostEvent.batch("10", 1), 0, 0, BOUGHT, 10);

		GeCollectorTest stuck = new GeCollectorTest();
		stuck.running(BUYING, 0);
		for (int i = 0; i < 12; i++)
		{
			stuck.change(0, BUYING, 10, 1000);
			stuck.sync.gameTick();
		}
		assertTrue(stuck.samples > 1);
		assertEquals(4, stuck.calls.size());
		stuck.change(0, BOUGHT, 10, 1000);
		stuck.sync.gameTick();
		assertEquals("BOUGHT", slot(stuck.opening("10", true), 1).get("state").getAsString());
	}

	@Test
	public void anotherOfferAfterTheLastFillBreaksContinuity()
	{
		for (GrandExchangeOffer next : List.of(offer(EMPTY, 0, 0), offer(BUYING, 3, 300), offer(SOLD, 10, 1000), offer(CANCELLED_BUY, 4, 400)))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.running(BUYING, 0);
			f.change(0, BUYING, 10, 1000);
			f.offers[0] = next;
			f.event(0, next);
			f.sync.gameTick();
			f.opening("10", true);
		}
		GeCollectorTest wrongSide = new GeCollectorTest();
		wrongSide.running(BUYING, 2);
		wrongSide.change(0, SELLING, 10, 1000);
		wrongSide.change(0, SOLD, 10, 1000);
		wrongSide.sync.gameTick();
		wrongSide.opening("10", true);
	}

	@Test
	public void impossibleOffersStillBreakContinuity()
	{
		for (GrandExchangeOffer broken : List.of(offer(BUYING, 11, 10), offer(BUYING, 0, 5), offer(BOUGHT, 9, 9)))
		{
			GeCollectorTest f = new GeCollectorTest();
			f.running(BUYING, 0);
			f.event(0, broken);
			f.sync.gameTick();
			f.opening("10", true);
		}
	}
}
