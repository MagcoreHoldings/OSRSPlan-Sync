package com.osrsplan.sync.collect;

import com.google.gson.JsonObject;
import com.osrsplan.sync.batch.Batcher;
import com.osrsplan.sync.batch.Identity;
import com.osrsplan.sync.event.Tile;
import com.osrsplan.sync.manifest.Manifest;
import com.osrsplan.sync.manifest.ManifestClient;
import com.osrsplan.sync.scrub.KnownNames;
import com.osrsplan.sync.scrub.NameScrubber;
import java.util.function.LongSupplier;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * What a collector works with: the client, the clock, the manifest, the name scrub and
 * {@link #emit}. Collectors run on the client thread.
 */
public class SyncContext
{
	private final Client client;
	private final Batcher batcher;
	private final ManifestClient manifests;
	private final IdentityTracker identity;
	private final LongSupplier clock;

	private volatile int lastTick;
	private volatile boolean closing;
	private NameScrubber scrubber;

	public SyncContext(Client client, Batcher batcher, ManifestClient manifests, IdentityTracker identity, LongSupplier clock)
	{
		this.client = client;
		this.batcher = batcher;
		this.manifests = manifests;
		this.identity = identity;
		this.clock = clock;
	}

	public Client client()
	{
		return client;
	}

	/** Epoch milliseconds, for {@code t}. */
	public long now()
	{
		return clock.getAsLong();
	}

	/**
	 * The game tick, for {@code tk}. On the client thread this is the client's tick count; at
	 * shutdown it is the last tick seen.
	 */
	public int tick()
	{
		return closing ? lastTick : client.getTickCount();
	}

	/** The manifest in use. */
	public Manifest manifest()
	{
		return manifests.current();
	}

	/** The account the next event belongs to, or null while the account hash is -1. */
	public Identity identity()
	{
		return closing ? identity.last() : identity.current();
	}

	/** Queues an event on the open batch. Dropped while there is no valid account. */
	public void emit(JsonObject event)
	{
		batcher.add(identity(), event);
	}

	/**
	 * Applies the name scrub to text read from the game. Every collector that sends game text
	 * passes it through here first.
	 */
	public String scrub(String text)
	{
		if (text == null || text.isEmpty())
		{
			return text;
		}
		if (scrubber == null)
		{
			Player local = client.getLocalPlayer();
			scrubber = NameScrubber.of(KnownNames.read(client), local == null ? null : local.getName());
		}
		return scrubber.scrub(text);
	}

	/** The local player's tile, the template tile inside an instance, or null when unknown. */
	public Tile localTile()
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return null;
		}
		LocalPoint lp = local.getLocalLocation();
		if (lp == null)
		{
			return null;
		}
		WorldView view = client.getWorldView(lp.getWorldView());
		if (view != null && view.isInstance())
		{
			WorldPoint wp = WorldPoint.fromLocalInstance(client, lp);
			return wp == null ? null : new Tile(wp.getX(), wp.getY(), wp.getPlane(), true);
		}
		WorldPoint wp = local.getWorldLocation();
		return wp == null ? null : new Tile(wp.getX(), wp.getY(), wp.getPlane(), false);
	}

	/**
	 * True once the account's stats have arrived after login (Hitpoints is never below 10), which
	 * also means the login's varps have been received.
	 */
	public boolean accountLoaded()
	{
		return identity.current() != null && client.getRealSkillLevel(Skill.HITPOINTS) >= 10;
	}

	void onTick()
	{
		lastTick = client.getTickCount();
		scrubber = null;
	}

	/**
	 * While closing (logout or shutdown) events go to the last valid account and the tick is the
	 * last one seen, since the client may already have reset both.
	 */
	void setClosing(boolean closing)
	{
		this.closing = closing;
	}
}
