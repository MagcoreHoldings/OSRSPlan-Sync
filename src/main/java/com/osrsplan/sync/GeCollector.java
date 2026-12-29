package com.osrsplan.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.math.BigInteger;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.events.GrandExchangeOfferChanged;

final class GeCollector implements SyncQueueGuard
{
	private static final int LIMIT = 256;
	private static final int BATCH = 64;
	private static final int FINISH_TICKS = 5;
	/** From one request to the next while offers are only filling. */
	static final long FILLING = 10_000;
	static final int TURNS = 4;
	private final SyncTransport transport;
	private final SyncTimer timer;
	private final Consumer<Runnable> clientThread;
	private final Clock clock;
	private final Supplier<GrandExchangeOffer[]> slots;
	private final JsonObject[] mirror = new JsonObject[8];
	// Slots whose last fill has arrived but not yet their BOUGHT or SOLD. The mirror keeps the last sent state.
	private final JsonObject[] finishing = new JsonObject[8];
	private final int[] waited = new int[8];
	private final ArrayDeque<JsonObject> pending = new ArrayDeque<>();

	// The transport monitor serializes client events with scope changes and disconnects.
	private Object epoch;
	private int ticks;
	private boolean live, checkReload, gap, review, stopped;
	private long observedAt, receivedAt;
	private BigInteger next = BigInteger.ONE;
	private BigInteger cancelledThrough, confirmedNext = BigInteger.ONE;
	private String flight;
	private int count, attempts, recoveries;
	// Which computer sends is counted by OSRSPlan. "0" asks for the count.
	private String turn = "0";
	private int turns;
	private boolean opened, elsewhere;
	private Runnable cancelRetry;
	private boolean retryDue, held;
	private long retryAt, fillsAt;

	GeCollector(SyncTransport transport, SyncTimer timer, Consumer<Runnable> clientThread, Clock clock,
		Supplier<GrandExchangeOffer[]> slots)
	{
		this.transport = transport;
		this.timer = timer;
		this.clientThread = clientThread;
		this.clock = clock;
		this.slots = slots;
	}

	long receivedAt()
	{
		return receivedAt;
	}
	int pendingCount()
	{
		return pending.size() + count;
	}
	boolean needsReview()
	{
		return review;
	}
	boolean held()
	{
		return held;
	}
	boolean retryAvailable()
	{
		return held && timer.now() >= retryAt;
	}
	boolean stopped()
	{
		return stopped;
	}
	boolean elsewhere()
	{
		return elsewhere;
	}

	private boolean silent()
	{
		return stopped || elsewhere;
	}

	void loading()
	{
		if (live)
		{
			checkReload = true;
		}
		else
		{
			ticks = 0;
		}
	}

	void changed(GrandExchangeOfferChanged event)
	{
		SyncSessionState session = transport.capture(Scope.GE).orElse(null);
		if (session == null || silent())
		{
			return;
		}
		epoch = session.epoch;
		int slot = event.getSlot();
		JsonObject offer = GeWire.snapshot(slot, event.getOffer());
		if (!live)
		{
			if (slot >= 0 && slot < mirror.length)
			{
				mirror[slot] = offer;
			}
			return;
		}
		if (!accept(slot, offer, event.getOffer()))
		{
			rebaseline();
		}
		else if (offer != null)
		{
			update(slot, offer);
		}
	}

	/** Tracks a slot between its last fill and the finished state. False means continuity is lost. */
	private boolean accept(int slot, JsonObject offer, GrandExchangeOffer value)
	{
		JsonObject seen = offer == null ? GeWire.finishing(slot, value) : offer;
		if (seen == null || (finishing[slot] != null && !GeWire.sameFill(finishing[slot], seen)))
		{
			return false;
		}
		if (offer == null)
		{
			if (finishing[slot] == null && !GeWire.canFinish(mirror[slot], seen))
			{
				return false;
			}
			finishing[slot] = seen;
			return waited[slot] < FINISH_TICKS;
		}
		finishing[slot] = null;
		waited[slot] = 0;
		return true;
	}

	private void forgetSlots()
	{
		Arrays.fill(mirror, null);
		Arrays.fill(finishing, null);
		Arrays.fill(waited, 0);
	}

