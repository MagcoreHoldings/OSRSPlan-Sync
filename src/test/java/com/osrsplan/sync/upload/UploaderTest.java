package com.osrsplan.sync.upload;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.osrsplan.sync.Protocol;
import com.osrsplan.sync.batch.ClosedBatch;
import com.osrsplan.sync.batch.Identity;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.net.HttpResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Before;
import org.junit.Test;

public class UploaderTest
{
	private static final String URL = "https://osrsplan.com/api/plugin/submit";

	private Fakes.Transport transport;
	private Fakes.Scheduler scheduler;
	private AtomicInteger refetches;
	private Uploader uploader;

	@Before
	public void setUp()
	{
		transport = new Fakes.Transport();
		scheduler = new Fakes.Scheduler();
		refetches = new AtomicInteger();
		uploader = new Uploader(transport, scheduler, Fakes.GSON, URL, "install", () -> 1000L, () -> 3,
			refetches::incrementAndGet);
	}

	@Test
	public void successRemovesTheBatch()
	{
		ClosedBatch b = Fakes.batch(1, 3, 0);
		uploader.enqueue(b);
		assertEquals(1, transport.posts.size());
		assertEquals(URL, transport.last().url);
		assertEquals(b.getBatchId(), transport.last().batchId());

		transport.last().respond(200);
		assertEquals(0, uploader.queuedBatches());
		assertEquals(0, uploader.queuedBytes());
		assertEquals(1, transport.posts.size());
		assertTrue(scheduler.scheduled.isEmpty());
	}

	@Test
	public void oneRequestInFlight()
	{
		ClosedBatch first = Fakes.batch(1, 2, 0);
		ClosedBatch second = Fakes.batch(2, 2, 0);
		uploader.enqueue(first);
		uploader.enqueue(second);
		assertEquals("second waits for the first", 1, transport.posts.size());

		transport.last().respond(200);
		assertEquals(2, transport.posts.size());
		assertEquals(second.getBatchId(), transport.last().batchId());
	}

	@Test
	public void badRequestDropsWithoutRetry()
	{
		uploader.enqueue(Fakes.batch(1, 2, 0));
		transport.last().respond(400);
		assertEquals(0, uploader.queuedBatches());
		assertEquals(1, transport.posts.size());
		assertTrue(scheduler.scheduled.isEmpty());
	}

	@Test
	public void tooLargeSendsTwoHalvesWithNewIdsAndTheOriginalSeq()
	{
		ClosedBatch b = Fakes.batch(77, 5, 0);
		uploader.enqueue(b);
		transport.last().respond(413);

		assertEquals(2, transport.posts.size());
		JsonObject first = transport.last().json();
		assertEquals(2, first.getAsJsonArray("events").size());
		assertEquals(77, first.get("seq").getAsInt());
		assertNotEquals(b.getBatchId(), first.get("batch").getAsString());
		assertEquals("first event of the batch leads the first half", 0,
			first.getAsJsonArray("events").get(0).getAsJsonObject().get("tk").getAsInt());

		transport.last().respond(200);
		assertEquals(3, transport.posts.size());
		JsonObject second = transport.last().json();
		assertEquals(3, second.getAsJsonArray("events").size());
		assertEquals(77, second.get("seq").getAsInt());
		assertNotEquals(b.getBatchId(), second.get("batch").getAsString());
		assertNotEquals(first.get("batch").getAsString(), second.get("batch").getAsString());

		transport.last().respond(200);
		assertEquals(0, uploader.queuedBatches());
	}

	@Test
	public void tooManyRequestsWaitsRetryAfter()
	{
		ClosedBatch b = Fakes.batch(1, 2, 0);
		uploader.enqueue(b);
		transport.last().respond(429, null, "120");
		assertEquals(1, scheduler.scheduled.size());
		assertEquals(120_000L, scheduler.last().delayMs);

		uploader.enqueue(Fakes.batch(2, 2, 0));
		assertEquals("nothing is sent while waiting", 1, transport.posts.size());

		scheduler.last().run();
		assertEquals(2, transport.posts.size());
		assertEquals("the same batch is retried", b.getBatchId(), transport.last().batchId());
	}

