package com.osrsplan.sync.scrub;

import static org.junit.Assert.assertEquals;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class RecentNamesTest
{
	private long now = 1_000_000L;
	private final RecentNames names = new RecentNames(() -> now);

	private Set<String> current()
	{
		Set<String> out = new HashSet<>();
		names.addTo(out);
		return out;
	}

	@Test
	public void aNameIsKeptForFiveMinutesAfterItWasLastSeen()
	{
		names.seen("Ann");
		now += 240_000;
		names.seen("Ann");
		now += 300_000;
		assertEquals("seeing it again restarts the five minutes", Collections.singleton("Ann"), current());
		now += 1;
		assertEquals(Collections.emptySet(), current());
	}

	@Test
	public void oldNamesAreForgottenAsNewOnesArriveSoTheSetCannotGrowOverASession()
	{
		for (int i = 0; i < 10_000; i++)
		{
			names.seen("Player " + i);
			now += 6_000;
		}
		assertEquals(51, names.size());
	}

	@Test
	public void emptyNamesAreIgnored()
	{
		names.seen(null);
		names.seen("");
		assertEquals(Collections.emptySet(), current());
	}
}
