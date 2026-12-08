package com.osrsplan.sync.scrub;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Nameable;

/**
 * The names of every player the client knows of: players in the scene, friends and friends chat
 * members with their previous names, the ignore list with its previous names, the clan and guest
 * clan, and the group. Players who have left the scene are kept by {@link RecentNames}.
 */
public final class KnownNames
{
	private KnownNames()
	{
	}

	public static Set<String> of(NameSource source)
	{
		Set<String> names = new HashSet<>();
		addAll(names, source.scenePlayerNames());
		addNameables(names, source.friendsAndChat());
		addNameables(names, source.ignored());
		addAll(names, source.clanMemberNames());
		return names;
	}

	/** Each name and previous name. */
	private static void addNameables(Set<String> names, List<Nameable> list)
	{
		if (list != null)
		{
			for (Nameable n : list)
			{
				if (n != null)
				{
					add(names, n.getName());
					add(names, n.getPrevName());
				}
			}
		}
	}

	private static void addAll(Set<String> names, List<String> list)
	{
		if (list != null)
		{
			for (String name : list)
			{
				add(names, name);
			}
		}
	}

	private static void add(Set<String> names, String name)
	{
		if (name != null && !name.isEmpty())
		{
			names.add(name);
		}
	}
}