	@Test
	public void retryAfterDefaultsToSixtySeconds()
	{
		uploader.enqueue(Fakes.batch(1, 1, 0));
		transport.last().respond(429, null, null);
		assertEquals(60_000L, scheduler.last().delayMs);
		scheduler.last().run();
		transport.last().respond(429, null, "soon");
		assertEquals(60_000L, scheduler.last().delayMs);
		scheduler.last().run();
		transport.last().respond(429, null, "-5");
		assertEquals(60_000L, scheduler.last().delayMs);
	}

	@Test
	public void retryAfterHasAFiveSecondFloor()
	{
		uploader.enqueue(Fakes.batch(1, 1, 0));
		transport.last().respond(429, null, "0");
		assertEquals(5_000L, scheduler.last().delayMs);
		scheduler.last().run();
		transport.last().respond(429, null, "2");
		assertEquals(5_000L, scheduler.last().delayMs);
		scheduler.last().run();
		transport.last().respond(429, null, "7");
		assertEquals(7_000L, scheduler.last().delayMs);
	}

	@Test
	public void serverErrorsBackOffDoublingToThirtyMinutesAndResetOnSuccess()
	{
		ClosedBatch b = Fakes.batch(1, 2, 0);
		uploader.enqueue(b);
		long[] expected = {30_000, 60_000, 120_000, 240_000, 480_000, 960_000, 1_800_000, 1_800_000};
		for (int i = 0; i < expected.length; i++)
		{
			if (i % 2 == 0)
			{
				transport.last().respond(503);
			}
			else
			{
				transport.last().callback.accept(HttpResult.networkError());
			}
			assertEquals("retry " + i, expected[i], scheduler.last().delayMs);
			assertEquals(b.getBatchId(), transport.last().batchId());
			scheduler.last().run();
		}
		transport.last().respond(200);

		uploader.enqueue(Fakes.batch(2, 2, 0));
		transport.last().respond(500);
		assertEquals("reset after a success", 30_000L, scheduler.last().delayMs);
	}

	@Test
	public void manifestIsRefetchedWhenTheServerHasAnotherVersion()
	{
		uploader.enqueue(Fakes.batch(1, 1, 0));
		transport.last().respond(200, "{\"ok\":true,\"manifest\":3}", null);
		assertEquals(0, refetches.get());

		uploader.enqueue(Fakes.batch(2, 1, 0));
		transport.last().respond(200, "{\"ok\":true,\"manifest\":4}", null);
		assertEquals(1, refetches.get());
	}

	@Test
	public void memoryCeilingDropsTheOldestAndTheNextBatchReportsIt()
	{
		uploader.enqueue(Fakes.batch(1, 1, 0));
		assertEquals("batch 1 is in flight", 1, transport.posts.size());

		int seq = 2;
		int eventsPerBatch = 10;
		while (uploader.pendingDropped() == 0)
		{
			uploader.enqueue(Fakes.batch(seq++, eventsPerBatch, 100 * 1024));
			assertTrue(seq < 200);
		}
		assertTrue(uploader.queuedBytes() <= Protocol.QUEUE_CAP_BYTES);
		assertTrue("over 64 MB was pushed", (seq - 2) * eventsPerBatch * 100L * 1024 > Protocol.QUEUE_CAP_BYTES);
		assertEquals(eventsPerBatch, uploader.pendingDropped());

		int reportingSeq = seq;
		uploader.enqueue(Fakes.batch(seq++, 1, 0));
		assertEquals(0, uploader.pendingDropped());

		List<Integer> seqs = new ArrayList<>();
		int reported = -1;
		transport.last().respond(200);
		while (uploader.queuedBatches() > 0)
		{
			JsonObject sent = transport.last().json();
			seqs.add(sent.get("seq").getAsInt());
			if (sent.get("dropped").getAsInt() > 0)
			{
				assertEquals(-1, reported);
				reported = sent.get("seq").getAsInt();
				assertEquals(eventsPerBatch, sent.get("dropped").getAsInt());
			}
			transport.last().respond(200);
		}
		assertEquals("the in-flight batch is never the one dropped; batch 2 is", Integer.valueOf(3), seqs.get(0));
		assertEquals(reportingSeq, reported);
	}

