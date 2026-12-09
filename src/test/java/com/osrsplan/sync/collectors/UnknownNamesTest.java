package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.MockScene;
import com.osrsplan.sync.event.Events;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.ChatMessageType;
import net.runelite.api.ItemComposition;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.events.NpcLootReceived;
import net.runelite.client.events.ServerNpcLoot;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.http.api.loottracker.LootRecordType;
import org.junit.Before;
import org.junit.Test;

/**
 * A name the client does not know (no friend, clan member or player in the scene) reaches no batch
 * through text another plugin or the player can set. Each case has a control in which the same name is
 * the game's own (an NPC or item of that name), to show the check would see it.
 */
public class UnknownNamesTest
{
	private static final String NAME = "Vexmoor";
	private static final List<ItemStack> ITEMS = Collections.singletonList(new ItemStack(995, 10));
	private static final String PICKPOCKET = "^(?:@[a-z_]{1,20}@)?You (?<result>pick|fail to pick) (?:the )?"
		+ "(?<target>[\\\\p{L}' -]{1,30}?)(?:'s|') pocket\\\\.$";

	private final Harness h = new Harness().with(ActCollector::new, LootCollector::new, MsgCollector::new);
	private final MockScene scene = new MockScene();
	private NPC goblin;

	@Before
	public void setUp()
	{
		h.game.actors = scene.reader;
		h.login();
		goblin = scene.npc(scene.top, 41, "Goblin", null, "Attack", null, null, null);
		when(goblin.getWorldView()).thenReturn(scene.top);
		when(goblin.getId()).thenReturn(3029);
		when(goblin.getName()).thenReturn("Goblin");
		h.manifest("{\"version\":5,\"messagePatterns\":[{\"id\":\"pickpocket\",\"types\":[\"GAMEMESSAGE\",\"SPAM\"],"
			+ "\"re\":\"" + PICKPOCKET + "\"}]}");
	}

	private String sent()
	{
		return h.events().toString();
	}

	private MenuEntry entry(String option, String target, MenuAction type, int id, int p0, int p1, int item)
	{
		MenuEntry e = mock(MenuEntry.class);
		when(e.getOption()).thenReturn(option);
		when(e.getTarget()).thenReturn(target);
		when(e.getType()).thenReturn(type);
		when(e.getIdentifier()).thenReturn(id);
		when(e.getParam0()).thenReturn(p0);
		when(e.getParam1()).thenReturn(p1);
		when(e.getItemId()).thenReturn(item);
		return e;
	}

	private void click(MenuEntry e)
	{
		h.get(ActCollector.class).onMenuOptionClicked(new MenuOptionClicked(e));
	}

	@Test
	public void aMenuTargetRewrittenByAnotherPluginIsNeverRead()
	{
		MenuEntry e = entry("Attack", "<col=ffff00>" + NAME + "<col=ff00>  (level-2)", MenuAction.NPC_SECOND_OPTION, 41,
			0, 0, -1);
		when(e.getActor()).thenReturn(goblin);
		click(e);
		assertFalse(sent(), sent().contains(NAME));
		assertEquals("Goblin", h.events("act").get(0).get("tgt").getAsString());
		verify(e, never()).getTarget();
	}

	@Test
	public void controlAnNpcOfThatNameIsSentAsTheTarget()
	{
		NPC named = scene.npc(scene.top, 42, NAME, "Attack");
		when(named.getWorldView()).thenReturn(scene.top);
		MenuEntry e = entry("Attack", "anything", MenuAction.NPC_FIRST_OPTION, 42, 0, 0, -1);
		when(e.getActor()).thenReturn(named);
		click(e);
		assertTrue(sent(), sent().contains(NAME));
	}

	@Test
	public void anObjectGroundItemOrWidgetTargetComesFromItsDefinition()
	{
		scene.object(10822, "Yew tree", "Chop down");
		scene.item(526, "Bones", "Bury");
		Widget inv = scene.widget(InterfaceID.INVENTORY << 16, "");
		scene.child(inv, 5, "<col=ff9040>" + NAME + "'s shark", "Eat");
		scene.item(385, "Shark", "Eat");
		click(entry("Chop down", NAME, MenuAction.GAME_OBJECT_FIRST_OPTION, 10822, 50, 60, -1));
		click(entry("Take", NAME, MenuAction.GROUND_ITEM_THIRD_OPTION, 526, 50, 60, -1));
		click(entry("Eat", NAME + "'s shark", MenuAction.CC_OP, 2, 5, InterfaceID.INVENTORY << 16, 385));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> act = h.events("act");
		assertEquals("Yew tree", act.get(0).get("tgt").getAsString());
		assertEquals("Bones", act.get(1).get("tgt").getAsString());
		assertEquals("Shark", act.get(2).get("tgt").getAsString());
	}

