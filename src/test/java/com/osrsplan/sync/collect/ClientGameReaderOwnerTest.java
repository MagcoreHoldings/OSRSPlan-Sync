package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.osrsplan.sync.event.ScreenRow;
import com.osrsplan.sync.event.Tile;
import java.util.Arrays;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.ItemLayer;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.TileItem;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.game.NpcUtil;
import org.junit.Before;
import org.junit.Test;

/**
 * The client reads that decide whose an NPC, object or item is, and the reads of interfaces, on a
 * mocked client.
 */
public class ClientGameReaderOwnerTest
{
	private final Client client = mock(Client.class);
	private final Player local = mock(Player.class);
	private final Player other = mock(Player.class);
	private final NPC npc = mock(NPC.class);
	private final NPCComposition kind = mock(NPCComposition.class);
	private final WorldView top = mock(WorldView.class);
	private final WorldView boat = mock(WorldView.class);
	private final WorldEntity boatEntity = mock(WorldEntity.class);
	private final ClientGameReader reader = new ClientGameReader(client, mock(NpcUtil.class));

	@Before
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void setUp()
	{
		when(client.getLocalPlayer()).thenReturn(local);
		when(local.getName()).thenReturn("Zezima");
		when(client.getTopLevelWorldView()).thenReturn(top);
		when(client.getWorldView(anyInt())).thenReturn(top);
		when(top.isTopLevel()).thenReturn(true);
		when(top.getId()).thenReturn(-1);
		when(boat.isTopLevel()).thenReturn(false);
		when(boat.getId()).thenReturn(7);
		IndexedObjectSet<WorldEntity> entities = mock(IndexedObjectSet.class);
		when(entities.byIndex(7)).thenReturn(boatEntity);
		when((IndexedObjectSet) top.worldEntities()).thenReturn(entities);
		when(npc.getWorldView()).thenReturn(top);
		when(npc.getComposition()).thenReturn(kind);
	}

	@Test
	public void aPlainNpcIsNobodysElse()
	{
		assertFalse(reader.othersNpc(npc));
	}

	@Test
	public void anotherPlayersFollowerIsTheirs()
	{
		when(kind.isFollower()).thenReturn(true);
		when(client.getFollower()).thenReturn(mock(NPC.class));
		assertTrue(reader.othersNpc(npc));
		when(client.getFollower()).thenReturn(null);
		assertTrue("with no follower of our own", reader.othersNpc(npc));
	}

	@Test
	public void theLocalPlayersOwnFollowerIsNotAnotherPlayers()
	{
		when(kind.isFollower()).thenReturn(true);
		when(client.getFollower()).thenReturn(npc);
		assertFalse(reader.othersNpc(npc));
	}

	@Test
	public void anNpcInteractingWithAnotherPlayerIsTheirsAndWithUsIsNot()
	{
		when(npc.getInteracting()).thenReturn(other);
		assertTrue(reader.othersNpc(npc));
		when(npc.getInteracting()).thenReturn(local);
		assertFalse(reader.othersNpc(npc));
	}

	@Test
	public void anNpcOnAnotherPlayersBoatIsTheirsAndOnOursOrNobodysIsNot()
	{
		when(npc.getWorldView()).thenReturn(boat);
		when(boatEntity.getOwnerType()).thenReturn(1);
		assertTrue(reader.othersNpc(npc));
		when(boatEntity.getOwnerType()).thenReturn(2);
		assertFalse(reader.othersNpc(npc));
		when(boatEntity.getOwnerType()).thenReturn(0);
		assertFalse(reader.othersNpc(npc));
	}

	@Test
	public void anNpcOnABoatWhoseOwnerCannotBeReadCountsAsAnotherPlayers()
	{
		when(npc.getWorldView()).thenReturn(boat);
		when(boat.getId()).thenReturn(8);
		assertTrue(reader.othersNpc(npc));
	}

	@Test
	public void aPlayerIsNeverAnNpcToSend()
	{
		assertTrue(reader.othersNpc(other));
		assertTrue(reader.othersNpc(local));
	}

	@Test
	public void theOwnCannonIsTheSouthWestTileOfItsArea()
	{
		when(client.getVarpValue(VarPlayerID.DROPCANNON)).thenReturn(4);
		when(client.getVarpValue(VarPlayerID.OWNEDMCANNON)).thenReturn((3200 << 14) | 3201);
		assertEquals(new Tile(3200, 3201, 0, false), reader.ownCannon());
	}

