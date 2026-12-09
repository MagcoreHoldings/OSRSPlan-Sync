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
	public void aSecondScrubKeepsTheMarksOfTheFirst()
	{
		NameScrubber s = NameScrubber.of(Arrays.asList("Lynx Titan", "player"), "Zezima");
		String once = s.scrub("<col=ff0000>Lynx Titan</col> and player");
		assertEquals("<player> and <player>", once);
		assertEquals(once, s.scrub(once));
		assertEquals("<player>", NameScrubber.stripTags("<player>"));
		assertEquals("other markup still goes", "x", NameScrubber.stripTags("<players>x<p>"));
	}

	@Test
	public void nonBreakingSpacesAndHyphensBecomePlain()
	{
		assertEquals("Your Kree'arra kill count is: 12.", NameScrubber.stripTags("Your\u00a0Kree'arra kill count is:\u00a012."));
		assertEquals("Graceful hood - 5 x", NameScrubber.stripTags("<col=ff0000>Graceful hood</col>\u00a0<nbh> 5 x"));
		assertEquals("Ahrim-the-Blighted", NameScrubber.stripTags("Ahrim<nbh>the<NBH>Blighted"));
		NameScrubber s = NameScrubber.of(Arrays.asList("Lynx Titan"), "Zezima");
		assertEquals("<player> has logged in.", s.scrub("Lynx\u00a0Titan has\u00a0logged in."));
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
		assertEquals("own name in its non-breaking form is kept, with a plain space", "Lynx Titan", own.scrub("Lynx" + NBSP + "Titan"));
	}

	@Test
	public void namesMatchOnlyAsWholeWords()
	{
		NameScrubber vork = NameScrubber.of(Collections.singletonList("vork"), "Me");
		assertEquals("You have defeated Vorkath.", vork.scrub("You have defeated Vorkath."));
		assertEquals("Vork2 and 2vork stay", "Vork2 and 2vork stay", vork.scrub("Vork2 and 2vork stay"));
		assertEquals("(<player>), <player>! \"<player>\"", vork.scrub("(Vork), vork! \"VORK\""));

		NameScrubber iron = NameScrubber.of(Collections.singletonList("iron"), "Me");
		assertEquals("Irons and IronIron", iron.scrub("Irons and IronIron"));
		assertEquals("a whole word is a match, even an ordinary one", "Smelt an <player> bar.",
			iron.scrub("Smelt an iron bar."));
	}

	@Test
	public void aNameIsNotMatchedInsideANumber()
	{
		NameScrubber one = NameScrubber.of(Collections.singletonList("1"), "Me");
		String kc = "Your Zulrah kill count is: 1,234.";
		assertEquals(kc, one.scrub(kc));
		assertEquals("1,234", one.scrub("1,234"));
		assertEquals("234,1", one.scrub("234,1"));
		assertEquals("2.1 and 1.5", one.scrub("2.1 and 1.5"));
		assertEquals("a name next to a full stop that ends a sentence still matches", "Ask <player>.",
			one.scrub("Ask 1."));
		assertEquals("<player>, then 2", one.scrub("1, then 2"));
	}

	@Test
	public void aRunOfSeparatorsCountsAsOne()
	{
		NameScrubber s = NameScrubber.of(Collections.singletonList("Bob Smith"), "Me");
		assertEquals("Hi <player>.", s.scrub("Hi Bob  Smith."));
		assertEquals("Hi <player>.", s.scrub("Hi Bob _-" + NBSP + "Smith."));
		assertEquals("<player>", NameScrubber.of(Collections.singletonList("Bob__Smith"), "Me").scrub("bob smith"));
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
		assertEquals("<player> wins", s.scrub("Bob<col=ff0000 Smith wins"));
		assertEquals("an unclosed tag goes up to the next space", "a  b", s.scrub("a <col=ff b"));
		assertEquals("or to the end", "a ", s.scrub("a <col=ff"));
	}

	@Test
	public void ownNameSurvivesInEveryForm()
	{
		NameScrubber s = NameScrubber.of(Arrays.asList("Iron", "Iron Man"), "Iron Man Btw");
		for (String form : new String[]{"Iron Man Btw", "IRON MAN BTW", "iron_man_btw", "Iron-Man-Btw",
			"Iron" + NBSP + "Man" + NBSP + "Btw", "Iron<col=00ff00> Man Btw"})
		{
			String expected = form.replace("<col=00ff00>", "").replace(NBSP, ' ');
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
