package com.osrsplan.sync.collect;

/**
 * One collector per event kind (or a few closely tied kinds). A collector subscribes to the game
 * events it needs with {@code @Subscribe} methods (the plugin registers it on the event bus) and
 * sends through {@link SyncContext#emit}. The hooks below are called by {@link SyncSession}, all on
 * the client thread, in a fixed order, so collectors never depend on event-bus ordering.
 *
 * <p>To add a kind: write a collector, add it to the plugin's collector list. Nothing in the
 * batcher or the uploader changes.
 */
public interface Collector
{
	/** A new login (not a world hop). Reset any per-session state. */
	default void onLogin()
	{
	}

	/** Logged in again after a world hop. */
	default void onHop()
	{
	}

	/** Once per game tick while logged in, after the identity has been refreshed. */
	default void onTick()
	{
	}

	/**
	 * Send anything held back (events gathered per tick). Called just before the open batch
	 * closes for a logout, a hop, a change of world, account or profile, or a shutdown. Events
	 * emitted here go to the batch being closed, even when the client has already moved on.
	 */
	default void flush()
	{
	}

	/** Logged out; after {@link #flush()}, before the batch closes. */
	default void onLogout()
	{
	}

	/** The plugin is stopping while logged in; after {@link #flush()}, before the batch closes. */
	default void onShutdown()
	{
	}
}
