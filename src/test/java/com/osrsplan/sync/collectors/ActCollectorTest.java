package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Definition;
import com.osrsplan.sync.collect.Harness;
import java.util.Arrays;
import java.util.List;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import org.junit.Test;

public class ActCollectorTest
{
	private final Harness h = new Harness().with(ActCollector::new).login();
	private final ActCollector act = h.get(ActCollector.class);

	private JsonObject only()
	{
		List<JsonObject> events = h.events("act");
		assertEquals(1, events.size());
		return Harness.wire(events.get(0));
	}

	@Test
	public void aClickOnAnNpcCarriesEveryFieldOfTheRow()
	{
		h.game.npcDef(ActorRef.TOP_LEVEL, 1234, "Goblin", null, "Attack", null, null, null);
		act.click("Attack", MenuAction.NPC_SECOND_OPTION, 1234, 0, 0, -1, ActorRef.npc(3029, 1234));
		JsonObject e = only();
		assertEquals(Harness.sorted("k", "t", "tk", "opt", "tgt", "type", "id", "p0", "p1"), Harness.fields(e));
		assertEquals("Attack", e.get("opt").getAsString());
		assertEquals("the NPC's definition name", "Goblin", e.get("tgt").getAsString());
		assertEquals("NPC_SECOND_OPTION", e.get("type").getAsString());
		assertEquals(1234, e.get("id").getAsInt());
		assertEquals(0, e.get("p0").getAsInt());
		assertEquals(0, e.get("p1").getAsInt());
	}

	@Test
	public void anNpcOnABoatIsLookedUpInItsOwnWorldView()
	{
		h.game.npcDef(7, 12, "Ship's cat", "Pet");
		act.click("Pet", MenuAction.NPC_FIRST_OPTION, 12, 0, 0, -1, ActorRef.npc(9001, 12, 7, null, 0, -1));
		JsonObject e = only();
		assertEquals("Ship's cat", e.get("tgt").getAsString());
		assertEquals("Pet", e.get("opt").getAsString());
	}

	@Test
	public void anNpcEntryWithoutAnActorIsLookedUpByItsIndexInTheTopLevelWorld()
	{
		h.game.npcDef(ActorRef.TOP_LEVEL, 55, "Banker", "Talk-to", "Bank");
		act.click("Bank", MenuAction.NPC_THIRD_OPTION, 55, 0, 0, -1, null);
		assertEquals("Banker", only().get("tgt").getAsString());
	}

	@Test
	public void objectsAndGroundItemsTakeTheirTargetFromTheirDefinition()
	{
		assertTrue(ActCollector.keepsTarget(MenuAction.GAME_OBJECT_FIRST_OPTION, 52 << 16, null));
		assertTrue(ActCollector.keepsTarget(MenuAction.EXAMINE_OBJECT, 0, null));
		assertTrue(ActCollector.keepsTarget(MenuAction.GROUND_ITEM_THIRD_OPTION, 0, null));
		assertTrue(ActCollector.keepsTarget(MenuAction.WIDGET_TARGET_ON_GROUND_ITEM, 0, null));
		h.game.objectDefs.put(10822, new Definition("Yew tree", new String[]{"Chop down", null}));
		h.game.itemDefs.put(526, new Definition("Bones", new String[]{"Bury"}));
		act.click("Chop down", MenuAction.GAME_OBJECT_FIRST_OPTION, 10822, 50, 60, -1, null);
		act.click("Take", MenuAction.GROUND_ITEM_THIRD_OPTION, 526, 50, 60, -1, null);
		List<JsonObject> events = h.events("act");
		assertEquals("Yew tree", events.get(0).get("tgt").getAsString());
		assertEquals("Chop down", events.get(0).get("opt").getAsString());
		assertEquals("Bones", events.get(1).get("tgt").getAsString());
		assertEquals("Take", events.get(1).get("opt").getAsString());
	}

