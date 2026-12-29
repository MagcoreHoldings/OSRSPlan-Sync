package com.osrsplan.sync;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;
import static org.junit.Assert.*;

public class TaskCrosswalkTest
{
	static final int FLAG = VarbitID.ATJUN_EASY_SWING;
	static final int MASK = VarPlayerID.ARDOUNGE_ACHIEVEMENT_DIARY;
	private static final TaskEvidence FIRST = TaskEvidence.value("2", FLAG, 1);
	private static final TaskEvidence SECOND = TaskEvidence.bit("10", VarPlayerID.CA_TASK_COMPLETED_20, 31);
	private static final String FIRST_TRUE = "{\"id\":\"2\",\"complete\":true}";
	private static final String SECOND_FALSE = "{\"id\":\"10\",\"complete\":false}";
	private static final IntUnaryOperator MISSING = id -> {
		throw new IllegalStateException();
	};

	static ProgressMapping sampleMapping()
	{
		return new ProgressMapping("2", new TaskCrosswalk(false, TaskEvidence.bit("0", MASK, 0)),
			new TaskCrosswalk(true, SECOND, FIRST), null);
	}

	private static void check(JsonObject actual, String coverage, String... entries)
	{
		assertEquals("{\"coverage\":\"" + coverage + "\",\"entries\":[" + String.join(",", entries) + "]}", actual.toString());
	}

	@Test
	public void coverageUsesReadableEntriesAndReviewedDomainSize()
	{
		TaskCrosswalk full = new TaskCrosswalk(true, SECOND, FIRST);
		check(full.read(id -> 1, id -> 0), "complete", FIRST_TRUE, SECOND_FALSE);
		check(new TaskCrosswalk(false, FIRST, SECOND).read(id -> 1, id -> 0), "partial", FIRST_TRUE, SECOND_FALSE);
		check(new TaskCrosswalk(true).read(MISSING, MISSING), "unknown");
		check(full.read(MISSING, MISSING), "unknown");
		check(full.read(id -> 1, MISSING), "partial", FIRST_TRUE);
		check(full.read(MISSING, id -> 0), "partial", SECOND_FALSE);
		check(full.read(id -> 1, id -> -1), "complete", FIRST_TRUE, "{\"id\":\"10\",\"complete\":true}");
		for (int invalid : List.of(-1, Integer.MIN_VALUE, 2, Integer.MAX_VALUE))
		{
			check(full.read(id -> invalid, id -> 0), "partial", SECOND_FALSE);
		}
	}

	@Test
	public void readFailuresAreLocalToOneTask()
	{
		int other = VarbitID.ATJUN_EASY_GOLD;
		TaskCrosswalk tasks = new TaskCrosswalk(true, FIRST, TaskEvidence.value("0", other, 1));
		check(tasks.read(id -> {
			if (id == other)
			{
				throw new IllegalStateException();
			}
			assertEquals(FLAG, id);
			return 1;
		}, MISSING), "partial", FIRST_TRUE);
	}

	@Test
	public void allThirtyTwoCompletionBitsAreData()
	{
		TaskEvidence[] rules = new TaskEvidence[Integer.SIZE];
		for (int bit = 0; bit < rules.length; bit++)
		{
			rules[bit] = TaskEvidence.bit(Integer.toString(bit), VarPlayerID.CA_TASK_COMPLETED_0, bit);
		}
		TaskCrosswalk tasks = new TaskCrosswalk(true, rules);
		checkWord(tasks, 0xffff_ffff, bit -> true);
		checkWord(tasks, 0x8000_0000, bit -> bit == 31);
		checkWord(tasks, 0x8000_0001, bit -> bit == 0 || bit == 31);
		checkWord(tasks, 0x7fff_ffff, bit -> bit != 31);
		checkWord(tasks, 0xffff_fffe, bit -> bit != 0);
		check(tasks.read(MISSING, MISSING), "unknown");
	}

	private static void checkWord(TaskCrosswalk tasks, int word, IntPredicate expected)
	{
		JsonObject section = tasks.read(MISSING, id -> {
			assertEquals(VarPlayerID.CA_TASK_COMPLETED_0, id);
			return word;
		});
		assertEquals("complete", section.get("coverage").getAsString());
		assertEquals(Integer.SIZE, section.getAsJsonArray("entries").size());
		for (int bit = 0; bit < Integer.SIZE; bit++)
		{
			JsonObject entry = section.getAsJsonArray("entries").get(bit).getAsJsonObject();
			assertEquals(Integer.toString(bit), entry.get("id").getAsString());
			assertEquals("bit " + bit + " of " + Integer.toHexString(word), expected.test(bit), entry.get("complete").getAsBoolean());
		}
	}

	@Test
	public void unavailableWordOmitsOnlyItsOwnTasks()
	{
		TaskCrosswalk tasks = new TaskCrosswalk(true, TaskEvidence.bit("0", VarPlayerID.CA_TASK_COMPLETED_0, 0),
			TaskEvidence.bit("1", VarPlayerID.CA_TASK_COMPLETED_0, 31), SECOND);
		check(tasks.read(MISSING, id -> {
			if (id == VarPlayerID.CA_TASK_COMPLETED_0)
			{
				throw new IllegalStateException("unavailable");
			}
			assertEquals(VarPlayerID.CA_TASK_COMPLETED_20, id);
			return 0;
		}), "partial", SECOND_FALSE);
		check(tasks.read(MISSING, MISSING), "unknown");
	}

