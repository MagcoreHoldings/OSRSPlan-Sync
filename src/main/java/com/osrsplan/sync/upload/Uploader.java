package com.osrsplan.sync.upload;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.osrsplan.sync.Protocol;
import com.osrsplan.sync.batch.ClosedBatch;
import com.osrsplan.sync.net.HttpResult;
import com.osrsplan.sync.net.HttpTransport;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import lombok.extern.slf4j.Slf4j;

/**
 * Sends closed batches to the submit endpoint, one request at a time, and holds the unsent ones
 * in memory up to a ceiling.
 *
 * <ul>
 * <li>{@code 200}: done. If the response's {@code manifest} differs from ours, a refetch starts.</li>
 * <li>{@code 400}: dropped, not retried.</li>
 * <li>{@code 413}: split into two halves, each with a new batch id and the same {@code seq}.</li>
 * <li>{@code 429}: kept, retried after {@code Retry-After} seconds (60 when missing or bad, at
 * least 5).</li>
 * <li>Anything else, or a network error: kept, retried after a backoff of 30 s doubling to
 * 30 min, reset by a {@code 200}.</li>
 * </ul>
 *
 * A batch over the size limits is split the same way before it is sent. A single event over the
 * limits is dropped. Past the memory ceiling the oldest unsent batch is dropped. Lost events are
 * reported in {@code dropped} on the next batch of the same account that enters the queue.
 *
 * <p>Threading: {@link #enqueue} and {@link #stop} only hand work over and never take a lock, so
 * they are safe on the client thread. Everything else (serialization, gzip, the queue, response
 * handling) runs as tasks on the {@link Scheduler}, which must run one task at a time; network
 * callbacks are handed back to it.
 */
@Slf4j
public class Uploader
{
	private final HttpTransport transport;
	private final Scheduler scheduler;
	private final Gson gson;
	private final String submitUrl;
	private final String installId;
	private final LongSupplier clock;
	private final IntSupplier manifestVersion;
	private final Runnable refetchManifest;
	private final long capBytes;
	private final long maxCompressed;
	private final long maxUncompressed;

	private final ConcurrentLinkedQueue<ClosedBatch> incoming = new ConcurrentLinkedQueue<>();
	private volatile boolean stopped;

	private final Deque<QueuedBatch> queue = new ArrayDeque<>();
	private long queuedBytes;
	private int pendingDropped;
	/** The account {@link #pendingDropped} belongs to. */
	private String pendingAccount;
	private QueuedBatch inFlight;
	private Scheduler.Cancellable retry;
	private long backoffMs = Protocol.BACKOFF_INITIAL_MS;

	public Uploader(HttpTransport transport, Scheduler scheduler, Gson gson, String submitUrl, String installId,
		LongSupplier clock, IntSupplier manifestVersion, Runnable refetchManifest)
	{
		this(transport, scheduler, gson, submitUrl, installId, clock, manifestVersion, refetchManifest,
			Protocol.QUEUE_CAP_BYTES, Protocol.MAX_COMPRESSED_BYTES, Protocol.MAX_UNCOMPRESSED_BYTES);
	}

	Uploader(HttpTransport transport, Scheduler scheduler, Gson gson, String submitUrl, String installId,
		LongSupplier clock, IntSupplier manifestVersion, Runnable refetchManifest,
		long capBytes, long maxCompressed, long maxUncompressed)
	{
		this.transport = transport;
		this.scheduler = scheduler;
		this.gson = gson;
		this.submitUrl = submitUrl;
		this.installId = installId;
		this.clock = clock;
		this.manifestVersion = manifestVersion;
		this.refetchManifest = refetchManifest;
		this.capBytes = capBytes;
		this.maxCompressed = maxCompressed;
		this.maxUncompressed = maxUncompressed;
	}

	/** Takes a closed batch. Lock-free; the work happens on the scheduler. */
	public void enqueue(ClosedBatch batch)
	{
		if (stopped)
		{
			return;
		}
		incoming.add(batch);
		scheduler.execute(this::process);
	}

	/**
	 * Stops taking batches and hands the scheduler one last best-effort pass: every queued batch
	 * is prepared there and then sent in turn without waiting, stopping at the first response that
	 * is not a success. Nothing is retried after this. Lock-free.
	 */
	public void stop()
	{
		stopped = true;
		scheduler.execute(this::finalPass);
	}

	void process()
	{
		takeIncoming();
		if (!stopped)
		{
			pump();
		}
	}

	private void takeIncoming()
	{
		ClosedBatch b;
		while ((b = incoming.poll()) != null)
		{
			String account = b.getIdentity().getAccount();
			QueuedBatch q = QueuedBatch.of(gson, b, account.equals(pendingAccount) ? pendingDropped : 0);
			if (q.eventCount() == 0)
			{
				pendingDropped = q.getDropped();
				pendingAccount = account;
				log.debug("Every event of batch {} was over the per-event limits; dropped", q.getBatchId());
				continue;
			}
			pendingDropped = 0;
			queue.addLast(q);
			queuedBytes += q.getBytes();
			enforceCap();
		}
	}

	private void enforceCap()
	{
		Iterator<QueuedBatch> it = queue.iterator();
		while (queuedBytes > capBytes && it.hasNext())
		{
			QueuedBatch oldest = it.next();
			if (oldest == inFlight)
			{
				continue;
			}
			it.remove();
			queuedBytes -= oldest.getBytes();
			lose(oldest, oldest.eventCount());
			log.debug("Unsent batches over the memory ceiling; dropped batch {} ({} events)", oldest.getBatchId(),
				oldest.eventCount());
		}
	}