	@Test
	public void anItemOnAnInterfaceOffTheFixedListIsNotLookedUp()
	{
		scene.item(4151, NAME, "Wield");
		click(entry("Value", "x", MenuAction.CC_OP, 1, 3, InterfaceID.Trademain.OTHER_OFFER, 4151));
		assertFalse(sent(), sent().contains(NAME));
		verify(scene.client, never()).getItemDefinition(4151);
	}

	@Test
	public void anItemAnotherPluginRenamedIsSentUnderItsDefinitionName()
	{
		ItemComposition shark = scene.item(385, "Shark", "Eat");
		when(shark.getName()).thenReturn(NAME + "'s shark");
		Widget inv = scene.widget(InterfaceID.INVENTORY << 16, "");
		scene.child(inv, 5, "", "Eat");
		click(entry("Eat", "x", MenuAction.CC_OP, 2, 5, InterfaceID.INVENTORY << 16, 385));
		click(entry("Take", "x", MenuAction.GROUND_ITEM_THIRD_OPTION, 385, 50, 60, -1));
		Widget held = scene.widget(InterfaceID.INVENTORY << 16 | 1, "");
		when(held.getItemId()).thenReturn(385);
		scene.select(held);
		scene.object(409, "Altar", "Pray-at");
		click(entry("Use", "x", MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, 409, 50, 60, -1));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> act = h.events("act");
		assertEquals("Shark", act.get(0).get("tgt").getAsString());
		assertEquals("Shark", act.get(1).get("tgt").getAsString());
		assertEquals("Shark -> Altar", act.get(2).get("tgt").getAsString());
		verify(shark, never()).getName();
	}

	@Test
	public void aDefinitionNamedNullIsSentWithNoName()
	{
		scene.object(26662, "null");
		NPC nameless = scene.npc(scene.top, 46, "null", "Attack");
		when(nameless.getWorldView()).thenReturn(scene.top);
		MenuEntry e = entry("Attack", "x", MenuAction.NPC_FIRST_OPTION, 46, 0, 0, -1);
		when(e.getActor()).thenReturn(nameless);
		click(e);
		click(entry("Inspect", "x", MenuAction.GAME_OBJECT_FIRST_OPTION, 26662, 50, 60, -1));
		LootCollector loot = h.get(LootCollector.class);
		loot.onLootReceived(new LootReceived("null", -1, LootRecordType.PICKPOCKET, ITEMS, 1, null));
		scene.npcType(3029, "null");
		loot.serverLoot(3029, 2, ITEMS);
		assertEquals(2, h.events("act").size());
		assertEquals(2, h.events("loot").size());
		for (JsonObject a : h.events("act"))
		{
			assertEquals(a.toString(), "", a.get("tgt").getAsString());
		}
		for (JsonObject l : h.events("loot"))
		{
			assertFalse(l.toString(), l.has("name"));
		}
	}

	@Test
	public void controlADefinitionWithANameIsSentWithIt()
	{
		scene.object(26662, "Herb patch", "Inspect");
		click(entry("Inspect", "x", MenuAction.GAME_OBJECT_FIRST_OPTION, 26662, 50, 60, -1));
		scene.npcType(3029, "Goblin", "Attack");
		h.get(LootCollector.class).serverLoot(3029, 2, ITEMS);
		assertEquals("Herb patch", h.events("act").get(0).get("tgt").getAsString());
		assertEquals("Goblin", h.events("loot").get(0).get("name").getAsString());
	}

	@Test
	public void controlAnItemOfThatNameIsSentAsTheTarget()
	{
		scene.item(526, NAME, "Bury");
		click(entry("Take", "Bones", MenuAction.GROUND_ITEM_THIRD_OPTION, 526, 50, 60, -1));
		assertTrue(sent(), sent().contains(NAME));
	}

