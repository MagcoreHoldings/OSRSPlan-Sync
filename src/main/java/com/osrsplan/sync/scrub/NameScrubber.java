package com.osrsplan.sync.scrub;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Removes game markup from text, then replaces every substring equal to another player's name
 * with {@code <player>}, leaving the local player's own name as it is.
 *
 * <p>Names match ignoring case, and spaces, non-breaking spaces, underscores and hyphens all
 * count as the same character. Text is scanned left to right and, at each position, the longest
 * name that matches wins, so a longer name is replaced whole before a shorter name it contains,
 * and the local player's name is never cut into by a shorter name inside it.
 */
public final class NameScrubber
{
	public static final String PLACEHOLDER = "<player>";

	private static final Pattern TAG = Pattern.compile("<[^<>]*>");
	private static final NameScrubber NONE = new NameScrubber(new HashMap<>());

	/** Candidate names (folded) by first folded character, longest first. */
	private final Map<Character, List<Candidate>> byFirstChar;

	private NameScrubber(Map<Character, List<Candidate>> byFirstChar)
	{
		this.byFirstChar = byFirstChar;
	}

	/**
	 * @param others names of players the client knows of
	 * @param own the local player's name, or null
	 */
	public static NameScrubber of(Collection<String> others, String own)
	{
		Map<String, Boolean> all = new HashMap<>();
		if (own != null && !own.isEmpty())
		{
			all.put(fold(own), true);
		}
		if (others != null)
		{
			for (String name : others)
			{
				if (name != null && !name.isEmpty())
				{
					all.putIfAbsent(fold(name), false);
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

	/** Lower case, with every separator a name can contain turned into a plain space. */
	static char fold(char c)
	{
		switch (c)
		{
			case ' ':
			case ' ':
			case '_':
			case '-':
				return ' ';
			default:
				return Character.toLowerCase(c);
		}
	}

	static String fold(String s)
	{
		char[] out = new char[s.length()];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = fold(s.charAt(i));
		}
		return new String(out);
	}

	/**
	 * Removes game markup tags such as {@code <col=ff0000>}, {@code </col>} and {@code <img=1>}.
	 * {@code <br>} becomes a space, and the escapes {@code <lt>} and {@code <gt>} become the
	 * characters they stand for.
	 */
	static String stripTags(String text)
	{
		if (text.indexOf('<') < 0)
		{
			return text;
		}
		Matcher m = TAG.matcher(text);
		StringBuffer out = new StringBuffer(text.length());
		while (m.find())
		{
			String tag = m.group().toLowerCase();
			String replacement;
			switch (tag)
			{
				case "<br>":
					replacement = " ";
					break;
				case "<lt>":
					replacement = "<";
					break;
				case "<gt>":
					replacement = ">";
					break;
				default:
					replacement = "";
			}
			m.appendReplacement(out, Matcher.quoteReplacement(replacement));
		}
		m.appendTail(out);
		return out.toString();
	}

	/** The text without markup and with other players' names replaced. */
	public String scrub(String text)
	{
		if (text == null || text.isEmpty())
		{
			return text;
		}
		text = stripTags(text);
		if (byFirstChar.isEmpty())
		{
			return text;
		}
		String folded = fold(text);
		StringBuilder out = null;
		int copied = 0;
		int i = 0;
		while (i < folded.length())
		{
			Candidate match = null;
			List<Candidate> candidates = byFirstChar.get(folded.charAt(i));
			if (candidates != null)
			{
				for (Candidate c : candidates)
				{
					if (folded.startsWith(c.text, i))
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
