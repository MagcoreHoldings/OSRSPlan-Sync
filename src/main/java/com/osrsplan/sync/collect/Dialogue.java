package com.osrsplan.sync.collect;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/**
 * An open conversation: the chatbox shows an NPC speaking, the player speaking, or a choice of
 * replies. The speaking NPC is known only while its chat head is shown.
 */
@Getter
@EqualsAndHashCode
@ToString
public final class Dialogue
{
	/** A conversation in which no NPC chat head is shown. */
	public static final Dialogue OPEN = new Dialogue(-1, -1);

	/** The id of the NPC whose chat head is shown, or -1. */
	private final int npcId;
	/** The index of the NPC whose chat head is shown, when the client gives an index instead, or -1. */
	private final int npcIdx;

	public Dialogue(int npcId, int npcIdx)
	{
		this.npcId = npcId;
		this.npcIdx = npcIdx;
	}

	/**
	 * Whether the conversation is with {@code npc}: its chat head is shown, or the local player is
	 * interacting with it, as when talking to it.
	 */
	public boolean isWith(NpcView npc, boolean localTarget)
	{
		return localTarget
			|| (npcId != -1 && npc.getId() == npcId)
			|| (npcIdx != -1 && npc.getView() == ActorRef.TOP_LEVEL && npc.getIdx() == npcIdx);
	}
}
