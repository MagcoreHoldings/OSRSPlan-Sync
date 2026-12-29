package com.osrsplan.sync;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import okio.ByteString;

/**
 * Sends the progress of the character in the game: by itself at most once an hour, and when the player asks for it.
 * The game is read only when an upload is due.
 */
final class ProgressCollector implements SyncQueueGuard
{
	/** From one accepted upload to the next one that goes out by itself. */
	static final long HOUR = 3_600_000;
	/** From one press of the button to the next. */
	static final long PRESS = 60_000;
	/** After the quick retries of one upload have failed. */
	static final long PAUSE = 600_000;
	private static final long NOT_LOADED = 5_000;
	private static final int MAX_NOT_LOADED = 12;
	private static final int MAX_RETRIES = 4;

	/**
	 * What is known about one character on one market. It lasts as long as RuneLite runs, so that a world hop, a new login, a pause
	 * or another profile does not start the hour again. Only a newly approved link does.
	 */
	private static final class Memory
	{
		long sequence = 1;
		String turn = "0";
		ByteString accepted, refused;
		/** When the game is read next, on the timer and, for the panel, in seconds of the clock. */
		long dueAt, dueClock;
		long pressAt, pressClock;
		long receivedAt, observedAt;
		/** An upload was sent and its answer is not known. OSRSPlan may have it. */
		boolean doubt;
		long doubtAt;
		boolean asked, upToDate, failed;
	}

	private final SyncTransport transport;
	private final SyncTimer timer;
	private final Consumer<Runnable> clientThread;
	private final Clock clock;
	private final ToIntFunction<Skill> experience;
	private final Function<Quest, QuestState> quests;
	private final IntUnaryOperator varbits, varps;
	private final ProgressMapping mapping;
	private final Map<String, Memory> memories = new HashMap<>();

	// The transport monitor also serializes invalidations from configuration and token refresh.
	private Memory memory;
	private Object epoch;
	private int ticks, notLoaded;
	private long readAt;
	private String sent;
	private ByteString sentDigest;
	private long sentAt;
	private boolean sentAsked;
	private int retries;
	private Runnable cancelRetry;
	private boolean retryDue;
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

	long receivedAt()
	{
		return memory == null ? 0 : memory.receivedAt;
	}
	boolean elsewhere()
	{
		return elsewhere;
	}
	int pendingCount()
	{
		return sent != null || (memory != null && memory.asked) ? 1 : 0;
	}

	/** Whether the player can ask for an upload now. */
	boolean canAsk()
	{
		return memory != null && !memory.asked && !elsewhere && timer.now() >= memory.pressAt;
	}

	/** When the player can ask again, in seconds of the clock, or 0. */
	long askAgainAt()
	{
		return memory == null || timer.now() >= memory.pressAt ? 0 : memory.pressClock;
	}

	/** When the next upload goes out by itself, in seconds of the clock, or 0 when that is about to happen. */
	long nextAt()
	{
		return memory == null || timer.now() >= memory.dueAt ? 0 : memory.dueClock;
	}

	/** The player asked, and nothing had changed since the last upload. */
	boolean upToDate()
	{
		return memory != null && memory.upToDate;
	}

	/** The last upload did not get through or was refused. */
	boolean failed()
	{
		return memory != null && memory.failed;
	}

	private long clockIn(long delay)
	{
		return clock.instant().getEpochSecond() + delay / 1000;
	}

	private void due(long delay)
	{
		memory.dueAt = timer.now() + delay;
		memory.dueClock = clockIn(delay);
	}

	/** The player wants the present state on OSRSPlan. The next game tick reads it. */
	void ask()
	{
		if (!canAsk())
		{
			return;
		}
		memory.asked = true;
		memory.upToDate = false;
		memory.pressAt = timer.now() + PRESS;
		memory.pressClock = clockIn(PRESS);
	}

	/** A new link starts afresh, and OSRSPlan may have nothing for it yet. */
	void linked(String character)
	{
		memories.remove(character);
	}

	void tick()
	{
		synchronized (transport)
		{
			SyncSessionState session = transport.capture(Scope.PROGRESS).orElse(null);
			if (session == null || elsewhere)
			{
				return;
			}
			if (epoch != session.epoch)
			{
				epoch = session.epoch;
				ticks = 0;
				memory = memories.computeIfAbsent(session.character, name -> new Memory());
			}
			if (ticks < 3 && ++ticks < 3)
			{
				return;
			}
			if (sent != null)
			{
				if (retryDue)
				{
					post(session);
				}
				return;
			}
			long now = timer.now();
			if (now >= readAt && (memory.asked || now >= memory.dueAt))
			{
				read(session);
			}
		}
	}

	private void read(SyncSessionState session)
	{
		long at = Math.max(memory.observedAt, clock.instant().getEpochSecond());
		ProgressSnapshot snapshot = ProgressSnapshot.read(experience, quests, varbits, varps, at, mapping).orElse(null);
		if (epoch != session.epoch)
		{
			return;
		}
		if (snapshot != null && (snapshot.digest.equals(memory.accepted) || (!memory.asked && snapshot.digest.equals(memory.refused))))
		{
			memory.upToDate = memory.asked;
			memory.asked = false;
			if (timer.now() >= memory.dueAt)
			{
				due(HOUR);
			}
			return;
		}
		// What is sent now stays for an hour, so give the game a minute to say more than the experience.
		if ((snapshot == null || !snapshot.loaded) && ++notLoaded < MAX_NOT_LOADED)
		{
			readAt = timer.now() + NOT_LOADED;
			return;
		}
		notLoaded = 0;
		if (snapshot == null)
		{
			fail(PAUSE);
			memory.asked = false;
			return;
		}
		// Once dispatched, only a byte-identical retry can recover a lost receipt.
		sent = snapshot.json(memory.turn, memory.sequence);
		sentDigest = snapshot.digest;
		sentAt = timer.now();
		sentAsked = memory.asked;
		memory.observedAt = snapshot.observedAt;
		memory.asked = memory.upToDate = false;
		memory.refused = null;
		post(session);
	}

