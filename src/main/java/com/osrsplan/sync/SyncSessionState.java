package com.osrsplan.sync;

import java.util.Set;

/** Retain the capture-time state with each batch. An invalidated state cannot be reused. */
public final class SyncSessionState
{
	public final String market;
	public final Set<Scope> scopes;

	final Object epoch;
	/** Names the character and market on this computer only. It is the scrambled name of the link's file, never sent. */
	final String character;

	SyncSessionState(String market, Set<Scope> scopes, Object epoch, String character)
	{
		this.character = character;
		this.epoch = epoch;
		this.market = market;
		this.scopes = Set.copyOf(scopes);
	}
}
