package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.manifest.Manifest;
import com.osrsplan.sync.manifest.MessagePattern;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.ChatMessageType;
import net.runelite.api.events.ChatMessage;
import org.junit.Before;
import org.junit.Test;

public class MsgCollectorTest
{
	private static final String KC = "Your Vorkath kill count is: 1,234.";
	private static final String KC_RE = "^Your (?<boss>.+?) kill count is: (?<count>[\\\\d,]+)\\\\.$";

	/** The types a pattern may ever apply to, written out here rather than read from the code. */
	private static final Set<ChatMessageType> ALLOWED = EnumSet.of(
		ChatMessageType.GAMEMESSAGE, ChatMessageType.ENGINE, ChatMessageType.SPAM, ChatMessageType.LEVELUPMESSAGE,
		ChatMessageType.ITEM_EXAMINE, ChatMessageType.NPC_EXAMINE, ChatMessageType.OBJECT_EXAMINE,
		ChatMessageType.MESBOX, ChatMessageType.DIALOG);

	private final Harness h = new Harness().with(MsgCollector::new);
	private MsgCollector msg;

	@Before
	public void setUp()
	{
		msg = h.get(MsgCollector.class);
		h.login();
	}

	/** A manifest of one pattern, applying to the listed types. */
	private static String manifest(int version, String id, String re, List<String> types)
	{
		StringBuilder t = new StringBuilder();
		for (String type : types)
		{
			t.append(t.length() == 0 ? "" : ",").append('"').append(type).append('"');
		}
		return "{\"version\":" + version + ",\"messagePatterns\":[{\"id\":\"" + id + "\",\"types\":[" + t + "],\"re\":\""
			+ re + "\"}]}";
	}

	private static List<String> allTypeNames()
	{
		List<String> out = new ArrayList<>();
		for (ChatMessageType t : ChatMessageType.values())
		{
			out.add(t.name());
		}
		return out;
	}

	@Test
	public void theEventIsTheProtocolRow()
	{
		h.manifest(manifest(1, "kc", KC_RE, Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, "<col=ff0000>" + KC + "</col>");
		List<JsonObject> sent = h.events("msg");
		assertEquals(1, sent.size());
		JsonObject e = Harness.wire(sent.get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "p", "g", "text"), Harness.fields(e));
		assertEquals("kc", e.get("p").getAsString());
		assertEquals("{\"boss\":\"Vorkath\",\"count\":\"1,234\"}", e.get("g").toString());
		assertEquals("markup is removed by the scrub", KC, e.get("text").getAsString());
	}

	@Test
	public void eachAllowedTypeMatchesAPatternThatListsIt()
	{
		h.manifest(manifest(1, "any", "count", allTypeNames()));
		for (ChatMessageType type : ALLOWED)
		{
			msg.message(type, KC);
		}
		assertEquals(9, h.events("msg").size());
	}

	@Test
	public void theAllowedTypesAreExactlyTheGameTypes()
	{
		assertEquals("a type joins only with a reason next to it and here", ALLOWED, MsgCollector.GAME_TYPES);
	}

	@Test
	public void everyOtherTypeIsRefusedEvenWhenThePatternListsIt()
	{
		h.manifest(manifest(1, "any", ".*", allTypeNames()));
		for (ChatMessageType type : ChatMessageType.values())
		{
			if (!ALLOWED.contains(type))
			{
				msg.message(type, KC);
			}
		}
		assertTrue(h.events("msg").isEmpty());
	}

	@Test
	public void chatBroadcastsAndRequestsAreNeverReadFromTheEvent()
	{
		h.manifest(manifest(1, "any", ".*", allTypeNames()));
		for (ChatMessageType type : EnumSet.of(ChatMessageType.PUBLICCHAT, ChatMessageType.PRIVATECHAT,
			ChatMessageType.PRIVATECHATOUT, ChatMessageType.MODCHAT, ChatMessageType.MODPRIVATECHAT,
			ChatMessageType.FRIENDSCHAT, ChatMessageType.CLAN_CHAT, ChatMessageType.CLAN_GUEST_CHAT,
			ChatMessageType.CLAN_GIM_CHAT, ChatMessageType.AUTOTYPER, ChatMessageType.MODAUTOTYPER,
			ChatMessageType.BROADCAST, ChatMessageType.LOGINLOGOUTNOTIFICATION, ChatMessageType.CLAN_MESSAGE,
			ChatMessageType.CLAN_GIM_MESSAGE, ChatMessageType.FRIENDSCHATNOTIFICATION, ChatMessageType.TRADEREQ,
			ChatMessageType.TRADE, ChatMessageType.CHALREQ_TRADE, ChatMessageType.CHALREQ_FRIENDSCHAT,
			ChatMessageType.CHALREQ_CLANCHAT, ChatMessageType.TRADE_SENT))
		{
			ChatMessage e = mock(ChatMessage.class);
			when(e.getType()).thenReturn(type);
			when(e.getMessage()).thenReturn(KC);
			msg.onChatMessage(e);
			verify(e, never()).getMessage();
		}
		assertTrue(h.events("msg").isEmpty());
	}

