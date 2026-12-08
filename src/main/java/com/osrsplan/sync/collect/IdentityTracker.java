package com.osrsplan.sync.collect;

import com.osrsplan.sync.batch.Identity;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.WorldType;
import net.runelite.client.config.RuneScapeProfileType;

/**
 * The current account, profile, name and world, read from the client on the client thread and
 * held for everything else. {@link #current()} is null while the account hash is -1.
 */
public class IdentityTracker
{
	private final Client client;
	private volatile Identity current;
	private volatile Identity last;

	public IdentityTracker(Client client)
	{
		this.client = client;
	}

	/** Re-reads the client. Client thread only. */
	public Identity refresh()
	{
		long hash = client.getAccountHash();
		if (hash == -1)
		{
			current = null;
			return null;
		}
		Player local = client.getLocalPlayer();
		String name = local == null ? null : local.getName();
		int world = client.getWorld();
		String account = Long.toString(hash);
		Identity prev = current;
		if (prev != null && prev.getAccount().equals(account) && prev.getWorld() == world
			&& (name == null || name.equals(prev.getName())))
		{
			return prev;
		}
		EnumSet<WorldType> types = client.getWorldType();
		List<String> typeNames = new ArrayList<>();
		if (types != null)
		{
			for (WorldType t : types)
			{
				typeNames.add(t.name());
			}
		}
		if (name == null && last != null && last.getAccount().equals(account))
		{
			name = last.getName();
		}
		Identity id = new Identity(account, RuneScapeProfileType.getCurrent(client).name(), name, world, typeNames);
		current = id;
		last = id;
		return id;
	}

	/** The identity at the last refresh, or null while the account hash is -1. */
	public Identity current()
	{
		return current;
	}

	/** The last identity that was valid, kept after logout so the logout itself can be sent. */
	public Identity last()
	{
		return last;
	}
}