	@Test
	public void anUnreadableDefinitionLeavesTheTargetEmpty()
	{
		act.click("Chop down", MenuAction.GAME_OBJECT_FIRST_OPTION, 10822, 50, 60, -1, null);
		act.click("Attack", MenuAction.NPC_SECOND_OPTION, 9, 0, 0, -1, ActorRef.npc(3029, 9));
		for (JsonObject e : h.events("act"))
		{
			assertEquals(e.toString(), "", e.get("tgt").getAsString());
			assertEquals(e.toString(), "", e.get("opt").getAsString());
		}
	}

	@Test
	public void anItemOpInTheInventoryCarriesTheItemAndItsDefinitionName()
	{
		h.game.widgetDef(InterfaceID.INVENTORY << 16, 5, "<col=ff9040>Shark</col>", null, "Eat", null, null, "Drop");
		h.game.itemDefs.put(385, new Definition("Shark", new String[]{null, "Eat"}));
		act.click("Eat", MenuAction.CC_OP, 2, 5, InterfaceID.INVENTORY << 16, 385, null);
		JsonObject e = only();
		assertEquals(385, e.get("item").getAsInt());
		assertEquals("Shark", e.get("tgt").getAsString());
		assertEquals("Eat", e.get("opt").getAsString());
		assertEquals(InterfaceID.INVENTORY << 16, e.get("p1").getAsInt());
	}

	@Test
	public void aComponentWithNoItemIsNamedByItsOwnName()
	{
		h.game.widgetDef(InterfaceID.MagicSpellbook.TELEPORT_HOME_STANDARD, -1, "<col=00ff00>Lumbridge Home Teleport</col>",
			"Cast");
		act.click("Cast", MenuAction.CC_OP, 1, -1, InterfaceID.MagicSpellbook.TELEPORT_HOME_STANDARD, -1, null);
		JsonObject e = only();
		assertEquals("the markup goes with the scrub", "Lumbridge Home Teleport", e.get("tgt").getAsString());
		assertEquals("Cast", e.get("opt").getAsString());
	}

	@Test
	public void aSpellCastOnAnInventoryItemNamesBothFromTheGamesData()
	{
		h.game.selected = "<col=00ff00>High Level Alchemy</col>";
		h.game.widgetDef(InterfaceID.INVENTORY << 16, 7, "<col=ff9040>Rune platebody</col>", "Wear");
		h.game.itemDefs.put(1127, new Definition("Rune platebody", new String[]{"Wear"}));
		act.click("Cast", MenuAction.WIDGET_TARGET_ON_WIDGET, 0, 7, InterfaceID.INVENTORY << 16, 1127, null);
		JsonObject e = only();
		assertEquals("High Level Alchemy -> Rune platebody", e.get("tgt").getAsString());
		assertEquals("Cast", e.get("opt").getAsString());
		assertEquals(1127, e.get("item").getAsInt());
	}

	@Test
	public void anItemUsedOnAnNpcNamesBothWithoutTheSelectionTheTargetAlone()
	{
		h.game.npcDef(ActorRef.TOP_LEVEL, 30, "Sheep", "Shear");
		h.game.selected = "Shears";
		act.click("Use", MenuAction.WIDGET_TARGET_ON_NPC, 30, 0, 0, -1, ActorRef.npc(2693, 30));
		h.game.selected = null;
		act.click("Use", MenuAction.WIDGET_TARGET_ON_NPC, 30, 0, 0, -1, ActorRef.npc(2693, 30));
		List<JsonObject> events = h.events("act");
		assertEquals("Shears -> Sheep", events.get(0).get("tgt").getAsString());
		assertEquals("Sheep", events.get(1).get("tgt").getAsString());
		assertEquals("Use", events.get(0).get("opt").getAsString());
	}

	@Test
	public void noItemMeansNoItemField()
	{
		act.click("Walk here", MenuAction.WALK, 0, 50, 60, -1, null);
		JsonObject e = only();
		assertFalse(e.has("item"));
		assertEquals("Walk here", e.get("opt").getAsString());
		assertEquals("", e.get("tgt").getAsString());
	}

