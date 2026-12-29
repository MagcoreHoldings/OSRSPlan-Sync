package com.osrsplan.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntUnaryOperator;

final class TaskCrosswalk
{
	final boolean fullDomain;
	final Set<Integer> varbits;
	final Set<Integer> varps;
	private final List<TaskEvidence> rules;

	TaskCrosswalk(boolean fullDomain, TaskEvidence... evidence)
	{
		if (evidence == null || evidence.length > 4096) throw new IllegalArgumentException("Invalid task list");
		TreeMap<Long, TaskEvidence> ordered = new TreeMap<>();
		Set<Integer> values = new HashSet<>();
		Set<Integer> masks = new HashSet<>();
		for (TaskEvidence rule : evidence)
		{
			if (rule == null) throw new IllegalArgumentException("Missing task evidence");
			if (ordered.put(Long.parseLong(rule.id), rule) != null) throw new IllegalArgumentException("Duplicate task");
			(rule.hasOwnValue() ? values : masks).add(rule.variable);
		}
		this.fullDomain = fullDomain;
		rules = List.copyOf(ordered.values());
		varbits = Set.copyOf(values);
		varps = Set.copyOf(masks);
	}

	int size() { return rules.size(); }

	JsonObject read(IntUnaryOperator varbitReader, IntUnaryOperator varpReader)
	{
		JsonArray entries = new JsonArray();
		for (TaskEvidence rule : rules)
		{
			Boolean complete = rule.read(varbitReader, varpReader);
			if (complete == null) continue;
			JsonObject entry = new JsonObject();
			entry.addProperty("id", rule.id);
			entry.addProperty("complete", complete);
			entries.add(entry);
		}
		return ProgressSnapshot.section(entries, fullDomain && entries.size() == size());
	}
}