	@Test
	public void aNotedItemOrPlaceholderIsNamedByTheItemItStandsFor()
	{
		ItemComposition logs = scene.item(ItemID.LOGS, "Logs", "Light");
		when(logs.getName()).thenReturn(NAME);
		scene.noted(ItemID.Cert.LOGS, ItemID.LOGS, NAME);
		scene.placeholder(ItemID.Placeholder.LOGS, ItemID.LOGS, NAME);
		Widget inv = scene.widget(InterfaceID.INVENTORY << 16, "");
		scene.child(inv, 5, "", "Drop");
		Widget bank = scene.widget(InterfaceID.Bankmain.ITEMS, "");
		scene.child(bank, 9, "", "Release");
		click(entry("Drop", "x", MenuAction.CC_OP, 7, 5, InterfaceID.INVENTORY << 16, ItemID.Cert.LOGS));
		click(entry("Take", "x", MenuAction.GROUND_ITEM_THIRD_OPTION, ItemID.Cert.LOGS, 50, 60, -1));
		click(entry("Release", "x", MenuAction.CC_OP, 8, 9, InterfaceID.Bankmain.ITEMS, ItemID.Placeholder.LOGS));
		Widget held = scene.widget(InterfaceID.INVENTORY << 16 | 1, "");
		when(held.getItemId()).thenReturn(ItemID.Cert.LOGS);
		scene.select(held);
		scene.object(409, "Altar", "Pray-at");
		click(entry("Use", "x", MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, 409, 50, 60, -1));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> act = h.events("act");
		assertEquals("Logs", act.get(0).get("tgt").getAsString());
		assertEquals("Logs", act.get(1).get("tgt").getAsString());
		assertEquals("Logs", act.get(2).get("tgt").getAsString());
		assertEquals("Logs -> Altar", act.get(3).get("tgt").getAsString());
		verify(logs, never()).getName();
	}

	@Test
	public void controlANotedItemOrPlaceholderWhoseItemHasThatNameIsSentWithIt()
	{
		scene.item(ItemID.LOGS, NAME, "Light");
		scene.noted(ItemID.Cert.LOGS, ItemID.LOGS, "Logs");
		scene.placeholder(ItemID.Placeholder.LOGS, ItemID.LOGS, "Logs");
		Widget bank = scene.widget(InterfaceID.Bankmain.ITEMS, "");
		scene.child(bank, 9, "", "Release");
		click(entry("Take", "x", MenuAction.GROUND_ITEM_THIRD_OPTION, ItemID.Cert.LOGS, 50, 60, -1));
		click(entry("Release", "x", MenuAction.CC_OP, 8, 9, InterfaceID.Bankmain.ITEMS, ItemID.Placeholder.LOGS));
		List<JsonObject> act = h.events("act");
		assertEquals(NAME, act.get(0).get("tgt").getAsString());
		assertEquals(NAME, act.get(1).get("tgt").getAsString());
	}

	@Test
	public void aBoughtItemIsSentWithNoName()
	{
		scene.item(ItemID.BOUGHT_OSRS_BOND, NAME, "Redeem");
		click(entry("Take", "x", MenuAction.GROUND_ITEM_THIRD_OPTION, ItemID.BOUGHT_OSRS_BOND, 50, 60, -1));
		assertFalse(sent(), sent().contains(NAME));
		assertEquals("", h.events("act").get(0).get("tgt").getAsString());
	}

	@Test
	public void controlTheItemABoughtItemIsBoughtAsKeepsThatName()
	{
		scene.item(ItemID.OSRS_BOND, NAME, "Redeem");
		click(entry("Take", "x", MenuAction.GROUND_ITEM_THIRD_OPTION, ItemID.OSRS_BOND, 50, 60, -1));
		assertEquals(NAME, h.events("act").get(0).get("tgt").getAsString());
	}

