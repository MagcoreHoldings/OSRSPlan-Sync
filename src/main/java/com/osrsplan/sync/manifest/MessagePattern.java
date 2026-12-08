package com.osrsplan.sync.manifest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Getter;

/**
 * One entry of the manifest's {@code messagePatterns}, compiled once.
 */
@Getter
public final class MessagePattern
{
	private final String id;
	/** Chat message type names ({@code ChatMessageType} names) the pattern applies to. */
	private final Set<String> types;
	private final Pattern pattern;
	/** The named groups in the pattern, in the order they appear. */
	private final List<String> groupNames;

	MessagePattern(String id, Set<String> types, Pattern pattern)
	{
		this.id = id;
		this.types = Collections.unmodifiableSet(types);
		this.pattern = pattern;
		this.groupNames = Collections.unmodifiableList(namedGroups(pattern.pattern()));
	}

	public boolean appliesTo(String messageType)
	{
		return types.contains(messageType);
	}

	/**
	 * Names of {@code (?<name>...)} groups. Escaped characters and character classes are skipped,
	 * and lookbehinds ({@code (?<=}, {@code (?<!}) are not groups.
	 */
	static List<String> namedGroups(String re)
	{
		List<String> names = new ArrayList<>();
		boolean inClass = false;
		for (int i = 0; i < re.length(); i++)
		{
			char c = re.charAt(i);
			if (c == '\\')
			{
				i++;
				continue;
			}
			if (inClass)
			{
				if (c == ']')
				{
					inClass = false;
				}
				continue;
			}
			if (c == '[')
			{
				inClass = true;
				continue;
			}
			if (c == '(' && re.startsWith("?<", i + 1) && i + 3 < re.length() && Character.isLetter(re.charAt(i + 3)))
			{
				int start = i + 3;
				int end = start;
				while (end < re.length() && Character.isLetterOrDigit(re.charAt(end)))
				{
					end++;
				}
				if (end < re.length() && re.charAt(end) == '>')
				{
					names.add(re.substring(start, end));
				}
			}
		}
		return names;
	}
}
