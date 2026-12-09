package com.osrsplan.sync.collect;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import net.runelite.api.WorldView;

/**
 * What a collector may know about an actor named in a game event: the local player, an NPC, or
 * another player. Another player carries nothing but its kind, so no field of theirs can reach an
 * event.
 */
@Getter
@EqualsAndHashCode
@ToString
public final class ActorRef
{
	public static final int TOP_LEVEL = WorldView.TOPLEVEL;

	public enum Kind
	{
		SELF,
		NPC,
		PLAYER
	}

	private static final ActorRef OTHER_PLAYER = new ActorRef(Kind.PLAYER, -1, -1, TOP_LEVEL, -1, -1);

	private final Kind kind;
	/** NPC id, or -1. */
	private final int id;
	/** NPC index in its world view, or -1. */
	private final int idx;
	/** The world view the NPC is in. */
	private final int view;
	/** NPC combat level, or -1. */
	private final int level;
	/** Current animation id (-1 for none); -1 for another player. */
	private final int anim;

	private ActorRef(Kind kind, int id, int idx, int view, int level, int anim)
	{
		this.kind = kind;
		this.id = id;
		this.idx = idx;
		this.view = view;
		this.level = level;
		this.anim = anim;
	}

	public static ActorRef self(int anim)
	{
		return new ActorRef(Kind.SELF, -1, -1, TOP_LEVEL, -1, anim);
	}

	/**
	 * An NPC, with no name: the actor in an event can be an object another plugin made, so a name is read
	 * from the NPC the scene holds at {@code view} and {@code idx} ({@code GameReader.npcDefinition}).
	 */
	public static ActorRef npc(int id, int idx, int view, int level, int anim)
	{
		return new ActorRef(Kind.NPC, id, idx, view, level, anim);
	}

	public static ActorRef npc(int id, int idx)
	{
		return npc(id, idx, TOP_LEVEL, -1, -1);
	}

	/** Any player other than the local one. */
	public static ActorRef player()
	{
		return OTHER_PLAYER;
	}

	public boolean isSelf()
	{
		return kind == Kind.SELF;
	}

	public boolean isNpc()
	{
		return kind == Kind.NPC;
	}

	/** Another player, never the local one. */
	public boolean isPlayer()
	{
		return kind == Kind.PLAYER;
	}

	/** An NPC's world view and index as one key; NPC indexes are only unique within a view. */
	public long key()
	{
		return key(view, idx);
	}

	public static long key(int view, int idx)
	{
		return ((long) view << 32) | (idx & 0xffffffffL);
	}

	public static int viewOf(long key)
	{
		return (int) (key >> 32);
	}

	public static int idxOf(long key)
	{
		return (int) key;
	}
}
