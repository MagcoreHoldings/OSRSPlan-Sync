package com.osrsplan.sync.event;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

public class EventsTest
{
	private static JsonObject scrubbed(String json)
	{
		JsonObject e = new JsonParser().parse(json).getAsJsonObject();
		Events.scrubText(e, s -> s.replace("Bob", "<player>"));
		return e;
	}

	@Test
	public void onlyTheTextFieldsOfTheKindAreScrubbed()
	{
		assertEquals("{\"k\":\"act\",\"opt\":\"Bob\",\"tgt\":\"<player>\",\"id\":3}",
			scrubbed("{\"k\":\"act\",\"opt\":\"Bob\",\"tgt\":\"Bob\",\"id\":3}").toString());
	}

	@Test
	public void stringsAtAnyDepthAreScrubbedAndOtherValuesKept()
	{
		assertEquals("{\"k\":\"screen\",\"group\":621,\"w\":[[1,\"<player> 2\",-1,0,null,true]]}",
			scrubbed("{\"k\":\"screen\",\"group\":621,\"w\":[[1,\"Bob 2\",-1,0,null,true]]}").toString());
	}

	@Test
	public void kindsWithoutTextAreLeftAlone()
	{
		String pos = "{\"k\":\"pos\",\"tile\":[1,2,0],\"tgt\":\"Bob\"}";
		assertEquals(pos, scrubbed(pos).toString());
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
