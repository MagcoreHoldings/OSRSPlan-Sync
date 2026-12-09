package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.ClientGameReader;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.ScenePoint;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.ItemLayer;
import net.runelite.api.TileItem;
import net.runelite.api.WorldEntity;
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
	private final WorldView boat = mock(WorldView.class);
	private final WorldEntity boatEntity = mock(WorldEntity.class);
	private final net.runelite.api.Tile tile = mock(net.runelite.api.Tile.class);
	private final Harness h = new Harness().with(GroundItemCollector::new);
	private GroundItemCollector items;

	@Before
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void setUp()
	{
		items = h.get(GroundItemCollector.class);
		h.game.actors = new ClientGameReader(client, mock(NpcUtil.class));
		when(client.getWorldView(anyInt())).thenReturn(top);
		when(client.getTopLevelWorldView()).thenReturn(top);
		when(top.isTopLevel()).thenReturn(true);
		when(top.getId()).thenReturn(-1);
		when(boat.getId()).thenReturn(7);
		IndexedObjectSet<WorldEntity> entities = mock(IndexedObjectSet.class);
		when(entities.byIndex(7)).thenReturn(boatEntity);
		when((IndexedObjectSet) top.worldEntities()).thenReturn(entities);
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

	/** The item tile is on the boat, its item layer naming the boat's world view. */
	private void onBoat(int ownerType)
	{
		when(boatEntity.getOwnerType()).thenReturn(ownerType);
		ItemLayer layer = mock(ItemLayer.class);
		when(layer.getWorldView()).thenReturn(boat);
		when(tile.getItemLayer()).thenReturn(layer);
		when(tile.getLocalLocation()).thenReturn(new LocalPoint(6400, 6400, 7));
	}

	private List<String> sent()
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : h.events("gitem"))
		{
			out.add(e.get("ev").getAsString() + " " + e.get("id") + "x" + e.get("qty")
				+ (e.has("wv") ? " wv" + e.get("wv") : ""));
		}
		return out;
	}

	@Test
	public void theEventIsTheProtocolRowWithNoOwner()
	{
		items.onItemSpawned(new ItemSpawned(tile, item(526, 1, 1)));
		JsonObject e = Harness.wire(h.events("gitem").get(0));
		assertEquals("no wv in the top-level world", Harness.sorted("k", "t", "tk", "ev", "id", "qty", "tile"),
			Harness.fields(e));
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
	public void anItemOnOurOwnBoatCarriesTheBoatsWorldView()
	{
		onBoat(2);
		items.onItemSpawned(new ItemSpawned(tile, item(526, 1, 0)));
		items.onItemDespawned(new ItemDespawned(tile, item(526, 1, 0)));
		JsonObject e = Harness.wire(h.events("gitem").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "ev", "id", "qty", "tile", "wv"), Harness.fields(e));
		assertEquals(Harness.list("spawn 526x1 wv7", "gone 526x1 wv7"), sent());
	}

	@Test
	public void anItemOnAnotherPlayersBoatIsSkipped()
	{
		onBoat(1);
		items.onItemSpawned(new ItemSpawned(tile, item(526, 1, 0)));
		items.onItemDespawned(new ItemDespawned(tile, item(526, 1, 0)));
		assertTrue(sent().isEmpty());
	}

	@Test
	public void anItemOnABoatWhoseOwnerCannotBeReadIsSkipped()
	{
		onBoat(2);
		when(boat.getId()).thenReturn(8);
		items.onItemSpawned(new ItemSpawned(tile, item(526, 1, 0)));
		assertTrue(sent().isEmpty());
	}

	@Test
	public void ourOwnItemOnOurBoatIsSentAndAnotherPlayersIsNot()
	{
		onBoat(2);
		items.onItemSpawned(new ItemSpawned(tile, item(995, 3, 1)));
		items.onItemSpawned(new ItemSpawned(tile, item(4151, 1, 2)));
		items.onItemSpawned(new ItemSpawned(tile, item(11840, 1, 3)));
		assertEquals(Harness.list("spawn 995x3 wv7"), sent());
	}

	@Test
	public void excludedIdsAreSkipped()
	{
		h.manifest("{\"version\":1,\"exclude\":{\"groundItems\":[526]}}");
		ScenePoint at = new ScenePoint(new Tile(1, 2, 0, false), ActorRef.TOP_LEVEL);
		items.seen("spawn", 526, 1, at);
		items.seen("spawn", 995, 3, at);
		assertEquals(Harness.list("spawn 995x3"), sent());
	}
}
