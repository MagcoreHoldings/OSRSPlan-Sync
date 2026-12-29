package com.osrsplan.sync;

import java.util.Set;

/** Synchronous invalidations. Purge affected work before returning; do not wait for I/O. */
public interface SyncQueueGuard
{
	enum Reason
	{
		LOGOUT, HOP, UNKNOWN, CHARACTER, ECONOMY, PAUSE
	}

	void onScopeNarrowed(Set<Scope> remaining);

	void onContextInvalidated(Reason reason);

	void onDisconnected();
}