	@Test
	public void batchOverTwoMegabytesCompressedIsSplitBeforeSending()
	{
		Random random = new Random(42);
		List<JsonObject> events = new ArrayList<>();
		for (int i = 0; i < 32; i++)
		{
			byte[] noise = new byte[75_000];
			random.nextBytes(noise);
			JsonObject e = Events.session(1L, i, Events.STATE_LOGIN, 302);
			e.addProperty("p", Base64.getEncoder().encodeToString(noise));
			events.add(e);
		}
		ClosedBatch b = Fakes.batch(12, events);
		uploader.enqueue(b);

		assertEquals(1, transport.posts.size());
		Fakes.Post first = transport.last();
		assertTrue(first.body.length <= Protocol.MAX_COMPRESSED_BYTES);
		assertEquals(16, first.events());
		assertEquals(12, first.json().get("seq").getAsInt());
		assertNotEquals(b.getBatchId(), first.batchId());

		first.respond(200);
		assertEquals(16, transport.last().events());
		assertEquals(12, transport.last().json().get("seq").getAsInt());
	}

	@Test
	public void singleOversizedEventIsDroppedAndCounted()
	{
		byte[] noise = new byte[3_000_000];
		new Random(7).nextBytes(noise);
		JsonObject huge = Events.session(1L, 0, Events.STATE_LOGIN, 302);
		huge.addProperty("p", Base64.getEncoder().encodeToString(noise));
		uploader.enqueue(Fakes.batch(1, Arrays.asList(huge)));

		assertEquals(0, transport.posts.size());
		assertEquals(0, uploader.queuedBatches());
		assertEquals(1, uploader.pendingDropped());

		uploader.enqueue(Fakes.batch(2, 1, 0));
		assertEquals(1, transport.last().json().get("dropped").getAsInt());
	}

	@Test
	public void batchOverTheUncompressedLimitIsSplit()
	{
		Uploader small = new Uploader(transport, scheduler, Fakes.GSON, URL, "install", () -> 1000L, () -> 3,
			() ->
			{
			}, Protocol.QUEUE_CAP_BYTES, Protocol.MAX_COMPRESSED_BYTES, 2_000);
		small.enqueue(Fakes.batch(5, 8, 300));
		assertTrue(transport.last().events() < 8);
		assertTrue(Fakes.gunzip(transport.last().body).length <= 2_000);
	}

	@Test
	public void stopSendsWhatIsQueuedOnceWithoutRetries()
	{
		uploader.enqueue(Fakes.batch(1, 1, 0));
		transport.last().respond(503);
		assertEquals(1, scheduler.scheduled.size());
		Fakes.Task retry = scheduler.last();

		uploader.enqueue(Fakes.batch(2, 1, 0));
		uploader.enqueue(Fakes.batch(3, 1, 0));
		uploader.stop();
		assertTrue("the pending retry is cancelled", retry.cancelled);
		assertEquals("one last attempt, one request at a time", 2, transport.posts.size());
		assertEquals(1, transport.last().json().get("seq").getAsInt());

		transport.last().respond(200);
		assertEquals(3, transport.posts.size());
		assertEquals(2, transport.last().json().get("seq").getAsInt());
		transport.last().respond(500);
		assertEquals("the pass stops at the first failure", 3, transport.posts.size());
		assertEquals("no retry after stop", 1, scheduler.scheduled.size());

		uploader.enqueue(Fakes.batch(4, 1, 0));
		assertEquals("nothing is taken after stop", 3, transport.posts.size());
	}