	@Test
	public void anOptionAnotherPluginAddsOrRewritesIsDropped()
	{
		MenuEntry rewritten = entry("Attack " + NAME, "Goblin", MenuAction.NPC_SECOND_OPTION, 41, 0, 0, -1);
		when(rewritten.getActor()).thenReturn(goblin);
		click(rewritten);
		MenuEntry inserted = entry("Follow " + NAME, "Goblin", MenuAction.NPC_FIRST_OPTION, 41, 0, 0, -1);
		when(inserted.getActor()).thenReturn(goblin);
		click(inserted);
		scene.select(scene.widget(InterfaceID.MagicSpellbook.HIGH_ALCHEMY, "High Level Alchemy"));
		click(entry("Cast on " + NAME, "x", MenuAction.WIDGET_TARGET_ON_NPC, 41, 0, 0, -1));
		click(entry("Walk to " + NAME, "", MenuAction.WALK, 0, 50, 60, -1));
		assertFalse(sent(), sent().contains(NAME));
		for (JsonObject e : h.events("act"))
		{
			assertEquals(e.toString(), "", e.get("opt").getAsString());
		}
	}

	@Test
	public void aPlayerOptionTheGameDidNotSetIsDropped()
	{
		when(scene.client.getPlayerOptions()).thenReturn(new String[]{"Attack", "Trade with", "Follow"});
		Player other = mock(Player.class);
		MenuEntry e = entry("Follow " + NAME, NAME, MenuAction.PLAYER_THIRD_OPTION, 7, 0, 0, -1);
		when(e.getActor()).thenReturn(other);
		click(e);
		click(entry("Trade with", NAME, MenuAction.PLAYER_FOURTH_OPTION, 7, 0, 0, -1));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> act = h.events("act");
		assertEquals("", act.get(0).get("opt").getAsString());
		assertEquals("Trade with", act.get(1).get("opt").getAsString());
		verify(e, never()).getTarget();
	}

	@Test
	public void controlAPlayerOptionOfThatNameIsSentAsTheOption()
	{
		when(scene.client.getPlayerOptions()).thenReturn(new String[]{"Attack", "Follow " + NAME});
		click(entry("Follow " + NAME, "x", MenuAction.PLAYER_THIRD_OPTION, 7, 0, 0, -1));
		assertTrue(sent(), sent().contains(NAME));
	}

	@Test
	public void controlAnActionOfThatNameIsSentAsTheOption()
	{
		NPC named = scene.npc(scene.top, 43, "Man", "Talk-to " + NAME);
		when(named.getWorldView()).thenReturn(scene.top);
		MenuEntry e = entry("Talk-to " + NAME, "Man", MenuAction.NPC_FIRST_OPTION, 43, 0, 0, -1);
		when(e.getActor()).thenReturn(named);
		click(e);
		assertTrue(sent(), sent().contains(NAME));
	}

	@Test
	public void aUseOnEntryNamesTheSelectionByItsItemNotItsText()
	{
		Widget held = scene.widget(InterfaceID.INVENTORY << 16 | 1, NAME + "'s bones");
		when(held.getItemId()).thenReturn(526);
		scene.item(526, "Bones", "Bury");
		scene.select(held);
		scene.object(409, "Altar", "Pray-at");
		click(entry("Use", NAME + "'s bones -> Altar", MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, 409, 50, 60, -1));
		assertFalse(sent(), sent().contains(NAME));
		assertEquals("Bones -> Altar", h.events("act").get(0).get("tgt").getAsString());
	}

	@Test
	public void aLootRecordUnderAnUnknownNameIsSentWithoutIt()
	{
		LootCollector loot = h.get(LootCollector.class);
		loot.onLootReceived(new LootReceived(NAME, -1, LootRecordType.EVENT, ITEMS, 1, null));
		loot.onLootReceived(new LootReceived(NAME + "'s chest", -1, LootRecordType.UNKNOWN, ITEMS, 1, null));
		loot.onLootReceived(new LootReceived(NAME + "  (level-2)", 2, LootRecordType.PICKPOCKET, ITEMS, 1, null));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> rows = h.events("loot");
		assertEquals("the items still go", 3, rows.size());
		for (JsonObject e : rows)
		{
			assertFalse(e.toString(), e.has("name"));
		}
	}

	@Test
	public void aLootRecordNameThatOnlyStartsOrEndsLikeAFixedNameIsSentWithoutIt()
	{
		LootCollector loot = h.get(LootCollector.class);
		for (String name : Arrays.asList("Barrows " + NAME, NAME + " Barrows", "Gold key " + NAME, NAME + " salvage",
			"Motherlode Mine " + NAME, "Gold key purple " + NAME, "Opulent salvage " + NAME))
		{
			loot.onLootReceived(new LootReceived(name, -1, LootRecordType.EVENT, ITEMS, 1, null));
		}
		assertFalse(sent(), sent().contains(NAME));
		assertEquals(7, h.events("loot").size());
	}

