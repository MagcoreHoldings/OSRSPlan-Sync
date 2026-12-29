package com.osrsplan.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;
import static org.junit.Assert.*;

/** The shipped lists against the reviewed table: section, website key, ID, kind, variable, and bit or finished value. */
public class TaskListsTest
{
	private static final class Row
	{
		final String section, key, id;
		final boolean own;
		final int variable, value;

		Row(String[] cells)
		{
			section = cells[0];
			key = cells[1];
			id = cells[2];
			own = cells[3].equals("varbit");
			variable = Integer.parseInt(cells[4]);
			value = Integer.parseInt(cells[5]);
		}
	}

	private static final List<Row> ROWS = new ArrayList<>();
	static
	{
		try (InputStream table = TaskListsTest.class.getResourceAsStream("task-lists.tsv"))
		{
			for (String line : new String(table.readAllBytes(), StandardCharsets.UTF_8).split("\n"))
			{
				ROWS.add(new Row(line.split("\t")));
			}
		}
		catch (IOException error)
		{
			throw new AssertionError(error);
		}
	}

	static Map<String, String> keys(String section)
	{
		Map<String, String> keys = new LinkedHashMap<>();
		for (Row row : ROWS)
		{
			if (row.section.equals(section))
			{
				assertNull(keys.put(row.id, row.key));
			}
		}
		return keys;
	}

	/** What each list reports as done in a game with these values. Anything not listed is zero. */
	private static Set<String> done(Map<Integer, Integer> varbits, Map<Integer, Integer> varps)
	{
		Set<String> done = new TreeSet<>();
		for (Map.Entry<String, TaskCrosswalk> list : Map.of("diaries", TaskLists.DIARIES, "combat", TaskLists.COMBAT).entrySet())
		{
			JsonObject section = list.getValue().read(id -> varbits.getOrDefault(id, 0), id -> varps.getOrDefault(id, 0));
			assertEquals("complete", section.get("coverage").getAsString());
			assertEquals(keys(list.getKey()).size(), section.getAsJsonArray("entries").size());
			for (JsonElement entry : section.getAsJsonArray("entries"))
			{
				if (entry.getAsJsonObject().get("complete").getAsBoolean())
				{
					done.add(list.getKey() + " " + entry.getAsJsonObject().get("id").getAsString());
				}
			}
		}
		return done;
	}

	@Test
	public void listsCoverEveryTask()
	{
		assertEquals(492, TaskLists.DIARIES.size());
		assertEquals(655, TaskLists.COMBAT.size());
		assertEquals(492, keys("diaries").size());
		assertEquals(655, keys("combat").size());
		assertTrue(TaskLists.DIARIES.fullDomain && TaskLists.COMBAT.fullDomain);
	}

	@Test
	public void eachTaskReadsItsOwnPlaceAndNoOther()
	{
		for (Row row : ROWS)
		{
			Map<Integer, Integer> at = Map.of(row.variable, row.own ? row.value : 1 << row.value);
			assertEquals(row.key, Set.of(row.section + " " + row.id), row.own ? done(at, Map.of()) : done(Map.of(), at));
		}
	}

	@Test
	public void noneAndAll()
	{
		assertTrue(done(Map.of(), Map.of()).isEmpty());
		Map<Integer, Integer> varbits = new HashMap<>(), varps = new HashMap<>();
		for (Row row : ROWS)
		{
			if (row.own)
			{
				varbits.put(row.variable, row.value);
			}
			else
			{
				varps.put(row.variable, -1);
			}
		}
		assertEquals(492 + 655, done(varbits, varps).size());
	}

	@Test
	public void countedKaramjaTasksNeedAllFive()
	{
		for (int id : List.of(VarbitID.ATJUN_EASY_BANANA, VarbitID.ATJUN_EASY_SEAWEED, VarbitID.ATJUN_HARD_PALM))
		{
			for (int count = 1; count < 5; count++)
			{
				assertTrue(done(Map.of(id, count), Map.of()).isEmpty());
			}
			assertEquals(Set.of("diaries " + (10_000_000 + id)), done(Map.of(id, 5), Map.of()));
			int beyond = id;
			JsonObject section = TaskLists.DIARIES.read(any -> any == beyond ? 6 : 0, any -> 0);
			assertEquals("partial", section.get("coverage").getAsString());
			assertEquals(491, section.getAsJsonArray("entries").size());
		}
	}

	@Test
	public void oneUnreadableVariableLeavesOutItsTasksAndTheListIsNotFull()
	{
		int missing = VarPlayerID.KOUREND_ACHIEVEMENT_DIARY2;
		long tasks = ROWS.stream().filter(row -> !row.own && row.variable == missing).count();
		JsonObject section = TaskLists.DIARIES.read(id -> 0, id -> {
			if (id == missing)
			{
				throw new IllegalStateException();
			}
			return 0;
		});
		assertEquals("partial", section.get("coverage").getAsString());
		assertEquals(492 - tasks, section.getAsJsonArray("entries").size());
		for (JsonElement entry : section.getAsJsonArray("entries"))
		{
			assertNotEquals(missing, entry.getAsJsonObject().get("id").getAsInt() / 100);
		}
	}
}
