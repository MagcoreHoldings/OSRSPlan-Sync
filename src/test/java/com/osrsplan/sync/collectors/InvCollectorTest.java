package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.gameval.InventoryID;
import org.junit.Test;

public class InvCollectorTest
{
	private final Harness h = new Harness().with(InvCollector::new).login();
	private final InvCollector inv = h.get(InvCollector.class);

	private static Item[] items(int... idQty)
	{
		Item[] out = new Item[idQty.length / 2];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = new Item(idQty[2 * i], idQty[2 * i + 1]);
		}
		return out;
	}

	/** Each inv event as "c:" container, "full:" when full, then its rows. */
	private List<String> sent()
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : h.events("inv"))
		{
			out.add(e.get("c") + ":" + (e.has("full") ? "full:" : "") + e.get("ch"));
		}
		return out;
	}

	@Test
	public void theFirstReadIsFullWithEverySlotThenOnlyChangedSlots()
	{
		inv.changed(InventoryID.INV, items(995, 100, -1, 0, 385, 3));
		h.tick();
		inv.changed(InventoryID.INV, items(995, 150, -1, 0, 385, 3));
		h.tick();
		assertEquals(Harness.list(
			"93:full:[[0,995,100],[1,-1,0],[2,385,3]]",
			"93:[[0,995,150]]"), sent());
	}

	@Test
	public void theRowMatchesTheProtocol()
	{
		inv.changed(InventoryID.WORN, items(4151, 1));
		h.tick();
		JsonObject first = Harness.wire(h.events("inv").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "c", "ch", "full"), Harness.fields(first));
		assertTrue(first.get("full").getAsBoolean());
		inv.changed(InventoryID.WORN, items(-1, 0));
		h.tick();
		List<JsonObject> all = h.events("inv");
		JsonObject second = Harness.wire(all.get(all.size() - 1));
		assertEquals("full is absent after the first read", Harness.sorted("k", "t", "tk", "c", "ch"), Harness.fields(second));
	}

	@Test
	public void anEmptiedSlotIsMinusOneAndZeroAlsoWhenTheContainerShrinks()
	{
		inv.changed(InventoryID.BANK, items(995, 1000, 4151, 1, 11802, 1));
		h.tick();
		inv.changed(InventoryID.BANK, items(995, 1000, -1, 0));
		h.tick();
		assertEquals("[[1,-1,0],[2,-1,0]]", h.events("inv").get(1).get("ch").toString());
	}

	@Test
	public void severalChangesInOneTickAreOneEventWithTheNetChange()
	{
		inv.changed(InventoryID.INV, items(995, 100, -1, 0));
		h.tick();
		inv.changed(InventoryID.INV, items(995, 90, 1, 1));
		inv.changed(InventoryID.INV, items(995, 80, -1, 0));
		inv.changed(InventoryID.WORN, items(4151, 1));
		h.tick();
		assertEquals(Harness.list(
			"93:full:[[0,995,100],[1,-1,0]]",
			"93:[[0,995,80]]",
			"94:full:[[0,4151,1]]"), sent());
	}

	@Test
	public void aChangeBackToTheLastSentStateSendsNothing()
	{
		inv.changed(InventoryID.INV, items(995, 100));
		h.tick();
		inv.changed(InventoryID.INV, items(995, 90));
		inv.changed(InventoryID.INV, items(995, 100));
		h.tick();
		assertEquals(1, sent().size());
	}

	@Test
	public void theEventKeepsTheTickOfItsFirstChange()
	{
		inv.changed(InventoryID.INV, items(995, 100));
		int tick = h.game.tick;
		h.tick();
		assertEquals(tick, h.events("inv").get(0).get("tk").getAsInt());
	}

	@Test
	public void aChangeOnALaterTickBeforeTheTickRanSendsTheEarlierOneFirst()
	{
		inv.changed(InventoryID.INV, items(995, 100));
		h.game.tick++;
		inv.changed(InventoryID.INV, items(995, 90));
		h.tick();
		assertEquals(Harness.list("93:full:[[0,995,100]]", "93:[[0,995,90]]"), sent());
	}

	@Test
	public void stateIsResetAtLoginAndHopSoTheNextReadIsFullAgain()
	{
		inv.changed(InventoryID.INV, items(995, 100));
		h.tick();
		h.hop(330);
		inv.changed(InventoryID.INV, items(995, 100));
		h.tick();
		h.logout();
		h.game.accountHash = 8402115936220170631L;
		h.game.loggedIn = true;
		h.login();
		inv.changed(InventoryID.INV, items(995, 100));
		h.tick();
		assertEquals(Harness.list("93:full:[[0,995,100]]", "93:full:[[0,995,100]]", "93:full:[[0,995,100]]"), sent());
	}

	@Test
	public void heldChangesGoToTheBatchClosedAtLogout()
	{
		inv.changed(InventoryID.INV, items(995, 100));
		h.logout();
		assertEquals(1, h.closed.size());
		assertEquals("inv", h.closed.get(0).getEvents().get(0).get("k").getAsString());
	}

	@Test
	public void theOtherSideOfATradeIsNeverRead()
	{
		inv.changed(32858, items(995, 1_000_000));
		inv.changed(90, items(4151, 1));
		h.tick();
		assertEquals("32858 is the partner's offer, 90 the player's own", Harness.list("90:full:[[0,4151,1]]"),
			sent());
	}

	@Test
	public void changesBeforeTheAccountIsKnownAreHeldAndSentOnceItIs()
	{
		h.game.accountHash = -1;
		h.session.onIdentityChanged();
		int first = h.game.tick;
		inv.changed(InventoryID.INV, items(995, 100));
		inv.flush();
		h.tick();
		inv.changed(InventoryID.INV, items(995, 250));
		inv.changed(InventoryID.WORN, items(1127, 1));
		h.tick();
		assertTrue(h.events("inv").isEmpty());

		h.game.accountHash = 8402115936220170631L;
		h.tick();
		assertEquals("one net change per container", Harness.list("93:full:[[0,995,250]]", "94:full:[[0,1127,1]]"),
			sent());
		assertEquals("with the tick of its first change", first, h.events("inv").get(0).get("tk").getAsInt());
	}

	@Test
	public void changesHeldDuringAHopSurviveIt()
	{
		h.session.onGameState(GameState.HOPPING);
		h.game.accountHash = -1;
		h.session.onIdentityChanged();
		inv.changed(InventoryID.INV, items(995, 100));
		h.game.world = 330;
		h.session.onGameState(GameState.LOGGED_IN);
		h.tick();
		assertTrue(h.events("inv").isEmpty());

		h.game.accountHash = 8402115936220170631L;
		h.tick();
		assertEquals(Harness.list("93:full:[[0,995,100]]"), sent());
	}

	@Test
	public void changesHeldWhileTheGameLoadsSurviveTheLogin()
	{
		h.logout();
		inv.changed(InventoryID.INV, items(995, 100));
		h.game.loggedIn = true;
		h.login();
		h.tick();
		assertTrue(h.events("inv").isEmpty());

		h.game.accountHash = 8402115936220170631L;
		h.tick();
		assertEquals(Harness.list("93:full:[[0,995,100]]"), sent());
	}
}
