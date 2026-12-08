package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.osrsplan.sync.batch.Identity;
import java.util.Arrays;
import org.junit.Test;

public class IdentityTrackerTest
{
	private final FakeGame game = new FakeGame();
	private final IdentityTracker tracker = new IdentityTracker(game);

	@Test
	public void readsTheAccountWhileTheHashIsValid()
	{
		Identity id = tracker.refresh();
		assertEquals("8402115936220170631", id.getAccount());
		assertEquals("STANDARD", id.getProfile());
		assertEquals("Zezima", id.getName());
		assertEquals(302, id.getWorld());
		assertEquals(Arrays.asList("MEMBERS"), id.getWorldTypes());
	}

	@Test
	public void noIdentityWhileTheHashIsMinusOneButTheLastIsKept()
	{
		Identity before = tracker.refresh();
		game.accountHash = -1;
		assertNull(tracker.refresh());
		assertNull(tracker.current());
		assertSame(before, tracker.last());

		game.accountHash = 0;
		assertEquals("0", tracker.refresh().getAccount());
	}

	@Test
	public void profileAndWorldTypesAreReadAgainOnTheSameWorld()
	{
		tracker.refresh();
		game.profile = "BETA";
		game.worldTypes.add("PVP");
		Identity id = tracker.refresh();
		assertEquals("BETA", id.getProfile());
		assertEquals(Arrays.asList("MEMBERS", "PVP"), id.getWorldTypes());
		assertEquals(302, id.getWorld());
	}

	@Test
	public void nonBreakingSpacesInTheNameBecomePlainSpaces()
	{
		game.localName = "Iron Man Btw";
		assertEquals("Iron Man Btw", tracker.refresh().getName());
	}

	@Test
	public void aMissingNameKeepsTheLastNameOfTheSameAccountOnly()
	{
		tracker.refresh();
		game.localName = null;
		assertEquals("Zezima", tracker.refresh().getName());

		game.accountHash = 77;
		assertNull(tracker.refresh().getName());
	}
}
