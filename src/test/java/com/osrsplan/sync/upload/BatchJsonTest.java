package com.osrsplan.sync.upload;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.osrsplan.sync.batch.ClosedBatch;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.StatRow;
import com.osrsplan.sync.event.Tile;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class BatchJsonTest
{
	private static final String INSTALL = "3f2a6c1e-0000-4000-8000-000000000001";

	private static JsonObject body(ClosedBatch batch, int dropped, long sentAt)
	{
		QueuedBatch q = QueuedBatch.of(Fakes.GSON, batch, dropped);
		byte[] json = q.json(Fakes.GSON, INSTALL, sentAt);
		assertEquals("rawLength matches the bytes written", json.length, q.rawLength(Fakes.GSON, INSTALL, sentAt));
		return Fakes.GSON.fromJson(new String(json, StandardCharsets.UTF_8), JsonObject.class);
	}

	private static List<JsonObject> sampleEvents()
	{
		return Arrays.asList(
			Events.session(1765189700000L, 0, Events.STATE_LOGIN, 302),
			Events.vars(1765189700600L, 1, true, Arrays.asList(new int[]{29, 1}, new int[]{101, 300})),
			Events.vars(1765189701200L, 2, false, Arrays.asList(new int[]{101, 301}, new int[]{29, 2})),
			Events.stats(1765189700600L, 1, true, Arrays.asList(new StatRow("ATTACK", 13034431, 99, 112), new StatRow("SAILING", 0, 1, 1))),
			Events.stats(1765189701800L, 3, false, Arrays.asList(new StatRow("WOODCUTTING", 1200, 12, 12))),
			Events.xp(1765189701800L, 3, "WOODCUTTING", 1200, 25, new Tile(3222, 3218, 0, false)),
			Events.pos(1765189702400L, 4, new Tile(1888, 2560, 1, true))
		);
	}

	@Test
	public void envelopeHasExactlyTheProtocolFieldsWithTheirTypes()
	{
		ClosedBatch batch = Fakes.batch(418, sampleEvents());
		JsonObject o = body(batch, 7, 1765190000123L);

		Set<String> expected = new HashSet<>(Arrays.asList("v", "plugin", "install", "batch", "seq", "account", "name",
			"profile", "world", "worldTypes", "manifest", "sentAt", "dropped", "events"));
		assertEquals(expected, o.keySet());

		assertEquals(1, number(o, "v").intValue());
		assertEquals("1.0.0", string(o, "plugin"));
		assertEquals(INSTALL, string(o, "install"));
		assertEquals(batch.getBatchId(), string(o, "batch"));
		assertEquals(418, number(o, "seq").intValue());
		assertEquals("account is a decimal string", "8402115936220170631", string(o, "account"));
		assertEquals("Zezima", string(o, "name"));
		assertEquals("STANDARD", string(o, "profile"));
		assertEquals(302, number(o, "world").intValue());
		JsonArray types = o.getAsJsonArray("worldTypes");
		assertEquals(1, types.size());
		assertEquals("MEMBERS", types.get(0).getAsJsonPrimitive().getAsString());
		assertEquals(3, number(o, "manifest").intValue());
		assertEquals(1765190000123L, number(o, "sentAt").longValue());
		assertEquals(7, number(o, "dropped").intValue());
		assertEquals(7, o.getAsJsonArray("events").size());
	}

	@Test
	public void everyEventHasKindTimeAndTick()
	{
		JsonArray events = body(Fakes.batch(1, sampleEvents()), 0, 1L).getAsJsonArray("events");
		for (JsonElement e : events)
		{
			JsonObject o = e.getAsJsonObject();
			assertTrue(o.get("k").getAsJsonPrimitive().isString());
			assertTrue(o.get("t").getAsJsonPrimitive().isNumber());
			assertTrue(o.get("tk").getAsJsonPrimitive().isNumber());
		}
		assertEquals(1765189700000L, number(events.get(0).getAsJsonObject(), "t").longValue());
	}

	@Test
	public void eachKindWritesItsContractFields()
	{
		JsonArray events = body(Fakes.batch(1, sampleEvents()), 0, 1L).getAsJsonArray("events");

		JsonObject session = events.get(0).getAsJsonObject();
		assertEquals(keys("k", "t", "tk", "state", "world"), session.keySet());
		assertEquals("session", string(session, "k"));
		assertEquals("login", string(session, "state"));
		assertEquals(302, number(session, "world").intValue());

		JsonObject snapshot = events.get(1).getAsJsonObject();
		assertEquals(keys("k", "t", "tk", "full", "varp"), snapshot.keySet());
		assertTrue(snapshot.get("full").getAsBoolean());
		assertEquals("[[29,1],[101,300]]", snapshot.get("varp").toString());

		JsonObject change = events.get(2).getAsJsonObject();
		assertEquals("full is absent on changes, not false", keys("k", "t", "tk", "varp"), change.keySet());
		assertEquals("changes keep their order", "[[101,301],[29,2]]", change.get("varp").toString());

		JsonObject stats = events.get(3).getAsJsonObject();
		assertEquals(keys("k", "t", "tk", "s", "full"), stats.keySet());
		JsonArray row = stats.getAsJsonArray("s").get(0).getAsJsonArray();
		assertTrue("skill by its enum name", row.get(0).getAsJsonPrimitive().isString());
		assertEquals("ATTACK", row.get(0).getAsString());
		assertEquals(13034431, row.get(1).getAsInt());
		assertEquals(99, row.get(2).getAsInt());
		assertEquals(112, row.get(3).getAsInt());
		assertEquals(keys("k", "t", "tk", "s"), events.get(4).getAsJsonObject().keySet());

		JsonObject xp = events.get(5).getAsJsonObject();
		assertEquals("no inst outside an instance", keys("k", "t", "tk", "s", "xp", "d", "tile"), xp.keySet());
		assertEquals("WOODCUTTING", string(xp, "s"));
		assertEquals(1200, number(xp, "xp").intValue());
		assertEquals(25, number(xp, "d").intValue());
		assertEquals("[3222,3218,0]", xp.get("tile").toString());

		JsonObject pos = events.get(6).getAsJsonObject();
		assertEquals(keys("k", "t", "tk", "tile", "inst"), pos.keySet());
		assertEquals("[1888,2560,1]", pos.get("tile").toString());
		assertTrue(pos.get("inst").getAsBoolean());
	}

	@Test
	public void unknownValuesAreOmittedNotNull()
	{
		JsonObject pos = Events.pos(1L, 1, null);
		assertFalse(pos.has("tile"));
		assertFalse(pos.has("inst"));
		JsonObject session = Events.session(1L, 1, Events.STATE_IDLE, 0);
		assertFalse("world 0 is unknown", session.has("world"));

		ClosedBatch nameless = new ClosedBatch("b", 1,
			new com.osrsplan.sync.batch.Identity("1", "STANDARD", null, 0, null), 0, sampleEvents());
		JsonObject o = body(nameless, 0, 1L);
		assertFalse(o.has("name"));
		assertFalse(o.has("world"));
		for (java.util.Map.Entry<String, JsonElement> e : o.entrySet())
		{
			assertFalse(e.getKey() + " is null", e.getValue().isJsonNull());
		}
	}

	@Test
	public void gzipBodyRoundTrips()
	{
		QueuedBatch q = QueuedBatch.of(Fakes.GSON, Fakes.batch(9, sampleEvents()), 0);
		byte[] gz = q.gzip(Fakes.GSON, INSTALL, 55L);
		assertTrue("gzip magic", (gz[0] & 0xff) == 0x1f && (gz[1] & 0xff) == 0x8b);
		assertArrayEquals(q.json(Fakes.GSON, INSTALL, 55L), Fakes.gunzip(gz));
	}

	private static Set<String> keys(String... k)
	{
		return new HashSet<>(Arrays.asList(k));
	}

	private static String string(JsonObject o, String key)
	{
		JsonPrimitive p = o.getAsJsonPrimitive(key);
		assertTrue(key + " is a string", p.isString());
		return p.getAsString();
	}

	private static Number number(JsonObject o, String key)
	{
		JsonPrimitive p = o.getAsJsonPrimitive(key);
		assertTrue(key + " is a number", p.isNumber());
		return p.getAsNumber();
	}
}
