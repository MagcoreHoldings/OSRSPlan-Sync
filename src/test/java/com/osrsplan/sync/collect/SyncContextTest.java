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
	public void aPlayerNameInAnyOtherStringIsScrubbedToo()
	{
		h.ctx.emit(event("{\"k\":\"act\",\"opt\":\"Trade with Bob Smith\",\"type\":\"PLAYER_FIRST_OPTION\"}"));
		h.ctx.emit(event("{\"k\":\"loot\",\"src\":\"event\",\"meta\":{\"from\":[\"BOB SMITH\"]}}"));
		h.ctx.emit(event("{\"k\":\"clog\",\"page\":\"bob_smith's page\"}"));
		h.ctx.emit(event("{\"k\":\"npc\",\"ev\":\"spawn\",\"extra\":\"Bob<col=ffffff> Smith\"}"));

		List<JsonObject> events = h.events();
		String all = events.toString().toLowerCase();
		assertFalse(all, all.contains("bob"));
		assertEquals("Trade with <player>", events.get(0).get("opt").getAsString());
		assertEquals("[\"<player>\"]", events.get(1).getAsJsonObject("meta").get("from").toString());
		assertEquals("<player>'s page", events.get(2).get("page").getAsString());
		assertEquals("<player>", events.get(3).get("extra").getAsString());
	}

	@Test
	public void idAndEnumFieldsAndSkillNamesAreNotScrubbed()
	{
		h.game.names.add("Mining");
		h.game.names.add("spawn");
		h.ctx.emit(event("{\"k\":\"npc\",\"ev\":\"spawn\",\"state\":\"spawn\",\"type\":\"spawn\"}"));
		h.ctx.emit(event("{\"k\":\"xp\",\"s\":\"MINING\",\"note\":\"Mining\"}"));

		List<JsonObject> events = h.events();
		assertEquals("only npc.ev is kept on npc", "{\"k\":\"npc\",\"ev\":\"spawn\",\"state\":\"<player>\",\"type\":\"<player>\"}",
			events.get(0).toString());
		assertEquals("MINING", events.get(1).get("s").getAsString());
		assertEquals("<player>", events.get(1).get("note").getAsString());
	}

	@Test
	public void aTypeFieldOnAKindThatDoesNotListItIsScrubbed()
	{
		h.ctx.emit(event("{\"k\":\"loot\",\"src\":\"npc\",\"type\":\"Bob Smith\"}"));
		assertEquals("<player>", h.events().get(0).get("type").getAsString());
	}

	@Test
	public void aNameUsedAsAMapKeyIsScrubbed()
	{
		h.ctx.emit(event("{\"k\":\"loot\",\"meta\":{\"Bob Smith\":3,\"BOB_SMITH's\":{\"x\":1}}}"));
		assertEquals("{\"<player>\":3,\"<player>'s\":{\"x\":1}}", h.events().get(0).get("meta").toString());
	}

	@Test
	public void aPlayerNamedLikeANumberLeavesCountsAlone()
	{
		h.game.names.add("1");
		h.ctx.onTick();
		h.ctx.emit(event("{\"k\":\"msg\",\"p\":\"kc\",\"text\":\"Your Zulrah kill count is: 1,234.\","
			+ "\"g\":{\"boss\":\"Zulrah\",\"count\":\"1,234\"}}"));
		JsonObject e = h.events().get(0);
		assertEquals("Your Zulrah kill count is: 1,234.", e.get("text").getAsString());
		assertEquals("1,234", e.getAsJsonObject("g").get("count").getAsString());
	}

	@Test
	public void namesMatchOnlyAsWholeWords()
	{
		h.game.names.add("vork");
		h.game.names.add("iron");
		h.ctx.onTick();
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Your Vorkath kill count is: 5.\"}"));
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"You smelt an iron bar.\"}"));
		List<JsonObject> events = h.events();
		assertEquals("Your Vorkath kill count is: 5.", events.get(0).get("text").getAsString());
		assertEquals("a whole word matches: the accepted cost", "You smelt an <player> bar.",
			events.get(1).get("text").getAsString());
	}

	@Test
	public void separatorRunsAndUnclosedTagsDoNotHideAName()
	{
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Bob  Smith wins\"}"));
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Bob<col=ff0000 Smith wins\"}"));
		List<JsonObject> events = h.events();
		assertEquals("<player> wins", events.get(0).get("text").getAsString());
		assertEquals("<player> wins", events.get(1).get("text").getAsString());
	}

	@Test
	public void theOwnNameSurvivesInEveryForm()
	{
		h.game.localName = "Iron Man";
		h.game.names.add("Iron");
		h.ctx.onTick();
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Iron Man, IRON MAN, iron_man, Iron-Man, Iron Man\"}"));
		assertEquals("Iron Man, IRON MAN, iron_man, Iron-Man, Iron Man", h.events().get(0).get("text").getAsString());
	}

	@Test
	public void friendsPreviousNamesAndClanMembersAreScrubbed()
	{
		h.game.friends.add(FakeGame.friend("New Name", "Old Name"));
		h.game.clan.add("Clan Mate");
		h.ctx.emit(event("{\"k\":\"msg\",\"text\":\"Old Name, New Name, Clan Mate\"}"));
		assertEquals("<player>, <player>, <player>", h.events().get(0).get("text").getAsString());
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
