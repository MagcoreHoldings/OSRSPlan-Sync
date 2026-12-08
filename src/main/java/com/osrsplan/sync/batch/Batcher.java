package com.osrsplan.sync.batch;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/**
 * Holds the open batch. Collectors add events from the client thread; the batch is closed from
 * the client thread or at shutdown, so every method is synchronized and none of them blocks.
 */
public class Batcher
{
	private final Consumer<ClosedBatch> sink;
	private final IntSupplier nextSeq;
	private final IntSupplier manifestVersion;
	private final LongSupplier clock;
	private final long maxAgeMs;

	private Identity identity;
	private List<JsonObject> events;
	private long openedAt;

	/**
	 * @param sink receives each closed batch
	 * @param nextSeq returns the next batch sequence number (and remembers it)
	 * @param manifestVersion the version of the manifest in use
	 * @param clock epoch milliseconds
	 * @param maxAgeMs an open batch older than this closes on {@link #tick()}
	 */
	public Batcher(Consumer<ClosedBatch> sink, IntSupplier nextSeq, IntSupplier manifestVersion, LongSupplier clock, long maxAgeMs)
	{
		this.sink = sink;
		this.nextSeq = nextSeq;
		this.manifestVersion = manifestVersion;
		this.clock = clock;
		this.maxAgeMs = maxAgeMs;
	}

	/**
	 * Adds an event to the open batch. Nothing is queued without an identity (the account hash is
	 * -1). An identity of another account or profile closes the open batch first.
	 *
	 * @return whether the event was queued
	 */
	public synchronized boolean add(Identity who, JsonObject event)
	{
		if (who == null || event == null)
		{
			return false;
		}
		if (events != null && !identity.sameBatchAs(who))
		{
			close();
		}
		if (events == null)
		{
			events = new ArrayList<>();
			openedAt = clock.getAsLong();
			identity = who;
		}
		else
		{
			identity = who.withNameFrom(identity);
		}
		events.add(event);
		return true;
	}

	/** Closes the open batch when it belongs to another account or profile than {@code who}. */
	public synchronized void closeIfNotFor(Identity who)
	{
		if (events != null && !identity.sameBatchAs(who))
		{
			close();
		}
	}

	/** Closes the open batch once it is old enough. Called every game tick. */
	public synchronized void tick()
	{
		if (events != null && clock.getAsLong() - openedAt >= maxAgeMs)
		{
			close();
		}
	}

	/**
	 * Closes the open batch if it has events and hands it to the sink.
	 *
	 * @return the closed batch, or null when there was nothing to close
	 */
	public synchronized ClosedBatch close()
	{
		if (events == null || events.isEmpty())
		{
			events = null;
			return null;
		}
		ClosedBatch batch = new ClosedBatch(UUID.randomUUID().toString(), nextSeq.getAsInt(), identity,
			manifestVersion.getAsInt(), events);
		events = null;
		identity = null;
		sink.accept(batch);
		return batch;
	}

	public synchronized int openEventCount()
	{
		return events == null ? 0 : events.size();
	}
}
