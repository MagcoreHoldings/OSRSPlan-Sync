package com.osrsplan.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;
import static org.junit.Assert.*;

/** The shipped facts against the reviewed table: number, website key, type, largest value, kind, variable, what it is sent with, how it is read, what 0 proves. */
public class FactListsTest
{
	private static final class Row
	{
		final int id, max, variable, base;
		final String key, kind, read, zero;
		final boolean yesNo;

		Row(String[] cells)
		{
			id = Integer.parseInt(cells[0]);
			key = cells[1];
			yesNo = cells[2].equals("bool");
			max = Integer.parseInt(cells[3]);
			kind = cells[4];
			variable = cells[5].isEmpty() ? -1 : Integer.parseInt(cells[5]);
			base = cells[6].isEmpty() ? -1 : Integer.parseInt(cells[6]);
			read = cells[7];
			zero = cells[8];
		}

		int argument()
		{
			return Integer.parseInt(read.substring(read.indexOf(':') + 1));
		}

		/** What the game holds for this value. */
		int raw(int value)
		{
			if (read.startsWith("bit:"))
			{
				return value << argument();
			}
			if (read.startsWith("ge:") || read.startsWith("eq:"))
			{
				return value == 1 ? argument() : argument() - 1;
			}
			return value;
		}
	}

	private static final List<Row> ROWS = new ArrayList<>();
	static
	{
		try (InputStream table = FactListsTest.class.getResourceAsStream("account-facts.tsv"))
		{
			for (String line : new String(table.readAllBytes(), StandardCharsets.UTF_8).split("\n"))
			{
				ROWS.add(new Row(line.split("\t", -1)));
			}
		}
		catch (IOException error)
		{
			throw new AssertionError(error);
		}
	}

	private final Map<Integer, Integer> varbits = new HashMap<>(), varps = new HashMap<>();

	private Map<Integer, Integer> read(int combat)
	{
		JsonObject section = FactLists.ALL.read(combat, id -> varbits.getOrDefault(id, 0), id -> varps.getOrDefault(id, 0));
		Map<Integer, Integer> values = new TreeMap<>();
		for (JsonElement entry : section.getAsJsonArray("entries"))
		{
			JsonObject fact = entry.getAsJsonObject();
			assertEquals(2, fact.size());
			assertTrue(fact.getAsJsonPrimitive("id").isString() && fact.getAsJsonPrimitive("value").isNumber());
			assertNull(values.put(fact.get("id").getAsInt(), fact.get("value").getAsInt()));
		}
		assertEquals(values.isEmpty() ? "unknown" : values.size() == ROWS.size() ? "complete" : "partial", section.get("coverage").getAsString());
		return values;
	}

	private void put(Row row, int raw)
	{
		(row.kind.equals("varp") ? varps : varbits).put(row.variable, raw);
	}

	@Test
	public void everyFactOfTheTable()
	{
		assertEquals(835, ROWS.size());
		assertEquals(835, FactLists.ALL.size());
	}

	@Test
	public void nothingReadIsNotNothingDone()
	{
		Map<Integer, Integer> values = read(0);
		for (Row row : ROWS)
		{
			assertEquals(row.key, row.zero.equals("always") ? Integer.valueOf(0) : null, values.get(row.id));
		}
		JsonObject none = FactLists.ALL.read(0, id -> {
			throw new IllegalStateException();
		}, id -> {
			throw new IllegalStateException();
		});
		assertEquals("{\"coverage\":\"unknown\",\"entries\":[]}", none.toString());
	}

	/** The value of one fact changes no other. Facts on the same variable become known with it, and then they are 0. */
	@Test
	public void eachFactReadsItsOwnValueAndNoOther()
	{
		for (Row row : ROWS)
		{
			varbits.clear();
			varps.clear();
			Map<Integer, Integer> nothing = read(0);
			int value = row.yesNo ? 1 : Math.min(row.max, 2 + row.id % 2);
			if (row.kind.equals("client"))
			{
				nothing.put(row.id, value);
				assertEquals(nothing, read(value));
				continue;
			}
			put(row, row.raw(value));
			Map<Integer, Integer> values = read(0);
			assertEquals(row.key, Integer.valueOf(value), values.get(row.id));
			for (Row other : ROWS)
			{
				if (other == row)
				{
					continue;
				}
				Integer expected = nothing.get(other.id);
				if (other.kind.equals(row.kind) && other.variable == row.variable)
				{
					int raw = row.raw(value);
					if (other.read.startsWith("bit:"))
					{
						expected = raw >>> other.argument() & 1;
					}
					else if (other.read.startsWith("ge:"))
					{
						expected = raw >= other.argument() ? 1 : 0;
					}
					else if (other.read.startsWith("eq:"))
					{
						expected = raw == other.argument() ? 1 : 0;
					}
					else
					{
						expected = raw >= 0 && raw <= other.max ? raw : null;
					}
				}
				else if (expected == null && other.zero.equals("base") && row.kind.equals("varp") && other.base == row.variable)
				{
					expected = 0;
				}
				assertEquals(row.key + " changes " + other.key, expected, values.get(other.id));
			}
		}
	}

