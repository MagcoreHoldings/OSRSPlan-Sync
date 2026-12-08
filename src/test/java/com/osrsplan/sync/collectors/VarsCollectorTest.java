package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class VarsCollectorTest
{
	@Test
	public void snapshotListsNonZeroVarpsByTheirIndex()
	{
		List<int[]> pairs = VarsCollector.nonZero(new int[]{0, 7, 0, 0, -1, 0});
		assertEquals(2, pairs.size());
		assertArrayEquals(new int[]{1, 7}, pairs.get(0));
		assertArrayEquals("negative values are not zero", new int[]{4, -1}, pairs.get(1));
	}
}
