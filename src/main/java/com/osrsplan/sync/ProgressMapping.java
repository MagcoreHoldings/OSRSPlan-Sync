package com.osrsplan.sync;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Quest;
import net.runelite.api.Skill;

final class ProgressMapping
{
	static final String REVISION = "3";
	static final List<Skill> SKILLS = List.of(
		Skill.ATTACK, Skill.DEFENCE, Skill.STRENGTH, Skill.HITPOINTS, Skill.RANGED, Skill.PRAYER,
		Skill.MAGIC, Skill.COOKING, Skill.WOODCUTTING, Skill.FLETCHING, Skill.FISHING, Skill.FIREMAKING,
		Skill.CRAFTING, Skill.SMITHING, Skill.MINING, Skill.HERBLORE, Skill.AGILITY, Skill.THIEVING,
		Skill.SLAYER, Skill.FARMING, Skill.RUNECRAFT, Skill.HUNTER, Skill.CONSTRUCTION, Skill.SAILING);

	// Only the individual Recipe for Disaster parts have independent progress in this revision.
	static final List<Integer> QUESTS = List.of(
		0, 1, 3, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 22, 23, 24, 25, 26,
		27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 42, 44, 45, 46, 47, 48,
		50, 51, 52, 53, 54, 55, 56, 57, 58, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70,
		71, 72, 73, 74, 75, 76, 77, 79, 80, 81, 82, 83, 85, 86, 87, 88, 91, 92, 93, 94,
		95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111,
		112, 113, 114, 115, 116, 118, 119, 120, 121, 122, 123, 124, 125, 126, 127, 128,
		129, 130, 131, 132, 133, 134, 136, 137, 138, 139, 140, 141, 142, 143, 144, 145,
		146, 147, 148, 149, 150, 151, 152, 153, 154, 155, 156, 157, 158, 159, 160, 161,
		162, 163, 165, 167, 168, 169, 180, 2307, 2308, 2309, 2310, 2311, 2312, 2313, 2314,
		2315, 2316, 2338, 2343, 3425, 3450, 3466, 3467, 3512, 3513, 3514, 3515, 3710, 3711,
		3712, 3713, 3937, 5189, 5190, 5191, 7103, 7104, 7105, 7106, 7107, 7133, 9643, 9645,
		13708, 13730, 16414, 16971, 16972, 17229, 17230, 17231, 17315, 17316, 17328);
	static final List<Integer> MINIQUESTS = List.of(
		4, 5, 20, 41, 43, 49, 59, 78, 84, 89, 90, 135, 164, 166, 2306, 3250, 3451, 5194, 17027);

	private static final Map<Integer, Quest> BY_ID = new HashMap<>();
	static
	{
		for (Quest quest : Quest.values())
		{
			if (BY_ID.containsKey(quest.getId())) BY_ID.put(quest.getId(), null);
			else BY_ID.put(quest.getId(), quest);
		}
	}

	static Quest quest(int id) { return BY_ID.get(id); }

	static final ProgressMapping ACTIVE = new ProgressMapping(REVISION, TaskLists.DIARIES, TaskLists.COMBAT, FactLists.ALL);
	static final Set<Integer> CHANGE_HINT_VARPS = ACTIVE.varps;
	static final Set<Integer> CHANGE_HINT_VARBITS = ACTIVE.varbits;

	final String revision;
	final TaskCrosswalk diaries;
	final TaskCrosswalk combat;
	/** Null in a revision from before facts. */
	final FactCrosswalk facts;
	private final Set<Integer> varps;
	private final Set<Integer> varbits;

	ProgressMapping(String revision, TaskCrosswalk diaries, TaskCrosswalk combat, FactCrosswalk facts)
	{
		if (diaries == null || combat == null) throw new IllegalArgumentException("Missing task crosswalk");
		if (revision == null || !revision.matches("[1-9][0-9]{0,18}")
			|| ("1".equals(revision) && (diaries.size() != 0 || combat.size() != 0 || diaries.fullDomain || combat.fullDomain)))
			throw new IllegalArgumentException("Invalid task mapping revision");
		this.revision = revision;
		this.diaries = diaries;
		this.combat = combat;
		this.facts = facts;
		Set<Integer> flags = new HashSet<>(diaries.varbits);
		flags.addAll(combat.varbits);
		varbits = Set.copyOf(flags);
		Set<Integer> masks = new HashSet<>(diaries.varps);
		masks.addAll(combat.varps);
		varps = Set.copyOf(masks);
	}

	/** Only a task prompts an earlier check. Facts, some of which change with every kill, wait for the next regular one. */
	boolean watches(int varbitId, int varpId)
	{
		return varps.contains(varpId) || varbits.contains(varbitId);
	}
}
