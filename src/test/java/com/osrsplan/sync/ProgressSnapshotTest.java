package com.osrsplan.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import okio.ByteString;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProgressSnapshotTest
{
	private static JsonObject crosswalk(List<Integer> ids)
	{
		JsonObject keys = new JsonObject();
		for (int id : ids)
		{
			Quest quest = ProgressMapping.quest(id);
			assertNotNull(quest);
			assertEquals(id, quest.getId());
			String key = quest.getName().toLowerCase(Locale.ROOT).replace("&", "and")
				.replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
			String prefix = "recipe-for-disaster-";
			if (id >= 2308 && id <= 2316)
			{
				assertTrue(key.startsWith(prefix));
				String part = key.substring(prefix.length());
				if (id == 2309)
				{
					assertEquals("wartface-and-bentnoze", part);
					part = "goblin-generals";
				}
				String action = id == 2316 ? "defeating-the-" : id <= 2309 || id == 2311 ? "freeing-the-" : "freeing-";
				key = prefix + action + part;
			}
			keys.addProperty(Integer.toString(id), key);
		}
		assertEquals(ids.size(), keys.size());
		return keys;
	}

	@Test public void revisionThreeMatchesRegistry()
	{
		assertEquals("3", ProgressMapping.REVISION);
		assertEquals(24, ProgressMapping.SKILLS.size());
		assertEquals("attack defence strength hitpoints ranged prayer magic cooking woodcutting fletching fishing firemaking "
			+ "crafting smithing mining herblore agility thieving slayer farming runecraft hunter construction sailing",
			ProgressMapping.SKILLS.stream().map(s -> s.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(" ")));
		assertEquals(201, ProgressMapping.QUESTS.size());
		assertEquals(19, ProgressMapping.MINIQUESTS.size());
		assertEquals(Quest.ANIMAL_MAGNETISM, ProgressMapping.quest(0));
		assertEquals("Cook's Assistant", ProgressMapping.quest(17).getName());
		assertFalse(ProgressMapping.QUESTS.contains(117));
		for (int id = 2307; id <= 2316; id++) assertTrue(ProgressMapping.QUESTS.contains(id));
		JsonObject registry = new JsonObject();
		registry.add("quests", crosswalk(ProgressMapping.QUESTS));
		registry.add("miniquests", crosswalk(ProgressMapping.MINIQUESTS));
		JsonObject diaries = new JsonObject();
		TaskListsTest.keys("diaries").forEach(diaries::addProperty);
		registry.add("diaries", diaries);
		// The combat numbers run from 0 without a gap, so the registry writes them as a list.
		JsonArray combat = new JsonArray();
		TaskListsTest.keys("combat").values().forEach(combat::add);
		registry.add("combat", combat);
		assertEquals("fa663d1d56f5b071469a6801b104b3db5c43a7e59686d0994c33318b41c121f0",
			ByteString.encodeUtf8(registry.toString()).sha256().hex());
	}

	@Test public void tasksAreNeverGuessedFromRewardsCountsOrTiers()
	{
		Set<Integer> varbits = new HashSet<>(), varps = new HashSet<>();
		TaskLists.DIARIES.read(id -> { varbits.add(id); return 0; }, id -> { varps.add(id); return 0; });
		TaskLists.COMBAT.read(id -> { varbits.add(id); return 0; }, id -> { varps.add(id); return 0; });
		Set<Integer> own = new HashSet<>(TaskEvidence.TASK_FLAGS);
		own.addAll(TaskEvidence.COUNT_TO_FIVE);
		assertEquals(own, varbits);
		assertEquals(TaskEvidence.TASK_MASKS, varps);
		assertEquals(varbits, ProgressMapping.CHANGE_HINT_VARBITS);
		assertEquals(varps, ProgressMapping.CHANGE_HINT_VARPS);
	}

	@Test public void mappedTaskValuesUseOnlyGameIdAndCompletion()
	{
		ProgressMapping mapping = TaskCrosswalkTest.sampleMapping();
		ProgressSnapshot snapshot = ProgressSnapshot.read(s -> 1, ProgressSnapshotTest::state,
			id -> 0, id -> id == TaskCrosswalkTest.MASK ? 1 : Integer.MIN_VALUE, 1, mapping).orElseThrow();
		JsonObject body = Fixture.GSON.fromJson(snapshot.json("7", 2), JsonObject.class);
		assertEquals("\"2\"", body.get("mappingRevision").toString());
		assertEquals("{\"coverage\":\"partial\",\"entries\":[{\"id\":\"0\",\"complete\":true}]}", body.get("diaries").toString());
		assertEquals("{\"coverage\":\"complete\",\"entries\":[{\"id\":\"2\",\"complete\":false},{\"id\":\"10\",\"complete\":true}]}",
			body.get("combat").toString());
	}

	static QuestState state(Quest q)
	{
		if (q.getId() == 0) return QuestState.FINISHED;
		if (q.getId() == 17) return QuestState.IN_PROGRESS;
		return QuestState.NOT_STARTED;
	}

	private static void checkSection(JsonObject section, List<Integer> ids, String coverage)
	{
		assertEquals(Set.of("coverage", "entries"), section.keySet());
		assertEquals(coverage, section.get("coverage").getAsString());
		Set<Integer> remaining = new HashSet<>(ids);
		for (JsonElement e : section.getAsJsonArray("entries"))
		{
			JsonObject entry = e.getAsJsonObject();
			assertEquals(Set.of("id", "state"), entry.keySet());
			assertTrue(entry.getAsJsonPrimitive("id").isString());
			int id = entry.get("id").getAsInt();
			assertTrue(remaining.remove(id));
			assertEquals(id == 0 ? "finished" : id == 17 ? "in_progress" : "not_started", entry.get("state").getAsString());
		}
		assertTrue(remaining.isEmpty());
	}

	@Test public void onlyClosedFieldsAndVerifiedIds()
	{
		ProgressSnapshot sample = ProgressSnapshot.read(s -> s == Skill.SAILING ? 200_000_000 : 0,
			ProgressSnapshotTest::state, 1800000000L).orElseThrow();
		String json = sample.json("7", 1);
		assertTrue(json.length() < 16384);
		JsonObject body = Fixture.GSON.fromJson(json, JsonObject.class);
		assertEquals(Set.of("schema", "mappingRevision", "sequence", "observedAt", "skills", "quests", "miniquests", "diaries", "combat", "facts", "turn"), body.keySet());
		assertEquals("\"7\"", body.get("turn").toString());
		assertEquals("only the combat level needs no game variable", "{\"coverage\":\"partial\",\"entries\":[{\"id\":\"3\",\"value\":1}]}", body.get("facts").toString());
		assertEquals("1", body.get("schema").toString());
		assertEquals("\"3\"", body.get("mappingRevision").toString());
		assertEquals("\"1\"", body.get("sequence").toString());
		assertEquals("1800000000", body.get("observedAt").toString());
		JsonArray skills = body.getAsJsonArray("skills");
		assertEquals(24, skills.size());
		for (int i = 0; i < skills.size(); i++)
		{
			JsonObject entry = skills.get(i).getAsJsonObject();
			assertEquals(Set.of("skill", "xp"), entry.keySet());
			assertEquals(ProgressMapping.SKILLS.get(i).name().toLowerCase(Locale.ROOT), entry.get("skill").getAsString());
			assertEquals(i == 23 ? "200000000" : "0", entry.get("xp").toString());
		}
		checkSection(body.getAsJsonObject("quests"), ProgressMapping.QUESTS, "complete");
		checkSection(body.getAsJsonObject("miniquests"), ProgressMapping.MINIQUESTS, "complete");
		checkSection(body.getAsJsonObject("diaries"), List.of(), "unknown");
		checkSection(body.getAsJsonObject("combat"), List.of(), "unknown");
	}

	@Test public void unavailableReadsAreNotGuesses()
	{
		ProgressSnapshot sample = ProgressSnapshot.read(s -> 1, q -> {
			if (q.getId() == 17) return null;
			if (q.getId() == 4) throw new IllegalStateException();
			return state(q);
		}, 1).orElseThrow();
		JsonObject body = Fixture.GSON.fromJson(sample.json("7", 1), JsonObject.class);
		checkSection(body.getAsJsonObject("quests"), except(ProgressMapping.QUESTS, 17), "partial");
		checkSection(body.getAsJsonObject("miniquests"), except(ProgressMapping.MINIQUESTS, 4), "partial");
		ProgressSnapshot empty = ProgressSnapshot.read(s -> 1, q -> null, 1).orElseThrow();
		JsonObject unknown = Fixture.GSON.fromJson(empty.json("7", 1), JsonObject.class);
		for (String name : List.of("quests", "miniquests", "diaries", "combat", "facts"))
			checkSection(unknown.getAsJsonObject(name), List.of(), "unknown");
	}

	private static List<Integer> except(List<Integer> ids, int absent)
	{
		return ids.stream().filter(id -> id != absent).collect(Collectors.toList());
	}
}
