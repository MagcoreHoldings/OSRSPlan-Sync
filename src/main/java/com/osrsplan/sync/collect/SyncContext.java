package com.osrsplan.sync.collect;

import com.google.gson.JsonObject;
import com.osrsplan.sync.batch.Batcher;
import com.osrsplan.sync.batch.Identity;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import com.osrsplan.sync.manifest.Manifest;
import com.osrsplan.sync.manifest.ManifestClient;
import com.osrsplan.sync.scrub.KnownNames;
import com.osrsplan.sync.scrub.NameScrubber;
import com.osrsplan.sync.scrub.RecentNames;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import net.runelite.api.Skill;

/**
 * What a collector works with: the game, the clock, the manifest and {@link #emit}. Collectors
 * and the session layer use it on the client thread only.
 */
public class SyncContext
{
	private final GameReader game;
	private final Batcher batcher;
	private final ManifestClient manifests;
	private final IdentityTracker identity;
	private final RecentNames recentNames;
	private final LongSupplier clock;
	private final Consumer<Runnable> clientThread;

	private Identity pinned;
	private NameScrubber scrubber;

	/**
	 * @param clientThread runs a task on the client thread: at once when called there, later otherwise
	 * (RuneLite's {@code ClientThread.invoke})
	 */
	public SyncContext(GameReader game, Batcher batcher, ManifestClient manifests,
		IdentityTracker identity, RecentNames recentNames, LongSupplier clock, Consumer<Runnable> clientThread)
	{
		this.game = game;
		this.batcher = batcher;
		this.manifests = manifests;
		this.identity = identity;
		this.recentNames = recentNames;
		this.clock = clock;
		this.clientThread = clientThread;
	}

	/**
	 * Runs {@code task} on the client thread, at once when already there. For a handler of an event
	 * another plugin can post from any thread.
	 */
	public void onClientThread(Runnable task)
	{
		clientThread.accept(task);
	}

	public GameReader game()
	{
		return game;
	}

	/** Epoch milliseconds, for {@code t}. */
	public long now()
	{
		return clock.getAsLong();
	}

	/** The game tick, for {@code tk}. */
	public int tick()
	{
		return game.tickCount();
	}

	/** The manifest in use. */
	public Manifest manifest()
	{
		return manifests.current();
	}

	/**
	 * The account the next event belongs to, or null while the account hash is -1. While a batch
	 * is being closed for a logout, a hop or a shutdown, this is the identity the batch's events
	 * happened under, even if the client has already moved on.
	 */
	public Identity identity()
	{
		Identity p = pinned;
		return p != null ? p : identity.current();
	}

	/**
	 * Queues an event on the open batch. Every string in it, at any depth, passes the name scrub
	 * first, except id and enum fields ({@link Events#UNSCRUBBED_FIELDS}). Dropped while there is no
	 * valid account.
	 */
	public void emit(JsonObject event)
	{
		Identity who = identity();
		if (who == null || event == null)
		{
			return;
		}
		Events.scrubStrings(event, this::scrub);
		batcher.add(who, event);
	}

	/**
	 * The name scrub on one string: markup removed, then every known name but the local player's
	 * replaced. For a collector that must read the scrubbed text itself before it builds its event.
	 */
	public String scrub(String text)
	{
		if (text == null || text.isEmpty())
		{
			return text;
		}
		if (scrubber == null)
		{
			Set<String> names = KnownNames.of(game);
			recentNames.addTo(names);
			scrubber = NameScrubber.of(names, game.localName());
		}
		return scrubber.scrub(text);
	}

	/** The local player's tile, the template tile inside an instance, or null when unknown. */
	public Tile localTile()
	{
		return game.localTile();
	}

	/**
	 * True when the account is logged in and its stats have arrived (Hitpoints is never below 10).
	 * A snapshot still waits a few ticks past this and is verified afterwards.
	 */
	public boolean accountLoaded()
	{
		return identity.current() != null && game.realLevel(Skill.HITPOINTS) >= 10;
	}

	/** Called at the start of every tick: the known names are read again when next needed. */
	void onTick()
	{
		scrubber = null;
	}

	/** While set, events go to this identity (see {@link #identity()}). */
	void pin(Identity who)
	{
		pinned = who;
	}

	void unpin()
	{
		pinned = null;
	}
}
