package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.scrub.RecentNames;
import java.util.List;
import net.runelite.api.Skill;
import org.junit.Before;
import org.junit.Test;

public class SyncContextTest
{
	private static final String OTHER = "Bob Smith";

	private Harness h;

	@Before
	public void setUp()
	{
		h = new Harness();
		h.game.names.add(OTHER);
		h.identity.refresh();
	}

	private static JsonObject event(String json)
	{
		return new JsonParser().parse(json).getAsJsonObject();
	}

	@Test
	public void aPlayerNameInAnyTextFieldNeverReachesTheBatch()
	{
		h.ctx.emit(event("{\"k\":\"act\",\"opt\":\"Follow\",\"tgt\":\"Bob Smith  (level-90)\"}"));
		h.ctx.emit(event("{\"k\":\"loot\",\"src\":\"npc\",\"name\":\"Bob Smith's chest\"}"));
		h.ctx.emit(event("{\"k\":\"msg\",\"p\":\"x\",\"text\":\"Zezima beat Bob Smith\",\"g\":{\"who\":\"Bob Smith\",\"n\":\"3\"}}"));
		h.ctx.emit(event("{\"k\":\"screen\",\"group\":621,\"w\":[[1,\"Winner: Bob Smith\",-1,0],[2,\"Zezima\",995,10]]}"));

		List<JsonObject> events = h.events();
		assertEquals(4, events.size());
		String all = events.toString();
		assertFalse(all, all.contains("Bob"));
		assertEquals("<player>  (level-90)", events.get(0).get("tgt").getAsString());
		assertEquals("<player>'s chest", events.get(1).get("name").getAsString());
		assertEquals("Zezima beat <player>", events.get(2).get("text").getAsString());
		assertEquals("<player>", events.get(2).getAsJsonObject("g").get("who").getAsString());
		JsonArray rows = events.get(3).getAsJsonArray("w");
		assertEquals("Winner: <player>", rows.get(0).getAsJsonArray().get(1).getAsString());
		assertEquals("own name is kept", "Zezima", rows.get(1).getAsJsonArray().get(1).getAsString());
		assertEquals("numbers are untouched", 995, rows.get(1).getAsJsonArray().get(2).getAsInt());
	}

	@Test
	public void aPlayerWhoLeftTheSceneIsScrubbedForFiveMinutes()
	{
		h.recentNames.seen("Ann Smith");
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Ann Smith left\"}"));
		h.now += RecentNames.KEEP_MS + 1;
		h.ctx.onTick();
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Ann Smith left\"}"));

		List<JsonObject> events = h.events();
		assertEquals("<player> left", events.get(0).get("text").getAsString());
		assertEquals("Ann Smith left", events.get(1).get("text").getAsString());
	}

	@Test
	public void namesAreReadAgainEachTick()
	{
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Cat\"}"));
		h.game.names.add("Cat");
		h.ctx.onTick();
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Cat\"}"));

		List<JsonObject> events = h.events();
		assertEquals("Cat", events.get(0).get("text").getAsString());
		assertEquals("<player>", events.get(1).get("text").getAsString());
	}

	@Test
	public void nothingIsQueuedWithoutAValidAccount()
	{
		h.game.accountHash = -1;
		h.identity.refresh();
		h.ctx.emit(Events.pos(1, 1, h.game.tile));
		assertTrue(h.events().isEmpty());
	}

	@Test
	public void theAccountHasLoadedOnlyOnceHitpointsIsAtLeastTen()
	{
		h.game.skill(Skill.HITPOINTS, 0, 1, 1);
		assertFalse(h.ctx.accountLoaded());
		h.game.skill(Skill.HITPOINTS, 0, 9, 9);
		assertFalse(h.ctx.accountLoaded());
		h.game.skill(Skill.HITPOINTS, 1154, 10, 3);
		assertTrue("boosted Hitpoints does not matter", h.ctx.accountLoaded());
		h.game.accountHash = -1;
		h.identity.refresh();
		assertFalse(h.ctx.accountLoaded());
	}
}