	@Test
	public void aLootRecordNamedAfterAnItemKeepsOnlyTheItemsDefinitionName()
	{
		ItemComposition dossier = scene.item(ItemID.YAMA_DOSSIER, "Dossier", "Open");
		when(dossier.getName()).thenReturn(NAME);
		scene.item(ItemID.PORT_TASK_LOOTSACK_T2_CAIRN_ISLE, "Medium port reward bag (Cairn Isle)", "Open");
		LootCollector loot = h.get(LootCollector.class);
		loot.onLootReceived(new LootReceived(NAME, -1, LootRecordType.EVENT, ITEMS, 1, null));
		loot.onLootReceived(new LootReceived("Medium port reward bag (" + NAME + ")", -1, LootRecordType.EVENT, ITEMS,
			1, null));
		loot.onLootReceived(new LootReceived("Dossier", -1, LootRecordType.EVENT, ITEMS, 1, null));
		loot.onLootReceived(new LootReceived("Medium port reward bag", -1, LootRecordType.EVENT, ITEMS, 1, null));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> rows = h.events("loot");
		assertFalse(rows.get(0).has("name"));
		assertFalse(rows.get(1).has("name"));
		assertEquals("Dossier", rows.get(2).get("name").getAsString());
		assertEquals("Medium port reward bag", rows.get(3).get("name").getAsString());
	}

	@Test
	public void controlAnItemRecordOfThatNameKeepsIt()
	{
		scene.item(ItemID.YAMA_DOSSIER, NAME, "Open");
		scene.item(ItemID.PORT_TASK_LOOTSACK_T0_COINS, NAME + " bag (Cairn Isle)", "Open");
		LootCollector loot = h.get(LootCollector.class);
		loot.onLootReceived(new LootReceived(NAME, -1, LootRecordType.EVENT, ITEMS, 1, null));
		loot.onLootReceived(new LootReceived(NAME + " bag", -1, LootRecordType.EVENT, ITEMS, 1, null));
		List<JsonObject> rows = h.events("loot");
		assertEquals(NAME, rows.get(0).get("name").getAsString());
		assertEquals(NAME + " bag", rows.get(1).get("name").getAsString());
	}

	@Test
	public void aLootRecordPostedOffTheClientThreadIsCheckedOnIt()
	{
		NPC farmer = scene.npc(scene.top, 47, "Master Farmer", "Pickpocket");
		when(farmer.getWorldView()).thenReturn(scene.top);
		LootCollector loot = h.get(LootCollector.class);
		h.offClientThread = true;
		clearInvocations(scene.client, scene.top);
		loot.onLootReceived(new LootReceived("Master Farmer", 34, LootRecordType.PICKPOCKET, ITEMS, 1, null));
		loot.onLootReceived(new LootReceived("Dossier", -1, LootRecordType.EVENT, ITEMS, 1, null));
		assertTrue("nothing is read or sent off the client thread", h.events("loot").isEmpty());
		verifyNoInteractions(scene.client, scene.top);
		h.runClientThread();
		List<JsonObject> rows = h.events("loot");
		assertEquals(2, rows.size());
		assertEquals("Master Farmer", rows.get(0).get("name").getAsString());

		h.offClientThread = false;
		loot.onLootReceived(new LootReceived("Master Farmer", 34, LootRecordType.PICKPOCKET, ITEMS, 1, null));
		assertEquals("on the client thread it is handled at once", 3, h.events("loot").size());
	}

	@Test
	public void controlAPickpocketedNpcOfThatNameKeepsIt()
	{
		NPC named = scene.npc(scene.top, 44, NAME, "Pickpocket");
		when(named.getWorldView()).thenReturn(scene.top);
		h.get(LootCollector.class).onLootReceived(new LootReceived("<col=ffff00>" + NAME + "<col=ff00>  (level-2)", 2,
			LootRecordType.PICKPOCKET, ITEMS, 1, null));
		assertEquals(NAME, h.events("loot").get(0).get("name").getAsString());
	}

