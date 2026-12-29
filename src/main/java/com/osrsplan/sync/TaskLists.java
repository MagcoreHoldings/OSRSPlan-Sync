package com.osrsplan.sync;

import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;

/** Where the game keeps each task. Generated: a task is never moved or renumbered, a change needs a new mapping revision. */
final class TaskLists
{
	private static final int OWN_VALUE = 10_000_000;

	static final TaskCrosswalk DIARIES = new TaskCrosswalk(true, all(
		bits(VarPlayerID.VARROCK_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.VARROCK_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
		bits(VarPlayerID.KANDARIN_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.KANDARIN_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
		bits(VarPlayerID.MORYTANIA_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30),
		bits(VarPlayerID.MORYTANIA_ACHIEVEMENT_DIARY2,
			1, 2, 3, 4, 5, 6, 7, 8),
		bits(VarPlayerID.WESTERN_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.WESTERN_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 12, 13, 14),
		bits(VarPlayerID.FREMENNIK_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 17, 18, 19, 20, 21, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.FREMENNIK_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4),
		bits(VarPlayerID.FALADOR_ACHIEVEMENT_DIARY,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.FALADOR_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10),
		bits(VarPlayerID.WILDERNESS_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.WILDERNESS_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 5, 7, 8, 9, 10, 11),
		bits(VarPlayerID.LUMB_DRAY_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.LUMB_DRAY_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
		bits(VarPlayerID.ARDOUNGE_ACHIEVEMENT_DIARY,
			0, 1, 2, 4, 5, 6, 7, 9, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.ARDOUNGE_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13),
		bits(VarPlayerID.DESERT_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.DESERT_ACHIEVEMENT_DIARY2,
			0, 1, 2, 4, 5, 6, 7, 8),
		bits(VarPlayerID.ATJUN_TASKS_4,
			1, 2, 3, 4, 5),
		bits(VarPlayerID.KOUREND_ACHIEVEMENT_DIARY,
			1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31),
		bits(VarPlayerID.KOUREND_ACHIEVEMENT_DIARY2,
			0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
		values(1,
			VarbitID.ATJUN_EASY_SWING, VarbitID.ATJUN_EASY_GOLD, VarbitID.ATJUN_EASY_BOAT_SARIM,
			VarbitID.ATJUN_EASY_BOAT_ARDY, VarbitID.ATJUN_EASY_CAIRN, VarbitID.ATJUN_EASY_FISHING,
			VarbitID.ATJUN_EASY_TZHAAR, VarbitID.ATJUN_EASY_JOGRE, VarbitID.ATJUN_MED_AGILITY, VarbitID.ATJUN_MED_VOLCANO,
			VarbitID.ATJUN_MED_CRANDOR, VarbitID.ATJUN_MED_CART, VarbitID.ATJUN_MED_CLEANUP, VarbitID.ATJUN_MED_SPIDER,
			VarbitID.ATJUN_MED_TOPAZ, VarbitID.ATJUN_MED_TEAK, VarbitID.ATJUN_MED_MAHOGANY, VarbitID.ATJUN_MED_KARAMBWAN,
			VarbitID.ATJUN_MED_MACHETTE, VarbitID.ATJUN_MED_GLIDER, VarbitID.ATJUN_MED_FARMING, VarbitID.ATJUN_MED_GRAAHK,
			VarbitID.ATJUN_MED_SHILO_VINES, VarbitID.ATJUN_MED_SHILO_LAVA, VarbitID.ATJUN_MED_SHILO_STAIRS,
			VarbitID.ATJUN_MED_KHAZARD, VarbitID.ATJUN_MED_CHARTER, VarbitID.ATJUN_HARD_FIGHTPITS,
			VarbitID.ATJUN_HARD_FIGHTCAVE, VarbitID.ATJUN_HARD_OOMLIE, VarbitID.ATJUN_HARD_NATURE,
			VarbitID.ATJUN_HARD_KARAMBWAN, VarbitID.ATJUN_HARD_DEATHWING, VarbitID.ATJUN_HARD_XBOW,
			VarbitID.ATJUN_HARD_DURADEL, VarbitID.ATJUN_HARD_DRAGON),
		values(5,
			VarbitID.ATJUN_EASY_BANANA, VarbitID.ATJUN_EASY_SEAWEED, VarbitID.ATJUN_HARD_PALM)));

	static final TaskCrosswalk COMBAT = new TaskCrosswalk(true, all(
		range(0, 31, VarPlayerID.CA_TASK_COMPLETED_0),
		range(32, 63, VarPlayerID.CA_TASK_COMPLETED_1),
		range(64, 95, VarPlayerID.CA_TASK_COMPLETED_2),
		range(96, 127, VarPlayerID.CA_TASK_COMPLETED_3),
		range(128, 159, VarPlayerID.CA_TASK_COMPLETED_4),
		range(160, 191, VarPlayerID.CA_TASK_COMPLETED_5),
		range(192, 223, VarPlayerID.CA_TASK_COMPLETED_6),
		range(224, 255, VarPlayerID.CA_TASK_COMPLETED_7),
		range(256, 287, VarPlayerID.CA_TASK_COMPLETED_8),
		range(288, 319, VarPlayerID.CA_TASK_COMPLETED_9),
		range(320, 351, VarPlayerID.CA_TASK_COMPLETED_10),
		range(352, 383, VarPlayerID.CA_TASK_COMPLETED_11),
		range(384, 415, VarPlayerID.CA_TASK_COMPLETED_12),
		range(416, 447, VarPlayerID.CA_TASK_COMPLETED_13),
		range(448, 479, VarPlayerID.CA_TASK_COMPLETED_14),
		range(480, 511, VarPlayerID.CA_TASK_COMPLETED_15),
		range(512, 543, VarPlayerID.CA_TASK_COMPLETED_16),
		range(544, 575, VarPlayerID.CA_TASK_COMPLETED_17),
		range(576, 607, VarPlayerID.CA_TASK_COMPLETED_18),
		range(608, 639, VarPlayerID.CA_TASK_COMPLETED_19),
		range(640, 654, VarPlayerID.CA_TASK_COMPLETED_20)));

	private TaskLists()
	{
	}

	@SafeVarargs
	private static TaskEvidence[] all(Stream<TaskEvidence>... parts)
	{
		return Stream.of(parts).flatMap(part -> part).toArray(TaskEvidence[]::new);
	}

	/** Diary tasks kept as one bit each. The game has no number for them, so the ID is the variable times 100, plus the bit. */
	private static Stream<TaskEvidence> bits(int varp, int... indexes)
	{
		return IntStream.of(indexes).mapToObj(bit -> TaskEvidence.bit(Integer.toString(varp * 100 + bit), varp, bit));
	}

	/** Karamja tasks with a value of their own, done when it reaches the given number. */
	private static Stream<TaskEvidence> values(int finished, int... varbits)
	{
		return IntStream.of(varbits).mapToObj(id -> TaskEvidence.value(Integer.toString(OWN_VALUE + id), id, finished));
	}

	/** Combat tasks have the game's own numbers, 32 to a variable. */
	private static Stream<TaskEvidence> range(int first, int last, int varp)
	{
		return IntStream.rangeClosed(first, last).mapToObj(id -> TaskEvidence.bit(Integer.toString(id), varp, id % Integer.SIZE));
	}
}
