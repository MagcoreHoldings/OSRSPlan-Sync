package com.osrsplan.sync;

import com.google.inject.Guice;
import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.util.Filepath;
import okhttp3.Request;
import okio.Buffer;
import static org.junit.Assert.*;

class Fixture implements ApiTransport, SyncTimer, SyncQueueGuard
{
	static final String BASE = "https://localhost:8443";
	static final String LINK = BASE + "/connect/runelite#ABCD-EFGH";
	static final String DEVICE = "D".repeat(43);
	static final String CLIENT = "client_id=osrsplan-runelite";
	static final String CHALLENGE = "{\"device_code\":\"" + DEVICE + "\",\"user_code\":\"ABCD-EFGH\","
		+ "\"verification_uri\":\"" + BASE + "/connect\",\"verification_uri_complete\":\"" + LINK + "\",\"expires_in\":600,\"interval\":5}";
	static final String PENDING = "{\"error\":\"authorization_pending\"}";
	static final Gson GSON = Guice.createInjector().getInstance(Gson.class);
	static final long HASH = 8765432123456789L;
	final List<Pending> calls = new ArrayList<>();
	final List<String> links = new ArrayList<>();
	final List<Reason> invalid = new ArrayList<>();
	final List<Set<Scope>> narrowed = new ArrayList<>();
	final PriorityQueue<Task> tasks = new PriorityQueue<>(Comparator.comparingLong(t -> t.at));
	int reads, disconnected;
	long time;
	CharacterBindingGuard local = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of());
	/** Each made-up computer has a folder of its own. A second fixture on the same folder is RuneLite started again there. */
	final Path folder;
	final Deque<Runnable> disk = new ArrayDeque<>();
	boolean slowDisk;
	final DeviceAuthClient api;
	final PairingCoordinator sync;
	final LinkSetting link;
	private static final AtomicInteger COMPUTERS = new AtomicInteger();
	private static final Path COMPUTERS_AT;
	static
	{
		try
		{
			COMPUTERS_AT = Files.createTempDirectory("osrsplan-sync-test");
		}
		catch (IOException error)
		{
			throw new AssertionError(error);
		}
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			try
			{
				Filepath.Unchecked.getRooted(COMPUTERS_AT).deleteRecursively();
			}
			catch (IOException ignored)
			{
			}
		}));
	}

	final Map<String, String> saved = new HashMap<>();
	int opened, writes;
	final OsrsplanSyncConfig settings = new OsrsplanSyncConfig()
	{
		@Override
		public boolean linkToOsrsplan()
		{
			return on(LINK);
		}
		@Override
		public boolean enableGeSync()
		{
			return on(GE);
		}
		@Override
		public boolean enableProgressSync()
		{
			return on(PROGRESS);
		}
	};

	Fixture()
	{
		this(COMPUTERS_AT.resolve("computer" + COMPUTERS.incrementAndGet()));
	}

	Fixture(Path folder)
	{
		this.folder = folder;
		api = new DeviceAuthClient(ApiOrigin.forLocalTest(URI.create(BASE)), this, GSON);
		sync = new PairingCoordinator(api, links::add, this, Runnable::run, () -> {
			reads++;
			return local;
		},
			new LinkStore(() -> Filepath.Unchecked.getRooted(folder), GSON), work -> {
				if (slowDisk)
				{
					disk.add(work);
				}
				else
				{
					work.run();
				}
			});
		link = new LinkSetting(sync, settings, (key, on) -> {
			writes++;
			store(key, on);
		}, () -> opened++, Runnable::run, () -> local);
		sync.register(this);
		sync.start();
	}

	/** RuneLite started again on the same computer, with the settings it had. */
	Fixture restarted()
	{
		Fixture next = new Fixture(folder);
		next.saved.putAll(saved);
		next.time = time;
		next.sync.configure(next.settings, false);
		return next;
	}

	/** The files of saved links and what is in them. */
	List<String> files()
	{
		List<String> texts = new ArrayList<>();
		if (!Files.isDirectory(folder))
		{
			return texts;
		}
		try (Stream<Path> found = Files.list(folder))
		{
			for (Path file : (Iterable<Path>) found.sorted()::iterator)
			{
				texts.add(file.getFileName() + " " + Files.readString(file));
			}
		}
		catch (IOException error)
		{
			throw new AssertionError(error);
		}
		return texts;
	}

	private static final Pattern NEXT = Pattern.compile("&next=([A-Za-z0-9_-]{43})(?:&scope=.*)?$");

	/** The key this renewal wants to go on with. */
	static String next(Pending renewal)
	{
		Matcher found = NEXT.matcher(renewal.body);
		assertTrue(renewal.body, found.find());
		return found.group(1);
	}

	/** Checks that the last call renews this key, and gives the site's answer to it. */
	String renewed(String key, String access, String scope)
	{
		assertEquals("/api/oauth/token", last().request.url().encodedPath());
		assertTrue(last().body, last().body.startsWith(CLIENT + "&grant_type=refresh_token&refresh_token=" + key + "&next="));
		return token(access, "?", scope).replace("?".repeat(43), next(last()));
	}

	String renewed(String access, String scope)
	{
		Matcher key = Pattern.compile("&refresh_token=([^&]*)").matcher(last().body);
		assertTrue(last().body, key.find());
		return renewed(key.group(1), access, scope);
	}

	boolean on(String key)
	{
		return "true".equals(saved.get(key));
	}

	/** Like RuneLite's settings: the event follows on the same thread, and only when the value differs. */
	void store(String key, boolean on)
	{
		ConfigChanged event = new ConfigChanged();
		event.setGroup(OsrsplanSyncConfig.GROUP);
		event.setKey(key);
		event.setNewValue(Boolean.toString(on));
		event.setOldValue(saved.put(key, event.getNewValue()));
		if (!event.getNewValue().equals(event.getOldValue()))
		{
			link.changed(event);
		}
	}

	static void swing(Runnable work)
	{
		try
		{
			SwingUtilities.invokeAndWait(work);
		}
		catch (Exception error)
		{
			throw new AssertionError(error);
		}
	}

	/** A tick box on the settings page. */
	void click(String key, boolean on)
	{
		swing(() -> store(key, on));
	}

	static String token(String access, String refresh, String scope)
	{
		return "{\"token_type\":\"Bearer\",\"access_token\":\"" + access.repeat(43) + "\",\"refresh_token\":\"" + refresh.repeat(43)
			+ "\",\"scope\":\"" + scope + "\",\"market\":\"main\",\"consent_version\":\"offers-xp24-v2\",\"expires_in\":900}";
	}

	void select(boolean ge, boolean progress)
	{
		saved.put(OsrsplanSyncConfig.GE, Boolean.toString(ge));
		saved.put(OsrsplanSyncConfig.PROGRESS, Boolean.toString(progress));
		sync.configure(settings, true);
	}

	static final class Task
	{
		long at;
		Runnable run;
	}

	@Override
	public long now()
	{
		return time;
	}
	@Override
	public Runnable after(long delay, Runnable action)
	{
		Task task = new Task();
		task.at = time + delay;
		task.run = action;
		tasks.add(task);
		return () -> tasks.remove(task);
	}

	void advance(long ms)
	{
		long end = time + ms;
		while (!tasks.isEmpty() && tasks.peek().at <= end)
		{
			Task task = tasks.remove();
			time = task.at;
			task.run.run();
		}
		time = end;
	}

	static final class Pending implements Ticket
	{
		final Consumer<Reply> callback;
		final Request request;
		final String body;
		boolean cancelled;

		Pending(Request request, Consumer<Reply> callback)
		{
			this.request = request;
			this.callback = callback;
			Buffer buf = new Buffer();
			try
			{
				request.body().writeTo(buf);
			}
			catch (IOException error)
			{
				throw new AssertionError(error);
			}
			body = buf.readUtf8();
		}

		@Override
		public void cancel()
		{
			cancelled = true;
		}
		void respond(int status, String body)
		{
			callback.accept(new Reply(status, body, null));
		}
	}

	@Override
	public Ticket send(Request request, Consumer<Reply> callback)
	{
		assertTrue(request.url().toString().startsWith(BASE + "/api/"));
		assertEquals("POST", request.method());
		assertTrue(request.body().isOneShot());
		assertNull(request.header("Cookie"));
		assertEquals("no-store", request.header("Cache-Control"));
		assertEquals(DeviceAuthClient.USER_AGENT, request.header("User-Agent"));
		if (request.url().encodedPath().startsWith("/api/oauth/"))
		{
			assertEquals("application/x-www-form-urlencoded", request.body().contentType().toString());
			assertNull(request.header("Authorization"));
		}
		Pending p = new Pending(request, callback);
		assertFalse((request.url().toString() + request.headers() + p.body).contains(Long.toString(HASH)));
		calls.add(p);
		return p;
	}

	Pending last()
	{
		return calls.get(calls.size() - 1);
	}
	void start()
	{
		select(true, true);
		sync.connect();
		last().respond(200, CHALLENGE);
	}

	void paired(String scope)
	{
		start();
		advance(5000);
		last().respond(200, token("A", "R", scope));
		assertEquals(PairingCoordinator.Status.CONNECTED, sync.view().status);
	}

	@Override
	public void onContextInvalidated(Reason reason)
	{
		invalid.add(reason);
	}
	@Override
	public void onScopeNarrowed(Set<Scope> remaining)
	{
		narrowed.add(remaining);
	}
	@Override
	public void onDisconnected()
	{
		disconnected++;
	}
}
