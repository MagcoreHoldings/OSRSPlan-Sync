package com.osrsplan.sync.scrub;

import java.util.HashSet;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.Nameable;
import net.runelite.api.NameableContainer;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanID;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanSettings;

/**
 * Reads the names of every player the client knows of: players in the scene, friends and
 * friends chat members (with their previous names), the clan and guest clan, and the group.
 * Players who have left the scene are kept by {@link RecentNames}. Client thread only.
 */
public final class KnownNames
{
	private KnownNames()
	{
	}

	public static Set<String> read(Client client)
	{
		Set<String> names = new HashSet<>();
		WorldView top = client.getTopLevelWorldView();
		if (top != null)
		{
			addPlayers(names, top);
			for (WorldView sub : top.worldViews())
			{
				addPlayers(names, sub);
			}
		}
		addAll(names, client.getFriendContainer());
		addAll(names, client.getFriendsChatManager());
		addChannel(names, client.getClanChannel());
		addSettings(names, client.getClanSettings());
		addChannel(names, client.getGuestClanChannel());
		addSettings(names, client.getGuestClanSettings());
		addChannel(names, client.getClanChannel(ClanID.GROUP_IRONMAN));
		addSettings(names, client.getClanSettings(ClanID.GROUP_IRONMAN));
		return names;
	}

	private static void addPlayers(Set<String> names, WorldView view)
	{
		if (view == null)
		{
			return;
		}
		for (Player p : view.players())
		{
			if (p != null)
			{
				add(names, p.getName());
			}
		}
	}

	private static void addAll(Set<String> names, NameableContainer<? extends Nameable> container)
	{
		if (container == null)
		{
			return;
		}
		Nameable[] members = container.getMembers();
		if (members == null)
		{
			return;
		}
		for (Nameable n : members)
		{
			if (n != null)
			{
				add(names, n.getName());
				add(names, n.getPrevName());
			}
		}
	}

	private static void addChannel(Set<String> names, ClanChannel channel)
	{
		if (channel == null || channel.getMembers() == null)
		{
			return;
		}
		for (ClanChannelMember m : channel.getMembers())
		{
			if (m != null)
			{
				add(names, m.getName());
			}
		}
	}

	private static void addSettings(Set<String> names, ClanSettings settings)
	{
		if (settings == null || settings.getMembers() == null)
		{
			return;
		}
		for (ClanMember m : settings.getMembers())
		{
			if (m != null)
			{
				add(names, m.getName());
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
