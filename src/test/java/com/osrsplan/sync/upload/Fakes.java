package com.osrsplan.sync.upload;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.osrsplan.sync.batch.ClosedBatch;
import com.osrsplan.sync.batch.Identity;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.net.HttpResult;
import com.osrsplan.sync.net.HttpTransport;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

final class Fakes
{
	static final Gson GSON = new Gson();
	static final Identity WHO = new Identity("8402115936220170631", "STANDARD", "Zezima", 302, Arrays.asList("MEMBERS"));

	private Fakes()
	{
	}

	static final class Transport implements HttpTransport
	{
		final List<Post> posts = new ArrayList<>();
		final List<Consumer<HttpResult>> gets = new ArrayList<>();

		@Override
		public void get(String url, Consumer<HttpResult> callback)
		{
			gets.add(callback);
		}

		@Override
		public void postGzipJson(String url, byte[] gzipBody, Consumer<HttpResult> callback)
		{
			posts.add(new Post(url, gzipBody, callback));
		}

		Post last()
		{
			return posts.get(posts.size() - 1);
		}
	}

	static final class Post
	{
		final String url;
		final byte[] body;
		final Consumer<HttpResult> callback;

		Post(String url, byte[] body, Consumer<HttpResult> callback)
		{
			this.url = url;
			this.body = body;
			this.callback = callback;
		}

		JsonObject json()
		{
			return GSON.fromJson(new String(gunzip(body), StandardCharsets.UTF_8), JsonObject.class);
		}

		String batchId()
		{
			return json().get("batch").getAsString();
		}

		int events()
		{
			return json().getAsJsonArray("events").size();
		}

		void respond(int code)
		{
			respond(code, code == 200 ? "{\"ok\":true,\"manifest\":0}" : null, null);
		}

		void respond(int code, String body, String retryAfter)
		{
			callback.accept(new HttpResult(code, body, retryAfter));
		}
	}

	static final class Scheduler implements com.osrsplan.sync.upload.Scheduler
	{
		final List<Task> scheduled = new ArrayList<>();

		@Override
		public void execute(Runnable task)
		{
			task.run();
		}

		@Override
		public Cancellable schedule(Runnable task, long delayMs)
		{
			Task t = new Task(task, delayMs);
			scheduled.add(t);
			return () -> t.cancelled = true;
		}

		Task last()
		{
			return scheduled.get(scheduled.size() - 1);
		}
	}

	/** Holds tasks until {@link #runAll()}, like a real executor thread would run them later. */
	static final class DeferredScheduler implements com.osrsplan.sync.upload.Scheduler
	{
		final List<Runnable> tasks = new ArrayList<>();

		@Override
		public void execute(Runnable task)
		{
			tasks.add(task);
		}

		@Override
		public Cancellable schedule(Runnable task, long delayMs)
		{
			throw new AssertionError("not used");
		}

		void runAll()
		{
			while (!tasks.isEmpty())
			{
				tasks.remove(0).run();
			}
		}
	}

	static final class Task
	{
		final Runnable runnable;
		final long delayMs;
		boolean cancelled;

		Task(Runnable runnable, long delayMs)
		{
			this.runnable = runnable;
			this.delayMs = delayMs;
		}

		void run()
		{
			if (!cancelled)
			{
				runnable.run();
			}
		}
	}

	static ClosedBatch batch(int seq, List<JsonObject> events)
	{
		return new ClosedBatch(UUID.randomUUID().toString(), seq, WHO, 3, events);
	}

	/** {@code count} events, each carrying a payload of {@code payloadChars}. */
	static ClosedBatch batch(int seq, int count, int payloadChars)
	{
		List<JsonObject> events = new ArrayList<>();
		char[] fill = new char[payloadChars];
		Arrays.fill(fill, 'a');
		String payload = new String(fill);
		for (int i = 0; i < count; i++)
		{
			JsonObject e = Events.session(1000L + i, i, Events.STATE_LOGIN, 302);
			if (payloadChars > 0)
			{
				e.addProperty("p", payload);
			}
			events.add(e);
		}
		return batch(seq, events);
	}

	static byte[] gunzip(byte[] gz)
	{
		try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(gz)))
		{
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[8192];
			int n;
			while ((n = in.read(buf)) > 0)
			{
				out.write(buf, 0, n);
			}
			return out.toByteArray();
		}
		catch (IOException e)
		{
			throw new AssertionError(e);
		}
	}
}