	@Test
	public void anAllowedTypeIsReadThroughTheEvent()
	{
		h.manifest(manifest(1, "kc", KC_RE, Harness.list("GAMEMESSAGE")));
		msg.onChatMessage(new ChatMessage(null, ChatMessageType.GAMEMESSAGE, "", KC, "", 0));
		assertEquals(1, h.events("msg").size());
	}

	@Test
	public void aPatternAppliesOnlyToTheTypesItLists()
	{
		h.manifest(manifest(1, "kc", KC_RE, Harness.list("SPAM")));
		msg.message(ChatMessageType.GAMEMESSAGE, KC);
		assertTrue(h.events("msg").isEmpty());
		msg.message(ChatMessageType.SPAM, KC);
		assertEquals(1, h.events("msg").size());
	}

	@Test
	public void aBadRegexIsSkippedAndTheRestStillWork()
	{
		h.manifest("{\"version\":1,\"messagePatterns\":["
			+ "{\"id\":\"bad\",\"types\":[\"GAMEMESSAGE\"],\"re\":\"(unclosed\"},"
			+ "{\"id\":\"kc\",\"types\":[\"GAMEMESSAGE\"],\"re\":\"" + KC_RE + "\"}]}");
		msg.message(ChatMessageType.GAMEMESSAGE, KC);
		List<JsonObject> sent = h.events("msg");
		assertEquals(1, sent.size());
		assertEquals("kc", sent.get(0).get("p").getAsString());
	}

