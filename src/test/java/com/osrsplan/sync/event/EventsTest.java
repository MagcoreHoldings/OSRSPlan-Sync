package com.osrsplan.sync.event;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class EventsTest
{
	private static String scrubbed(String json)
	{
		JsonObject e = new JsonParser().parse(json).getAsJsonObject();
		Events.scrubStrings(e, s -> s.replace("Bob", "<player>"));
		return e.toString();
	}

	@Test
	public void everyStringAtAnyDepthIsScrubbedAndOtherValuesKept()
	{
		assertEquals("{\"k\":\"loot\",\"name\":\"<player>\",\"meta\":{\"a\":[\"<player> 2\",3,null,true]},\"x\":\"<player>\"}",
			scrubbed("{\"k\":\"loot\",\"name\":\"Bob\",\"meta\":{\"a\":[\"Bob 2\",3,null,true]},\"x\":\"Bob\"}"));
	}

	@Test
	public void nestedObjectKeysAreScrubbedButTheEventsOwnFieldNamesAreKept()
	{
		assertEquals("{\"k\":\"msg\",\"g\":{\"<player>\":\"1\",\"n\":{\"<player>s\":2}}}",
			scrubbed("{\"k\":\"msg\",\"g\":{\"Bob\":\"1\",\"n\":{\"Bobs\":2}}}"));
		assertEquals("{\"k\":\"msg\",\"Bob\":\"<player>\"}", scrubbed("{\"k\":\"msg\",\"Bob\":\"Bob\"}"));
	}

	@Test
	public void eachKindKeepsOnlyItsOwnIdAndEnumFields()
	{
		String[] kept = {
			"{\"k\":\"session\",\"state\":\"Bob\"}",
			"{\"k\":\"loot\",\"src\":\"Bob\"}",
			"{\"k\":\"hit\",\"to\":\"Bob\",\"type\":\"Bob\"}",
			"{\"k\":\"act\",\"type\":\"Bob\"}",
			"{\"k\":\"ge\",\"state\":\"Bob\"}",
			"{\"k\":\"npc\",\"ev\":\"Bob\"}",
			"{\"k\":\"obj\",\"ev\":\"Bob\",\"kind\":\"Bob\"}",
			"{\"k\":\"gitem\",\"ev\":\"Bob\"}",
			"{\"k\":\"Bob\"}",
		};
		for (String json : kept)
		{
			assertEquals(json, scrubbed(json));
		}
		assertEquals("{\"k\":\"loot\",\"type\":\"<player>\",\"state\":\"<player>\",\"ev\":\"<player>\"}",
			scrubbed("{\"k\":\"loot\",\"type\":\"Bob\",\"state\":\"Bob\",\"ev\":\"Bob\"}"));
		assertEquals("{\"k\":\"session\",\"src\":\"<player>\",\"worldTypes\":[\"<player>\"]}",
			scrubbed("{\"k\":\"session\",\"src\":\"Bob\",\"worldTypes\":[\"Bob\"]}"));
	}

	@Test
	public void skillNamesAreKeptInStatsAndXpOnly()
	{
		assertEquals("{\"k\":\"stats\",\"s\":[[\"ATTACK\",1,1,1],[\"<player>\",2,2,2]]}",
			scrubbed("{\"k\":\"stats\",\"s\":[[\"ATTACK\",1,1,1],[\"Bob\",2,2,2]]}"));
		assertEquals("{\"k\":\"xp\",\"s\":\"MINING\"}", scrubbed("{\"k\":\"xp\",\"s\":\"MINING\"}"));
		JsonObject other = new JsonParser().parse("{\"k\":\"msg\",\"s\":\"MINING\"}").getAsJsonObject();
		Events.scrubStrings(other, s -> "<player>");
		assertEquals("{\"k\":\"msg\",\"s\":\"<player>\"}", other.toString());
	}

	@Test
	public void theListAppliesToTopLevelFieldsOnly()
	{
		assertEquals("{\"k\":\"loot\",\"meta\":{\"src\":\"<player>\"}}",
			scrubbed("{\"k\":\"loot\",\"meta\":{\"src\":\"Bob\"}}"));
	}

	@Test
	public void aTileInsideAnInstanceMarksTheEvent()
	{
		assertEquals("{\"k\":\"pos\",\"t\":5,\"tk\":6,\"tile\":[1,2,3],\"inst\":true}",
			Events.pos(5, 6, new Tile(1, 2, 3, true)).toString());
		assertEquals("{\"k\":\"pos\",\"t\":5,\"tk\":6,\"tile\":[1,2,3]}",
			Events.pos(5, 6, new Tile(1, 2, 3, false)).toString());
	}

	private enum Tier
	{
		HARD
	}

	@Test
	public void lootTrackerMetadataBecomesPlainJson()
	{
		Map<Object, Object> meta = new LinkedHashMap<>();
		meta.put("item", 12073);
		meta.put(Tier.HARD, Arrays.asList(1, "two", true, null));
		meta.put(7, new Object[]{'c', 2.5});
		assertEquals("{\"item\":12073,\"HARD\":[1,\"two\",true,null],\"7\":[\"c\",2.5]}", Events.json(meta).toString());
		assertEquals("12", Events.json(12).toString());
		assertEquals("\"x\"", Events.json("x").toString());
		assertEquals("null", Events.json(null).toString());
	}

	@Test
	public void deeplyNestedMetadataIsCutOff()
	{
		Object deep = "end";
		for (int i = 0; i < 20; i++)
		{
			deep = Collections.singletonList(deep);
		}
		String json = Events.json(deep).toString();
		assertFalse(json, json.contains("end"));
		assertTrue(json, json.contains("null"));
	}
}
