package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.GameState;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.events.GrandExchangeOfferChanged;
import org.junit.Test;

public class GeCollectorTest
{
	private final Harness h = new Harness().with(GeCollector::new);
	private final GeCollector ge = h.get(GeCollector.class);

	private static GrandExchangeOffer offer(int item, long price, int total, int sold, long spent,
		GrandExchangeOfferState state)
	{
		return new GrandExchangeOffer()
		{
			@Override
			public int getQuantitySold()
			{
				return sold;
			}

			@Override
			public int getItemId()
			{
				return item;
			}

			@Override
			public int getTotalQuantity()
			{
				return total;
			}

			@Override
			public long getPrice()
			{
				return price;
			}

			@Override
			public long getSpent()
			{
				return spent;
			}

			@Override
			public GrandExchangeOfferState getState()
			{
				return state;
			}
		};
	}

	private void fire(int slot, GrandExchangeOffer o)
	{
		GrandExchangeOfferChanged e = new GrandExchangeOfferChanged();
		e.setSlot(slot);
		e.setOffer(o);
		ge.onGrandExchangeOfferChanged(e);
	}

	private List<String> sent()
	{
		List<String> out = new ArrayList<>();
		for (JsonObject e : h.events("ge"))
		{
			out.add(e.get("slot") + ":" + e.get("state").getAsString());
		}
		return out;
	}

	@Test
	public void anOfferCarriesEveryFieldOfTheRow()
	{
		h.login();
		fire(3, offer(4151, 1_500_000L, 10, 4, 6_000_000L, GrandExchangeOfferState.BUYING));
		JsonObject e = Harness.wire(h.events("ge").get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "slot", "item", "price", "qty", "filled", "spent", "state"),
			Harness.fields(e));
		assertEquals(3, e.get("slot").getAsInt());
		assertEquals(4151, e.get("item").getAsInt());
		assertEquals(1_500_000L, e.get("price").getAsLong());
		assertEquals(10, e.get("qty").getAsInt());
		assertEquals(4, e.get("filled").getAsInt());
		assertEquals(6_000_000L, e.get("spent").getAsLong());
		assertEquals("BUYING", e.get("state").getAsString());
	}

	@Test
	public void offersArrivingBeforeTheAccountIsKnownAreSentOnTheFirstTickWithIt()
	{
		h.game.accountHash = -1;
		h.game.loggedIn = false;
		h.session.onGameState(GameState.LOGGING_IN);
		fire(0, offer(4151, 1L, 1, 0, 0L, GrandExchangeOfferState.SELLING));
		fire(1, offer(995, 1L, 1, 1, 1L, GrandExchangeOfferState.BOUGHT));
		long heldTime = h.now;
		assertTrue(h.events("ge").isEmpty());

		h.game.accountHash = 8402115936220170631L;
		h.game.loggedIn = true;
		h.login();
		h.tick();
		assertEquals(Harness.list("0:SELLING", "1:BOUGHT"), sent());
		assertEquals("the offer keeps its own time", heldTime, h.events("ge").get(0).get("t").getAsLong());
	}

	@Test
	public void heldOffersGoOutBeforeANewOneThatArrivesFirst()
	{
		h.game.accountHash = -1;
		h.game.loggedIn = false;
		h.session.onGameState(GameState.LOGGING_IN);
		fire(0, offer(4151, 1L, 1, 0, 0L, GrandExchangeOfferState.SELLING));
		h.game.accountHash = 8402115936220170631L;
		h.game.loggedIn = true;
		h.login();
		fire(1, offer(995, 1L, 1, 1, 1L, GrandExchangeOfferState.BOUGHT));
		assertEquals("in the order they happened, before any tick", Harness.list("0:SELLING", "1:BOUGHT"), sent());
	}

	@Test
	public void theClientsOwnEmptyingWhileNotLoggedInIsNotSent()
	{
		h.login();
		fire(0, offer(4151, 1L, 1, 1, 1L, GrandExchangeOfferState.SOLD));
		h.game.loggedIn = false;
		fire(0, offer(0, 0L, 0, 0, 0L, GrandExchangeOfferState.EMPTY));
		h.game.loggedIn = true;
		fire(1, offer(0, 0L, 0, 0, 0L, GrandExchangeOfferState.EMPTY));
		assertEquals("a collected offer while logged in is sent", Harness.list("0:SOLD", "1:EMPTY"), sent());
	}

	@Test
	public void heldOffersAreDroppedAtLogout()
	{
		h.login();
		h.game.accountHash = -1;
		h.session.onIdentityChanged();
		fire(0, offer(4151, 1L, 1, 0, 0L, GrandExchangeOfferState.SELLING));
		h.logout();
		h.game.accountHash = 8402115936220170631L;
		h.game.loggedIn = true;
		h.login();
		h.tick();
		assertTrue(h.events("ge").isEmpty());
	}
}
