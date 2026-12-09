package com.osrsplan.sync.collect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

/**
 * What the game's own data says about a thing a menu entry points at: its name and its actions, read
 * from its definition (an NPC, object or item composition) or from the interface component itself,
 * never from the menu entry's text, which another plugin can rewrite.
 */
@Getter
@EqualsAndHashCode
@ToString
public final class Definition
{
	/** The name, or null when the definition has none. */
	private final String name;
	/** The actions, in order; null slots are left out. Empty when there are none. */
	private final List<String> actions;

	public Definition(String name, String[] actions)
	{
		this.name = name;
		List<String> list = new ArrayList<>();
		if (actions != null)
		{
			for (String a : actions)
			{
				if (a != null && !a.isEmpty())
				{
					list.add(a);
				}
			}
		}
		this.actions = Collections.unmodifiableList(list);
	}

	/** The same actions under another name. */
	public Definition named(String other)
	{
		return new Definition(other, actions.toArray(new String[0]));
	}
}
