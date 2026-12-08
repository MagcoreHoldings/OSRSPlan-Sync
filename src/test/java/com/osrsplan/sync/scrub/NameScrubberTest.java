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

	@Test
	public void namesMatchIgnoringCaseAndSeparators()
	{
		NameScrubber s = NameScrubber.of(Collections.singletonList("Bob Smith"), "Zezima");
		for (String form : new String[]{"BOB SMITH", "bob_smith", "Bob-Smith", "bOb" + NBSP + "sMiTh"})
		{
			assertEquals(form, "Hi <player>!", s.scrub("Hi " + form + "!"));
		}
		NameScrubber fromUnderscore = NameScrubber.of(Collections.singletonList("bob_smith"), "Me");
		assertEquals("<player>", fromUnderscore.scrub("Bob Smith"));
	}

	@Test
	public void markupIsRemovedBeforeNamesAreMatched()
	{
		NameScrubber s = NameScrubber.of(Collections.singletonList("Bob Smith"), "Me");
		assertEquals("<player> wins", s.scrub("Bob<col=ffffff> Smith</col> wins"));
		assertEquals("Drop: Rune scimitar", s.scrub("<col=ef1020>Drop:</col> <img=12>Rune scimitar"));
		assertEquals("a b", s.scrub("a<br>b"));
		assertEquals("1 < 2 > 0", s.scrub("1 <lt> 2 <gt> 0"));
		assertEquals("markup goes even with no names known", "x",
			NameScrubber.of(Collections.emptyList(), null).scrub("<col=ff0000>x</col>"));
		assertEquals("a lone bracket is text", "a < b", s.scrub("a < b"));
	}

	@Test
	public void ownNameSurvivesInEveryForm()
	{
		NameScrubber s = NameScrubber.of(Arrays.asList("Iron", "Iron Man"), "Iron Man Btw");
		for (String form : new String[]{"Iron Man Btw", "IRON MAN BTW", "iron_man_btw", "Iron-Man-Btw",
			"Iron" + NBSP + "Man" + NBSP + "Btw", "Iron<col=00ff00> Man Btw"})
		{
			String expected = form.replace("<col=00ff00>", "");
			assertEquals(form, expected + " and <player>", s.scrub(form + " and Iron Man"));
		}
	}

	@Test
	public void anotherPlayerWhoseNameFoldsToTheOwnNameIsKept()
	{
		NameScrubber s = NameScrubber.of(Collections.singletonList("zezima"), "Zezima");
		assertEquals("Zezima", s.scrub("Zezima"));
	}
}
