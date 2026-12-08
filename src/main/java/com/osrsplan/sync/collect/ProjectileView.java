package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import java.util.Objects;
import lombok.Getter;
import lombok.ToString;

/** A projectile in flight, as the client holds it. */
@Getter
@ToString
public final class ProjectileView
{
	private final int id;
	/** The actor it was fired from, or null. */
	private final ActorRef source;
	/** The actor it flies at, or null for a projectile aimed at a tile. */
	private final ActorRef target;
	private final Tile srcTile;
	private final Tile dstTile;
	private final int startCycle;

	public ProjectileView(int id, ActorRef source, ActorRef target, Tile srcTile, Tile dstTile, int startCycle)
	{
		this.id = id;
		this.source = source;
		this.target = target;
		this.srcTile = srcTile;
		this.dstTile = dstTile;
		this.startCycle = startCycle;
	}

	/**
	 * The same projectile on a later tick has the same key: its tiles move with its target, but its
	 * id, start and ends do not.
	 */
	public Object key()
	{
		return Objects.hash(id, startCycle, ends(source), ends(target), srcTile);
	}

	private static Object ends(ActorRef a)
	{
		if (a == null)
		{
			return null;
		}
		return a.isNpc() ? a.key() : a.getKind();
	}
}
