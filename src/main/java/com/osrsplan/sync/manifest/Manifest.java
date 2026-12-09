package com.osrsplan.sync.manifest;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * The lists the collectors work from, as served at {@code /api/plugin/manifest.json}. Immutable;
 * a new fetch replaces the whole object.
 */
@Slf4j
@Getter
public final class Manifest
{
	/** Used until the first manifest arrives. */
	public static final Manifest EMPTY = new Manifest(0, null, Collections.emptySet(), Collections.emptySet(),
		Collections.emptySet(), Collections.emptyList(), Collections.emptySet(), Collections.emptySet(),
		Collections.emptySet());

	private final int version;
	private final String source;
	private final Set<Integer> varcInts;
	private final Set<Integer> varcStrs;
	private final Set<Integer> screens;
	private final List<MessagePattern> messagePatterns;
	private final Set<Integer> excludeNpcs;
	private final Set<Integer> excludeObjects;
	private final Set<Integer> excludeGroundItems;

	private Manifest(int version, String source, Set<Integer> varcInts, Set<Integer> varcStrs, Set<Integer> screens,
		List<MessagePattern> messagePatterns, Set<Integer> excludeNpcs, Set<Integer> excludeObjects,
		Set<Integer> excludeGroundItems)
	{
		this.version = version;
		this.source = source;
		this.varcInts = Collections.unmodifiableSet(varcInts);
		this.varcStrs = Collections.unmodifiableSet(varcStrs);
		this.screens = Collections.unmodifiableSet(screens);
		this.messagePatterns = Collections.unmodifiableList(messagePatterns);
		this.excludeNpcs = Collections.unmodifiableSet(excludeNpcs);
		this.excludeObjects = Collections.unmodifiableSet(excludeObjects);
		this.excludeGroundItems = Collections.unmodifiableSet(excludeGroundItems);
	}

	/**
	 * Parses a manifest. A pattern that does not compile is skipped.
	 *
	 * @return the manifest, or null when the document is malformed (not an object, no integer
	 * {@code version}, or a list holding something other than integers)
	 */
	public static Manifest parse(Gson gson, String json)
	{
		return parse(gson, json, null);
	}

	/**
	 * Parses a manifest, returning {@code held} itself when the document is the one it was parsed from,
	 * so its patterns are compiled once. A different document is taken even at the same version, so a
	 * change made without a version bump still arrives. {@link #EMPTY} is never reused this way.
	 *
	 * @return as {@link #parse(Gson, String)}
	 */
	public static Manifest parse(Gson gson, String json, Manifest held)
	{
		try
		{
			JsonElement root = gson.fromJson(json, JsonElement.class);
			if (root == null || !root.isJsonObject())
			{
				return null;
			}
			JsonObject o = root.getAsJsonObject();
			Integer version = integer(o.get("version"));
			if (version == null || version < 0)
			{
				return null;
			}
			if (held != null && held != EMPTY && held.version == version && json.equals(held.source))
			{
				return held;
			}
			JsonObject exclude = o.has("exclude") && o.get("exclude").isJsonObject()
				? o.getAsJsonObject("exclude") : new JsonObject();
			return new Manifest(version, json,
				ints(o.get("varcInts")),
				ints(o.get("varcStrs")),
				ints(o.get("screens")),
				patterns(o.get("messagePatterns")),
				ints(exclude.get("npcs")),
				ints(exclude.get("objects")),
				ints(exclude.get("groundItems")));
		}
		catch (JsonParseException | IllegalArgumentException | IllegalStateException e)
		{
			log.debug("Malformed manifest", e);
			return null;
		}
	}

	private static Integer integer(JsonElement e)
	{
		if (e == null || !e.isJsonPrimitive() || !((JsonPrimitive) e).isNumber())
		{
			return null;
		}
		double d = e.getAsDouble();
		if (d != Math.rint(d) || d > Integer.MAX_VALUE || d < Integer.MIN_VALUE)
		{
			return null;
		}
		return (int) d;
	}

	private static Set<Integer> ints(JsonElement e)
	{
		Set<Integer> out = new LinkedHashSet<>();
		if (e == null || e.isJsonNull())
		{
			return out;
		}
		if (!e.isJsonArray())
		{
			throw new IllegalArgumentException("expected an array");
		}
		for (JsonElement item : e.getAsJsonArray())
		{
			Integer i = integer(item);
			if (i == null)
			{
				throw new IllegalArgumentException("expected an integer");
			}
			out.add(i);
		}
		return out;
	}

	private static List<MessagePattern> patterns(JsonElement e)
	{
		List<MessagePattern> out = new ArrayList<>();
		if (e == null || e.isJsonNull())
		{
			return out;
		}
		if (!e.isJsonArray())
		{
			throw new IllegalArgumentException("expected an array");
		}
		for (JsonElement item : e.getAsJsonArray())
		{
			MessagePattern p = pattern(item);
			if (p != null)
			{
				out.add(p);
			}
		}
		return out;
	}

	private static MessagePattern pattern(JsonElement item)
	{
		if (!item.isJsonObject())
		{
			return null;
		}
		JsonObject o = item.getAsJsonObject();
		String id = string(o.get("id"));
		String re = string(o.get("re"));
		if (id == null || re == null)
		{
			return null;
		}
		Set<String> types = new LinkedHashSet<>();
		JsonElement t = o.get("types");
		if (t != null && t.isJsonArray())
		{
			for (JsonElement type : (JsonArray) t)
			{
				String s = string(type);
				if (s != null)
				{
					types.add(s);
				}
			}
		}
		try
		{
			return new MessagePattern(id, types, Pattern.compile(re));
		}
		catch (PatternSyntaxException ex)
		{
			log.debug("Skipping message pattern {}: {}", id, ex.getDescription());
			return null;
		}
	}

	private static String string(JsonElement e)
	{
		if (e == null || !e.isJsonPrimitive() || !((JsonPrimitive) e).isString())
		{
			return null;
		}
		return e.getAsString();
	}
}
