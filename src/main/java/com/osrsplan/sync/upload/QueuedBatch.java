package com.osrsplan.sync.upload;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.osrsplan.sync.Protocol;
import com.osrsplan.sync.batch.ClosedBatch;
import com.osrsplan.sync.batch.Identity;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import lombok.Getter;

/**
 * A closed batch waiting to be sent, with each event already serialized. Its size in memory is
 * the serialized size of its events.
 */
@Getter
final class QueuedBatch
{
	private static final byte[] EVENTS_END = "]}".getBytes(StandardCharsets.UTF_8);

	private final String batchId;
	private final int seq;
	private final Identity identity;
	private final int manifestVersion;
	private final int dropped;
	private final List<byte[]> events;
	private final long bytes;

	QueuedBatch(String batchId, int seq, Identity identity, int manifestVersion, int dropped, List<byte[]> events)
	{
		this.batchId = batchId;
		this.seq = seq;
		this.identity = identity;
		this.manifestVersion = manifestVersion;
		this.dropped = dropped;
		this.events = Collections.unmodifiableList(events);
		long n = 0;
		for (byte[] e : events)
		{
			n += e.length;
		}
		this.bytes = n;
	}

	/**
	 * Serializes the batch's events. An event over a per-event limit is dropped here, before it is
	 * queued, and counted in this batch's {@code dropped} along with {@code dropped}. A batch left with
	 * no events is not sent; its count is carried forward by the uploader.
	 */
	static QueuedBatch of(Gson gson, ClosedBatch batch, int dropped)
	{
		List<byte[]> events = new ArrayList<>(batch.getEvents().size());
		int over = 0;
		for (JsonObject e : batch.getEvents())
		{
			byte[] json = gson.toJson(e).getBytes(StandardCharsets.UTF_8);
			if (withinEventLimits(json))
			{
				events.add(json);
			}
			else
			{
				over++;
			}
		}
		return new QueuedBatch(batch.getBatchId(), batch.getSeq(), batch.getIdentity(), batch.getManifestVersion(),
			dropped + over, events);
	}

	/**
	 * At most {@link Protocol#MAX_EVENT_BYTES} and at most {@link Protocol#MAX_EVENT_CONTAINERS}
	 * {@code [} and {@code {} in the text, strings included. Neither byte occurs inside a multi-byte
	 * UTF-8 character.
	 */
	static boolean withinEventLimits(byte[] json)
	{
		if (json.length > Protocol.MAX_EVENT_BYTES)
		{
			return false;
		}
		int containers = 0;
		for (byte b : json)
		{
			if ((b == '[' || b == '{') && ++containers > Protocol.MAX_EVENT_CONTAINERS)
			{
				return false;
			}
		}
		return true;
	}

	int eventCount()
	{
		return events.size();
	}

	/**
	 * Splits the events into two halves, each with a new batch id and this batch's {@code seq}.
	 * The {@code dropped} count goes with the first half only, so it is reported once.
	 */
	QueuedBatch[] split()
	{
		int mid = events.size() / 2;
		return new QueuedBatch[]{
			new QueuedBatch(UUID.randomUUID().toString(), seq, identity, manifestVersion, dropped,
				new ArrayList<>(events.subList(0, mid))),
			new QueuedBatch(UUID.randomUUID().toString(), seq, identity, manifestVersion, 0,
				new ArrayList<>(events.subList(mid, events.size())))
		};
	}

	JsonObject envelope(String installId, long sentAt)
	{
		JsonObject o = new JsonObject();
		o.addProperty("v", Protocol.VERSION);
		o.addProperty("plugin", Protocol.PLUGIN_VERSION);
		o.addProperty("install", installId);
		o.addProperty("batch", batchId);
		o.addProperty("seq", seq);
		o.addProperty("account", identity.getAccount());
		if (identity.getName() != null)
		{
			o.addProperty("name", identity.getName());
		}
		o.addProperty("profile", identity.getProfile());
		if (identity.getWorld() > 0)
		{
			o.addProperty("world", identity.getWorld());
		}
		JsonArray types = new JsonArray();
		for (String t : identity.getWorldTypes())
		{
			types.add(t);
		}
		o.add("worldTypes", types);
		o.addProperty("manifest", manifestVersion);
		o.addProperty("sentAt", sentAt);
		o.addProperty("dropped", dropped);
		return o;
	}

	/** The JSON object's opening part, up to and including {@code "events":[}. */
	private byte[] prefix(Gson gson, String installId, long sentAt)
	{
		String env = gson.toJson(envelope(installId, sentAt));
		return (env.substring(0, env.length() - 1) + ",\"events\":[").getBytes(StandardCharsets.UTF_8);
	}

	/** The body as one JSON object, uncompressed. */
	byte[] json(Gson gson, String installId, long sentAt)
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try
		{
			write(out, prefix(gson, installId, sentAt));
		}
		catch (IOException e)
		{
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	/** Uncompressed size of the body for this envelope. */
	long rawLength(Gson gson, String installId, long sentAt)
	{
		return prefix(gson, installId, sentAt).length + bytes + Math.max(0, events.size() - 1) + EVENTS_END.length;
	}

	/** The gzip-compressed body. */
	byte[] gzip(Gson gson, String installId, long sentAt)
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (GZIPOutputStream gz = new GZIPOutputStream(out))
		{
			write(gz, prefix(gson, installId, sentAt));
		}
		catch (IOException e)
		{
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	private void write(OutputStream out, byte[] prefix) throws IOException
	{
		out.write(prefix);
		for (int i = 0; i < events.size(); i++)
		{
			if (i > 0)
			{
				out.write(',');
			}
			out.write(events.get(i));
		}
		out.write(EVENTS_END);
	}
}