	@Test
	public void noCannonWhenNoneIsSetUp()
	{
		when(client.getVarpValue(VarPlayerID.OWNEDMCANNON)).thenReturn((3200 << 14) | 3201);
		assertNull(reader.ownCannon());
		when(client.getVarpValue(VarPlayerID.DROPCANNON)).thenReturn(4);
		when(client.getVarpValue(VarPlayerID.OWNEDMCANNON)).thenReturn(0);
		assertNull(reader.ownCannon());
	}

	@Test
	public void aDecayedCannonIsNoCannon()
	{
		when(client.getVarpValue(VarPlayerID.DROPCANNON)).thenReturn(4);
		when(client.getVarpValue(VarPlayerID.OWNEDMCANNON)).thenReturn((3200 << 14) | 3201);
		when(client.getVarbitValue(VarbitID.MCANNON_DECAYED)).thenReturn(1);
		assertNull("the build stage stays at 4 after decay", reader.ownCannon());
		when(client.getVarbitValue(VarbitID.MCANNON_DECAYED)).thenReturn(0);
		assertEquals(new Tile(3200, 3201, 0, false), reader.ownCannon());
	}

	@Test
	public void onlyItemsWithNoOwnerOrOurOwnAreNotAnotherPlayers()
	{
		TileItem item = mock(TileItem.class);
		when(item.getOwnership()).thenReturn(0);
		assertFalse("no owner", reader.othersItem(item));
		when(item.getOwnership()).thenReturn(1);
		assertFalse("our own", reader.othersItem(item));
		when(item.getOwnership()).thenReturn(2);
		assertTrue("another player's", reader.othersItem(item));
		when(item.getOwnership()).thenReturn(3);
		assertTrue("a group's", reader.othersItem(item));
		when(item.getOwnership()).thenReturn(4);
		assertTrue("an owner the client adds later", reader.othersItem(item));
	}

	private static final Tile HERE = new Tile(3222, 3218, 0, false);

	private GameObject object(WorldView view)
	{
		int viewId = view.getId();
		GameObject o = mock(GameObject.class);
		when(o.getWorldView()).thenReturn(view);
		when(o.getLocalLocation()).thenReturn(new LocalPoint(6400, 6400, viewId));
		when(o.getWorldLocation()).thenReturn(new WorldPoint(3222, 3218, 0));
		return o;
	}

	@Test
	public void anObjectInTheTopLevelWorldCarriesNoWorldView()
	{
		ScenePoint at = reader.objectPoint(object(top));
		assertEquals(new ScenePoint(HERE, ActorRef.TOP_LEVEL), at);
		assertTrue(at.isTopLevel());
	}

	@Test
	public void anObjectOnOurOwnBoatOrNobodysCarriesTheBoatsView()
	{
		when(boatEntity.getOwnerType()).thenReturn(2);
		assertEquals(new ScenePoint(HERE, 7), reader.objectPoint(object(boat)));
		when(boatEntity.getOwnerType()).thenReturn(0);
		assertEquals(new ScenePoint(HERE, 7), reader.objectPoint(object(boat)));
	}

	@Test
	public void anObjectOnAnotherPlayersBoatIsNotPlaced()
	{
		when(boatEntity.getOwnerType()).thenReturn(1);
		assertNull(reader.objectPoint(object(boat)));
	}

	@Test
	public void anObjectOnABoatWhoseOwnerCannotBeReadIsNotPlaced()
	{
		when(boatEntity.getOwnerType()).thenReturn(2);
		when(boat.getId()).thenReturn(8);
		assertNull(reader.objectPoint(object(boat)));
	}

	private net.runelite.api.Tile ground(WorldView view, boolean layer)
	{
		int viewId = view.getId();
		net.runelite.api.Tile t = mock(net.runelite.api.Tile.class);
		when(t.getLocalLocation()).thenReturn(new LocalPoint(6400, 6400, viewId));
		when(t.getWorldLocation()).thenReturn(new WorldPoint(3222, 3218, 0));
		if (layer)
		{
			ItemLayer items = mock(ItemLayer.class);
			when(items.getWorldView()).thenReturn(view);
			when(t.getItemLayer()).thenReturn(items);
		}
		else
		{
			when(client.getWorldView(viewId)).thenReturn(view);
		}
		return t;
	}

	@Test
	public void aGroundItemInTheTopLevelWorldCarriesNoWorldView()
	{
		assertEquals(new ScenePoint(HERE, ActorRef.TOP_LEVEL), reader.groundPoint(ground(top, true)));
		assertEquals(new ScenePoint(HERE, ActorRef.TOP_LEVEL), reader.groundPoint(ground(top, false)));
	}

	@Test
	public void aGroundItemOnOurOwnBoatCarriesTheBoatsView()
	{
		when(boatEntity.getOwnerType()).thenReturn(2);
		assertEquals("from the item layer", new ScenePoint(HERE, 7), reader.groundPoint(ground(boat, true)));
		assertEquals("from the tile's local point", new ScenePoint(HERE, 7), reader.groundPoint(ground(boat, false)));
	}

