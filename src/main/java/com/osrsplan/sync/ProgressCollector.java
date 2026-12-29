package com.osrsplan.sync;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.time.Clock;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import okio.ByteString;

final class ProgressCollector implements SyncQueueGuard
{
	private static final long PERIOD = 60_000;
	private static final long HINT_DELAY = 2_000;
	private static final int MAX_RETRIES = 4;
	private final SyncTransport transport;
	private final SyncTimer timer;
	private final Consumer<Runnable> clientThread;
	private final Clock clock;
	private final ToIntFunction<Skill> experience;
	private final Function<Quest, QuestState> quests;
	private final IntUnaryOperator varbits, varps;
	private final ProgressMapping mapping;

	// The transport monitor also serializes invalidations from configuration and token refresh.
	private Object epoch;
	private int ticks;
	private long nextCheck;
	private long sequence = 1;
	private long lastObservation;
	private ByteString acknowledged, rejected;
	private ProgressSnapshot pending;
	private String sent;
	private ByteString sentDigest;
	private int retries;
	private Runnable cancelRetry, cancelHint;
	private boolean retryDue, uncertain;
	private long receivedAt;
	private String turn = "0";
	private int turns;
	private boolean opened, elsewhere;

	ProgressCollector(SyncTransport transport, SyncTimer timer, Consumer<Runnable> clientThread, Clock clock,
		ToIntFunction<Skill> experience, Function<Quest, QuestState> quests, IntUnaryOperator varbits, IntUnaryOperator varps)
	{
		this(transport, timer, clientThread, clock, experience, quests, varbits, varps, ProgressMapping.ACTIVE);
	}

	ProgressCollector(SyncTransport transport, SyncTimer timer, Consumer<Runnable> clientThread, Clock clock,
		ToIntFunction<Skill> experience, Function<Quest, QuestState> quests, IntUnaryOperator varbits, IntUnaryOperator varps,
		ProgressMapping mapping)
	{
		this.transport = transport;
		this.timer = timer;
		this.clientThread = clientThread;
		this.clock = clock;
		this.experience = experience;
		this.quests = quests;
		this.varbits = varbits;
		this.varps = varps;
		this.mapping = mapping;
	}

	long receivedAt() { return receivedAt; }
	boolean elsewhere() { return elsewhere; }
	int pendingCount() { return (sent == null ? 0 : 1) + (pending == null ? 0 : 1); }

	void tick()
	{
		synchronized (transport)
		{
			SyncSessionState session = transport.capture(Scope.PROGRESS).orElse(null);
			if (session == null || elsewhere) return;
			if (epoch != session.epoch)
			{
				epoch = session.epoch;
				ticks = 0;
				nextCheck = timer.now();
			}
			if (ticks < 3 && ++ticks < 3) return;
			long now = timer.now();
			if (now >= nextCheck)
			{
				nextCheck = now + PERIOD;
				observe(session, now);
			}
			drain();
		}
	}

	void onVarbitChanged(int varbitId, int varpId)
	{
		if (!mapping.watches(varbitId, varpId)) return;
		synchronized (transport)
		{
			if (ticks < 3 || cancelHint != null || elsewhere) return;
			SyncSessionState session = transport.capture(Scope.PROGRESS).orElse(null);
			if (session == null || session.epoch != epoch) return;
			cancelHint = timer.after(HINT_DELAY, () -> clientThread.accept(() -> {
				synchronized (transport)
				{
					// Cancellation may race a callback already queued on the client thread.
					if (epoch != session.epoch || cancelHint == null) return;
					cancelHint = null;
					SyncSessionState current = transport.capture(Scope.PROGRESS).orElse(null);
					if (current == null || current.epoch != epoch || ticks < 3) return;
					observe(current, timer.now());
					drain();
				}
			}));
		}
	}

	private void observe(SyncSessionState session, long now)
	{
		long at = clock.instant().getEpochSecond();
		if (at < lastObservation) return;
		ProgressSnapshot snapshot = ProgressSnapshot.read(experience, quests, varbits, varps, at, mapping).orElse(null);
		if (epoch != session.epoch) return;
		if (snapshot != null)
		{
			ByteString baseline = sent == null ? acknowledged : sentDigest;
			pending = snapshot.digest.equals(baseline) || snapshot.digest.equals(rejected) ? null : snapshot;
		}
		else if (sent == null && acknowledged == null) nextCheck = now + 5_000;
	}

