package com.osrsplan.sync.collect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Getter;

/**
 * Gathers items into one group per game tick, in the order they arrive. Used by kinds that send
 * one event per tick holding that tick's changes.
 */
public class TickGroup<T>
{
	private List<T> items = new ArrayList<>();
	private int tick;
	private long time;

	/**
	 * Adds an item seen at {@code tick}. When it starts a new tick, the previous tick's group is
	 * returned to be sent.
	 */
	public Group<T> add(T item, int tick, long time)
	{
		Group<T> done = null;
		if (!items.isEmpty() && tick != this.tick)
		{
			done = drain();
		}
		if (items.isEmpty())
		{
			this.tick = tick;
			this.time = time;
		}
		items.add(item);
		return done;
	}

	/** Takes the held group, or null when empty. */
	public Group<T> drain()
	{
		if (items.isEmpty())
		{
			return null;
		}
		Group<T> g = new Group<>(tick, time, items);
		items = new ArrayList<>();
		return g;
	}

	public void clear()
	{
		items = new ArrayList<>();
	}

	@Getter
	public static final class Group<T>
	{
		private final int tick;
		private final long time;
		private final List<T> items;

		Group(int tick, long time, List<T> items)
		{
			this.tick = tick;
			this.time = time;
			this.items = Collections.unmodifiableList(items);
		}
	}
}
