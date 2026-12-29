package com.osrsplan.sync;

import java.util.Set;

/** Retain the capture-time state with each batch. An invalidated state cannot be reused. */
public final class SyncSessionState
{
	public final String market;
	public final Set<Scope> scopes;

	final Object epoch;

	SyncSessionState(String market, Set<Scope> scopes, Object epoch)
	{
		this.epoch = epoch;
		this.market = market;
		this.scopes = Set.copyOf(scopes);
	}
}
