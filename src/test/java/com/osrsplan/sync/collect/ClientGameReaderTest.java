package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.osrsplan.sync.event.Tile;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Ignore;
import net.runelite.api.NPC;
import net.runelite.api.NameableContainer;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetModelType;
import net.runelite.client.game.NpcUtil;
import org.junit.Before;
import org.junit.Test;

/** Tile conversion, and the reads that keep other players out, on a mocked client. */
public class ClientGameReaderTest
{
	private final Client client = mock(Client.class);
	private final NpcUtil npcUtil = mock(NpcUtil.class);
	private final Player local = mock(Player.class);
	private final Player other = mock(Player.class);
	private final NPC npc = mock(NPC.class);
	private final WorldView top = mock(WorldView.class);
	private final WorldView boat = mock(WorldView.class);
	private static final WorldPoint TEMPLATE = new WorldPoint(2272, 4054, 0);
	private static final WorldPoint REAL = new WorldPoint(9000, 9000, 1);

	private final ClientGameReader reader = new ClientGameReader(client, npcUtil);

	@Before
	public void setUp()
	{
		when(client.getLocalPlayer()).thenReturn(local);
		when(client.getTopLevelWorldView()).thenReturn(top);
		when(client.getWorldView(anyInt())).thenReturn(top);
		when(top.isTopLevel()).thenReturn(true);
		when(top.getId()).thenReturn(WorldView.TOPLEVEL);
		when(boat.isTopLevel()).thenReturn(false);
		when(boat.getId()).thenReturn(7);
		when(local.getAnimation()).thenReturn(829);
		when(local.getLocalLocation()).thenReturn(new LocalPoint(6400, 6400, WorldView.TOPLEVEL));
		when(local.getWorldLocation()).thenReturn(new WorldPoint(3222, 3218, 0));
		when(npc.getId()).thenReturn(3029);
		when(npc.getIndex()).thenReturn(41);
		when(npc.getName()).thenReturn("Goblin");
		when(npc.getCombatLevel()).thenReturn(2);
		when(npc.getAnimation()).thenReturn(-1);
		when(npc.getWorldView()).thenReturn(top);
		when(npc.getLocalLocation()).thenReturn(new LocalPoint(6656, 6400, WorldView.TOPLEVEL));
		when(npc.getWorldLocation()).thenReturn(new WorldPoint(3224, 3218, 0));
	}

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

	@Test
	public void anotherPlayerIsJustAPlayerAndNothingIsReadFromThem()
	{
		ActorRef ref = reader.actor(other);
		assertTrue(ref.isPlayer());
		assertFalse(ref.isSelf());
		assertNull(ref.getName());
		assertEquals(-1, ref.getId());
		assertEquals(-1, ref.getIdx());
		assertEquals(-1, ref.getAnim());
		verifyNoInteractions(other);
	}

	@Test
	public void theLocalPlayerIsSelf()
	{
		ActorRef ref = reader.actor(local);
		assertTrue(ref.isSelf());
		assertFalse(ref.isPlayer());
		assertEquals(829, ref.getAnim());
		assertNull(reader.actor(null));
	}

	@Test
	public void anNpcCarriesItsFieldsAndWorldView()
	{
		ActorRef ref = reader.actor(npc);
		assertTrue(ref.isNpc());
		assertEquals(3029, ref.getId());
		assertEquals(41, ref.getIdx());
		assertEquals("Goblin", ref.getName());
		assertEquals(2, ref.getLevel());
		assertEquals(ActorRef.TOP_LEVEL, ref.getView());

		when(npc.getWorldView()).thenReturn(boat);
		assertEquals(7, reader.actor(npc).getView());
	}

	@Test
	public void anotherPlayersTileIsNeverRead()
	{
		assertNull(reader.tile(other));
		verifyNoInteractions(other);
		assertEquals(new Tile(3222, 3218, 0, false), reader.tile(local));
		assertEquals(new Tile(3224, 3218, 0, false), reader.tile(npc));
	}

