package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/** An NPC as one {@code fight} tick reads it. */
@Getter
@EqualsAndHashCode
@ToString
public final class NpcView
{
	private final int idx;
	private final int view;
	private final int id;
	private final int anim;
	/** A spot animation on the NPC, or -1 for none. */
	private final int gfx;
	/** The NPC's tile (the template tile inside an instance), or null when unknown. */
	private final Tile tile;
	/** Whether the NPC's interacting target is the local player. */
	private final boolean targetsLocal;

	public NpcView(int idx, int view, int id, int anim, int gfx, Tile tile, boolean targetsLocal)
	{
		this.idx = idx;
		this.view = view;
		this.id = id;
		this.anim = anim;
		this.gfx = gfx;
		this.tile = tile;
		this.targetsLocal = targetsLocal;
	}

	public long key()
	{
		return ActorRef.key(view, idx);
	}
}
