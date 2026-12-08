package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.event.Tile;
import java.util.List;
import org.junit.Test;

public class PosCollectorTest
{
	private final Harness h = new Harness().with(PosCollector::new).login();

	@Test
	public void sentOnlyWhenTheTileChanges()
	{
		h.ticks(3);
		h.game.tile = new Tile(3223, 3218, 0, false);
		h.ticks(2);
		List<JsonObject> pos = h.events("pos");
		assertEquals(2, pos.size());
		assertEquals("[3222,3218,0]", pos.get(0).get("tile").toString());
		assertEquals("[3223,3218,0]", pos.get(1).get("tile").toString());
		assertFalse(pos.get(0).has("inst"));
	}

	@Test
	public void anInstanceTileIsMarked()
	{
		h.game.tile = new Tile(2272, 4054, 0, true);
		h.tick();
		JsonObject pos = h.events("pos").get(0);
		assertEquals("[2272,4054,0]", pos.get("tile").toString());
		assertTrue(pos.get("inst").getAsBoolean());
	}

	@Test
	public void anUnknownTileIsNotSent()
	{
		h.game.tile = null;
		h.ticks(2);
		assertTrue(h.events("pos").isEmpty());
	}
}