	@Test
	public void zeroCountsOnlyWithProofThatItWasSent()
	{
		for (Row row : ROWS)
		{
			if (row.kind.equals("client") || row.zero.equals("always"))
			{
				continue;
			}
			varbits.clear();
			varps.clear();
			assertNull(row.key, read(0).get(row.id));
			// Another value on the same player variable shows that it arrived.
			varps.put(row.base, row.read.startsWith("bit:") ? 1 << (row.argument() + 1) % 32 : 1);
			Integer value = read(0).get(row.id);
			if (row.zero.equals("sent"))
			{
				assertEquals("its own value, so 1 is 1", Integer.valueOf(1), value);
			}
			else
			{
				assertEquals(row.key, Integer.valueOf(0), value);
			}
		}
	}

	@Test
	public void impossibleValuesAreUnknown()
	{
		for (Row row : ROWS)
		{
			if (row.read.startsWith("bit:") || row.read.contains(":") || row.kind.equals("client"))
			{
				continue;
			}
			varbits.clear();
			varps.clear();
			put(row, -1);
			assertNull(row.key, read(0).get(row.id));
			if (row.max == Integer.MAX_VALUE)
			{
				continue;
			}
			put(row, row.max);
			assertEquals(row.key, Integer.valueOf(row.max), read(0).get(row.id));
			put(row, row.max + 1);
			assertNull(row.key, read(0).get(row.id));
		}
		assertNull(read(127).get(3));
		assertEquals(Integer.valueOf(126), read(126).get(3));
	}

	@Test
	public void theLastBitOfAWordIsABit()
	{
		for (Row row : ROWS)
		{
			if (row.read.startsWith("bit:"))
			{
				put(row, -1);
			}
		}
		Map<Integer, Integer> values = read(0);
		int bits = 0;
		for (Row row : ROWS)
		{
			if (row.read.startsWith("bit:") && ++bits > 0)
			{
				assertEquals(row.key, Integer.valueOf(1), values.get(row.id));
			}
		}
		assertEquals(421, bits);
	}

	@Test
	public void barbarianAssaultPointsAboveFiveHundredAndEleven()
	{
		varbits.put(VarbitID.BARBASSAULT_POINTS_ATTACKER_BASE, 300);
		varbits.put(VarbitID.BARBASSAULT_POINTS_ATTACKER_EXTRA, 2);
		assertEquals(Integer.valueOf(1324), read(0).get(701));
		varbits.put(VarbitID.BARBASSAULT_POINTS_ATTACKER_BASE, 0);
		assertEquals(Integer.valueOf(1024), read(0).get(701));
	}

	private static JsonObject snapshot(QuestState quest, int boost)
	{
		return Fixture.GSON.fromJson(ProgressSnapshot.read(skill -> skill == Skill.ATTACK || skill == Skill.STRENGTH ? 13_034_431 : 1_154,
			q -> quest, id -> 0, id -> id == VarPlayerID.QP ? boost : 0, 1, ProgressMapping.ACTIVE).orElseThrow().json("0", 1), JsonObject.class);
	}

	@Test
	public void factsWaitUntilTheCharacterHasLoaded()
	{
		assertEquals("{\"coverage\":\"unknown\",\"entries\":[]}", snapshot(QuestState.NOT_STARTED, 0).get("facts").toString());
		JsonObject loaded = snapshot(QuestState.IN_PROGRESS, 7).getAsJsonObject("facts");
		assertTrue(loaded.toString().contains("{\"id\":\"4\",\"value\":7}"));
		assertTrue("levels stop at 99", ProgressSnapshot.read(skill -> 200_000_000, q -> QuestState.FINISHED, id -> 0, id -> 0, 1, ProgressMapping.ACTIVE)
			.orElseThrow().json("0", 1).contains("{\"id\":\"3\",\"value\":126}"));
		assertTrue("99 attack and strength, 10 in the rest", loaded.toString().contains("{\"id\":\"3\",\"value\":70}"));
	}

	@Test
	public void hardModeAndNormalCountsAreDifferentFacts()
	{
		Map<String, Row> keys = new HashMap<>();
		ROWS.forEach(row -> assertNull(keys.put(row.key, row)));
		for (String[] pair : new String[][]{{"chambers-of-xeric", "chambers-of-xeric-challenge-mode"}, {"the-gauntlet", "the-corrupted-gauntlet"},
			{"theatre-of-blood", "theatre-of-blood-hard-mode"}, {"tombs-of-amascut", "tombs-of-amascut-expert-mode"}})
		{
			Row normal = keys.get("kills." + pair[0]), hard = keys.get("kills." + pair[1]);
			for (Row one : List.of(normal, hard))
			{
				varps.clear();
				put(one, 41);
				assertEquals(pair[0], one == normal ? Integer.valueOf(41) : null, read(0).get(normal.id));
				assertEquals(pair[1], one == hard ? Integer.valueOf(41) : null, read(0).get(hard.id));
			}
		}
		// The numbers the game itself uses, so that a swap in the table cannot agree with a swap in the list.
		assertEquals(VarPlayerID.TOTAL_COMPLETED_THEATREOFBLOOD_HARD, keys.get("kills.theatre-of-blood-hard-mode").variable);
		assertEquals(VarPlayerID.TOTAL_COMPLETED_THEATREOFBLOOD, keys.get("kills.theatre-of-blood").variable);
	}
}
