package com.osrsplan.sync.collect;

/**
 * One collector per event kind (or a few closely tied kinds). A collector subscribes to the game
 * events it needs with {@code @Subscribe} methods (the plugin registers it on the event bus) and
 * sends through {@link SyncContext#emit}. The hooks below are called by the plugin, on the client
 * thread unless noted, in a fixed order, so collectors never depend on event-bus ordering.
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

	/** Once per game tick while logged in, after the plugin has refreshed the identity. */
	default void onTick()
	{
	}

	/**
	 * Send anything held back (events gathered per tick). Called before the batch closes for a
	 * logout, a hop or a shutdown; may run off the client thread at shutdown, so it must not
	 * touch the client.
	 */
	default void flush()
	{
	}

	/** Logged out; after {@link #flush()}. */
	default void onLogout()
	{
	}

	/**
	 * The plugin is stopping while logged in; after {@link #flush()}. Off the client thread: do
	 * not touch the client.
	 */
	default void onShutdown()
	{
	}
}
