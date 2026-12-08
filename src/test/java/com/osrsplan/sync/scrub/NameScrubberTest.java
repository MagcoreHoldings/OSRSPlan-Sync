package com.osrsplan.sync.scrub;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class NameScrubberTest
{
	private static final char NBSP = ' ';

	@Test
	public void sceneFriendAndClanNamesAreReplaced()
	{
		NameScrubber s = NameScrubber.of(Arrays.asList("Lynx Titan", "B0aty", "Woox"), "Zezima");
		assertEquals("<player> has been defeated by <player>.", s.scrub("Lynx Titan has been defeated by B0aty."));
		assertEquals("<player> is now online.", s.scrub("Woox is now online."));
	}

	@Test
	public void ownNameIsKept()
	{
		NameScrubber s = NameScrubber.of(Arrays.asList("Woox", "Zezima"), "Zezima");
		assertEquals("Zezima traded with <player>.", s.scrub("Zezima traded with Woox."));
	}

	@Test
	public void ownNameIsNotCutByAShorterNameInsideIt()
	{
		NameScrubber s = NameScrubber.of(Collections.singletonList("Zez"), "Zezima");
		assertEquals("Zezima and <player>", s.scrub("Zezima and Zez"));
	}

	@Test
	public void longerNamesBeforeShorterOnesTheyContain()
	{
		NameScrubber s = NameScrubber.of(Arrays.asList("Bob", "Bob Smith"), "Me");
		assertEquals("<player> met <player>.", s.scrub("Bob Smith met Bob."));
	}

	@Test
	public void nonBreakingSpaceAndSpaceFormsBothMatch()
	{
		NameScrubber fromNbsp = NameScrubber.of(Collections.singletonList("Lynx" + NBSP + "Titan"), "Me");
		assertEquals("Hi <player>", fromNbsp.scrub("Hi Lynx Titan"));
		assertEquals("Hi <player>", fromNbsp.scrub("Hi Lynx" + NBSP + "Titan"));

		NameScrubber fromSpace = NameScrubber.of(Collections.singletonList("Lynx Titan"), "Me");
		assertEquals("Hi <player>", fromSpace.scrub("Hi Lynx" + NBSP + "Titan"));

		NameScrubber own = NameScrubber.of(Collections.singletonList("Lynx"), "Lynx Titan");
		assertEquals("own name in its non-breaking form is kept", "Lynx" + NBSP + "Titan", own.scrub("Lynx" + NBSP + "Titan"));
	}

	@Test
	public void nameInsideAnOrdinaryWordIsStillReplaced()
	{
		NameScrubber s = NameScrubber.of(Collections.singletonList("Iron"), "Me");
		assertEquals("Smelt an <player> bar.", s.scrub("Smelt an Iron bar."));
		assertEquals("<player>s and <player><player>", s.scrub("Irons and IronIron"));
		assertEquals("Ir<player>s", NameScrubber.of(Collections.singletonList("on"), "Me").scrub("Irons"));
	}

	@Test
	public void textWithoutNamesIsReturnedUnchanged()
	{
		NameScrubber s = NameScrubber.of(Collections.singletonList("Woox"), null);
		String text = "Your Zulrah kill count is: 12.";
		assertEquals(text, s.scrub(text));
		assertEquals("", s.scrub(""));
		assertEquals(text, NameScrubber.of(null, null).scrub(text));
	}
}
