package com.osrsplan.sync.scrub;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import net.runelite.api.Player;
import net.runelite.api.events.PlayerDespawned;
import net.runelite.client.eventbus.Subscribe;

/**
 * Names of players who left the scene in the last five minutes, so text that names them shortly
 * after they leave is still scrubbed. Fed by {@code PlayerDespawned}; client thread only.
 */
public class RecentNames
{
	public static final long KEEP_MS = 5 * 60 * 1000L;

	private final LongSupplier clock;
	private final Map<String, Long> lastSeen = new HashMap<>();

	public RecentNames(LongSupplier clock)
	{
		this.clock = clock;
	}

	@Subscribe
	public void onPlayerDespawned(PlayerDespawned e)
	{
		Player p = e.getPlayer();
		if (p != null)
		{
			seen(p.getName());
		}
	}

	/** Records a player leaving the scene now, and forgets names older than five minutes. */
	public void seen(String name)
	{
		if (name != null && !name.isEmpty())
		{
			lastSeen.put(name, clock.getAsLong());
		}
		prune();
	}

	/** Adds the names seen within the last five minutes to {@code into}, forgetting older ones. */
	public void addTo(Set<String> into)
	{
		prune();
		into.addAll(lastSeen.keySet());
	}

	/** How many names are held. */
	int size()
	{
		return lastSeen.size();
	}

	private void prune()
	{
		long cutoff = clock.getAsLong() - KEEP_MS;
		Iterator<Map.Entry<String, Long>> it = lastSeen.entrySet().iterator();
		while (it.hasNext())
		{
			if (it.next().getValue() < cutoff)
			{
				it.remove();
			}
		}
	}
}
