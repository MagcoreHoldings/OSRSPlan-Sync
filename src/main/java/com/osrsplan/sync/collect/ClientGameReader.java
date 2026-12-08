package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import com.osrsplan.sync.scrub.KnownNames;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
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
		WorldView view = client.getWorldView(lp.getWorldView());
		return tile(view != null && view.isInstance(), () -> WorldPoint.fromLocalInstance(client, lp),
			local::getWorldLocation);
	}

	/** Inside an instance the template point, marked {@code inst}; elsewhere the world point. */
	static Tile tile(boolean instance, Supplier<WorldPoint> template, Supplier<WorldPoint> world)
	{
		return instance ? Tile.of(template.get(), true) : Tile.of(world.get(), false);
	}

	@Override
	public Set<String> knownNames()
	{
		return KnownNames.read(client);
	}
}
