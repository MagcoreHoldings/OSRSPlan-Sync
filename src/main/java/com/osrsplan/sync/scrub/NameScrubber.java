package com.osrsplan.sync.scrub;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Replaces every substring equal to another player's name with {@code <player>}, leaving the
 * local player's own name as it is.
 *
 * <p>The game shows spaces in names either as spaces or as non-breaking spaces, so each name is
 * matched both ways. Text is scanned left to right and, at each position, the longest name that
 * matches wins, so a longer name is replaced whole before a shorter name it contains, and the
 * local player's name is never cut into by a shorter name inside it.
 */
public final class NameScrubber
{
	public static final String PLACEHOLDER = "<player>";

	private static final char NBSP = ' ';
	private static final NameScrubber NONE = new NameScrubber(new HashMap<>());

	/** Candidate names by first character, longest first. */
	private final Map<Character, List<Candidate>> byFirstChar;

	private NameScrubber(Map<Character, List<Candidate>> byFirstChar)
	{
		this.byFirstChar = byFirstChar;
	}

	/**
	 * @param others names of players the client knows of (scene, friends, friends chat, clan, group)
	 * @param own the local player's name, or null
	 */
	public static NameScrubber of(Collection<String> others, String own)
	{
		Set<String> ownForms = new HashSet<>();
		for (String form : forms(own))
		{
			ownForms.add(form);
		}
		Map<String, Boolean> all = new HashMap<>();
		for (String form : ownForms)
		{
			all.put(form, true);
		}
		if (others != null)
		{
			for (String name : others)
			{
				for (String form : forms(name))
				{
					all.putIfAbsent(form, false);
				}
			}
		}
		if (all.isEmpty())
		{
			return NONE;
		}
		Map<Character, List<Candidate>> index = new HashMap<>();
		for (Map.Entry<String, Boolean> e : all.entrySet())
		{
			index.computeIfAbsent(e.getKey().charAt(0), c -> new ArrayList<>()).add(new Candidate(e.getKey(), e.getValue()));
		}
		Comparator<Candidate> longestFirst = Comparator.comparingInt((Candidate c) -> c.text.length()).reversed();
		for (List<Candidate> list : index.values())
		{
			list.sort(longestFirst);
		}
		return new NameScrubber(index);
	}

	private static List<String> forms(String name)
	{
		List<String> out = new ArrayList<>(3);
		if (name == null || name.isEmpty())
		{
			return out;
		}
		out.add(name);
		String spaces = name.replace(NBSP, ' ');
		if (!out.contains(spaces))
		{
			out.add(spaces);
		}
		String nbsp = name.replace(' ', NBSP);
		if (!out.contains(nbsp))
		{
			out.add(nbsp);
		}
		return out;
	}

	public String scrub(String text)
	{
		if (text == null || text.isEmpty() || byFirstChar.isEmpty())
		{
			return text;
		}
		StringBuilder out = null;
		int copied = 0;
		int i = 0;
		while (i < text.length())
		{
			Candidate match = null;
			List<Candidate> candidates = byFirstChar.get(text.charAt(i));
			if (candidates != null)
			{
				for (Candidate c : candidates)
				{
					if (text.startsWith(c.text, i))
					{
						match = c;
						break;
					}
				}
			}
			if (match == null)
			{
				i++;
				continue;
			}
			if (!match.own)
			{
				if (out == null)
				{
					out = new StringBuilder(text.length());
				}
				out.append(text, copied, i).append(PLACEHOLDER);
				copied = i + match.text.length();
			}
			i += match.text.length();
		}
		if (out == null)
		{
			return text;
		}
		return out.append(text, copied, text.length()).toString();
	}

	private static final class Candidate
	{
		private final String text;
		private final boolean own;

		private Candidate(String text, boolean own)
		{
			this.text = text;
			this.own = own;
		}
	}
}
