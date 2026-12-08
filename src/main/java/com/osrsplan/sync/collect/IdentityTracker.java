package com.osrsplan.sync.collect;

import com.osrsplan.sync.batch.Identity;

/**
 * The current account, profile, name, world and world types, read from the game on the client
 * thread. {@link #current()} is null while the account hash is -1.
 */
public class IdentityTracker
{
	private final GameReader game;
	private Identity current;
	private Identity last;

	public IdentityTracker(GameReader game)
	{
		this.game = game;
	}

	/** Re-reads everything from the game. Client thread only. */
	public Identity refresh()
	{
		long hash = game.accountHash();
		if (hash == -1)
		{
			current = null;
			return null;
		}
		String account = Long.toString(hash);
		String name = plainName(game.localName());
		if (name == null && last != null && last.getAccount().equals(account))
		{
			name = last.getName();
		}
		Identity id = new Identity(account, game.profile(), name, game.world(), game.worldTypes());
		if (!id.equals(current))
		{
			current = id;
		}
		last = current;
		return current;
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

	/** The client writes spaces in names as non-breaking spaces; the batch carries plain ones. */
	static String plainName(String name)
	{
		return name == null || name.isEmpty() ? null : name.replace(' ', ' ');
	}
}