	private void drain()
	{
		if (!retryDue && (sent != null || pending == null)) return;
		SyncSessionState session = transport.capture(Scope.PROGRESS).orElse(null);
		if (session == null || session.epoch != epoch) return;
		if (sent == null)
		{
			// Once dispatched, only a byte-identical retry can recover a lost receipt.
			sent = pending.json(turn, sequence);
			sentDigest = pending.digest;
			lastObservation = pending.observedAt;
			pending = null;
			rejected = null;
		}
		retryDue = false;
		String request = sent;
		transport.post(session, Scope.PROGRESS, request, (status, body, retryAfter) -> {
			synchronized (transport)
			{
				if (epoch == session.epoch && sent == request) response(status, body, retryAfter);
			}
		});
	}

	private void response(int status, String body, String retryAfter)
	{
		long receipt = status == 200 ? receipt(body) : -1;
		if (receipt >= 0)
		{
			receivedAt = receipt;
			acknowledged = sentDigest;
			sequence++;
			uncertain = false;
			opened = true;
			turns = 0;
			clearRequest();
			drain();
			return;
		}
		GeWire.Reply other = GeWire.otherComputer(status, body);
		if (other != null)
		{
			uncertain = false;
			acknowledged = rejected = null;
			pending = null;
			clearRequest();
			// OSRSPlan keeps one snapshot, so the count starts again at 1 once another computer has replaced it.
			if (opened || turns++ >= GeCollector.TURNS) elsewhere = true;
			else
			{
				turn = other.turn;
				sequence = other.sequence.longValue();
				nextCheck = timer.now();
			}
			return;
		}
		if (status == 0 || status == 200 || status == 429 || (status >= 500 && status < 600))
		{
			if (status != 429) uncertain = true;
			if (retries < MAX_RETRIES)
			{
				int seconds = Math.max(5 << retries++, PairingCoordinator.retrySeconds(retryAfter, 0));
				String request = sent;
				cancelRetry = timer.after(seconds * 1000L, () -> clientThread.accept(() -> {
					synchronized (transport)
					{
						if (sent != request) return;
						cancelRetry = null;
						retryDue = true;
						drain();
					}
				}));
				return;
			}
		}
		// A cancelled or timed-out request can commit before the next capture on this grant.
		if (uncertain && status == 409 && "{\"ok\":false,\"error\":\"sequence_conflict\"}".equals(body))
		{
			sequence++;
			uncertain = false;
			rejected = null;
		}
		else rejected = sentDigest;
		if (uncertain || status == 409) acknowledged = null;
		pending = null;
		clearRequest();
	}

	private long receipt(String body)
	{
		try (JsonReader reader = new JsonReader(new StringReader(body)))
		{
			boolean matched = false;
			long at = -1;
			String next = null;
			reader.beginObject();
			while (reader.hasNext())
			{
				String name = reader.nextName();
				if (name.equals("sequence") && !matched && reader.peek() == JsonToken.STRING
					&& reader.nextString().equals(Long.toString(sequence))) matched = true;
				else if (name.equals("receivedAt") && at == -1 && reader.peek() == JsonToken.NUMBER)
				{
					at = Long.parseLong(reader.nextString());
					if (at < 0 || at > 253402300799L) return -1;
				}
				else if (name.equals("turn") && next == null && reader.peek() == JsonToken.STRING)
				{
					next = reader.nextString();
					if (!next.matches("[1-9][0-9]{0,18}")) return -1;
				}
				else return -1;
			}
			reader.endObject();
			if (!matched || next == null || reader.peek() != JsonToken.END_DOCUMENT) return -1;
			turn = next;
			return at;
		}
		catch (IOException | IllegalStateException | NumberFormatException ignored) { return -1; }
	}

	private void clearRequest()
	{
		if (cancelRetry != null) cancelRetry.run();
		cancelRetry = null;
		retries = 0;
		retryDue = false;
		sent = null;
		sentDigest = null;
	}

	@Override public void onContextInvalidated(Reason reason)
	{
		if (cancelHint != null) cancelHint.run();
		cancelHint = null;
		ticks = turns = 0;
		opened = elsewhere = false;
		if (sent != null) uncertain = true;
		clearRequest();
		pending = null;
		epoch = null;
		acknowledged = rejected = null;
	}

	@Override public void onScopeNarrowed(Set<Scope> remaining)
	{
		if (!remaining.contains(Scope.PROGRESS)) onDisconnected();
	}

	@Override public void onDisconnected()
	{
		onContextInvalidated(Reason.PAUSE);
		sequence = 1;
		turn = "0";
		uncertain = false;
		receivedAt = lastObservation = 0;
	}
}
