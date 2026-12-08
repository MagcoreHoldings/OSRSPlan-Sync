package com.osrsplan.sync.collect;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.client.game.NpcUtil;

/**
 * A stand-in for RuneLite's {@code NpcUtil.isDying}, with the same fixed lists as runelite-client
 * 1.13.9, so tests see the NPCs it never counts as dying instead of a stubbed answer. The runtime
 * lists RuneLite can fetch are left empty.
 */
public final class NpcUtilModel
{
	/** Never dying: rockslugs, gargoyles, lizards, zygomites, the Kalphite Queen's first form, chompy birds, ents and more. */
	public static final Set<Integer> NEVER = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		412, 421, 422, 458, 459, 460, 461, 462, 463, 476, 537, 682, 911, 963, 1024, 1072, 1073, 1134, 1475, 1543,
		1605, 1606, 1607, 1608, 3313, 3509, 3897, 3898, 3899, 3996, 3997, 3998, 4484, 4863, 5353, 5354, 6333,
		6334, 6335, 6337, 6338, 6346, 6394, 6395, 6396, 6398, 6399, 6477, 6594, 6600, 6601, 6611, 7234, 7392,
		7407, 7797, 7884, 7888, 8194, 10955, 10956, 11993, 12076, 12823)));

	/** Always dying. */
	public static final Set<Integer> ALWAYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		413, 7408, 7885, 7889, 8341, 8613, 8622, 9424, 9433, 10401, 10769, 10773)));

	public static final int ROCKSLUG = 421;
	public static final int CHOMPY_BIRD = 1475;
	public static final int ENT = 6594;
	/** The NPC param that hides a death from RuneLite. */
	static final int DEATH_HIDER_PARAM = 1799;

	private NpcUtilModel()
	{
	}

	/** A mocked {@link NpcUtil} whose {@code isDying} follows {@link #isDying}. */
	public static NpcUtil npcUtil()
	{
		NpcUtil util = mock(NpcUtil.class);
		when(util.isDying(any())).thenAnswer(inv -> isDying(inv.getArgument(0)));
		return util;
	}

	public static boolean isDying(NPC npc)
	{
		int id = npc.getId();
		if (NEVER.contains(id))
		{
			return false;
		}
		if (ALWAYS.contains(id))
		{
			return true;
		}
		if (id == 9050)
		{
			return npc.isDead();
		}
		if (id == 13685)
		{
			return npc.getHealthRatio() == 0;
		}
		NPCComposition c = npc.getTransformedComposition();
		if (c == null)
		{
			return false;
		}
		boolean attackable = c.getActions() != null && Arrays.asList(c.getActions()).contains("Attack");
		return attackable && npc.isDead() && c.getIntValue(DEATH_HIDER_PARAM) == 0;
	}
}
