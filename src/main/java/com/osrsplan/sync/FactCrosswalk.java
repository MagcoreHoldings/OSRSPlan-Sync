package com.osrsplan.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.TreeMap;
import java.util.function.IntUnaryOperator;

final class FactCrosswalk
{
	private final List<FactEvidence> rules;

	FactCrosswalk(FactEvidence... evidence)
	{
		TreeMap<Integer, FactEvidence> ordered = new TreeMap<>();
		for (FactEvidence rule : evidence)
		{
			if (ordered.put(rule.id, rule) != null)
			{
				throw new IllegalArgumentException("Duplicate fact");
			}
		}
		rules = List.copyOf(ordered.values());
	}

	int size()
	{
		return rules.size();
	}

	JsonObject read(int combatLevel, IntUnaryOperator varbits, IntUnaryOperator varps)
	{
		JsonArray entries = new JsonArray();
		for (FactEvidence rule : rules)
		{
			Integer value = rule.read(combatLevel, varbits, varps);
			if (value == null)
			{
				continue;
			}
			JsonObject entry = new JsonObject();
			entry.addProperty("id", Integer.toString(rule.id));
			entry.addProperty("value", value);
			entries.add(entry);
		}
		return ProgressSnapshot.section(entries, entries.size() == size());
	}
}