	@Test
	public void theFinalPassMovesOnAfterARejectedOrTooLargeBatch()
	{
		uploader.enqueue(Fakes.batch(1, 1, 0));
		transport.last().respond(503);
		uploader.enqueue(Fakes.batch(2, 1, 0));
		uploader.enqueue(Fakes.batch(3, 1, 0));
		uploader.stop();

		transport.last().respond(400);
		assertEquals("a 400 moves on", 3, transport.posts.size());
		assertEquals(2, transport.last().json().get("seq").getAsInt());
		transport.last().respond(413);
		assertEquals("a 413 moves on", 4, transport.posts.size());
		assertEquals(3, transport.last().json().get("seq").getAsInt());
	}

	@Test
	public void aResponseArrivingAfterStopChangesNothing()
	{
		String[][] responses = {{"200", "{\"ok\":true,\"manifest\":9}", null}, {"503", null, null},
			{"429", null, "30"}, {"413", null, null}};
		for (String[] r : responses)
		{
			setUp();
			uploader.enqueue(Fakes.batch(1, 4, 0));
			uploader.enqueue(Fakes.batch(2, 1, 0));
			Fakes.Post inFlight = transport.last();
			uploader.stop();
			int posts = transport.posts.size();

			inFlight.respond(Integer.parseInt(r[0]), r[1], r[2]);
			assertEquals(r[0] + ": no manifest refetch", 0, refetches.get());
			assertTrue(r[0] + ": no retry", scheduler.scheduled.isEmpty());
			assertEquals(r[0] + ": no new request", posts, transport.posts.size());
		}
	}

	@Test
	public void handOffIsQueuedForTheSchedulerAndTakesNoLock()
	{
		Fakes.DeferredScheduler deferred = new Fakes.DeferredScheduler();
		Uploader u = new Uploader(transport, deferred, Fakes.GSON, URL, "install", () -> 1000L, () -> 3, () ->
		{
		});
		u.enqueue(Fakes.batch(1, 2, 0));
		assertEquals("nothing is serialized or sent on the calling thread", 0, transport.posts.size());
		deferred.runAll();
		assertEquals(1, transport.posts.size());
		transport.last().respond(200);
		assertEquals("the response is handled on the scheduler too", 1, u.queuedBatches());
		deferred.runAll();
		assertEquals(0, u.queuedBatches());

		u.enqueue(Fakes.batch(2, 2, 0));
		u.stop();
		assertEquals("the final pass also runs on the scheduler", 1, transport.posts.size());
		deferred.runAll();
		assertEquals(2, transport.posts.size());
	}

	@Test
	public void droppedCountOfADroppedBatchIsCarriedForward()
	{
		Uploader small = new Uploader(transport, scheduler, Fakes.GSON, URL, "install", () -> 1000L, () -> 3,
			() ->
			{
			}, 2_000, Protocol.MAX_COMPRESSED_BYTES, Protocol.MAX_UNCOMPRESSED_BYTES);
		small.enqueue(Fakes.batch(1, 1, 0));
		Fakes.Post first = transport.last();

		small.enqueue(Fakes.batch(2, 10, 200));
		assertEquals("batch 2 is over the ceiling and dropped", 10, small.pendingDropped());
		small.enqueue(Fakes.batch(3, 1, 0));
		assertEquals("batch 3 now carries dropped 10", 0, small.pendingDropped());
		small.enqueue(Fakes.batch(4, 10, 200));
		assertEquals("batches 3 (1 event, carrying 10) and 4 (10 events) are dropped", 21, small.pendingDropped());
		small.enqueue(Fakes.batch(5, 1, 0));

		first.respond(200);
		JsonObject sent = transport.last().json();
		assertEquals(5, sent.get("seq").getAsInt());
		assertEquals(21, sent.get("dropped").getAsInt());
	}