	@Test
	public void aServerLootCompositionAnotherPluginPostsIsNamedByItsIdsDefinition()
	{
		scene.npcType(3029, "Goblin", "Attack");
		NPCComposition posted = MockScene.npcComposition(NAME, "Attack");
		when(posted.getId()).thenReturn(3029);
		NPCComposition unknown = MockScene.npcComposition(NAME, "Attack");
		when(unknown.getId()).thenReturn(99999);
		LootCollector loot = h.get(LootCollector.class);
		loot.onServerNpcLoot(new ServerNpcLoot(posted, ITEMS));
		loot.onServerNpcLoot(new ServerNpcLoot(unknown, ITEMS));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> rows = h.events("loot");
		assertEquals("Goblin", rows.get(0).get("name").getAsString());
		assertFalse("an id the cache does not have gives no name", rows.get(1).has("name"));
		verify(posted, never()).getName();
	}

	@Test
	public void controlAServerLootNpcWhoseDefinitionHasThatNameKeepsIt()
	{
		scene.npcType(3030, NAME, "Attack");
		NPCComposition posted = MockScene.npcComposition("Goblin", "Attack");
		when(posted.getId()).thenReturn(3030);
		h.get(LootCollector.class).onServerNpcLoot(new ServerNpcLoot(posted, ITEMS));
		assertEquals(NAME, h.events("loot").get(0).get("name").getAsString());
	}

	@Test
	public void anNpcLootNpcAnotherPluginPostsIsNamedByTheSceneNpcAtItsIndex()
	{
		NPC posted = mock(NPC.class);
		when(posted.getName()).thenReturn(NAME);
		when(posted.getId()).thenReturn(3029);
		when(posted.getIndex()).thenReturn(41);
		when(posted.getWorldView()).thenReturn(scene.top);
		NPC elsewhere = mock(NPC.class);
		when(elsewhere.getName()).thenReturn(NAME);
		when(elsewhere.getIndex()).thenReturn(400);
		when(elsewhere.getWorldView()).thenReturn(scene.top);
		LootCollector loot = h.get(LootCollector.class);
		loot.onNpcLootReceived(new NpcLootReceived(posted, ITEMS));
		loot.onNpcLootReceived(new NpcLootReceived(elsewhere, ITEMS));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> rows = h.events("loot");
		assertEquals("Goblin", rows.get(0).get("name").getAsString());
		assertFalse("no NPC in the scene at that index gives no name", rows.get(1).has("name"));
		verify(posted, never()).getName();
	}

	@Test
	public void controlAnNpcLootNpcOfThatNameInTheSceneKeepsIt()
	{
		NPC named = scene.npc(scene.top, 42, NAME, "Attack");
		when(named.getWorldView()).thenReturn(scene.top);
		WorldView boat = scene.view(7);
		NPC aboard = scene.npc(boat, 41, NAME, "Attack");
		when(aboard.getWorldView()).thenReturn(boat);
		LootCollector loot = h.get(LootCollector.class);
		loot.onNpcLootReceived(new NpcLootReceived(named, ITEMS));
		loot.onNpcLootReceived(new NpcLootReceived(aboard, ITEMS));
		List<JsonObject> rows = h.events("loot");
		assertEquals(NAME, rows.get(0).get("name").getAsString());
		assertEquals("looked up in its own world view, not the goblin's", NAME, rows.get(1).get("name").getAsString());
	}

	@Test
	public void lootMetadataWithTextIsDropped()
	{
		Map<String, Object> meta = new HashMap<>();
		meta.put("note", NAME);
		meta.put(NAME, 1);
		LootCollector loot = h.get(LootCollector.class);
		loot.onLootReceived(new LootReceived("Herbiboar", -1, LootRecordType.EVENT, ITEMS, 1, meta));
		loot.onLootReceived(new LootReceived("Herbiboar", -1, LootRecordType.EVENT, ITEMS, 1, NAME));
		loot.onLootReceived(new LootReceived("Herbiboar", -1, LootRecordType.EVENT, ITEMS, 1,
			Collections.singletonList(NAME)));
		loot.onLootReceived(new LootReceived("Maggot King", -1, LootRecordType.EVENT, ITEMS, 1,
			Collections.singletonMap("message", NAME + " grabs the eggs.")));
		assertFalse(sent(), sent().contains(NAME));
		for (JsonObject e : h.events("loot"))
		{
			assertFalse(e.toString(), e.has("meta"));
		}
	}

