package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.Nameable;
import net.runelite.api.NameableContainer;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanID;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.config.RuneScapeProfileType;

/**
 * {@link GameReader} on the RuneLite client. Client thread only.
 */
public class ClientGameReader implements GameReader
{
	private final Client client;

	public ClientGameReader(Client client)
	{
		this.client = client;
	}

	@Override
	public long accountHash()
	{
		return client.getAccountHash();
	}

	@Override
	public String profile()
	{
		return RuneScapeProfileType.getCurrent(client).name();
	}

	@Override
	public int world()
	{
		return client.getWorld();
	}

	@Override
	public List<String> worldTypes()
	{
		List<String> names = new ArrayList<>();
		EnumSet<WorldType> types = client.getWorldType();
		if (types != null)
		{
			for (WorldType t : types)
			{
				names.add(t.name());
			}
		}
		return names;
	}

	@Override
	public String localName()
	{
		Player local = client.getLocalPlayer();
		return local == null ? null : local.getName();
	}

	@Override
	public int tickCount()
	{
		return client.getTickCount();
	}

	@Override
	public int[] varps()
	{
		return client.getVarps();
	}

	@Override
	public int experience(Skill skill)
	{
		return client.getSkillExperience(skill);
	}

	@Override
	public int realLevel(Skill skill)
	{
		return client.getRealSkillLevel(skill);
	}

	@Override
	public int boostedLevel(Skill skill)
	{
		return client.getBoostedSkillLevel(skill);
	}

	@Override
	public int mouseIdleTicks()
	{
		return client.getMouseIdleTicks();
	}

	@Override
	public int keyboardIdleTicks()
	{
		return client.getKeyboardIdleTicks();
	}

	@Override
	public Tile localTile()
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return null;
		}
		LocalPoint lp = local.getLocalLocation();
		if (lp == null)
		{
			return null;
		}
		return tile(client.getWorldView(lp.getWorldView()), () -> WorldPoint.fromLocalInstance(client, lp),
			local::getWorldLocation);
	}

	/**
	 * Inside an instance (the player's world view says so) the template point, marked
	 * {@code inst}; elsewhere, or when the view is unknown, the world point.
	 */
	static Tile tile(WorldView view, Supplier<WorldPoint> template, Supplier<WorldPoint> world)
	{
		boolean instance = view != null && view.isInstance();
		return instance ? Tile.of(template.get(), true) : Tile.of(world.get(), false);
	}

	@Override
	public List<String> scenePlayerNames()
	{
		List<String> names = new ArrayList<>();
		WorldView top = client.getTopLevelWorldView();
		if (top != null)
		{
			addPlayers(names, top);
			for (WorldView sub : top.worldViews())
			{
				addPlayers(names, sub);
			}
		}
		return names;
	}

	private static void addPlayers(List<String> names, WorldView view)
	{
		if (view == null)
		{
			return;
		}
		for (Player p : view.players())
		{
			if (p != null)
			{
				names.add(p.getName());
			}
		}
	}

	@Override
	public List<Nameable> friendsAndChat()
	{
		List<Nameable> out = new ArrayList<>();
		addMembers(out, client.getFriendContainer());
		addMembers(out, client.getFriendsChatManager());
		return out;
	}

	private static void addMembers(List<Nameable> out, NameableContainer<? extends Nameable> container)
	{
		Nameable[] members = container == null ? null : container.getMembers();
		if (members != null)
		{
			out.addAll(Arrays.asList(members));
		}
	}

	@Override
	public List<String> clanMemberNames()
	{
		List<String> names = new ArrayList<>();
		addChannel(names, client.getClanChannel());
		addSettings(names, client.getClanSettings());
		addChannel(names, client.getGuestClanChannel());
		addSettings(names, client.getGuestClanSettings());
		addChannel(names, client.getClanChannel(ClanID.GROUP_IRONMAN));
		addSettings(names, client.getClanSettings(ClanID.GROUP_IRONMAN));
		return names;
	}

	private static void addChannel(List<String> names, ClanChannel channel)
	{
		if (channel == null || channel.getMembers() == null)
		{
			return;
		}
		for (ClanChannelMember m : channel.getMembers())
		{
			if (m != null)
			{
				names.add(m.getName());
			}
		}
	}

	private static void addSettings(List<String> names, ClanSettings settings)
	{
		if (settings == null || settings.getMembers() == null)
		{
			return;
		}
		for (ClanMember m : settings.getMembers())
		{
			if (m != null)
			{
				names.add(m.getName());
			}
		}
	}
}
