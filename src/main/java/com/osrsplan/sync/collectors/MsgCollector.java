package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.manifest.MessagePattern;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.MessageNode;
import net.runelite.api.events.ChatMessage;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code msg}: game messages that match a manifest pattern, with the pattern's id, its named groups
 * and the text.
 *
 * <p>Only the message types in {@link #GAME_TYPES} are ever looked at. For any other type the
 * handler returns before reading the message, whatever the manifest lists: player chat of every
 * kind, broadcasts, login and logout notices, clan and friends notices, and trade, duel and
 * challenge requests never reach a pattern.
 *
 * <p>A pattern runs on the text after the name scrub (markup removed, known names replaced), so a
 * group can never capture part of a name. {@code SyncContext.emit} still scrubs the text and the
 * groups as it does every string (a second pass keeps each {@code <player>}). Its cost is bounded:
 * a message longer than {@link #MAX_TEXT} characters is not matched, and the regex engine reads the
 * text through {@link Budget}, which stops the match once it has read {@link #MAX_READS} characters,
 * so a pattern that backtracks without end gives up on that message instead of holding the client
 * thread. Patterns are compiled once, when a manifest version arrives; one that does not compile is
 * skipped there.
 */
@Slf4j
public class MsgCollector implements Collector
{
	/**
	 * The game's own messages, and nothing a player typed or that names another player by design:
	 * <ul>
	 * <li>{@code GAMEMESSAGE}: the game's messages to this player (kill counts, drops, skilling,
	 * quest and diary progress);</li>
	 * <li>{@code ENGINE}: messages the client engine itself writes;</li>
	 * <li>{@code SPAM}: the game's filterable messages (each catch, each ore);</li>
	 * <li>{@code LEVELUPMESSAGE}: this player's own level-ups;</li>
	 * <li>{@code ITEM_EXAMINE}, {@code NPC_EXAMINE}, {@code OBJECT_EXAMINE}: examine text, fixed by
	 * the game for each thing;</li>
	 * <li>{@code MESBOX}: text the game shows in a message box (item sets, unlocks, clue steps);</li>
	 * <li>{@code DIALOG}: lines of the game's scripted conversations with NPCs; this player's side is
	 * an option the game offered, never typed.</li>
	 * </ul>
	 */
	static final Set<ChatMessageType> GAME_TYPES = Collections.unmodifiableSet(EnumSet.of(
		ChatMessageType.GAMEMESSAGE,
		ChatMessageType.ENGINE,
		ChatMessageType.SPAM,
		ChatMessageType.LEVELUPMESSAGE,
		ChatMessageType.ITEM_EXAMINE,
		ChatMessageType.NPC_EXAMINE,
		ChatMessageType.OBJECT_EXAMINE,
		ChatMessageType.MESBOX,
		ChatMessageType.DIALOG));

	/**
	 * Group names that hold the name of an NPC beside the player, fixed here and in the protocol: such a
	 * group, and the message's text, are sent only when the group equals, ignoring case, the name of an
	 * NPC in the scene; otherwise the message goes without both. {@code target} is the NPC a pickpocket
	 * message names ("You pick the man's pocket."), which the scene may not match when the message names
	 * the NPC differently from its definition.
	 */
	static final Set<String> NPC_GROUPS = Collections.singleton("target");

	/** Longer messages are not matched. Game messages are far shorter. */
	static final int MAX_TEXT = 1000;
	/** Characters the regex engine may read for one pattern on one message. */
	static final int MAX_READS = 100_000;

	private final SyncContext ctx;

	public MsgCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	/**
	 * A message that RuneLite's chat message manager formatted ({@code getRuneLiteFormatMessage()} is set)
	 * was added by a plugin, not the game, whatever its type, and is skipped.
	 */
	@Subscribe
	public void onChatMessage(ChatMessage e)
	{
		ChatMessageType type = e.getType();
		if (type == null || !GAME_TYPES.contains(type))
		{
			return;
		}
		MessageNode node = e.getMessageNode();
		if (node != null && node.getRuneLiteFormatMessage() != null)
		{
			return;
		}
		message(type, e.getMessage());
	}

	void message(ChatMessageType type, String message)
	{
		if (type == null || !GAME_TYPES.contains(type) || message == null)
		{
			return;
		}
		List<MessagePattern> patterns = ctx.manifest().getMessagePatterns();
		if (patterns.isEmpty())
		{
			return;
		}
		String text = ctx.scrub(message);
		if (text == null || text.length() > MAX_TEXT)
		{
			return;
		}
		for (MessagePattern p : patterns)
		{
			if (!p.appliesTo(type.name()))
			{
				continue;
			}
			Map<String, String> groups = match(p, text);
			if (groups != null)
			{
				boolean named = keepSceneNpcs(groups);
				ctx.emit(Events.msg(ctx.now(), ctx.tick(), p.getId(), groups, named ? message : null));
			}
		}
	}

	/**
	 * Removes each group in {@link #NPC_GROUPS} that took part in the match but names no NPC in the scene,
	 * and says whether none was removed. When one was, the message still goes with its pattern and its other
	 * groups (a pickpocket's result), but without its text, which holds the same words.
	 */
	private boolean keepSceneNpcs(Map<String, String> groups)
	{
		boolean all = true;
		for (String name : NPC_GROUPS)
		{
			String value = groups.get(name);
			if (value != null && ctx.game().sceneNpcName(value) == null)
			{
				groups.remove(name);
				all = false;
			}
		}
		return all;
	}

	/** The named groups of the first match, or null when the pattern does not match or runs out of budget. */
	static Map<String, String> match(MessagePattern p, String text)
	{
		try
		{
			Matcher m = p.getPattern().matcher(new Budget(text, MAX_READS));
			if (!m.find())
			{
				return null;
			}
			Map<String, String> groups = new LinkedHashMap<>();
			for (String name : p.getGroupNames())
			{
				try
				{
					groups.put(name, m.group(name));
				}
				catch (IllegalArgumentException ex)
				{
					log.debug("Message pattern {} has no group {}", p.getId(), name);
				}
			}
			return groups;
		}
		catch (Budget.Exceeded | StackOverflowError ex)
		{
			// A deeply nested pattern can exhaust the stack before the read budget; either way this
			// message is skipped for this pattern, and the client thread carries on.
			log.debug("Message pattern {} gave up on a message", p.getId());
			return null;
		}
	}

	/** The text as the regex engine sees it, counting every character it reads. */
	static final class Budget implements CharSequence
	{
		private final String text;
		private int left;

		Budget(String text, int reads)
		{
			this.text = text;
			this.left = reads;
		}

		@Override
		public int length()
		{
			return text.length();
		}

		@Override
		public char charAt(int index)
		{
			if (--left < 0)
			{
				throw new Exceeded();
			}
			return text.charAt(index);
		}

		@Override
		public CharSequence subSequence(int start, int end)
		{
			return text.subSequence(start, end);
		}

		@Override
		public String toString()
		{
			return text;
		}

		static final class Exceeded extends RuntimeException
		{
			private static final long serialVersionUID = 1L;

			Exceeded()
			{
				super(null, null, false, false);
			}
		}
	}
}