	@Test
	public void aPlayerOptionBlanksTheTargetAndDropsThePlayersIndex()
	{
		h.game.npcDef(ActorRef.TOP_LEVEL, 517, "Gnome", "Trade with");
		act.click("Trade with", MenuAction.PLAYER_FOURTH_OPTION, 517, 0, 0, -1, ActorRef.player());
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertEquals("a player's options are not a definition's actions", "", e.get("opt").getAsString());
		assertEquals("PLAYER_FOURTH_OPTION", e.get("type").getAsString());
		assertFalse("the player's index is not sent", e.has("id"));
	}

	@Test
	public void aPlayerOptionTheGameSetIsKeptAndTheTargetStaysEmpty()
	{
		h.game.playerOptions = Arrays.asList("Attack", "Trade with", "Follow", "Challenge");
		act.click("Trade with", MenuAction.PLAYER_FOURTH_OPTION, 517, 0, 0, -1, ActorRef.player());
		act.click("<col=ffffff>Attack", MenuAction.PLAYER_SECOND_OPTION, 517, 0, 0, -1, null);
		act.click("Follow", MenuAction.NPC_FIRST_OPTION, 517, 0, 0, -1, ActorRef.player());
		List<JsonObject> rows = h.events("act");
		assertEquals("Trade with", rows.get(0).get("opt").getAsString());
		assertEquals("Attack", rows.get(1).get("opt").getAsString());
		assertEquals("Follow", rows.get(2).get("opt").getAsString());
		for (JsonObject e : rows)
		{
			assertEquals(e.toString(), "", e.get("tgt").getAsString());
			assertFalse(e.toString(), e.has("id"));
		}
	}

	@Test
	public void aPlayerOptionTheGameDidNotSetIsDropped()
	{
		h.game.playerOptions = Arrays.asList("Attack", "Trade with");
		act.click("Trade with Stranger Name", MenuAction.PLAYER_FOURTH_OPTION, 517, 0, 0, -1, ActorRef.player());
		act.click("Attack", MenuAction.RUNELITE_PLAYER, 517, 0, 0, -1, null);
		for (JsonObject e : h.events("act"))
		{
			assertEquals(e.toString(), "", e.get("opt").getAsString());
		}
	}

	@Test
	public void everyActionNamingAPlayerBlanksTheTargetAndDropsTheIndex()
	{
		for (MenuAction a : MenuAction.values())
		{
			if (a.name().contains("PLAYER"))
			{
				assertTrue(a.name(), ActCollector.targetsPlayer(a, null));
				assertFalse(a.name(), ActCollector.keepsTarget(a, InterfaceID.INVENTORY << 16, null));
			}
		}
		h.game.selected = "Wind Strike";
		act.click("Cast", MenuAction.WIDGET_TARGET_ON_PLAYER, 517, 0, 0, -1, null);
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertFalse(e.has("id"));
	}

	@Test
	public void anyEntryWhoseActorIsAnotherPlayerBlanksTheTargetAndReadsNoDefinition()
	{
		h.game.npcDef(ActorRef.TOP_LEVEL, 517, "Goblin", "Attack");
		act.click("Attack", MenuAction.NPC_SECOND_OPTION, 517, 0, 0, -1, ActorRef.player());
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertEquals("not an NPC's action either", "", e.get("opt").getAsString());
		assertFalse(e.has("id"));
	}

	@Test
	public void theLocalPlayerAsActorIsNotAnotherPlayer()
	{
		assertFalse(ActCollector.targetsPlayer(MenuAction.CC_OP, ActorRef.self(-1)));
		assertTrue(ActCollector.keepsTarget(MenuAction.CC_OP, InterfaceID.INVENTORY << 16, ActorRef.self(-1)));
	}

