package com.osrsplan.sync;

import com.google.gson.Gson;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import okhttp3.FormBody;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okio.BufferedSink;
import static com.osrsplan.sync.ApiTransport.Reply;
import static com.osrsplan.sync.ApiTransport.Ticket;

final class DeviceAuthClient
{
	static final String CONSENT = "offers-xp24-v2";
	static final String VERSION = "1.0.1";
	/** RuneLite's own client puts its name before this one. */
	static final String USER_AGENT = "OSRSPlan-Sync/" + VERSION + " (+https://osrsplan.com/contact)";
	final ApiOrigin origin;
	private final ApiTransport transport;
	private final Gson gson;

	DeviceAuthClient(ApiOrigin origin, ApiTransport transport, Gson gson)
	{
		this.origin = origin;
		this.transport = transport;
		this.gson = gson;
	}

	private static FormBody.Builder form()
	{
		return new FormBody.Builder().add("client_id", "osrsplan-runelite");
	}

	Ticket start(Set<Scope> scope, Consumer<Reply> done)
	{
		return post("/api/oauth/device/code", form().add("scope", Scope.encode(scope))
			.add("consent_version", CONSENT).build(), null, done);
	}

	Ticket poll(String device, Consumer<Reply> done)
	{
		return post("/api/oauth/token", form().add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
			.add("device_code", device).build(), null, done);
	}

	/** The computer names the next key itself, so that it is saved before the site can know it. Asking the same again is safe. */
	Ticket refresh(LinkStore.Link link, Set<Scope> narrower, Consumer<Reply> done)
	{
		FormBody.Builder body = form().add("grant_type", "refresh_token").add("refresh_token", link.key).add("next", link.next);
		if (narrower != null)
		{
			body.add("scope", Scope.encode(narrower));
		}
		return post("/api/oauth/token", body.build(), null, done);
	}

	void revoke(String secret, boolean challenge, Consumer<Boolean> done)
	{
		post("/api/oauth/revoke", form().add(challenge ? "device_code" : "token", secret).build(), null,
			reply -> done.accept(reply.status == 200 && reply.body.isEmpty()));
	}

	Ticket upload(String access, Scope scope, String json, Consumer<Reply> done)
	{
		return post(scope.path, RequestBody.create(MediaType.get("application/json"), json), access, done);
	}

	private Ticket post(String path, RequestBody body, String bearer, Consumer<Reply> done)
	{
		// A 503 with Retry-After: 0 must not replay a rotating token inside the HTTP client.
		RequestBody once = new RequestBody()
		{
			@Override
			public MediaType contentType()
			{
				return body.contentType();
			}
			@Override
			public long contentLength() throws IOException
			{
				return body.contentLength();
			}
			@Override
			public void writeTo(BufferedSink sink) throws IOException
			{
				body.writeTo(sink);
			}
			@Override
			public boolean isOneShot()
			{
				return true;
			}
		};
		Request.Builder request = new Request.Builder().url(origin.base + path).post(once)
			.header("Cache-Control", "no-store").header("User-Agent", USER_AGENT);
		if (bearer != null)
		{
			request.header("Authorization", "Bearer " + bearer);
		}
		return transport.send(request.build(), done);
	}

	Map<String, String> fields(Reply reply)
	{
		return strings(gson, reply.body);
	}

	/** One flat object, each name once. */
	static Map<String, String> strings(Gson gson, String text)
	{
		Map<String, String> fields = new HashMap<>();
		try (JsonReader reader = gson.newJsonReader(new StringReader(text)))
		{
			reader.setLenient(false);
			reader.beginObject();
			while (reader.hasNext())
			{
				String name = reader.nextName();
				boolean number = name.equals("expires_in") || name.equals("interval");
				if (reader.peek() != (number ? JsonToken.NUMBER : JsonToken.STRING)
					|| fields.put(name, reader.nextString()) != null)
				{
					throw new IllegalArgumentException();
				}
			}
			reader.endObject();
			if (reader.peek() != JsonToken.END_DOCUMENT)
			{
				throw new IllegalArgumentException();
			}
			return fields;
		}
		catch (IOException | IllegalStateException ex)
		{
			throw new IllegalArgumentException();
		}
	}

	static String secret(Map<String, String> fields, String name)
	{
		String value = fields.getOrDefault(name, "");
		if (!value.matches("[A-Za-z0-9_-]{43}"))
		{
			throw new IllegalArgumentException();
		}
		return value;
	}
}
