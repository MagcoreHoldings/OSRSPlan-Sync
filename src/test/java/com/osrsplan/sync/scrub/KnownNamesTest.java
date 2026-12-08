package com.osrsplan.sync.scrub;

import static org.junit.Assert.assertEquals;

import com.osrsplan.sync.collect.FakeGame;
import java.util.Arrays;
import java.util.HashSet;
import org.junit.Test;

public class KnownNamesTest
{
	@Test
	public void sceneFriendsAndIgnoredWithTheirPreviousNamesAndClanAreKnown()
	{
		FakeGame game = new FakeGame();
		game.names.add("Lynx Titan");
		game.friends.add(FakeGame.friend("B0aty", "Boaty Old"));
		game.friends.add(FakeGame.friend("Woox", null));
		game.friends.add(null);
		game.clan.addAll(Arrays.asList("Clan Mate", "", null));
		game.ignored.add(FakeGame.friend("Spammer", "Spammer Old"));
		game.ignored.add(FakeGame.friend("Quiet", null));
		game.ignored.add(null);

		assertEquals(new HashSet<>(Arrays.asList("Lynx Titan", "B0aty", "Boaty Old", "Woox", "Clan Mate",
			"Spammer", "Spammer Old", "Quiet")),
			KnownNames.of(game));
	}
}
