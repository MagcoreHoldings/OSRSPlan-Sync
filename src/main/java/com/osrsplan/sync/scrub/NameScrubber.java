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
 * Removes game markup from text, then replaces every whole-word occurrence of another player's
 * name with {@code <player>}, leaving the local player's own name as it is.
 *
 * <p>Names compare ignoring case, with space, non-breaking space, underscore and hyphen alike and
 * a run of them counting as one. An occurrence counts only when the character on each side is
 * not a letter or digit, and not when it is part of a number written with {@code ,} or
 * {@code .}. At each position the longest name that matches wins, so a longer name is replaced
 * whole before a shorter name it contains, and the own name is never cut into.
 */
public final class NameScrubber
{
	public static final String PLACEHOLDER = "<player>";

	/** A complete tag, or an unclosed {@code <} and what follows it up to the next space. */
	private static final Pattern TAG = Pattern.compile("<[^<>]*>|<\\S*");
	private static final NameScrubber NONE = new NameScrubber(new HashMap<>());

	/** Candidate names (folded) by first character, longest first. */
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
		String ownFolded = own == null ? "" : new Folded(own).text.trim();
		if (!ownFolded.isEmpty())
		{
			all.put(ownFolded, true);
		}
		if (others != null)
		{
			for (String name : others)
			{
				String folded = name == null ? "" : new Folded(name).text.trim();
				if (!folded.isEmpty())
				{
					all.putIfAbsent(folded, false);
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

	static boolean isSeparator(char c)
	{
		return c == ' ' || c == ' ' || c == '_' || c == '-';
	}

	/**
	 * Removes game markup: complete tags, with {@code <br>} becoming a space; an unclosed
	 * {@code <} and what follows it up to the next space or the end; then {@code <lt>} and
	 * {@code <gt>} become {@code <} and {@code >}, and {@code <nbh>} becomes {@code -}. A
	 * non-breaking space becomes a space. {@link #PLACEHOLDER} is not game markup and is kept, so
	 * text scrubbed a second time keeps its marks.
	 */
	public static String stripTags(String text)
	{
		text = text.replace('\u00a0', ' ');
		if (text.indexOf('<') < 0)
		{
			return text;
		}
		Matcher m = TAG.matcher(text);
		StringBuffer out = new StringBuffer(text.length());
		while (m.find())
		{
			String replacement;
			switch (m.group().toLowerCase())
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
				case "<nbh>":
					replacement = "-";
					break;
				case PLACEHOLDER:
					replacement = PLACEHOLDER;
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
		Folded f = new Folded(text);
		String folded = f.text;
		StringBuilder out = null;
		int copied = 0;
		int i = 0;
		while (i < folded.length())
		{
			if (folded.startsWith(PLACEHOLDER, i))
			{
				i += PLACEHOLDER.length();
				continue;
			}
			Candidate match = null;
			List<Candidate> candidates = byFirstChar.get(folded.charAt(i));
			if (candidates != null)
			{
				for (Candidate c : candidates)
				{
					if (folded.startsWith(c.text, i) && isWholeWord(folded, i, i + c.text.length()))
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
			int end = i + match.text.length();
			if (!match.own)
			{
				if (out == null)
				{
					out = new StringBuilder(text.length());
				}
				out.append(text, copied, f.start[i]).append(PLACEHOLDER);
				copied = f.end[end - 1];
			}
			i = end;
		}
		if (out == null)
		{
			return text;
		}
		return out.append(text, copied, text.length()).toString();
	}

	private static boolean startsWord(String s, int i)
	{
		return i == 0 || !Character.isLetterOrDigit(s.charAt(i - 1));
	}

	/**
	 * True when {@code s[from, to)} has no letter or digit on either side and is not part of a
	 * number such as {@code 1,234} or {@code 2.5}.
	 */
	static boolean isWholeWord(String s, int from, int to)
	{
		if (!startsWord(s, from) || (to < s.length() && Character.isLetterOrDigit(s.charAt(to))))
		{
			return false;
		}
		if (Character.isDigit(s.charAt(from)) && from >= 2 && isNumberMark(s.charAt(from - 1))
			&& Character.isDigit(s.charAt(from - 2)))
		{
			return false;
		}
		return !(Character.isDigit(s.charAt(to - 1)) && to + 1 < s.length() && isNumberMark(s.charAt(to))
			&& Character.isDigit(s.charAt(to + 1)));
	}

	private static boolean isNumberMark(char c)
	{
		return c == ',' || c == '.';
	}

	/**
	 * Text in lower case with each run of separators as one space, and for each folded character
	 * the range of the original text it came from.
	 */
	private static final class Folded
	{
		private final String text;
		private final int[] start;
		private final int[] end;

		private Folded(String original)
		{
			StringBuilder sb = new StringBuilder(original.length());
			int[] s = new int[original.length()];
			int[] e = new int[original.length()];
			int n = 0;
			int i = 0;
			while (i < original.length())
			{
				char c = original.charAt(i);
				int j = i + 1;
				if (isSeparator(c))
				{
					while (j < original.length() && isSeparator(original.charAt(j)))
					{
						j++;
					}
					sb.append(' ');
				}
				else
				{
					sb.append(Character.toLowerCase(c));
				}
				s[n] = i;
				e[n] = j;
				n++;
				i = j;
			}
			this.text = sb.toString();
			this.start = s;
			this.end = e;
		}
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