	private void update(int slot, JsonObject offer)
	{
		if (offer.equals(mirror[slot]))
		{
			return;
		}
		mirror[slot] = offer;
		if (pendingCount() == LIMIT)
		{
			pending.clear();
			gap = true;
			baseline();
		}
		else
		{
			append("change", offer);
		}
	}

	private void append(String marker, JsonObject offer)
	{
		observedAt = Math.max(observedAt, Math.min(clock.instant().getEpochSecond(), GeWire.MAX_TIME));
		pending.add(GeWire.observation(observedAt, marker, offer));
	}

	private void baseline()
	{
		if (pendingCount() + 9 > LIMIT)
		{
			pending.clear();
		}
		if (gap)
		{
			append("gap", null);
		}
		for (JsonObject offer : mirror)
		{
			append("baseline", offer);
		}
		live = true;
		gap = false;
	}

	private void rebaseline()
	{
		live = checkReload = false;
		gap = true;
		forgetSlots();
	}

	void tick()
	{
		SyncSessionState session = transport.capture(Scope.GE).orElse(null);
		if (session == null || silent())
		{
			return;
		}
		epoch = session.epoch;
		if (ticks < 3 && ++ticks < 3)
		{
			return;
		}
		boolean overdue = false;
		for (int i = 0; i < finishing.length; i++)
		{
			overdue |= finishing[i] != null && ++waited[i] >= FINISH_TICKS;
		}
		if (!live || checkReload || overdue)
		{
			GrandExchangeOffer[] current = slots.get();
			JsonObject[] sample = new JsonObject[mirror.length];
			int changes = 0;
			for (int i = 0; i < sample.length; i++)
			{
				GrandExchangeOffer value = current != null && i < current.length ? current[i] : null;
				sample[i] = value == null && !live ? mirror[i] : GeWire.snapshot(i, value);
				if (live ? !accept(i, sample[i], value) : sample[i] == null)
				{
					if (live)
					{
						rebaseline();
					}
					return;
				}
				if (sample[i] == null)
				{
					sample[i] = mirror[i];
				}
				if (!sample[i].equals(mirror[i]))
				{
					changes++;
				}
			}
			if (!live || pendingCount() + changes > LIMIT)
			{
				// A reload is one observation: a gap must reopen every slot from the same sample.
				System.arraycopy(sample, 0, mirror, 0, mirror.length);
				if (live)
				{
					pending.clear();
					gap = true;
				}
				baseline();
			}
			else
			{
				for (int i = 0; i < sample.length; i++)
				{
					update(i, sample[i]);
				}
			}
			checkReload = false;
		}
		drain();
	}

	/** Whether all that waits is running offers that filled a little more. Everything else goes out at once, with the fills before it. */
	private boolean onlyFills()
	{
		for (JsonObject row : pending)
		{
			if (!row.get("marker").getAsString().equals("change") || !GeWire.filling(row.getAsJsonObject("offer")))
			{
				return false;
			}
		}
		return true;
	}

	private void drain()
	{
		if (silent() || held || (flight == null ? pending.isEmpty() || (timer.now() < fillsAt && onlyFills()) : !retryDue))
		{
			return;
		}
		SyncSessionState session = transport.capture(Scope.GE).orElse(null);
		if (session == null || session.epoch != epoch)
		{
			return;
		}
		if (flight == null)
		{
			JsonArray observations = new JsonArray();
			while (!pending.isEmpty() && observations.size() < BATCH)
			{
				// Keep a continuity break and its eight opening slots in one atomic request.
				if (pending.peek().get("marker").getAsString().equals("gap") && observations.size() > BATCH - 9)
				{
					break;
				}
				BigInteger sequence = next.add(BigInteger.valueOf(observations.size()));
				if (sequence.toString().length() > 19)
				{
					stop();
					return;
				}
				JsonObject row = pending.remove();
				row.addProperty("sequence", sequence.toString());
				observations.add(row);
			}
			JsonObject upload = new JsonObject();
			upload.addProperty("turn", turn);
			upload.add("observations", observations);
			count = observations.size();
			flight = upload.toString();
			fillsAt = timer.now() + FILLING;
		}
		retryDue = false;
		String request = flight;
		int attempt = ++attempts;
		transport.post(session, Scope.GE, request, (status, body, retryAfter) -> {
			synchronized (transport)
			{
				if (epoch == session.epoch && request == flight && attempt == attempts)
				{
					response(status, body, retryAfter);
				}
			}
		});
	}