	private void post(SyncSessionState session)
	{
		retryDue = false;
		String request = sent;
		transport.post(session, Scope.PROGRESS, request, (status, body, retryAfter) -> {
			synchronized (transport)
			{
				if (epoch == session.epoch && sent == request)
				{
					response(status, body, retryAfter);
				}
			}
		});
	}

	private void response(int status, String body, String retryAfter)
	{
		long receipt = status == 200 ? receipt(body) : -1;
		if (receipt >= 0)
		{
			memory.receivedAt = receipt;
			memory.accepted = sentDigest;
			memory.sequence++;
			memory.doubt = memory.failed = false;
			opened = true;
			turns = 0;
			due(HOUR);
			clearRequest();
			return;
		}
		GeWire.Reply conflict = status == 409 ? GeWire.parse(status, body) : null;
		if (conflict != null && conflict.otherComputer)
		{
			memory.doubt = false;
			memory.accepted = memory.refused = null;
			// Its opening state goes out at once, or at the next login here if the other computer was started after this one.
			due(0);
			// OSRSPlan keeps one snapshot, so the count starts again at 1 once another computer has replaced it.
			if (opened || turns++ >= GeCollector.TURNS)
			{
				elsewhere = true;
			}
			else
			{
				memory.turn = conflict.turn;
				memory.sequence = conflict.sequence.longValue();
			}
			clearRequest();
			return;
		}
		if (status == 0 || status == 200 || status == 429 || (status >= 500 && status < 600))
		{
			if (status != 429)
			{
				doubt();
			}
			if (retries < MAX_RETRIES)
			{
				int seconds = Math.max(5 << retries++, PairingCoordinator.retrySeconds(retryAfter, 0));
				String request = sent;
				cancelRetry = timer.after(seconds * 1000L, () -> clientThread.accept(() -> {
					synchronized (transport)
					{
						if (sent != request)
						{
							return;
						}
						cancelRetry = null;
						retryDue = true;
						SyncSessionState session = transport.capture(Scope.PROGRESS).orElse(null);
						if (session != null && session.epoch == epoch)
						{
							post(session);
						}
					}
				}));
				return;
			}
			fail(PAUSE);
		}
		else if (conflict != null && conflict.sequence == null && memory.doubt)
		{
			// The upload without an answer did arrive, so the hour runs from there.
			long ago = timer.now() - memory.doubtAt;
			memory.doubt = memory.failed = false;
			memory.sequence++;
			memory.receivedAt = clockIn(-ago);
			due(HOUR - ago);
			memory.asked |= sentAsked;
		}
		else if (conflict != null && turns++ < GeCollector.TURNS)
		{
			// The count is not the one OSRSPlan has. "0" asks for it.
			memory.turn = "0";
			memory.accepted = null;
			opened = false;
			due(0);
		}
		else
		{
			memory.refused = sentDigest;
			fail(HOUR);
		}
		clearRequest();
	}

	private void fail(long delay)
	{
		memory.failed = true;
		due(delay);
	}

	/** Until OSRSPlan has said what it holds, no state counts as already sent. */
	private void doubt()
	{
		memory.doubt = true;
		memory.doubtAt = sentAt;
		memory.accepted = null;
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
					&& reader.nextString().equals(Long.toString(memory.sequence)))
				{
					matched = true;
				}
				else if (name.equals("receivedAt") && at == -1 && reader.peek() == JsonToken.NUMBER)
				{
					at = Long.parseLong(reader.nextString());
					if (at < 0 || at > 253402300799L)
					{
						return -1;
					}
				}
				else if (name.equals("turn") && next == null && reader.peek() == JsonToken.STRING)
				{
					next = reader.nextString();
					if (!next.matches("[1-9][0-9]{0,18}"))
					{
						return -1;
					}
				}
				else
				{
					return -1;
				}
			}
			reader.endObject();
			if (!matched || next == null || reader.peek() != JsonToken.END_DOCUMENT)
			{
				return -1;
			}
			memory.turn = next;
			return at;
		}
		catch (IOException | IllegalStateException | NumberFormatException ignored)
		{
			return -1;
		}
	}

	private void clearRequest()
	{
		if (cancelRetry != null)
		{
			cancelRetry.run();
		}
		cancelRetry = null;
		retries = 0;
		retryDue = false;
		sent = null;
		sentDigest = null;
		sentAsked = false;
	}

	@Override
	public void onContextInvalidated(Reason reason)
	{
		if (sent != null)
		{
			// It may have arrived. Without an answer it was no upload yet, so it goes out again at the next chance.
			doubt();
			due(0);
		}
		clearRequest();
		ticks = turns = notLoaded = 0;
		readAt = 0;
		opened = elsewhere = false;
		epoch = null;
	}

	@Override
	public void onScopeNarrowed(Set<Scope> remaining)
	{
		if (!remaining.contains(Scope.PROGRESS))
		{
			onDisconnected();
		}
	}

	@Override
	public void onDisconnected()
	{
		onContextInvalidated(Reason.PAUSE);
		memory = null;
	}
}
