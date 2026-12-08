package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.osrsplan.sync.event.Tile;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

public class ClientGameReaderTest
{
	private static final WorldPoint TEMPLATE = new WorldPoint(2272, 4054, 0);
	private static final WorldPoint REAL = new WorldPoint(9000, 9000, 1);

	@Test
	public void insideAnInstanceTheTemplateTileIsUsedAndMarked()
	{
		assertEquals(new Tile(2272, 4054, 0, true),
			ClientGameReader.tile(new FakeWorldView(true), () -> TEMPLATE, () -> REAL));
	}

	@Test
	public void outsideAnInstanceTheWorldTileIsUsedUnmarked()
	{
		assertEquals(new Tile(9000, 9000, 1, false),
			ClientGameReader.tile(new FakeWorldView(false), () -> TEMPLATE, () -> REAL));
	}

	@Test
	public void anUnknownWorldViewIsTreatedAsNoInstance()
	{
		assertEquals(new Tile(9000, 9000, 1, false), ClientGameReader.tile(null, () -> TEMPLATE, () -> REAL));
	}

	@Test
	public void anUnknownPointIsNoTile()
	{
		assertNull(ClientGameReader.tile(new FakeWorldView(true), () -> null, () -> REAL));
	}
}
