package com.osrsplan.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;
import net.runelite.api.Experience;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import okio.ByteString;

final class ProgressSnapshot
{
	private final JsonObject values;
	final ByteString digest;
	final long observedAt;
	/** Something shows that the character has begun, so a zero is a zero. */
	final boolean loaded;

	private ProgressSnapshot(JsonObject values, long observedAt, boolean loaded)
	{
		this.loaded = loaded;
		this.values = values;
		this.observedAt = observedAt;
		digest = ByteString.encodeUtf8(values.toString()).sha256();
	}

	static Optional<ProgressSnapshot> read(ToIntFunction<Skill> experience, Function<Quest, QuestState> state, long observedAt)
	{
		IntUnaryOperator unavailable = id -> {
			throw new IllegalStateException("No task reader");
		};
		return read(experience, state, unavailable, unavailable, observedAt, ProgressMapping.ACTIVE);
	}

	static Optional<ProgressSnapshot> read(ToIntFunction<Skill> experience, Function<Quest, QuestState> state,
		IntUnaryOperator varbits, IntUnaryOperator varps, long observedAt, ProgressMapping mapping)
	{
		JsonArray skills = new JsonArray();
		boolean initialized = false;
		Map<Skill, Integer> levels = new EnumMap<>(Skill.class);
		for (Skill skill : ProgressMapping.SKILLS)
		{
			int xp;
			try
			{
				xp = experience.applyAsInt(skill);
			}
			catch (RuntimeException unavailable)
			{
				return Optional.empty();
			}
			if (xp < 0 || xp > 200_000_000)
			{
				return Optional.empty();
			}
			initialized |= xp != 0;
			levels.put(skill, Math.min(Experience.MAX_REAL_LEVEL, Experience.getLevelForXp(xp)));
			JsonObject entry = new JsonObject();
			entry.addProperty("skill", skill.name().toLowerCase(Locale.ROOT));
			entry.addProperty("xp", xp);
			skills.add(entry);
		}
		if (!initialized)
		{
			return Optional.empty();
		}

		JsonObject values = new JsonObject();
		values.addProperty("schema", 1);
		values.addProperty("mappingRevision", mapping.revision);
		values.add("skills", skills);
		values.add("quests", quests(ProgressMapping.QUESTS, state));
		values.add("miniquests", quests(ProgressMapping.MINIQUESTS, state));
		JsonObject diaries = mapping.diaries.read(varbits, varps);
		JsonObject combat = mapping.combat.read(varbits, varps);
		// Quests and tasks reach the client together. If neither shows anything begun, the zeros may only mean "not loaded yet".
		boolean loaded = begun(values.getAsJsonObject("quests"), "state", "not_started")
			|| begun(values.getAsJsonObject("miniquests"), "state", "not_started")
			|| begun(diaries, "complete", "false") || begun(combat, "complete", "false");
		JsonObject unread = section(new JsonArray(), false);
		values.add("diaries", loaded ? diaries : unread);
		values.add("combat", loaded ? combat : unread);
		if (mapping.facts != null)
		{
			values.add("facts", loaded ? mapping.facts.read(combatLevel(levels), varbits, varps) : unread);
		}
		return Optional.of(new ProgressSnapshot(values, observedAt, loaded));
	}

	/** From the experience, so a potion or a prayer makes no difference. */
	private static int combatLevel(Map<Skill, Integer> levels)
	{
		return Experience.getCombatLevel(levels.get(Skill.ATTACK), levels.get(Skill.STRENGTH), levels.get(Skill.DEFENCE),
			levels.get(Skill.HITPOINTS), levels.get(Skill.MAGIC), levels.get(Skill.RANGED), levels.get(Skill.PRAYER));
	}

	private static boolean begun(JsonObject section, String field, String untouched)
	{
		for (JsonElement entry : section.getAsJsonArray("entries"))
		{
			if (!entry.getAsJsonObject().get(field).getAsString().equals(untouched))
			{
				return true;
			}
		}
		return false;
	}

	private static JsonObject quests(List<Integer> ids, Function<Quest, QuestState> read)
	{
		JsonArray entries = new JsonArray();
		for (int id : ids)
		{
			Quest quest = ProgressMapping.quest(id);
			if (quest == null)
			{
				continue;
			}
			QuestState state;
			try
			{
				state = read.apply(quest);
			}
			catch (RuntimeException unavailable)
			{
				continue;
			}
			if (state == null)
			{
				continue;
			}
			String value;
			switch (state)
			{
				case FINISHED:
					value = "finished";
					break;
				case IN_PROGRESS:
					value = "in_progress";
					break;
				case NOT_STARTED:
					value = "not_started";
					break;
				default:
					continue;
			}
			JsonObject entry = new JsonObject();
			entry.addProperty("id", Integer.toString(quest.getId()));
			entry.addProperty("state", value);
			entries.add(entry);
		}
		return section(entries, entries.size() == ids.size());
	}

	static JsonObject section(JsonArray entries, boolean complete)
	{
		JsonObject result = new JsonObject();
		result.addProperty("coverage", entries.size() == 0 ? "unknown" : complete ? "complete" : "partial");
		result.add("entries", entries);
		return result;
	}

	String json(String turn, long sequence)
	{
		JsonObject body = new JsonObject();
		body.addProperty("turn", turn);
		body.addProperty("sequence", Long.toString(sequence));
		body.addProperty("observedAt", observedAt);
		values.entrySet().forEach(e -> body.add(e.getKey(), e.getValue()));
		return body.toString();
	}
}
