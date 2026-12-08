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
		now += RecentNames.KEEP_MS - 60_000;
		names.seen("Ann");
		now += 120_000;
		assertEquals("seeing it again restarts the five minutes", Collections.singleton("Ann"), current());
		now += RecentNames.KEEP_MS;
		assertEquals(Collections.emptySet(), current());
	}

	@Test
	public void emptyNamesAreIgnored()
	{
		names.seen(null);
		names.seen("");
		assertEquals(Collections.emptySet(), current());
	}
}