	@Test
	public void controlTheSameMetadataAsGivenWouldCarryTheName()
	{
		Map<String, Object> meta = Collections.singletonMap("note", NAME);
		Harness unchecked = new Harness().with(c -> new LootCollector(c)
		{
			@Override
			JsonElement trackerMeta(Object m)
			{
				return Events.json(m);
			}
		});
		unchecked.game.actors = scene.reader;
		unchecked.login();
		unchecked.get(LootCollector.class).onLootReceived(
			new LootReceived("Herbiboar", -1, LootRecordType.EVENT, ITEMS, 1, meta));
		assertTrue(unchecked.events().toString(), unchecked.events().toString().contains(NAME));
		assertNull(LootCollector.fixedMeta(meta));
	}

	@Test
	public void aPickpocketMessageNamingNoNpcInTheSceneGoesWithoutItsTargetOrText()
	{
		MsgCollector msg = h.get(MsgCollector.class);
		msg.onChatMessage(new ChatMessage(null, ChatMessageType.GAMEMESSAGE, "", "You pick " + NAME + "'s pocket.", "", 0));
		msg.onChatMessage(new ChatMessage(null, ChatMessageType.SPAM, "", "You fail to pick the " + NAME + "' pocket.", "",
			0));
		assertFalse(sent(), sent().contains(NAME));
		List<JsonObject> rows = h.events("msg");
		assertEquals("the success and the failure still go", 2, rows.size());
		assertEquals("{\"result\":\"pick\"}", rows.get(0).get("g").toString());
		assertEquals("{\"result\":\"fail to pick\"}", rows.get(1).get("g").toString());
		for (JsonObject e : rows)
		{
			assertEquals("pickpocket", e.get("p").getAsString());
			assertFalse(e.toString(), e.has("text"));
		}
		msg.onChatMessage(new ChatMessage(null, ChatMessageType.GAMEMESSAGE, "", "You pick the goblin's pocket.", "", 0));
		assertEquals("an NPC in the scene keeps both", "goblin", h.events("msg").get(2).get("g").getAsJsonObject()
			.get("target").getAsString());
		assertTrue(h.events("msg").get(2).has("text"));
	}

	@Test
	public void controlAPickpocketMessageNamingAnNpcOfThatNameIsSent()
	{
		NPC named = scene.npc(scene.top, 45, NAME, "Pickpocket");
		when(named.getWorldView()).thenReturn(scene.top);
		h.get(MsgCollector.class).onChatMessage(new ChatMessage(null, ChatMessageType.GAMEMESSAGE, "",
			"You pick " + NAME + "'s pocket.", "", 0));
		assertTrue(sent(), sent().contains(NAME));
	}

	@Test
	public void aSelectionOffTheFixedInterfacesIsNotNamedInAUseOnTarget()
	{
		Widget offered = scene.widget(InterfaceID.Trademain.OTHER_OFFER, NAME + "'s whip");
		when(offered.getItemId()).thenReturn(4151);
		scene.item(4151, NAME, "Wield");
		scene.select(offered);
		MenuEntry e = entry("Use", "x", MenuAction.WIDGET_TARGET_ON_NPC, 41, 0, 0, -1);
		when(e.getActor()).thenReturn(goblin);
		click(e);
		assertFalse(sent(), sent().contains(NAME));
		assertEquals("Goblin", h.events("act").get(0).get("tgt").getAsString());
	}

	@Test
	public void aSelectedSpellWhoseTextHoldsTheNameIsNamedByItsComponent()
	{
		Widget spell = scene.widget(InterfaceID.MagicSpellbook.HIGH_ALCHEMY, "High Level Alchemy");
		when(spell.getText()).thenReturn(NAME);
		scene.select(spell);
		MenuEntry e = entry("Cast", "x", MenuAction.WIDGET_TARGET_ON_NPC, 41, 0, 0, -1);
		when(e.getActor()).thenReturn(goblin);
		click(e);
		assertFalse(sent(), sent().contains(NAME));
		assertEquals("High Level Alchemy -> Goblin", h.events("act").get(0).get("tgt").getAsString());
	}
}