	private BigInteger through()
	{
		return next.add(BigInteger.valueOf(count - 1));
	}

	private void response(int status, String body, String retryAfter)
	{
		GeWire.Reply reply = GeWire.parse(status, body);
		if (status == 200 && reply != null && through().equals(reply.sequence))
		{
			next = reply.sequence.add(BigInteger.ONE);
			confirmedNext = next;
			cancelledThrough = null;
			receivedAt = reply.receivedAt;
			review = reply.reconcile;
			recoveries = turns = 0;
			turn = reply.turn;
			opened = true;
			clearFlight();
			drain();
			return;
		}
		if (status == 409 && reply != null && reply.otherComputer)
		{
			otherComputer(reply);
			return;
		}
		if (status == 409 && reply != null && recoveries < 2)
		{
			// A cancelled batch can have committed atomically before the cancellation reached the server.
			BigInteger cursor = reply.sequence;
			if (cursor == null && cancelledThrough != null)
			{
				cursor = cancelledThrough.add(BigInteger.ONE);
			}
			// A gap can correct a speculative cancelled range, but cannot rewind a confirmed receipt.
			if (cursor != null && !cursor.equals(next) && cursor.compareTo(confirmedNext) > 0
				&& cursor.add(BigInteger.valueOf(8)).toString().length() <= 19)
			{
				next = cursor;
				if (reply.sequence != null)
				{
					confirmedNext = next;
				}
				cancelledThrough = null;
				recoveries++;
				clearFlight();
				pending.clear();
				rebaseline();
				return;
			}
		}
		if (status == 0 || status == 200 || status == 429 || (status >= 500 && status < 600))
		{
			int delay = Math.max(5 << (attempts - 1), PairingCoordinator.retrySeconds(retryAfter, 0, clock.instant()));
			long millis = delay * 1000L + ThreadLocalRandom.current().nextInt(1000);
			if (attempts >= 3)
			{
				held = true;
				retryAt = timer.now() + millis;
				pending.clear();
				rebaseline();
				return;
			}
			String request = flight;
			cancelRetry = timer.after(millis, () -> clientThread.accept(() -> {
				synchronized (transport)
				{
					if (request != flight)
					{
						return;
					}
					cancelRetry = null;
					retryDue = true;
					drain();
				}
			}));
			return;
		}
		stop();
	}

	/** At the start of a login this computer takes over with all eight slots. Later on the other one was started after it. */
	private void otherComputer(GeWire.Reply reply)
	{
		clearFlight();
		pending.clear();
		rebaseline();
		cancelledThrough = null;
		if (opened || turns++ >= TURNS || reply.sequence.compareTo(confirmedNext) < 0)
		{
			elsewhere = true;
			return;
		}
		turn = reply.turn;
		next = confirmedNext = reply.sequence;
		gap = !next.equals(BigInteger.ONE);
	}

	void retry()
	{
		if (!retryAvailable())
		{
			return;
		}
		held = false;
		attempts = 0;
		retryDue = true;
		drain();
	}

	private void stop()
	{
		stopped = true;
		clearFlight();
		pending.clear();
		rebaseline();
	}

	private void clearFlight()
	{
		if (cancelRetry != null)
		{
			cancelRetry.run();
		}
		cancelRetry = null;
		flight = null;
		count = attempts = 0;
		retryDue = held = false;
	}

	@Override
	public void onScopeNarrowed(Set<Scope> remaining)
	{
		if (!remaining.contains(Scope.GE))
		{
			onDisconnected();
		}
	}

	@Override
	public void onContextInvalidated(Reason reason)
	{
		if (flight != null)
		{
			cancelledThrough = cancelledThrough == null ? through() : cancelledThrough.max(through());
		}
		gap |= live || flight != null || !next.equals(BigInteger.ONE);
		clearFlight();
		pending.clear();
		forgetSlots();
		epoch = null;
		ticks = turns = 0;
		live = checkReload = opened = elsewhere = stopped = false;
	}

	@Override
	public void onDisconnected()
	{
		onContextInvalidated(Reason.PAUSE);
		cancelledThrough = null;
		turn = "0";
		next = confirmedNext = BigInteger.ONE;
		observedAt = receivedAt = 0;
		gap = review = false;
		recoveries = 0;
	}
}