	/**
	 * Records lost events, and the batch's own dropped count, for the next batch of the same account.
	 * A count left from another account is not carried into this one's.
	 */
	private void lose(QueuedBatch batch, int events)
	{
		String account = batch.getIdentity().getAccount();
		if (!account.equals(pendingAccount))
		{
			pendingDropped = 0;
			pendingAccount = account;
		}
		pendingDropped += events + batch.getDropped();
	}

	private void pump()
	{
		if (stopped || inFlight != null || retry != null)
		{
			return;
		}
		byte[] body = prepareHead();
		if (body == null)
		{
			return;
		}
		QueuedBatch sent = queue.peekFirst();
		inFlight = sent;
		transport.postGzipJson(submitUrl, body, r -> scheduler.execute(() -> onResult(sent, r)));
	}

	/**
	 * The gzip body of the head of the queue, splitting or dropping heads that are too large.
	 *
	 * @return the body, or null when the queue is empty
	 */
	private byte[] prepareHead()
	{
		while (!queue.isEmpty())
		{
			QueuedBatch head = queue.peekFirst();
			long sentAt = clock.getAsLong();
			if (head.rawLength(gson, installId, sentAt) <= maxUncompressed)
			{
				byte[] body = head.gzip(gson, installId, sentAt);
				if (body.length <= maxCompressed)
				{
					return body;
				}
			}
			splitHead();
		}
		return null;
	}

	/** Replaces the head with its two halves, or drops it when it is a single event. */
	private void splitHead()
	{
		QueuedBatch head = queue.removeFirst();
		queuedBytes -= head.getBytes();
		if (head.eventCount() <= 1)
		{
			lose(head, head.eventCount());
			log.debug("Dropped an event too large to send");
			return;
		}
		QueuedBatch[] halves = head.split();
		queue.addFirst(halves[1]);
		queue.addFirst(halves[0]);
		queuedBytes += halves[0].getBytes() + halves[1].getBytes();
	}

	void onResult(QueuedBatch batch, HttpResult result)
	{
		if (inFlight != batch || stopped)
		{
			return;
		}
		inFlight = null;
		int code = result.getCode();
		if (code == 200)
		{
			remove(batch);
			backoffMs = Protocol.BACKOFF_INITIAL_MS;
			checkManifest(result.getBody());
		}
		else if (code == 400)
		{
			log.debug("Batch {} rejected as malformed; dropped", batch.getBatchId());
			remove(batch);
		}
		else if (code == 413)
		{
			if (queue.peekFirst() == batch)
			{
				splitHead();
			}
		}
		else if (code == 429)
		{
			scheduleRetry(retryAfterMs(result.getRetryAfter()));
			return;
		}
		else
		{
			scheduleRetry(backoffMs);
			backoffMs = Math.min(backoffMs * 2, Protocol.BACKOFF_MAX_MS);
			return;
		}
		pump();
	}

	private void finalPass()
	{
		if (retry != null)
		{
			retry.cancel();
			retry = null;
		}
		takeIncoming();
		List<byte[]> bodies = new ArrayList<>();
		byte[] body;
		while ((body = prepareHead()) != null)
		{
			bodies.add(body);
			QueuedBatch done = queue.removeFirst();
			queuedBytes -= done.getBytes();
		}
		sendInTurn(bodies, 0);
	}

	/** Sends prepared bodies one after another from the network callbacks; no work but the next send. */
	private void sendInTurn(List<byte[]> bodies, int index)
	{
		if (index >= bodies.size())
		{
			return;
		}
		transport.postGzipJson(submitUrl, bodies.get(index), r ->
		{
			int code = r.getCode();
			if (code == 200 || code == 400 || code == 413)
			{
				sendInTurn(bodies, index + 1);
			}
		});
	}

	private void remove(QueuedBatch batch)
	{
		if (queue.remove(batch))
		{
			queuedBytes -= batch.getBytes();
		}
	}

	private void scheduleRetry(long delayMs)
	{
		retry = scheduler.schedule(this::retryNow, delayMs);
	}

	private void retryNow()
	{
		retry = null;
		pump();
	}

	private void checkManifest(String body)
	{
		if (body == null)
		{
			return;
		}
		try
		{
			JsonElement e = gson.fromJson(body, JsonElement.class);
			if (e != null && e.isJsonObject())
			{
				JsonObject o = e.getAsJsonObject();
				if (o.has("manifest") && o.get("manifest").isJsonPrimitive()
					&& o.get("manifest").getAsInt() != manifestVersion.getAsInt())
				{
					refetchManifest.run();
				}
			}
		}
		catch (RuntimeException ex)
		{
			log.debug("Unreadable submit response", ex);
		}
	}

	static long retryAfterMs(String header)
	{
		if (header == null)
		{
			return Protocol.RETRY_AFTER_DEFAULT_MS;
		}
		try
		{
			long seconds = Long.parseLong(header.trim());
			if (seconds < 0 || seconds > Long.MAX_VALUE / 1000)
			{
				return Protocol.RETRY_AFTER_DEFAULT_MS;
			}
			return Math.max(Protocol.RETRY_AFTER_MIN_MS, seconds * 1000);
		}
		catch (NumberFormatException e)
		{
			return Protocol.RETRY_AFTER_DEFAULT_MS;
		}
	}

	int queuedBatches()
	{
		return queue.size();
	}

	long queuedBytes()
	{
		return queuedBytes;
	}

	int pendingDropped()
	{
		return pendingDropped;
	}
}