	@Test
	public void droppedCountGoesWithTheFirstHalfOfASplitOnly()
	{
		byte[] noise = new byte[3_000_000];
		new Random(9).nextBytes(noise);
		JsonObject huge = Events.session(1L, 0, Events.STATE_LOGIN, 302);
		huge.addProperty("p", Base64.getEncoder().encodeToString(noise));
		uploader.enqueue(Fakes.batch(1, Arrays.asList(huge)));
		uploader.enqueue(Fakes.batch(2, 4, 0));
		assertEquals(1, transport.last().json().get("dropped").getAsInt());

		transport.last().respond(413);
		JsonObject firstHalf = transport.last().json();
		assertEquals(1, firstHalf.get("dropped").getAsInt());
		transport.last().respond(200);
		JsonObject secondHalf = transport.last().json();
		assertEquals(0, secondHalf.get("dropped").getAsInt());
		assertEquals(2, secondHalf.get("seq").getAsInt());
	}

	/** A session event padded with {@code fill} so that it serializes to exactly {@code bytes}. */
	private static JsonObject eventOf(int bytes, char fill)
	{
		JsonObject e = Events.session(1L, 0, Events.STATE_LOGIN, 302);
		e.addProperty("p", "");
		int base = Fakes.GSON.toJson(e).getBytes(StandardCharsets.UTF_8).length;
		char[] pad = new char[bytes - base];
		Arrays.fill(pad, fill);
		e.addProperty("p", new String(pad));
		assertEquals(bytes, Fakes.GSON.toJson(e).getBytes(StandardCharsets.UTF_8).length);
		return e;
	}

	/** A session event holding exactly {@code n} arrays and objects in its text, its own braces included. */
	private static JsonObject eventWithContainers(int n)
	{
		JsonObject e = Events.session(1L, 0, Events.STATE_LOGIN, 302);
		char[] pad = new char[n - 1];
		Arrays.fill(pad, '[');
		e.addProperty("p", new String(pad));
		return e;
	}

	@Test
	public void anEventOfExactlyFourMegabytesIsSentAndOneByteMoreIsDropped()
	{
		assertTrue(QueuedBatch.withinEventLimits(Fakes.GSON.toJson(eventOf(Protocol.MAX_EVENT_BYTES, 'a'))
			.getBytes(StandardCharsets.UTF_8)));
		assertEquals(4 * 1024 * 1024, Protocol.MAX_EVENT_BYTES);

		JsonObject small = Events.session(2L, 1, Events.STATE_HOP, 302);
		uploader.enqueue(Fakes.batch(1, Arrays.asList(eventOf(Protocol.MAX_EVENT_BYTES + 1, 'a'), small,
			eventOf(Protocol.MAX_EVENT_BYTES, 'a'))));
		JsonObject sent = transport.last().json();
		assertEquals(2, sent.getAsJsonArray("events").size());
		assertEquals("hop", sent.getAsJsonArray("events").get(0).getAsJsonObject().get("state").getAsString());
		assertEquals("dropped before it was queued, reported with its own batch", 1, sent.get("dropped").getAsInt());
	}

	@Test
	public void anEventOfExactlyOneHundredThousandContainersIsSentAndOneMoreIsDropped()
	{
		JsonObject atLimit = eventWithContainers(Protocol.MAX_EVENT_CONTAINERS);
		JsonObject over = eventWithContainers(Protocol.MAX_EVENT_CONTAINERS + 1);
		assertTrue(QueuedBatch.withinEventLimits(Fakes.GSON.toJson(atLimit).getBytes(StandardCharsets.UTF_8)));
		assertEquals(100_000, Protocol.MAX_EVENT_CONTAINERS);

		uploader.enqueue(Fakes.batch(1, Arrays.asList(over, atLimit)));
		JsonObject sent = transport.last().json();
		assertEquals(1, sent.getAsJsonArray("events").size());
		assertEquals(1, sent.get("dropped").getAsInt());
	}

	@Test
	public void objectsAndArraysAreCountedNotOnlyStrings()
	{
		JsonObject e = Events.session(1L, 0, Events.STATE_LOGIN, 302);
		JsonArray rows = new JsonArray();
		for (int i = 0; i < Protocol.MAX_EVENT_CONTAINERS; i++)
		{
			rows.add(new JsonArray());
		}
		e.add("rows", rows);
		assertTrue("100,002 with the event's object and the outer array",
			!QueuedBatch.withinEventLimits(Fakes.GSON.toJson(e).getBytes(StandardCharsets.UTF_8)));
		rows.remove(0);
		assertTrue("100,001", !QueuedBatch.withinEventLimits(Fakes.GSON.toJson(e).getBytes(StandardCharsets.UTF_8)));
		rows.remove(0);
		assertTrue(QueuedBatch.withinEventLimits(Fakes.GSON.toJson(e).getBytes(StandardCharsets.UTF_8)));
	}