	@Test
	public void aGroundItemOnAnotherPlayersBoatIsNotPlaced()
	{
		when(boatEntity.getOwnerType()).thenReturn(1);
		assertNull(reader.groundPoint(ground(boat, true)));
		assertNull(reader.groundPoint(ground(boat, false)));
	}

	@Test
	public void aGroundItemOnABoatWhoseOwnerCannotBeReadIsNotPlaced()
	{
		when(boatEntity.getOwnerType()).thenReturn(2);
		when(boat.getId()).thenReturn(8);
		assertNull(reader.groundPoint(ground(boat, true)));
		assertNull(reader.groundPoint(ground(boat, false)));
	}

	@Test
	public void aGroundItemWhoseWorldViewIsUnknownIsNotPlaced()
	{
		net.runelite.api.Tile t = ground(boat, false);
		when(client.getWorldView(7)).thenReturn(null);
		assertNull(reader.groundPoint(t));
	}

	private Widget text(int id, String text)
	{
		Widget w = mock(Widget.class);
		when(w.getId()).thenReturn(id);
		when(w.getText()).thenReturn(text);
		when(w.getItemId()).thenReturn(-1);
		return w;
	}

	private Widget item(int id, int item, int qty, int opacity)
	{
		Widget w = mock(Widget.class);
		when(w.getId()).thenReturn(id);
		when(w.getText()).thenReturn("");
		when(w.getItemId()).thenReturn(item);
		when(w.getItemQuantity()).thenReturn(qty);
		when(w.getOpacity()).thenReturn(opacity);
		return w;
	}

	@Test
	public void anAdventureLogTitledWithTheLocalPlayersNameIsTheirOwn()
	{
		Widget title = text(1, "<col=ff981f>The Exploits of zezima</col>");
		when(client.getWidget(InterfaceID.MenuNew.TITLE)).thenReturn(title);
		assertEquals(Boolean.TRUE, reader.adventureLogIsOwn());
	}

	@Test
	public void anAdventureLogTitledWithAnyoneElseIsNot()
	{
		Widget title = text(1, "The Exploits of Zezima Two");
		when(client.getWidget(InterfaceID.MenuNew.TITLE)).thenReturn(title);
		assertEquals(Boolean.FALSE, reader.adventureLogIsOwn());
	}

	@Test
	public void theOlderMenuCarriesTheTitleInAChild()
	{
		Widget layer = text(2, "");
		Widget[] children = {text(3, "Close"), text(4, "The Exploits of Lynx Titan")};
		when(layer.getChildren()).thenReturn(children);
		when(client.getWidget(InterfaceID.Menu.LJ_LAYER2)).thenReturn(layer);
		assertEquals(Boolean.FALSE, reader.adventureLogIsOwn());
		when(local.getName()).thenReturn("Lynx Titan");
		assertEquals("a non-breaking space matches a space", Boolean.TRUE, reader.adventureLogIsOwn());
	}

	@Test
	public void anAdventureLogWhoseOwnerCannotBeReadIsNotOurs()
	{
		Widget title = text(1, "<col=ff981f>The Exploits of</col>");
		when(client.getWidget(InterfaceID.MenuNew.TITLE)).thenReturn(title);
		assertEquals("the title's words with no name", Boolean.FALSE, reader.adventureLogIsOwn());
		when(title.getText()).thenReturn("The Exploits of <img=2> ");
		assertEquals("a name that is only markup", Boolean.FALSE, reader.adventureLogIsOwn());

		Widget split = text(1, "");
		Widget[] parts = {text(3, "The Exploits of"), text(4, "Zezima")};
		when(split.getChildren()).thenReturn(parts);
		when(client.getWidget(InterfaceID.MenuNew.TITLE)).thenReturn(split);
		assertEquals("a name in a component of its own is not read as the owner", Boolean.FALSE,
			reader.adventureLogIsOwn());
	}