	@Test
	public void aGroupThatTookNoPartIsLeftOut()
	{
		h.manifest(manifest(1, "lvl", "^Congratulations, you(?<adv> just)? advanced (?<skill>\\\\w+)", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, "Congratulations, you advanced Fishing level.");
		assertEquals("{\"skill\":\"Fishing\"}", h.events("msg").get(0).get("g").toString());
	}

	@Test
	public void namesInTheTextAndTheGroupsAreScrubbed()
	{
		h.game.names.add("Lynx Titan");
		h.manifest(manifest(1, "thx", "^(?<who>.+) thanks you", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, "<col=ffffff>Lynx_Titan</col> thanks you.");
		JsonObject e = h.events("msg").get(0);
		assertEquals("<player> thanks you.", e.get("text").getAsString());
		assertEquals("<player>", e.getAsJsonObject("g").get("who").getAsString());
	}

	@Test
	public void aPatternRunsOnTheScrubbedTextSoItCannotTakeANameApart()
	{
		h.game.names.add("Lynx Titan");
		h.manifest(manifest(1, "thx", "^(?<first>\\\\S+)[ _](?<last>\\\\S+) thanks you", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, "Lynx Titan thanks you");
		msg.message(ChatMessageType.GAMEMESSAGE, "Lynx_Titan thanks you");
		msg.message(ChatMessageType.GAMEMESSAGE, "Zezima Smith thanks you");
		List<JsonObject> sent = h.events("msg");
		assertEquals("only the control, whose name nobody knows", 1, sent.size());
		assertEquals("{\"first\":\"Zezima\",\"last\":\"Smith\"}", sent.get(0).get("g").toString());
	}

	@Test
	public void thePatternIdAndGroupNamesAreNeverScrubbed()
	{
		h.game.names.add("kc");
		h.game.names.add("boss");
		h.manifest(manifest(1, "kc", "^Your (?<boss>.+?) (?<kc>\\\\S+) is: (?<count>\\\\d+)", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, "Your Vorkath kc is: 12");
		JsonObject e = h.events("msg").get(0);
		assertEquals("kc", e.get("p").getAsString());
		assertEquals("keys stay, values are scrubbed", "{\"boss\":\"Vorkath\",\"kc\":\"<player>\",\"count\":\"12\"}",
			e.get("g").toString());
		assertEquals("Your Vorkath <player> is: 12", e.get("text").getAsString());
	}

	@Test
	public void aPatternThatBacktracksWithoutEndGivesUp()
	{
		MessagePattern p = Manifest.parse(new com.google.gson.Gson(),
			manifest(1, "slow", "^(a+)+b$", Harness.list("GAMEMESSAGE"))).getMessagePatterns().get(0);
		String text = String.join("", Collections.nCopies(40, "a"));
		long start = System.nanoTime();
		assertNull(MsgCollector.match(p, text));
		assertTrue("stopped well within a second", System.nanoTime() - start < 1_000_000_000L);
	}

	private static MessagePattern pattern(String re)
	{
		return Manifest.parse(new com.google.gson.Gson(), manifest(1, "p", re, Harness.list("GAMEMESSAGE")))
			.getMessagePatterns().get(0);
	}

	/**
	 * Patterns JDK 11 cannot cut short: a back reference, a lazy loop and a loop inside a loop each
	 * turn off its loop memo, and without the budget each takes about ten seconds on 28 characters or
	 * fewer, doubling with each character after. Also on the longest text a pattern ever sees.
	 */
	@Test(timeout = 20_000)
	public void theReadBudgetStopsPatternsTheEngineCannotShortCut()
	{
		for (int length : new int[]{40, MsgCollector.MAX_TEXT})
		{
			String text = String.join("", Collections.nCopies(length, "a"));
			for (String re : new String[]{"^(a|a)*\\\\1b", "^(?:a|a)+?b", "^((a|a)*)+b"})
			{
				long start = System.nanoTime();
				assertNull(re, MsgCollector.match(pattern(re), text));
				assertTrue(re + " on " + length + " stopped within two seconds", System.nanoTime() - start < 2_000_000_000L);
			}
		}
	}

	@Test
	public void aPatternThatRecursesTooDeepIsSkippedNotThrown() throws InterruptedException
	{
		MessagePattern p = pattern("^(?:a|bc)*d");
		String text = String.join("", Collections.nCopies(MsgCollector.MAX_TEXT, "a"));
		Throwable[] control = new Throwable[1];
		Throwable[] caught = new Throwable[1];
		Object[] result = {"unset"};
		Thread plain = new Thread(null, () ->
		{
			try
			{
				p.getPattern().matcher(text).find();
			}
			catch (Throwable t)
			{
				control[0] = t;
			}
		}, "small-stack-control", 64 * 1024);
		plain.start();
		plain.join();
		assertTrue("the control overflows this stack", control[0] instanceof StackOverflowError);
		Thread budgeted = new Thread(null, () ->
		{
			try
			{
				result[0] = MsgCollector.match(p, text);
			}
			catch (Throwable t)
			{
				caught[0] = t;
			}
		}, "small-stack", 64 * 1024);
		budgeted.start();
		budgeted.join();
		assertNull("nothing thrown", caught[0]);
		assertNull("no match", result[0]);
	}

	@Test
	public void aMessageLongerThanTheLimitIsNotMatched()
	{
		h.manifest(manifest(1, "a", "^a", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, String.join("", Collections.nCopies(1000, "a")));
		assertEquals(1, h.events("msg").size());
		msg.message(ChatMessageType.GAMEMESSAGE, String.join("", Collections.nCopies(1001, "a")));
		assertEquals(1, h.events("msg").size());
	}

	@Test
	public void withNoManifestNothingIsSent()
	{
		msg.message(ChatMessageType.GAMEMESSAGE, KC);
		assertTrue(h.events("msg").isEmpty());
	}

	@Test
	public void aNewManifestVersionTakesEffect()
	{
		h.manifest(manifest(1, "old", "^Your", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, KC);
		h.manifest(manifest(2, "new", "count", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, KC);
		List<JsonObject> sent = h.events("msg");
		assertEquals(2, sent.size());
		assertEquals("old", sent.get(0).get("p").getAsString());
		assertEquals("new", sent.get(1).get("p").getAsString());
	}

	@Test
	public void theGroupsThatMustNameASceneNpcAreFixed()
	{
		assertEquals(Collections.singleton("target"), MsgCollector.NPC_GROUPS);
	}

	@Test
	public void aTargetGroupAndTheTextAreSentOnlyWhenTheGroupNamesAnNpcInTheScene()
	{
		h.manifest(manifest(1, "pp", "^You (?<result>pick|fail to pick) (?:the )?(?<target>[\\\\p{L} ]{1,30}?)'s "
			+ "pocket\\\\.$", Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, "You pick the man's pocket.");
		h.game.sceneNpcs.add("Man");
		msg.message(ChatMessageType.GAMEMESSAGE, "You fail to pick the man's pocket.");
		List<JsonObject> sent = h.events("msg");
		assertEquals(2, sent.size());
		assertEquals("pp", sent.get(0).get("p").getAsString());
		assertEquals("no NPC of that name: the result only", "{\"result\":\"pick\"}", sent.get(0).get("g").toString());
		assertFalse(sent.get(0).has("text"));
		assertEquals("{\"result\":\"fail to pick\",\"target\":\"man\"}", sent.get(1).get("g").toString());
		assertEquals("You fail to pick the man's pocket.", sent.get(1).get("text").getAsString());
	}

	@Test
	public void aPatternWithoutATargetGroupIsNotChecked()
	{
		h.manifest(manifest(1, "kc", KC_RE, Harness.list("GAMEMESSAGE")));
		msg.message(ChatMessageType.GAMEMESSAGE, KC);
		assertEquals(1, h.events("msg").size());
	}
}