	@Test
	public void aBatchWhoseEveryEventIsOverALimitIsNotSentAndTheNextCarriesTheCount()
	{
		uploader.enqueue(Fakes.batch(1, Arrays.asList(eventWithContainers(Protocol.MAX_EVENT_CONTAINERS + 1),
			eventWithContainers(Protocol.MAX_EVENT_CONTAINERS + 5))));
		assertEquals(0, transport.posts.size());
		assertEquals(0, uploader.queuedBatches());
		assertEquals(2, uploader.pendingDropped());

		uploader.enqueue(Fakes.batch(2, 1, 0));
		assertEquals(2, transport.last().json().get("dropped").getAsInt());
	}

	@Test
	public void oneAccountsDroppedCountIsNotReportedInAnothersBatch()
	{
		uploader.enqueue(Fakes.batch(1, Arrays.asList(eventWithContainers(Protocol.MAX_EVENT_CONTAINERS + 1))));
		assertEquals(1, uploader.pendingDropped());

		Identity other = new Identity("1234567890", "STANDARD", "Alt Name", 302, Arrays.asList("MEMBERS"));
		uploader.enqueue(new ClosedBatch(UUID.randomUUID().toString(), 2, other, 3,
			Arrays.asList(Events.session(1000L, 1, Events.STATE_LOGIN, 302))));
		JsonObject sent = transport.last().json();
		assertEquals("1234567890", sent.get("account").getAsString());
		assertEquals(0, sent.get("dropped").getAsInt());
	}

	@Test
	public void eventsLostFromOneAccountsBatchAreNotReportedInAnothers()
	{
		uploader.enqueue(Fakes.batch(1, 1, 0));
		transport.last().respond(413);
		assertEquals("a single event still too large", 1, uploader.pendingDropped());

		Identity other = new Identity("1234567890", "STANDARD", "Alt Name", 302, Arrays.asList("MEMBERS"));
		uploader.enqueue(new ClosedBatch(UUID.randomUUID().toString(), 2, other, 3,
			Arrays.asList(Events.session(1000L, 1, Events.STATE_LOGIN, 302))));
		assertEquals(0, transport.last().json().get("dropped").getAsInt());
		transport.last().respond(413);

		uploader.enqueue(new ClosedBatch(UUID.randomUUID().toString(), 3, other, 3,
			Arrays.asList(Events.session(2000L, 2, Events.STATE_LOGIN, 302))));
		assertEquals("only the other account's own lost event", 1, transport.last().json().get("dropped").getAsInt());
	}

	@Test
	public void aLossFromOneAccountIsNotAddedToAnothersLossQueuedBehindIt()
	{
		Identity other = new Identity("1234567890", "STANDARD", "Alt Name", 302, Arrays.asList("MEMBERS"));
		uploader.enqueue(Fakes.batch(1, 1, 0));
		uploader.enqueue(new ClosedBatch(UUID.randomUUID().toString(), 2, other, 3,
			Arrays.asList(Events.session(1000L, 1, Events.STATE_LOGIN, 302))));
		transport.last().respond(413);
		assertEquals(1, uploader.pendingDropped());
		assertEquals("the other account's batch goes next", "1234567890",
			transport.last().json().get("account").getAsString());
		transport.last().respond(413);

		uploader.enqueue(new ClosedBatch(UUID.randomUUID().toString(), 3, other, 3,
			Arrays.asList(Events.session(2000L, 2, Events.STATE_LOGIN, 302))));
		assertEquals("only the other account's own lost event", 1, transport.last().json().get("dropped").getAsInt());
	}
}
