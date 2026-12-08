package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/** Where an object or ground item is: its tile and the world view it is in. */
@Getter
@EqualsAndHashCode
@ToString
public final class ScenePoint
{
	private final Tile tile;
	/** The world view id, {@link ActorRef#TOP_LEVEL} for the top-level world. */
	private final int view;

	public ScenePoint(Tile tile, int view)
	{
		this.tile = tile;
		this.view = view;
	}

	public boolean isTopLevel()
	{
		return view == ActorRef.TOP_LEVEL;
	}
}