	@Test
	public void bitThirtyOneIsNotASignOrAdjacentBitTest()
	{
		TaskEvidence[] rules = {TaskEvidence.bit("4294967295", MASK, 31), TaskEvidence.bit("0", MASK, 0)};
		TaskCrosswalk tasks = new TaskCrosswalk(true, rules);
		rules[0] = FIRST;
		check(tasks.read(MISSING, id -> {
			assertEquals(MASK, id);
			return Integer.MIN_VALUE;
		}), "complete",
			"{\"id\":\"0\",\"complete\":false}", "{\"id\":\"4294967295\",\"complete\":true}");
		check(tasks.read(MISSING, id -> 1), "complete",
			"{\"id\":\"0\",\"complete\":true}", "{\"id\":\"4294967295\",\"complete\":false}");
	}

	private static void refused(Runnable action)
	{
		try
		{
			action.run();
			fail("Expected invalid evidence to be rejected");
		}
		catch (IllegalArgumentException expected)
		{
		}
	}

	@Test
	public void missingRulesAndDomainsAreRejected()
	{
		refused(() -> new TaskCrosswalk(true, (TaskEvidence[]) null));
		refused(() -> new TaskCrosswalk(true, FIRST, null));
		refused(() -> new ProgressMapping(null, TaskLists.DIARIES, TaskLists.COMBAT, null));
		refused(() -> new ProgressMapping("2", null, TaskLists.COMBAT, null));
		refused(() -> new ProgressMapping("2", TaskLists.DIARIES, null, null));
	}

	@Test
	public void onlyCanonicalGameIdsAndValidBitIndexes()
	{
		for (String id : List.of("", "00", "01", "1.0", "-1", "+1", " 1", "2\n", "１", "4294967296", "10000000000"))
		{
			refused(() -> TaskEvidence.value(id, FLAG, 1));
		}
		refused(() -> TaskEvidence.bit(null, MASK, 0));
		refused(() -> TaskEvidence.bit("0", MASK, -1));
		refused(() -> TaskEvidence.bit("0", MASK, 32));
		refused(() -> new TaskCrosswalk(true, FIRST, TaskEvidence.bit("2", MASK, 1)));
		refused(() -> new ProgressMapping("1", new TaskCrosswalk(false), new TaskCrosswalk(false, FIRST), null));
		refused(() -> new ProgressMapping("1", new TaskCrosswalk(true), new TaskCrosswalk(false), null));
	}

	@Test
	public void tierRewardPointsCountsAndFiltersAreNotEvidence()
	{
		for (int id : List.of(VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarbitID.STARTED_KOUREND_DIARY,
			VarbitID.KARAMJA_ELITE_REWARD, VarbitID.WILDERNESS_DIARY_ANY_COMPLETE, VarbitID.CA_POINTS,
			VarbitID.CA_TIER_STATUS_MASTER, VarbitID.CA_TOTAL_TASKS_COMPLETED_EASY, VarbitID.CA_THRESHOLD_MEDIUM,
			VarbitID.CA_TOTAL_TASKS_COMPLETED_YAMA, VarbitID.CA_LAMP_CLAIMED_EASY, VarbitID.CA_TASK_FILTER_COMPLETED,
			VarbitID.CA_LAST_REWARD_TIER_SELECTED, VarbitID.CA_TASK_POPUP, VarbitID.ATJUN_EASY_REWARD,
			VarbitID.ATJUN_EASY_DONE, VarbitID.ATJUN_MED_REWARD, VarbitID.ATJUN_MED_DONE, VarbitID.ATJUN_HARD_REWARD,
			VarbitID.ATJUN_HARD_DONE, -1))
		{
			for (int finished : List.of(1, 5))
			{
				refused(() -> TaskEvidence.value("1", id, finished));
			}
		}
		for (int id : List.of(VarPlayerID.ACHIEVEMENT_DIARY_REWARDS, VarPlayerID.ACHIEVEMENT_DIARY_REWARDS2,
			VarPlayerID.ACHIEVEMENT_DIARY_TASKCOUNTS6, VarPlayerID.CA_GENERAL, VarPlayerID.CA_BOSS_TASKS14,
			VarPlayerID.CA_THRESHOLDS2, VarPlayerID.KOUREND_ACHIEVEMENT_DIARY_MULTISTAGE, -1))
		{
			refused(() -> TaskEvidence.bit("1", id, 0));
		}
		for (int notTask : List.of(0, 6, 7, 8, 31))
		{
			refused(() -> TaskEvidence.bit("1", VarPlayerID.ATJUN_TASKS_4, notTask));
		}
		for (int finished : List.of(0, 2, 5))
		{
			refused(() -> TaskEvidence.value("1", FLAG, finished));
		}
		refused(() -> TaskEvidence.value("1", VarbitID.ATJUN_EASY_BANANA, 1));
	}
}