	@Test
	public void anEntryAnotherPluginAddsCarriesNeitherItsOptionNorItsTarget()
	{
		act.click("Lookup", MenuAction.RUNELITE, 2, 0, 0, -1, null);
		act.click("Examine", MenuAction.RUNELITE, 2, 0, 0, -1, null);
		act.click("Note <col=ffffff>Stranger Name", MenuAction.RUNELITE_PLAYER, 517, 0, 0, -1, null);
		for (JsonObject e : h.events("act"))
		{
			assertEquals(e.toString(), "", e.get("tgt").getAsString());
			assertEquals(e.toString(), "", e.get("opt").getAsString());
		}
		assertEquals("RUNELITE", h.events("act").get(0).get("type").getAsString());
		for (MenuAction a : MenuAction.values())
		{
			if (a.name().startsWith("RUNELITE"))
			{
				assertFalse(a.name(), ActCollector.keepsTarget(a, InterfaceID.INVENTORY << 16, null));
			}
		}
	}

	@Test
	public void widgetsOutsideTheFixedListBlankTheTarget()
	{
		h.game.widgetDef(InterfaceID.POH_BOARD << 16 | 9, 4, "<col=ffffff>Stranger Name", "Enter house");
		h.game.widgetDef(InterfaceID.TOB_PARTYDETAILS << 16 | 30, 2, "<col=ffffff>Stranger Name", "Kick");
		act.click("Enter house", MenuAction.CC_OP, 1, 4, InterfaceID.POH_BOARD << 16 | 9, -1, null);
		act.click("Kick", MenuAction.CC_OP, 1, 2, InterfaceID.TOB_PARTYDETAILS << 16 | 30, -1, null);
		act.click("Delete", MenuAction.CC_OP, 2, 3, InterfaceID.IGNORE << 16 | 11, -1, null);
		act.click("Select", MenuAction.CC_OP, 1, 0, InterfaceID.GROUPING << 16 | 3, -1, null);
		for (JsonObject e : h.events("act"))
		{
			assertEquals(e.toString(), "", e.get("tgt").getAsString());
		}
		assertFalse(h.events().toString().contains("Stranger"));
		assertEquals(4, h.events("act").size());
		int[] lists = {InterfaceID.CHATBOX, InterfaceID.FRIENDS, InterfaceID.IGNORE, InterfaceID.CHATCHANNEL_CURRENT,
			InterfaceID.CLANS_SIDEPANEL, InterfaceID.PM_CHAT, InterfaceID.TOB_PARTYLIST};
		for (int group : lists)
		{
			assertFalse(String.valueOf(group), ActCollector.keepsTarget(MenuAction.CC_OP, group << 16 | 7, null));
		}
	}

	@Test
	public void theTradePartnersSideCarriesNoItemAndNoTargetAndItsItemIsNotLookedUp()
	{
		h.game.itemDefs.put(4151, new Definition("Abyssal whip", new String[]{"Wield"}));
		h.game.widgetDef(InterfaceID.Trademain.OTHER_OFFER, 3, "<col=ff9040>Abyssal whip", "Value");
		act.click("Value", MenuAction.CC_OP, 1, 3, InterfaceID.Trademain.OTHER_OFFER, 4151, null);
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertFalse("the partner's item is not sent", e.has("item"));
		assertEquals("Value", e.get("opt").getAsString());
		assertEquals(Harness.sorted("k", "t", "tk", "opt", "tgt", "type", "id", "p0", "p1"), Harness.fields(e));
	}

	@Test
	public void anInterfaceOutsideTheFixedListCarriesNoItem()
	{
		h.game.widgetDef(InterfaceID.PVP_ARENA_STAGINGAREA_SHARELOADOUT << 16 | 5, 14, "Abyssal whip", "Wield");
		act.click("Wield", MenuAction.CC_OP, 2, 14, InterfaceID.PVP_ARENA_STAGINGAREA_SHARELOADOUT << 16 | 5, 4151, null);
		JsonObject e = only();
		assertFalse("a shared loadout's item is not sent", e.has("item"));
		assertEquals("", e.get("tgt").getAsString());
		assertEquals("Wield", e.get("opt").getAsString());
	}

	@Test
	public void aPluginEntryOnTheTradeScreenCarriesNoItem()
	{
		act.click("Check price", MenuAction.RUNELITE, 0, 3, InterfaceID.Trademain.OTHER_OFFER, 4151, null);
		JsonObject e = only();
		assertFalse(e.has("item"));
		assertEquals("", e.get("opt").getAsString());
		assertEquals("", e.get("tgt").getAsString());
	}

