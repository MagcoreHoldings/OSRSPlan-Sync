package com.osrsplan.sync;

import java.util.EnumSet;
import java.util.Set;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import okio.ByteString;
import static com.osrsplan.sync.SyncQueueGuard.Reason;

final class CharacterBindingGuard
{
	private static final Set<WorldType> SUPPORTED = EnumSet.of(WorldType.MEMBERS, WorldType.PVP,
		WorldType.BOUNTY, WorldType.SKILL_TOTAL, WorldType.HIGH_RISK, WorldType.HARDCORE_MAIN);

	private final long accountHash;
	final String market;
	final boolean loggedIn, pvp;
	private final Reason invalid;

	CharacterBindingGuard(GameState state, long accountHash, Set<WorldType> types)
	{
		this.accountHash = accountHash;
		loggedIn = state == GameState.LOGGED_IN;
		pvp = types != null && types.contains(WorldType.PVP);
		market = types == null || !SUPPORTED.containsAll(types) ? null
			: types.contains(WorldType.HARDCORE_MAIN) ? "hardcore" : "main";
		if (state == GameState.HOPPING)
		{
			invalid = Reason.HOP;
		}
		else if (state == GameState.LOGIN_SCREEN)
		{
			invalid = Reason.LOGOUT;
		}
		else if (accountHash == -1L || (!loggedIn && state != GameState.LOADING))
		{
			invalid = Reason.UNKNOWN;
		}
		else if (market == null)
		{
			invalid = Reason.ECONOMY;
		}
		else
		{
			invalid = null;
		}
	}

	/** A character in the game on a world that can be used. */
	boolean ready()
	{
		return loggedIn && invalid == null;
	}

	/** Names the file of this character's link on this market. The account hash cannot be read back from it. */
	String linkName()
	{
		return ByteString.encodeUtf8(accountHash + ":" + market).sha256().hex();
	}

	/** False at the login screen, and while the game has not said which character this is. */
	boolean known()
	{
		return invalid != Reason.LOGOUT && invalid != Reason.UNKNOWN;
	}

	boolean inGame()
	{
		return loggedIn && accountHash != -1L;
	}

	Reason mismatch(CharacterBindingGuard now)
	{
		if (now.invalid != null)
		{
			return now.invalid;
		}
		if (invalid != null)
		{
			return invalid;
		}
		if (accountHash != now.accountHash)
		{
			return Reason.CHARACTER;
		}
		return market.equals(now.market) ? null : Reason.ECONOMY;
	}
}
