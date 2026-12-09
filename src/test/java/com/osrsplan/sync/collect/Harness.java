package com.osrsplan.sync.collect;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.osrsplan.sync.batch.Batcher;
import com.osrsplan.sync.batch.ClosedBatch;
import com.osrsplan.sync.manifest.ManifestClient;
import com.osrsplan.sync.net.HttpResult;
import com.osrsplan.sync.net.HttpTransport;
import com.osrsplan.sync.scrub.RecentNames;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import net.runelite.api.GameState;

/**
 * The session layer wired as the plugin wires it, on a {@link FakeGame}, collecting closed
 * batches instead of sending them.
 */
public class Harness
{
	public final FakeGame game = new FakeGame();
	public final List<ClosedBatch> closed = new ArrayList<>();
	public long now = 1_765_189_700_000L;
	private final AtomicInteger seq = new AtomicInteger();
	public final Batcher batcher = new Batcher(closed::add, seq::incrementAndGet, () -> 0, () -> now, 5 * 60 * 1000L);
	public final IdentityTracker identity = new IdentityTracker(game);
	public final RecentNames recentNames = new RecentNames(() -> now);
	private final NoTransport transport = new NoTransport();
	public final ManifestClient manifests = new ManifestClient(transport, new Gson(), "u");
	/** While set, the test stands off the client thread: client-thread tasks wait in {@link #clientTasks}. */
	public boolean offClientThread;
	/** Tasks handed to the client thread while {@link #offClientThread} was set, in order. */
	public final List<Runnable> clientTasks = new ArrayList<>();
	public final SyncContext ctx = new SyncContext(game, batcher, manifests, identity, recentNames, () -> now,
		this::toClientThread);
	public SyncSession session;
	private final List<Collector> collectors = new ArrayList<>();

	/** Builds the collectors from the context and the session around them. */
	@SafeVarargs
	public final Harness with(Function<SyncContext, Collector>... makers)
	{
		for (Function<SyncContext, Collector> m : makers)
		{
			collectors.add(m.apply(ctx));
		}
		session = new SyncSession(ctx, identity, batcher, collectors, () ->
		{
		});
		return this;
	}

	private void toClientThread(Runnable task)
	{
		if (offClientThread)
		{
			clientTasks.add(task);
		}
		else
		{
			task.run();
		}
	}

	/** Runs the tasks waiting for the client thread, as its next pass would. */
	public void runClientThread()
	{
		List<Runnable> tasks = new ArrayList<>(clientTasks);
		clientTasks.clear();
		tasks.forEach(Runnable::run);
	}

	/** The collector of the given class. */
	public <T extends Collector> T get(Class<T> type)
	{
		for (Collector c : collectors)
		{
			if (type.isInstance(c))
			{
				return type.cast(c);
			}
		}
		throw new IllegalArgumentException(type.getSimpleName());
	}

	public Harness login()
	{
		session.onGameState(GameState.LOGGED_IN);
		return this;
	}

	/** A world hop to {@code world}. */
	public Harness hop(int world)
	{
		session.onGameState(GameState.HOPPING);
		game.world = world;
		session.onIdentityChanged();
		session.onGameState(GameState.LOGGED_IN);
		return this;
	}

	/** Back to the login screen: the account hash goes to -1. */
	public Harness logout()
	{
		game.accountHash = -1;
		game.loggedIn = false;
		session.onGameState(GameState.LOGIN_SCREEN);
		return this;
	}

	public void tick()
	{
		game.tick++;
		now += 600;
		session.onTick();
	}

	public void ticks(int n)
	{
		for (int i = 0; i < n; i++)
		{
			tick();
		}
	}

	/** Closes the open batch and returns every event of every closed batch, in order. */
	public List<JsonObject> events()
	{
		batcher.close();
		List<JsonObject> all = new ArrayList<>();
		for (ClosedBatch b : closed)
		{
			all.addAll(b.getEvents());
		}
		return all;
	}

	/** The events of one kind, closing the open batch. */
	public List<JsonObject> events(String kind)
	{
		List<JsonObject> out = new ArrayList<>();
		for (JsonObject e : events())
		{
			if (kind.equals(e.get("k").getAsString()))
			{
				out.add(e);
			}
		}
		return out;
	}

	/** Snapshot delay plus one: the tick on which a snapshot is taken after login. */
	public static int ticksToSnapshot()
	{
		return SnapshotGate.SNAPSHOT_DELAY_TICKS + 1;
	}

	public static List<String> list(String... s)
	{
		return Arrays.asList(s);
	}

	/** The event as the server reads it: serialized and parsed back. */
	public static JsonObject wire(JsonObject event)
	{
		return new Gson().fromJson(new Gson().toJson(event), JsonObject.class);
	}

	/** The event's field names, sorted. */
	public static List<String> fields(JsonObject event)
	{
		List<String> out = new ArrayList<>(event.keySet());
		Collections.sort(out);
		return out;
	}

	/** Sorted field names, for comparing with {@link #fields}. */
	public static List<String> sorted(String... names)
	{
		List<String> out = new ArrayList<>(Arrays.asList(names));
		Collections.sort(out);
		return out;
	}

	/** The server answers the next manifest fetch with {@code json}, and the plugin fetches it. */
	public Harness manifest(String json)
	{
		transport.manifest = json;
		manifests.fetch();
		return this;
	}

	/** Answers a manifest fetch only once a test has set {@link #manifest}; sends nothing. */
	private static final class NoTransport implements HttpTransport
	{
		String manifest;

		@Override
		public void get(String url, Consumer<HttpResult> callback)
		{
			if (manifest != null)
			{
				callback.accept(new HttpResult(200, manifest, null));
			}
		}

		@Override
		public void postGzipJson(String url, byte[] gzipBody, Consumer<HttpResult> callback)
		{
		}
	}
}
