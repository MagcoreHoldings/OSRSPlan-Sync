package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ClientGameReader;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.NpcUtilModel;
import com.osrsplan.sync.event.Tile;
import net.runelite.api.Client;
import net.runelite.api.Hitsplat;
import net.runelite.api.HitsplatID;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ActorDeath;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.game.NpcUtil;
import org.junit.Before;
import org.junit.Test;

/** The {@code @Subscribe} handlers, fed RuneLite's own events over a mocked client. */
public class EventHandlersTest
{
	private final Client client = mock(Client.class);
	private final NpcUtil npcUtil = NpcUtilModel.npcUtil();
	private final Player local = mock(Player.class);
	private final Player other = mock(Player.class);
	private final NPC npc = mock(NPC.class);
	private final WorldView top = mock(WorldView.class);

	private final Harness h = new Harness().with(ActCollector::new, AnimCollector::new, InvCollector::new,
		CombatCollector::new, FightCollector::new).login();

	@Before
	public void setUp()
	{
		h.game.actors = new ClientGameReader(client, npcUtil);
		when(client.getLocalPlayer()).thenReturn(local);
		when(client.getWorldView(anyInt())).thenReturn(top);
		when(top.isTopLevel()).thenReturn(true);
		when(local.getAnimation()).thenReturn(829);
		when(npc.getId()).thenReturn(3029);
		when(npc.getIndex()).thenReturn(41);
		when(npc.getWorldView()).thenReturn(top);
		when(npc.getLocalLocation()).thenReturn(new LocalPoint(6656, 6400, WorldView.TOPLEVEL));
		when(npc.getWorldLocation()).thenReturn(new WorldPoint(3224, 3218, 0));
		when(npc.getHealthRatio()).thenReturn(-1);
		NPCComposition goblin = mock(NPCComposition.class);
		when(goblin.getActions()).thenReturn(new String[]{null, "Attack", null, null, null});
		when(npc.getTransformedComposition()).thenReturn(goblin);
	}

	private CombatCollector combat()
	{
		return h.get(CombatCollector.class);
	}

	private static Hitsplat hitsplat(int amount, boolean mine)
	{
		Hitsplat s = mock(Hitsplat.class);
		when(s.getAmount()).thenReturn(amount);
		when(s.isMine()).thenReturn(mine);
		when(s.getHitsplatType()).thenReturn(mine ? HitsplatID.DAMAGE_ME : HitsplatID.DAMAGE_OTHER);
		return s;
	}

	private void hit(net.runelite.api.Actor on, int amount, boolean mine)
	{
		HitsplatApplied e = new HitsplatApplied();
		e.setActor(on);
		e.setHitsplat(hitsplat(amount, mine));
		h.get(CombatCollector.class).onHitsplatApplied(e);
		h.get(FightCollector.class).onHitsplatApplied(e);
	}

	@Test
	public void aMenuClickOnAnotherPlayerBlanksTheTarget()
	{
		MenuEntry trade = mock(MenuEntry.class);
		when(trade.getOption()).thenReturn("Trade with");
		when(trade.getTarget()).thenReturn("<col=ffffff>Bob Smith");
		when(trade.getType()).thenReturn(MenuAction.PLAYER_FOURTH_OPTION);
		when(trade.getIdentifier()).thenReturn(517);
		when(trade.getItemId()).thenReturn(-1);
		when(trade.getActor()).thenReturn(other);
		h.get(ActCollector.class).onMenuOptionClicked(new MenuOptionClicked(trade));

		MenuEntry lookup = mock(MenuEntry.class);
		when(lookup.getOption()).thenReturn("Lookup");
		when(lookup.getTarget()).thenReturn("<col=ffffff>Stranger Name");
		when(lookup.getType()).thenReturn(MenuAction.RUNELITE);
		when(lookup.getItemId()).thenReturn(-1);
		h.get(ActCollector.class).onMenuOptionClicked(new MenuOptionClicked(lookup));

		for (JsonObject e : h.events("act"))
		{
			assertEquals(e.toString(), "", e.get("tgt").getAsString());
		}
		assertFalse(h.events("act").get(0).has("id"));
		assertFalse(h.events().toString().contains("Bob"));
		assertFalse(h.events().toString().contains("Stranger"));
		verify(trade, never()).getTarget();
		verify(lookup, never()).getTarget();
	}

	@Test
	public void onlyTheLocalPlayersAnimationIsSent()
	{
		AnimationChanged e = new AnimationChanged();
		e.setActor(other);
		h.get(AnimCollector.class).onAnimationChanged(e);
		e.setActor(local);
		h.get(AnimCollector.class).onAnimationChanged(e);
		assertEquals(1, h.events("anim").size());
		assertEquals(829, h.events("anim").get(0).get("id").getAsInt());
	}