	@Test
	public void onlyAnNpcCanBeDying()
	{
		when(npcUtil.isDying(npc)).thenReturn(true);
		assertTrue(reader.isDying(npc));
		assertFalse(reader.isDying(other));
		assertFalse(reader.isDying(local));
		assertFalse(reader.isDying(null));
		verifyNoInteractions(other);
	}

	@Test
	public void theLocalTargetIsAnotherPlayerWithNothingOfTheirs()
	{
		when(local.getInteracting()).thenReturn(other);
		assertTrue(reader.localTarget().isPlayer());
		verifyNoInteractions(other);
	}

	@Test
	public void aProjectileFromAnotherPlayerSaysPlayer()
	{
		Projectile p = mock(Projectile.class);
		when(p.getId()).thenReturn(1465);
		when(p.getSourceActor()).thenReturn(other);
		when(p.getTargetActor()).thenReturn(npc);
		when(p.getSourcePoint()).thenReturn(new WorldPoint(3230, 3230, 0));
		when(p.getTargetPoint()).thenReturn(new WorldPoint(3224, 3218, 0));
		@SuppressWarnings("unchecked")
		net.runelite.api.Deque<Projectile> flying = mock(net.runelite.api.Deque.class);
		when(flying.iterator()).thenReturn(Arrays.asList(p).iterator());
		when(client.getProjectiles()).thenReturn(flying);
		List<ProjectileView> all = reader.projectiles();
		assertEquals(1, all.size());
		assertTrue(all.get(0).getSource().isPlayer());
		assertTrue(all.get(0).getTarget().isNpc());
		verifyNoInteractions(other);
	}

	@Test
	public void theIgnoreListIsRead()
	{
		Ignore spammer = mock(Ignore.class);
		@SuppressWarnings("unchecked")
		NameableContainer<Ignore> list = mock(NameableContainer.class);
		when(list.getMembers()).thenReturn(new Ignore[]{spammer});
		when(client.getIgnoreContainer()).thenReturn(list);
		assertEquals(Collections.singletonList(spammer), reader.ignored());
	}

	@Test
	public void aConversationIsReadFromTheChatbox()
	{
		assertNull(reader.dialogue());

		Widget head = mock(Widget.class);
		when(head.getModelType()).thenReturn(WidgetModelType.NPC_CHATHEAD);
		when(head.getModelId()).thenReturn(3010);
		when(client.getWidget(InterfaceID.ChatLeft.HEAD)).thenReturn(head);
		assertEquals(new Dialogue(3010, -1), reader.dialogue());

		when(head.getModelType()).thenReturn(WidgetModelType.NPC_INDEX_CHATHEAD);
		when(head.getModelId()).thenReturn(41);
		assertEquals(new Dialogue(-1, 41), reader.dialogue());

		when(head.isHidden()).thenReturn(true);
		assertNull("a hidden head is no conversation", reader.dialogue());

		Widget replies = mock(Widget.class);
		when(client.getWidget(InterfaceID.Chatmenu.UNIVERSE)).thenReturn(replies);
		assertEquals(Dialogue.OPEN, reader.dialogue());
	}

	@Test
	public void anNpcIsLookedUpInItsOwnWorldView()
	{
		when(client.getWorldView(anyInt())).thenReturn(null);
		@SuppressWarnings("unchecked")
		net.runelite.api.IndexedObjectSet<NPC> npcs = mock(net.runelite.api.IndexedObjectSet.class);
		when(npcs.byIndex(41)).thenReturn(npc);
		doReturnNpcs(top, npcs);
		when(npc.getInteracting()).thenReturn(local);
		NpcView v = reader.npc(ActorRef.TOP_LEVEL, 41);
		assertEquals("the top-level view comes from getTopLevelWorldView", 41, v.getIdx());
		assertEquals(3029, v.getId());
		assertTrue(v.isTargetsLocal());
		assertEquals(Collections.emptyList(), v.getGfx());
	}

