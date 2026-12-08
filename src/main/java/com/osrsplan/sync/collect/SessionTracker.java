package com.osrsplan.sync.collect;

import net.runelite.api.GameState;

/**
 * Turns game state changes into session transitions. A region load ({@code LOADING}) or a lost
 * connection is not a logout; {@code HOPPING} followed by {@code LOGGED_IN} is a hop, not a login.
 */
public class SessionTracker
{
	public enum Transition
	{
		NONE,
		LOGIN,
		HOP_START,
		HOP_END,
		LOGOUT
	}

	private boolean loggedIn;
	private boolean hopping;

	public Transition onState(GameState state)
	{
		switch (state)
		{
			case LOGGED_IN:
				if (hopping)
				{
					hopping = false;
					loggedIn = true;
					return Transition.HOP_END;
				}
				if (!loggedIn)
				{
					loggedIn = true;
					return Transition.LOGIN;
				}
				return Transition.NONE;
			case HOPPING:
				if (loggedIn && !hopping)
				{
					hopping = true;
					return Transition.HOP_START;
				}
				return Transition.NONE;
			case LOADING:
			case CONNECTION_LOST:
				return Transition.NONE;
			default:
				if (loggedIn)
				{
					loggedIn = false;
					hopping = false;
					return Transition.LOGOUT;
				}
				hopping = false;
				return Transition.NONE;
		}
	}

	public boolean isLoggedIn()
	{
		return loggedIn;
	}
}
