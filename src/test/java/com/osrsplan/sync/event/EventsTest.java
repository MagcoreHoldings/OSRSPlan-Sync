package com.osrsplan.sync.event;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
	public void idAndEnumFieldsAreLeftAlone()
	{
		String json = "{\"k\":\"Bob\",\"state\":\"Bob\",\"src\":\"Bob\",\"ev\":\"Bob\",\"kind\":\"Bob\",\"type\":\"Bob\","
			+ "\"worldTypes\":[\"Bob\"]}";
		assertEquals(json, scrubbed(json));
	}

	@Test
	public void inSOnlySkillNamesAreLeftAlone()
	{
		assertEquals("{\"k\":\"stats\",\"s\":[[\"ATTACK\",1,1,1],[\"<player>\",2,2,2]]}",
			scrubbed("{\"k\":\"stats\",\"s\":[[\"ATTACK\",1,1,1],[\"Bob\",2,2,2]]}"));
		assertEquals("{\"k\":\"xp\",\"s\":\"MINING\"}", scrubbed("{\"k\":\"xp\",\"s\":\"MINING\"}"));
	}

	@Test
	public void theListAppliesToTopLevelFieldsOnly()
	{
		assertEquals("{\"k\":\"loot\",\"meta\":{\"type\":\"<player>\"}}",
			scrubbed("{\"k\":\"loot\",\"meta\":{\"type\":\"Bob\"}}"));
	}

	@Test
	public void aTileInsideAnInstanceMarksTheEvent()
	{
		assertEquals("{\"k\":\"pos\",\"t\":5,\"tk\":6,\"tile\":[1,2,3],\"inst\":true}",
			Events.pos(5, 6, new Tile(1, 2, 3, true)).toString());
		assertEquals("{\"k\":\"pos\",\"t\":5,\"tk\":6,\"tile\":[1,2,3]}",
			Events.pos(5, 6, new Tile(1, 2, 3, false)).toString());
	}
}