	@Test
	public void hitsOnAnotherPlayerOrByOthersAreNotSent()
	{
		hit(other, 20, true);
		hit(npc, 9, false);
		h.tick();
		assertTrue(h.events().toString(), h.events("hit").isEmpty());
		assertTrue(h.events("fight").isEmpty());
		hit(npc, 7, true);
		assertEquals(1, h.events("hit").size());
	}

	@Test
	public void aSpawnAtTheSameIndexClearsTheKillCount()
	{
		hit(npc, 7, true);
		combat().onNpcSpawned(new NpcSpawned(npc));
		when(npc.isDead()).thenReturn(true);
		combat().onActorDeath(new ActorDeath(npc));
		assertTrue(h.events("kill").isEmpty());
	}

	@Test
	public void anNpcRuneLiteCountsAsDyingIsAKillAtItsDeathAndNotAgainAtItsDespawn()
	{
		hit(npc, 7, true);
		when(npc.isDead()).thenReturn(true);
		combat().onActorDeath(new ActorDeath(npc));
		assertEquals(1, h.events("kill").size());
		combat().onNpcDespawned(new NpcDespawned(npc));
		assertEquals(1, h.events("kill").size());
	}

	@Test
	public void aRockslugRuneLiteNeverCountsAsDyingIsAKillAtItsDespawn()
	{
		when(npc.getId()).thenReturn(NpcUtilModel.ROCKSLUG);
		hit(npc, 7, true);
		when(npc.isDead()).thenReturn(true);
		combat().onActorDeath(new ActorDeath(npc));
		assertTrue("RuneLite does not count it as dying", h.events("kill").isEmpty());
		combat().onNpcDespawned(new NpcDespawned(npc));
		assertEquals(1, h.events("kill").size());
		assertEquals(NpcUtilModel.ROCKSLUG, h.events("kill").get(0).get("id").getAsInt());
		assertEquals("[3224,3218,0]", h.events("kill").get(0).get("tile").toString());
	}

	@Test
	public void aChompyBirdWithItsHealthBarAtZeroIsAKillAtItsDespawn()
	{
		when(npc.getId()).thenReturn(NpcUtilModel.CHOMPY_BIRD);
		hit(npc, 7, true);
		combat().onActorDeath(new ActorDeath(npc));
		when(npc.getHealthRatio()).thenReturn(0);
		combat().onNpcDespawned(new NpcDespawned(npc));
		assertEquals(1, h.events("kill").size());
	}

	@Test
	public void noKillForAnNpcThatLeavesAlive()
	{
		when(npc.getId()).thenReturn(NpcUtilModel.ROCKSLUG);
		hit(npc, 7, true);
		combat().onActorDeath(new ActorDeath(npc));
		combat().onNpcDespawned(new NpcDespawned(npc));
		assertTrue("not dead at the despawn", h.events("kill").isEmpty());

		hit(npc, 7, true);
		when(npc.isDead()).thenReturn(true);
		combat().onNpcDespawned(new NpcDespawned(npc));
		assertTrue("no ActorDeath first", h.events("kill").isEmpty());
	}

	@Test
	public void aNewSpawnAtTheSameIndexDropsTheMarkFromADeath()
	{
		when(npc.getId()).thenReturn(NpcUtilModel.ROCKSLUG);
		hit(npc, 7, true);
		when(npc.isDead()).thenReturn(true);
		combat().onActorDeath(new ActorDeath(npc));
		combat().onNpcSpawned(new NpcSpawned(npc));
		combat().onNpcDespawned(new NpcDespawned(npc));
		assertTrue(h.events("kill").isEmpty());
	}

	@Test
	public void anNpcTargetingThePlayerIsLearntFromTheEvent()
	{
		h.game.npc(41, 3029, -1, -1, new Tile(3224, 3218, 0, false), true);
		FightCollector fight = h.get(FightCollector.class);
		fight.onInteractingChanged(new InteractingChanged(npc, other));
		fight.onInteractingChanged(new InteractingChanged(other, local));
		h.tick();
		assertTrue(h.events("fight").isEmpty());
		fight.onInteractingChanged(new InteractingChanged(npc, local));
		h.tick();
		assertEquals(1, h.events("fight").size());
	}

	@Test
	public void theTradePartnersOfferIsNeverRead()
	{
		ItemContainer partner = mock(ItemContainer.class);
		ItemContainer mine = mock(ItemContainer.class);
		when(mine.getItems()).thenReturn(new Item[]{new Item(4151, 1)});
		InvCollector inv = h.get(InvCollector.class);
		inv.onItemContainerChanged(new ItemContainerChanged(32858, partner));
		inv.onItemContainerChanged(new ItemContainerChanged(90, mine));
		h.tick();
		assertEquals(1, h.events("inv").size());
		assertEquals(90, h.events("inv").get(0).get("c").getAsInt());
		org.mockito.Mockito.verifyNoInteractions(partner);
	}
}
