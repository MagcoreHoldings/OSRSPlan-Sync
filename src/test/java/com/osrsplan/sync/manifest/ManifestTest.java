package com.osrsplan.sync.manifest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.osrsplan.sync.net.HttpResult;
import com.osrsplan.sync.net.HttpTransport;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import org.junit.Test;

public class ManifestTest
{
	private static final Gson GSON = new Gson();

	static final String PROTOCOL_MANIFEST = "{\n"
		+ "  \"version\": 3,\n"
		+ "  \"varcInts\": [ 171 ],\n"
		+ "  \"varcStrs\": [ ],\n"
		+ "  \"screens\": [ 383 ],\n"
		+ "  \"messagePatterns\": [\n"
		+ "    { \"id\": \"kc\", \"types\": [\"GAMEMESSAGE\"], \"re\": \"^Your (?<boss>[\\\\p{L}\\\\p{N}' :().&,-]{1,50}?) (?:kill|chest|completion|success) count is: (?<count>[0-9,]{1,13})\\\\.$\" }\n"
		+ "  ],\n"
		+ "  \"exclude\": { \"npcs\": [], \"objects\": [], \"groundItems\": [] }\n"
		+ "}";

	@Test
	public void parsesTheManifestShownInTheProtocol()
	{
		Manifest m = Manifest.parse(GSON, PROTOCOL_MANIFEST);
		assertNotNull(m);
		assertEquals(3, m.getVersion());
		assertEquals(Collections.singleton(171), m.getVarcInts());
		assertTrue(m.getVarcStrs().isEmpty());
		assertEquals(Arrays.asList(383), new ArrayList<>(m.getScreens()));
		assertTrue(m.getExcludeNpcs().isEmpty());

		assertEquals(1, m.getMessagePatterns().size());
		MessagePattern kc = m.getMessagePatterns().get(0);
		assertEquals("kc", kc.getId());
		assertTrue(kc.appliesTo("GAMEMESSAGE"));
		assertEquals(Arrays.asList("boss", "count"), kc.getGroupNames());
		Matcher matcher = kc.getPattern().matcher("Your Zulrah kill count is: 1,234.");
		assertTrue(matcher.matches());
		assertEquals("Zulrah", matcher.group("boss"));
		assertEquals("1,234", matcher.group("count"));
		Matcher raid = kc.getPattern().matcher("Your Theatre of Blood completion count is: 12.");
		assertTrue(raid.matches());
		assertEquals("Theatre of Blood", raid.group("boss"));
	}

	@Test
	public void aPatternThatDoesNotCompileIsSkipped()
	{
		Manifest m = Manifest.parse(GSON, "{\"version\":5,\"messagePatterns\":["
			+ "{\"id\":\"bad\",\"types\":[\"GAMEMESSAGE\"],\"re\":\"(?<open\"},"
			+ "{\"id\":\"good\",\"types\":[\"GAMEMESSAGE\"],\"re\":\"^Done$\"}]}");
		assertNotNull(m);
		assertEquals(5, m.getVersion());
		assertEquals(1, m.getMessagePatterns().size());
		assertEquals("good", m.getMessagePatterns().get(0).getId());
	}

	@Test
	public void malformedDocumentsAreRejected()
	{
		assertNull(Manifest.parse(GSON, "not json"));
		assertNull(Manifest.parse(GSON, "[]"));
		assertNull(Manifest.parse(GSON, "{}"));
		assertNull(Manifest.parse(GSON, "{\"version\":\"3\"}"));
		assertNull(Manifest.parse(GSON, "{\"version\":3.5}"));
		assertNull(Manifest.parse(GSON, "{\"version\":3,\"screens\":[\"621\"]}"));
		assertNull(Manifest.parse(GSON, "{\"version\":3,\"screens\":621}"));
		assertNull(Manifest.parse(GSON, "{\"version\":3} trailing"));
	}

	@Test
	public void lookbehindsAndEscapedParenthesesAreNotNamedGroups()
	{
		assertEquals(Arrays.asList("a"), MessagePattern.namedGroups("(?<=x)\\(?<no>(?<a>y)(?<!z)[(?<c>]"));
	}

	@Test
	public void clientStartsAtVersionZeroAndKeepsTheLastGoodManifest()
	{
		FakeGet transport = new FakeGet();
		ManifestClient client = new ManifestClient(transport, GSON, "https://osrsplan.com/api/plugin/manifest.json");
		assertEquals(0, client.version());
		assertSame(Manifest.EMPTY, client.current());

		client.fetch();
		transport.respond(new HttpResult(200, PROTOCOL_MANIFEST, null));
		assertEquals(3, client.version());
		Manifest good = client.current();

		client.fetch();
		transport.respond(new HttpResult(503, null, null));
		assertSame(good, client.current());

		client.fetch();
		transport.respond(HttpResult.networkError());
		assertSame(good, client.current());

		client.fetch();
		transport.respond(new HttpResult(200, "{\"version\":", null));
		assertSame(good, client.current());

		client.fetch();
		transport.respond(new HttpResult(200, "{\"version\":4}", null));
		assertEquals(4, client.version());
	}

	@Test
	public void theSameVersionAgainKeepsTheManifestItsPatternsWereCompiledFor()
	{
		FakeGet transport = new FakeGet();
		ManifestClient client = new ManifestClient(transport, GSON, "u");
		client.fetch();
		transport.respond(new HttpResult(200, PROTOCOL_MANIFEST, null));
		Manifest first = client.current();

		client.fetch();
		transport.respond(new HttpResult(200, PROTOCOL_MANIFEST, null));
		assertSame(first, client.current());

		client.fetch();
		transport.respond(new HttpResult(200, "{\"version\":4,\"screens\":[383]}", null));
		assertEquals(Collections.singleton(383), client.current().getScreens());
	}

	@Test
	public void aChangedDocumentAtTheSameVersionIsTaken()
	{
		Manifest first = Manifest.parse(GSON, "{\"version\":7,\"screens\":[383]}");
		Manifest changed = Manifest.parse(GSON, "{\"version\":7,\"screens\":[384]}", first);
		assertEquals(Collections.singleton(384), changed.getScreens());
		assertSame(changed, Manifest.parse(GSON, "{\"version\":7,\"screens\":[384]}", changed));
	}

	@Test
	public void theEmptyManifestIsNeverKeptForAVersionZeroDocument()
	{
		Manifest m = Manifest.parse(GSON, "{\"version\":0,\"screens\":[383]}", Manifest.EMPTY);
		assertEquals(Collections.singleton(383), m.getScreens());
		assertSame(m, Manifest.parse(GSON, "{\"version\":0,\"screens\":[383]}", m));
		assertNull("a malformed document is still refused", Manifest.parse(GSON, "{\"version\":\"0\"}", m));
	}

	@Test
	public void onlyOneFetchRunsAtATime()
	{
		FakeGet transport = new FakeGet();
		ManifestClient client = new ManifestClient(transport, GSON, "u");
		client.fetch();
		client.fetch();
		assertEquals(1, transport.pending.size());
		transport.respond(new HttpResult(503, null, null));
		client.fetch();
		assertEquals(1, transport.pending.size());
	}

	private static final class FakeGet implements HttpTransport
	{
		final List<Consumer<HttpResult>> pending = new ArrayList<>();

		@Override
		public void get(String url, Consumer<HttpResult> callback)
		{
			pending.add(callback);
		}

		@Override
		public void postGzipJson(String url, byte[] gzipBody, Consumer<HttpResult> callback)
		{
			throw new AssertionError("not used");
		}

		void respond(HttpResult result)
		{
			pending.remove(0).accept(result);
		}
	}
}