	@Test
	public void anUnreadableTitleAnywhereMakesTheLogAnotherPlayersEvenBesideOurName()
	{
		Widget ours = text(1, "The Exploits of Zezima");
		when(client.getWidget(InterfaceID.MenuNew.TITLE)).thenReturn(ours);
		Widget layer = text(2, "");
		Widget[] children = {text(3, "The Exploits of Zezima"), text(4, "Teleport options")};
		when(layer.getChildren()).thenReturn(children);
		when(client.getWidget(InterfaceID.Menu.LJ_LAYER2)).thenReturn(layer);
		assertEquals("our name in both menus", Boolean.TRUE, reader.adventureLogIsOwn());

		Widget[] withUnreadableChild = {text(3, "The Exploits of Zezima"), text(4, "The Exploits of")};
		when(layer.getChildren()).thenReturn(withUnreadableChild);
		assertEquals("an unreadable child beside our name", Boolean.FALSE, reader.adventureLogIsOwn());

		when(layer.getChildren()).thenReturn(children);
		when(ours.getText()).thenReturn("The Exploits of");
		assertEquals("an unreadable title in the other menu", Boolean.FALSE, reader.adventureLogIsOwn());

		when(ours.getText()).thenReturn("The Exploits of Zezima");
		when(layer.getText()).thenReturn("The Exploits of <img=2>");
		assertEquals("an unreadable container above our name", Boolean.FALSE, reader.adventureLogIsOwn());

		when(layer.getText()).thenReturn("");
		Widget[] withAnotherName = {text(3, "The Exploits of Zezima"), text(4, "The Exploits of Lynx Titan")};
		when(layer.getChildren()).thenReturn(withAnotherName);
		assertEquals("another name beside ours", Boolean.FALSE, reader.adventureLogIsOwn());
	}

	@Test
	public void aMenuWithNoAdventureLogTitleSaysNothing()
	{
		Widget title = text(1, "Teleport options");
		when(client.getWidget(InterfaceID.MenuNew.TITLE)).thenReturn(title);
		assertNull(reader.adventureLogIsOwn());
	}

	@Test
	public void whenTheLocalNameIsUnknownAnAdventureLogIsNotOurs()
	{
		when(client.getLocalPlayer()).thenReturn(null);
		Widget title = text(1, "The Exploits of Zezima");
		when(client.getWidget(InterfaceID.MenuNew.TITLE)).thenReturn(title);
		assertEquals(Boolean.FALSE, reader.adventureLogIsOwn());
	}

	@Test
	public void theCollectionLogListsOnlyTheItemsDrawnAsObtained()
	{
		Widget items = mock(Widget.class);
		Widget[] children = {item(10, 11286, 1, 0), item(11, 11920, 0, 150), item(12, 13233, 3, 0)};
		when(items.getChildren()).thenReturn(children);
		Widget header = mock(Widget.class);
		Widget title = text(20, "Vorkath");
		when(header.getChild(0)).thenReturn(title);
		when(client.getWidget(InterfaceID.Collection.ITEMS_CONTENTS)).thenReturn(items);
		when(client.getWidget(InterfaceID.Collection.HEADER_TEXT)).thenReturn(header);

		CollectionPage page = reader.collectionLog();
		assertEquals("Vorkath", page.getPage());
		assertEquals(2, page.getObtained().size());
		assertEquals("[11286, 1]", Arrays.toString(page.getObtained().get(0)));
		assertEquals("[13233, 3]", Arrays.toString(page.getObtained().get(1)));
	}

	@Test
	public void aHiddenOrMissingCollectionLogIsNotRead()
	{
		assertNull(reader.collectionLog());
		Widget items = mock(Widget.class);
		when(items.isHidden()).thenReturn(true);
		when(client.getWidget(InterfaceID.Collection.ITEMS_CONTENTS)).thenReturn(items);
		assertNull(reader.collectionLog());
	}

	@Test
	public void aScreenReadsVisibleComponentsAndTheChildrenTheyCreate()
	{
		Widget root = text(383 << 16, "Grand Exchange");
		Widget hidden = text((383 << 16) | 1, "secret");
		when(hidden.isHidden()).thenReturn(true);
		Widget list = text((383 << 16) | 2, "");
		Widget hiddenChild = text((383 << 16) | 2, "Bob Smith");
		when(hiddenChild.isHidden()).thenReturn(true);
		Widget[] created = {item((383 << 16) | 2, 4151, 1, 0), text((383 << 16) | 2, ""), hiddenChild, null,
			text((383 << 16) | 2, "Bought")};
		when(list.getDynamicChildren()).thenReturn(created);
		when(client.getWidget(383, 0)).thenReturn(root);
		when(client.getWidget(383, 1)).thenReturn(hidden);
		when(client.getWidget(383, 2)).thenReturn(list);

		List<ScreenRow> rows = reader.screen(383);
		assertEquals("a hidden created child is skipped like a hidden component", Arrays.asList(
			new ScreenRow(25100288, "Grand Exchange", null, null, null),
			new ScreenRow(25100290, null, 4151, 1, 0),
			new ScreenRow(25100290, "Bought", null, null, 4)), rows);
	}

	@Test
	public void aClosedScreenIsNotRead()
	{
		assertNull(reader.screen(383));
	}
}
