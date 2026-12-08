package com.osrsplan.sync.collect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import lombok.Getter;

/** The collection log page on screen: its title and the items obtained on it, with their counts. */
@Getter
public final class CollectionPage
{
	/** The page title, or null when it cannot be read. */
	private final String page;
	/** {@code [itemId, count]} for every obtained item on the page, in the order shown. */
	private final List<int[]> obtained;

	public CollectionPage(String page, List<int[]> obtained)
	{
		this.page = page;
		List<int[]> copy = new ArrayList<>();
		for (int[] row : obtained)
		{
			copy.add(row.clone());
		}
		this.obtained = Collections.unmodifiableList(copy);
	}

	@Override
	public boolean equals(Object o)
	{
		if (!(o instanceof CollectionPage))
		{
			return false;
		}
		CollectionPage other = (CollectionPage) o;
		if (!Objects.equals(page, other.page) || obtained.size() != other.obtained.size())
		{
			return false;
		}
		for (int i = 0; i < obtained.size(); i++)
		{
			if (!Arrays.equals(obtained.get(i), other.obtained.get(i)))
			{
				return false;
			}
		}
		return true;
	}

	@Override
	public int hashCode()
	{
		int h = Objects.hashCode(page);
		for (int[] row : obtained)
		{
			h = 31 * h + Arrays.hashCode(row);
		}
		return h;
	}
}