	@Test
	@SuppressWarnings("deprecation")
	public void aTypeOffBothListsCarriesNoItem()
	{
		act.click("Wield", MenuAction.ITEM_SECOND_OPTION, 4151, 3, InterfaceID.INVENTORY << 16, 4151, null);
		act.click("Trade with", MenuAction.PLAYER_FOURTH_OPTION, 517, 0, 0, 4151, null);
		for (JsonObject e : h.events("act"))
		{
			assertFalse(e.toString(), e.has("item"));
			assertEquals(e.toString(), "", e.get("tgt").getAsString());
		}
		assertEquals(2, h.events("act").size());
		assertTrue("as a control", ActCollector.keepsItem(MenuAction.CC_OP, InterfaceID.INVENTORY << 16));
		assertTrue(ActCollector.keepsItem(MenuAction.WIDGET_TARGET_ON_NPC, 0));
	}

	@Test
	public void theInterfacesThatKeepTheTargetAreFixed()
	{
		int[] kept = {InterfaceID.INVENTORY, InterfaceID.WORNITEMS, InterfaceID.EQUIPMENT, InterfaceID.EQUIPMENT_SIDE,
			InterfaceID.BANKMAIN, InterfaceID.BANKSIDE, InterfaceID.BANK_DEPOSITBOX, InterfaceID.SEED_VAULT,
			InterfaceID.SEED_VAULT_DEPOSIT, InterfaceID.SHOPMAIN, InterfaceID.SHOPSIDE, InterfaceID.GE_OFFERS,
			InterfaceID.GE_OFFERS_SIDE, InterfaceID.SKILLMULTI, InterfaceID.SMITHING, InterfaceID.MAGIC_SPELLBOOK,
			InterfaceID.PRAYERBOOK, InterfaceID.QUICKPRAYER, InterfaceID.STATS, InterfaceID.COMBAT_INTERFACE};
		assertEquals(kept.length, ActCollector.ITEM_INTERFACES.size());
		for (int group : kept)
		{
			assertTrue(String.valueOf(group), ActCollector.keepsTarget(MenuAction.CC_OP, group << 16, null));
		}
	}

	@Test
	public void theOptionsTheClientBuildsAreFixed()
	{
		assertEquals(Harness.sorted("Walk here", "Examine", "Use", "Cast", "Cancel", "Continue", "Close", "Take", "Light"),
			Harness.sorted(ActCollector.FIXED_OPTIONS.toArray(new String[0])));
	}

	@Test
	public void anOptionIsKeptOnlyAsOneOfTheDefinitionsActionsOrAFixedOption()
	{
		Definition npc = new Definition("Goblin", new String[]{null, "Attack", null, null, null});
		assertEquals("Attack", ActCollector.keptOption("Attack", npc));
		assertEquals("markup aside", "Attack", ActCollector.keptOption("<col=ffff00>Attack</col>", npc));
		assertEquals("the action's own text is sent", "<col=ff0000>Bank", ActCollector.keptOption("Bank",
			new Definition("Banker", new String[]{"<col=ff0000>Bank"})));
		assertEquals("Examine", ActCollector.keptOption("Examine", npc));
		assertEquals("Examine", ActCollector.keptOption("Examine", null));
		assertEquals("", ActCollector.keptOption("Talk-to", npc));
		assertEquals("", ActCollector.keptOption("Attack", null));
		assertEquals("", ActCollector.keptOption("Attack QaUnknownZulu", npc));
		assertNull(ActCollector.keptOption(null, npc));
	}

	@Test
	public void aNameInAnOptionThatIsNotAnActionIsDropped()
	{
		h.game.widgetDef(InterfaceID.INVENTORY << 16, 0, "Shark", "Eat");
		act.click("Follow Bob Smith", MenuAction.CC_OP, 1, 0, InterfaceID.INVENTORY << 16, -1, null);
		assertEquals("", only().get("opt").getAsString());
	}
}
