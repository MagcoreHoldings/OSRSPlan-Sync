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
			new ScreenRow(25100290, null, 4151, 1, 0)));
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
		assertEquals("[[25100288,\"Bought\",null,null,null],[25100290,null,4151,1,0]]", e.get("w").toString());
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

	/** Every interface never read, as the 1.13.10 gamevals number them. */
	private static final int[] NEVER = {
		7, 11, 17, 19, 21, 28, 31, 32, 33, 34, 36, 37, 38, 40, 41, 42, 44, 45, 46, 50, 52, 55, 60, 68, 74, 76, 80,
		88, 89, 91, 92, 93, 94, 120, 129, 130, 131, 139, 154, 156, 158, 159, 162, 163, 187, 193, 199, 207, 208,
		210, 211, 215, 217, 219, 229, 231, 234, 256, 265, 266, 325, 326, 328, 333, 334, 335, 336, 363, 364, 373,
		374, 375, 377, 380, 388, 389, 393, 394, 395, 401, 404, 421, 422, 429, 432, 434, 435, 436, 445, 459, 476,
		481, 482, 489, 490, 492, 497, 499, 500, 507, 513, 523, 530, 539, 550, 558, 590, 618, 619, 620, 628, 645,
		646, 648, 674, 675, 676, 689, 690, 691, 692, 693, 694, 695, 696, 697, 699, 700, 701, 702, 703, 704, 705,
		706, 707, 721, 722, 723, 724, 725, 726, 727, 730, 732, 743, 744, 755, 756, 757, 758, 759, 760, 761, 762,
		763, 764, 765, 766, 767, 768, 769, 770, 772, 773, 774, 775, 783, 863, 875, 884, 894, 909, 910, 911, 912,
		913, 917, 923, 931, 933, 938, 947, 954, 956, 957, 970, 971, 972, 974, 975, 976, 977, 978, 979, 980};

	@Test
	public void theNeverReadListIsPinnedIdById()
	{
		java.util.Set<Integer> pinned = new java.util.TreeSet<>();
		for (int g : NEVER)
		{
			pinned.add(g);
		}
		assertEquals(195, pinned.size());
		assertEquals(pinned, new java.util.TreeSet<>(ScreenCollector.NEVER_READ));
	}

	@Test
	public void groupsThatListPlayersAreNeverReadEvenWhenListed()
	{
		int[] lists = Arrays.stream(NEVER).filter(g -> g != 187 && g != 947).toArray();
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
	public void theBondManagementInterfaceIsNeverReadEvenWhenListed()
	{
		h.manifest("{\"version\":1,\"screens\":[863,383]}");
		h.game.screens.put(863, rows("Vexmoor"));
		h.game.screens.put(GE_HISTORY, rows("Vexmoor"));
		load(863);
		load(GE_HISTORY);
		ticks(5);
		assertEquals("only the control, holding the same text, is read", Harness.list("383"), reads());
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
