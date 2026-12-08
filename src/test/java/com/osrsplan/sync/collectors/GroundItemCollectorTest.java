package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ClientGameReader;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.TileItem;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.client.game.NpcUtil;
import org.junit.Before;
import org.junit.Test;

public class GroundItemCollectorTest
{
	private final Client client = mock(Client.class);
	private final WorldView top = mock(WorldView.class);
	private final net.runelite.api.Tile tile = mock(net.runelite.api.Tile.class);
	private final Harness h = new Harness().with(GroundItemCollector::new);
	private GroundItemCollector items;

	@Before
	public void setUp()
	{
		items = h.get(GroundItemCollector.class);
		h.game.actors = new ClientGameReader(client, mock(NpcUtil.class));
		when(client.getWorldView(anyInt())).thenReturn(top);
		when(top.isTopLevel()).thenReturn(true);
		when(tile.getLocalLocation()).thenReturn(new LocalPoint(6400, 6400, -1));
		when(tile.getWorldLocation()).thenReturn(new WorldPoint(3222, 3218, 0));
		h.login();
	}

	private TileItem item(int id, int qty, int ownership)
	{
		TileItem i = mock(TileItem.class);
		when(i.getId()).thenReturn(id);
		when(i.getQuantity()).thenReturn(qty);
		when(i.getOwnership()).thenReturn(ownership);
		return i;
	}

	private List<String> sent()
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : h.events("gitem"))
		{
			out.add(e.get("ev").getAsString() + " " + e.get("id") + "x" + e.get("qty"));
		}
		return out;
	}

	@Test
	public void theEventIsTheProtocolRowWithNoOwner()
	{
		items.onItemSpawned(new ItemSpawned(tile, item(526, 1, 1)));
		JsonObject e = Harness.wire(h.events("gitem").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "ev", "id", "qty", "tile"), Harness.fields(e));
		assertEquals("[3222,3218,0]", e.get("tile").toString());
	}

	@Test
	public void itemsWithNoOwnerAndOurOwnAreSentAndOthersAreNot()
	{
		items.onItemSpawned(new ItemSpawned(tile, item(526, 1, 0)));
		items.onItemSpawned(new ItemSpawned(tile, item(995, 250, 1)));
		items.onItemSpawned(new ItemSpawned(tile, item(4151, 1, 2)));
		items.onItemSpawned(new ItemSpawned(tile, item(11840, 1, 3)));
		items.onItemDespawned(new ItemDespawned(tile, item(4151, 1, 2)));
		items.onItemDespawned(new ItemDespawned(tile, item(995, 250, 1)));
		assertEquals(Harness.list("spawn 526x1", "spawn 995x250", "gone 995x250"), sent());
	}

	@Test
	public void anItemOnABoatIsSkipped()
	{
		WorldView boat = mock(WorldView.class);
		when(client.getWorldView(7)).thenReturn(boat);
		when(tile.getLocalLocation()).thenReturn(new LocalPoint(6400, 6400, 7));
		items.onItemSpawned(new ItemSpawned(tile, item(526, 1, 0)));
		assertTrue(sent().isEmpty());
	}

	@Test
	public void excludedIdsAreSkipped()
	{
		h.manifest("{\"version\":1,\"exclude\":{\"groundItems\":[526]}}");
		items.seen("spawn", 526, 1, new Tile(1, 2, 0, false));
		items.seen("spawn", 995, 3, new Tile(1, 2, 0, false));
		assertEquals(Harness.list("spawn 995x3"), sent());
	}
}
