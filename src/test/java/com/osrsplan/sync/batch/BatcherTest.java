package com.osrsplan.sync.batch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.osrsplan.sync.event.Events;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Before;
import org.junit.Test;

public class BatcherTest
{
	private static final Identity MAIN = new Identity("111", "STANDARD", "Zezima", 302, Arrays.asList("MEMBERS"));

	private final List<ClosedBatch> closed = new ArrayList<>();
	private final AtomicInteger seq = new AtomicInteger(41);
	private final AtomicInteger manifest = new AtomicInteger(3);
	private final AtomicLong clock = new AtomicLong(1_000_000L);
	private Batcher batcher;

	@Before
	public void setUp()
	{
		batcher = new Batcher(closed::add, seq::incrementAndGet, manifest::get, clock::get, 5 * 60 * 1000L);
	}

	private static com.google.gson.JsonObject event()
	{
		return Events.session(1L, 1, Events.STATE_IDLE, 302);
	}

	@Test
	public void nothingIsQueuedWithoutAnAccount()
	{
		assertFalse(batcher.add(null, event()));
		assertEquals(0, batcher.openEventCount());
		assertNull(batcher.close());
		assertTrue(closed.isEmpty());
		assertEquals("no sequence number is used", 41, seq.get());
	}

	@Test
	public void anotherAccountClosesTheOpenBatch()
	{
		batcher.add(MAIN, event());
		batcher.add(MAIN, event());
		Identity alt = new Identity("222", "STANDARD", "Alt", 302, Arrays.asList("MEMBERS"));
		batcher.add(alt, event());

		assertEquals(1, closed.size());
		assertEquals("111", closed.get(0).getIdentity().getAccount());
		assertEquals(2, closed.get(0).getEvents().size());
		assertEquals(1, batcher.openEventCount());
		assertEquals("222", batcher.close().getIdentity().getAccount());
	}

	@Test
	public void anotherProfileClosesTheOpenBatch()
	{
		batcher.add(MAIN, event());
		Identity league = new Identity("111", "DEMONIC_PACTS_LEAGUE", "Zezima", 491, Arrays.asList("SEASONAL"));
		batcher.add(league, event());
		assertEquals(1, closed.size());
		assertEquals("STANDARD", closed.get(0).getIdentity().getProfile());
	}

	@Test
	public void anotherWorldClosesTheOpenBatchSoItKeepsTheWorldItsEventsHappenedOn()
	{
		batcher.add(MAIN, event());
		batcher.add(new Identity("111", "STANDARD", "Zezima", 303, Arrays.asList("MEMBERS")), event());
		assertEquals(1, closed.size());
		assertEquals(302, closed.get(0).getIdentity().getWorld());
		assertEquals(303, batcher.close().getIdentity().getWorld());
	}

	@Test
	public void closedBatchCarriesSeqManifestAndTheLatestKnownIdentity()
	{
		batcher.add(new Identity("111", "STANDARD", null, 302, Arrays.asList("MEMBERS")), event());
		batcher.add(new Identity("111", "STANDARD", "Zezima", 302, Arrays.asList("MEMBERS")), event());
		batcher.add(new Identity("111", "STANDARD", null, 302, Arrays.asList("MEMBERS")), event());
		manifest.set(4);
		ClosedBatch b = batcher.close();
		assertEquals(42, b.getSeq());
		assertEquals(4, b.getManifestVersion());
		assertEquals("a known name is not lost to a later unknown one", "Zezima", b.getIdentity().getName());
		assertEquals(3, b.getEvents().size());

		batcher.add(MAIN, event());
		assertTrue("each batch gets a new id", !b.getBatchId().equals(batcher.close().getBatchId()));
	}

	@Test
	public void batchClosesAfterFiveMinutes()
	{
		batcher.add(MAIN, event());
		clock.addAndGet(5 * 60 * 1000L - 1);
		batcher.tick();
		assertTrue(closed.isEmpty());
		clock.addAndGet(1);
		batcher.tick();
		assertEquals(1, closed.size());
		batcher.tick();
		assertEquals("an empty batch never closes", 1, closed.size());
	}
}
