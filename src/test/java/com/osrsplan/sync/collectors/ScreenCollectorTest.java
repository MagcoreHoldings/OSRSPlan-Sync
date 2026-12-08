package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.AdventureLogGuard;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.event.ScreenRow;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import org.junit.Before;
import org.junit.Test;

public class ScreenCollectorTest
{
	private static final int GE_HISTORY = 383;

	/** The guard runs in the session; the collector under test is driven by hand, after it. */
	private final Harness h = new Harness().with(AdventureLogGuard::new);
	private ScreenCollector screens;
	private AdventureLogGuard guard;

	@Before
	public void setUp()
	{
		guard = h.get(AdventureLogGuard.class);
		screens = new ScreenCollector(h.ctx, guard);
		h.login();
	}

	private void load(int group)
	{
		WidgetLoaded e = new WidgetLoaded();
		e.setGroupId(group);
		guard.onWidgetLoaded(e);
		screens.onWidgetLoaded(e);
	}

	/** A tick for the guard, then for the collector under test, as the plugin orders them. */
	private void tick()
	{
		h.tick();
		screens.onTick();
	}

	private void ticks(int n)
	{
		for (int i = 0; i < n; i++)
		{
			tick();
		}
	}

	private static List<ScreenRow> rows(String text)
	{
		return new ArrayList<>(Arrays.asList(new ScreenRow(25100288, text, null, null),
			new ScreenRow(25100290, null, 4151, 1)));
	}

	@Test
	public void aListedGroupIsReadTwoTicksAfterItLoads()
	{
		h.manifest("{\"version\":1,\"screens\":[383]}");
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		load(GE_HISTORY);
		tick();
		assertTrue(h.game.screenReads.isEmpty());
		tick();
		List<JsonObject> sent = h.events("screen");
		assertEquals(1, sent.size());
		JsonObject e = Harness.wire(sent.get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "group", "w"), Harness.fields(e));
		assertEquals(383, e.get("group").getAsInt());
		assertEquals("[[25100288,\"Bought\",null,null],[25100290,null,4151,1]]", e.get("w").toString());
	}

	@Test
	public void aChangeIsReadAndSentAndNoChangeIsNot()
	{
		h.manifest("{\"version\":1,\"screens\":[383]}");
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		load(GE_HISTORY);
		ticks(4);
		assertEquals(1, h.events("screen").size());
		h.game.screens.put(GE_HISTORY, rows("Sold"));
		tick();
		List<JsonObject> sent = h.events("screen");
		assertEquals(2, sent.size());
		assertEquals("Sold", sent.get(1).getAsJsonArray("w").get(0).getAsJsonArray().get(1).getAsString());
	}

	@Test
	public void aClosedGroupIsNoLongerRead()
	{
		h.manifest("{\"version\":1,\"screens\":[383]}");
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		load(GE_HISTORY);
		ticks(2);
		screens.onWidgetClosed(new WidgetClosed(GE_HISTORY, 0, true));
		int reads = h.game.screenReads.size();
		ticks(3);
		assertEquals(reads, h.game.screenReads.size());
	}

	@Test
	public void aGroupTheManifestDoesNotNameIsNotRead()
	{
		h.manifest("{\"version\":1,\"screens\":[621]}");
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		load(GE_HISTORY);
		ticks(5);
		assertTrue(h.game.screenReads.isEmpty());
		assertTrue(h.events("screen").isEmpty());
	}

	@Test
	public void withNoManifestNothingIsRead()
	{
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		load(GE_HISTORY);
		ticks(5);
		assertTrue(h.game.screenReads.isEmpty());
	}

	@Test
	public void groupsThatListPlayersAreNeverReadEvenWhenListed()
	{
		int[] lists = {429, 432, 162, 163, 7, 94, 707, 727, 693, 701, 726, 335, 336, 334, 499, 364, 772, 977, 894,
			52, 422, 875, 980, 325};
		StringBuilder ids = new StringBuilder();
		for (int g : lists)
		{
			ids.append(ids.length() == 0 ? "" : ",").append(g);
			h.game.screens.put(g, rows("Zezima"));
		}
		h.manifest("{\"version\":1,\"screens\":[" + ids + ",383]}");
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		for (int g : lists)
		{
			load(g);
		}
		load(GE_HISTORY);
		ticks(5);
		assertEquals("only the control is read", Harness.list("383"), reads());
	}

	@Test
	public void theAdventureLogMenusAreNeverReadEvenWhenTheLogIsOurOwn()
	{
		h.manifest("{\"version\":1,\"screens\":[187,947,383]}");
		h.game.adventureLogIsOwn = true;
		h.game.screens.put(187, rows("The Exploits of Zezima"));
		h.game.screens.put(947, rows("The Exploits of Zezima"));
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		load(187);
		load(947);
		load(GE_HISTORY);
		ticks(5);
		assertEquals("the control is read", Harness.list("383"), reads());
	}

	private List<String> reads()
	{
		List<String> out = new ArrayList<>();
		for (int g : h.game.screenReads)
		{
			if (!out.contains(String.valueOf(g)))
			{
				out.add(String.valueOf(g));
			}
		}
		return out;
	}

	@Test
	public void nothingIsReadWhileAnotherPlayersAdventureLogMayBeOnShow()
	{
		h.manifest("{\"version\":1,\"screens\":[383,621]}");
		h.game.screens.put(621, rows("Vorkath"));
		h.game.adventureLogIsOwn = false;
		load(947);
		tick();
		load(621);
		ticks(5);
		assertTrue(h.game.screenReads.isEmpty());
	}

	@Test
	public void afterOurOwnAdventureLogTheCollectionLogIsRead()
	{
		h.manifest("{\"version\":1,\"screens\":[621]}");
		h.game.screens.put(621, rows("Vorkath"));
		h.game.adventureLogIsOwn = true;
		load(947);
		tick();
		load(621);
		ticks(2);
		assertEquals(1, h.events("screen").size());
	}

	@Test
	public void aNewManifestVersionTakesEffect()
	{
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		h.manifest("{\"version\":1,\"screens\":[621]}");
		h.manifest("{\"version\":2,\"screens\":[383]}");
		load(GE_HISTORY);
		ticks(2);
		assertEquals(1, h.events("screen").size());
	}

	@Test
	public void aGroupDroppedFromTheManifestStopsBeingRead()
	{
		h.manifest("{\"version\":1,\"screens\":[383]}");
		h.game.screens.put(GE_HISTORY, rows("Bought"));
		load(GE_HISTORY);
		ticks(2);
		h.manifest("{\"version\":2,\"screens\":[]}");
		int reads = h.game.screenReads.size();
		h.game.screens.put(GE_HISTORY, rows("Sold"));
		ticks(2);
		assertEquals(reads, h.game.screenReads.size());
	}
}