	@Test
	public void anNpcRuneLiteNeverCountsAsDyingIsStillDeadByItsOwnState()
	{
		ClientGameReader modelled = new ClientGameReader(client, NpcUtilModel.npcUtil());
		when(npc.getId()).thenReturn(NpcUtilModel.ROCKSLUG);
		when(npc.getHealthRatio()).thenReturn(-1);
		when(npc.isDead()).thenReturn(true);
		assertFalse("RuneLite never counts a rockslug as dying", modelled.isDying(npc));
		assertTrue("dead", modelled.stillDead(npc));

		when(npc.getId()).thenReturn(NpcUtilModel.CHOMPY_BIRD);
		when(npc.isDead()).thenReturn(false);
		when(npc.getHealthRatio()).thenReturn(0);
		assertTrue("a health bar at 0", modelled.stillDead(npc));

		when(npc.getHealthRatio()).thenReturn(5);
		assertFalse("alive", modelled.stillDead(npc));
		when(npc.getHealthRatio()).thenReturn(-1);
		assertFalse("no health bar shown", modelled.stillDead(npc));
	}

	@Test
	public void anNpcRuneLiteCountsAsDyingIsStillDead()
	{
		when(npcUtil.isDying(npc)).thenReturn(true);
		when(npc.getHealthRatio()).thenReturn(-1);
		assertTrue(reader.stillDead(npc));
		assertFalse("only an NPC", reader.stillDead(other));
		assertFalse(reader.stillDead(local));
		assertFalse(reader.stillDead(null));
		verifyNoInteractions(other);
	}

	@Test
	public void otherPlayersInTheTopLevelViewAreCountedButNotTheLocalPlayer()
	{
		Player third = mock(Player.class);
		when(local.getWorldView()).thenReturn(top);
		doReturnViews(top);
		doReturnPlayers(top, local, other, third);
		assertEquals(2, reader.otherPlayers());
		doReturnPlayers(top, local);
		assertEquals("solo", 0, reader.otherPlayers());
		verifyNoInteractions(other, third);
	}

	@Test
	public void aPlayerOnABoatIsCountedFromTheTopLevel()
	{
		when(local.getWorldView()).thenReturn(top);
		doReturnPlayers(top, local);
		doReturnViews(top, boat);
		doReturnPlayers(boat, other);
		assertEquals("a stranger on their own boat", 1, reader.otherPlayers());
		verifyNoInteractions(other);
	}

	@Test
	public void fromThePlayersOwnBoatEveryOtherBoatCountsToo()
	{
		WorldView theirs = mock(WorldView.class);
		Player crew = mock(Player.class);
		when(local.getWorldView()).thenReturn(boat);
		doReturnPlayers(top);
		doReturnViews(top, boat, theirs);
		doReturnPlayers(boat, local, crew);
		doReturnPlayers(theirs, other);
		assertEquals(2, reader.otherPlayers());
		doReturnPlayers(boat, local);
		assertEquals("only the stranger on their own boat", 1, reader.otherPlayers());
		verifyNoInteractions(other, crew);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void doReturnViews(WorldView view, WorldView... inside)
	{
		net.runelite.api.IndexedObjectSet<WorldView> set = mock(net.runelite.api.IndexedObjectSet.class);
		when(set.iterator()).thenAnswer(i -> Arrays.asList(inside).iterator());
		when((net.runelite.api.IndexedObjectSet) view.worldViews()).thenReturn(set);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void doReturnPlayers(WorldView view, Player... players)
	{
		net.runelite.api.IndexedObjectSet<Player> set = mock(net.runelite.api.IndexedObjectSet.class);
		when(set.iterator()).thenAnswer(i -> Arrays.asList(players).iterator());
		when((net.runelite.api.IndexedObjectSet) view.players()).thenReturn(set);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void doReturnNpcs(WorldView view, net.runelite.api.IndexedObjectSet<NPC> npcs)
	{
		when((net.runelite.api.IndexedObjectSet) view.npcs()).thenReturn(npcs);
	}

}
