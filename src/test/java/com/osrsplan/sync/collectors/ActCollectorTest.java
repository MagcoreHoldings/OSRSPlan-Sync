package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Harness;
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
		act.click("Attack", "<col=ffff00>Goblin<col=ff00>  (level-2)", MenuAction.NPC_SECOND_OPTION, 1234, 0, 0, -1,
			ActorRef.npc(3029, 1234));
		JsonObject e = only();
		assertEquals(Harness.sorted("k", "t", "tk", "opt", "tgt", "type", "id", "p0", "p1"), Harness.fields(e));
		assertEquals("Attack", e.get("opt").getAsString());
		assertEquals("the NPC's name is kept; markup is removed by the scrub", "Goblin  (level-2)",
			e.get("tgt").getAsString());
		assertEquals("NPC_SECOND_OPTION", e.get("type").getAsString());
		assertEquals(1234, e.get("id").getAsInt());
		assertEquals(0, e.get("p0").getAsInt());
		assertEquals(0, e.get("p1").getAsInt());
	}

	@Test
	public void objectsAndGroundItemsKeepTheTarget()
	{
		assertTrue(ActCollector.keepsTarget(MenuAction.GAME_OBJECT_FIRST_OPTION, 52 << 16, null));
		assertTrue(ActCollector.keepsTarget(MenuAction.EXAMINE_OBJECT, 0, null));
		assertTrue(ActCollector.keepsTarget(MenuAction.GROUND_ITEM_THIRD_OPTION, 0, null));
		assertTrue(ActCollector.keepsTarget(MenuAction.WIDGET_TARGET_ON_GROUND_ITEM, 0, null));
		act.click("Chop down", "<col=ffff>Yew tree", MenuAction.GAME_OBJECT_FIRST_OPTION, 10822, 50, 60, -1, null);
		assertEquals("Yew tree", only().get("tgt").getAsString());
	}

	@Test
	public void anItemOpInTheInventoryCarriesTheItemAndTheTarget()
	{
		act.click("Eat", "<col=ff9040>Shark", MenuAction.CC_OP, 2, 5, InterfaceID.INVENTORY << 16, 385, null);
		JsonObject e = only();
		assertEquals(385, e.get("item").getAsInt());
		assertEquals("Shark", e.get("tgt").getAsString());
		assertEquals(InterfaceID.INVENTORY << 16, e.get("p1").getAsInt());
	}

	@Test
	public void aSpellCastOnAnInventoryItemKeepsTheTarget()
	{
		act.click("Cast", "<col=00ff00>High Level Alchemy</col> -> <col=ff9040>Rune platebody",
			MenuAction.WIDGET_TARGET_ON_WIDGET, 0, 7, InterfaceID.INVENTORY << 16, 1127, null);
		JsonObject e = only();
		assertEquals("High Level Alchemy -> Rune platebody", e.get("tgt").getAsString());
		assertEquals(1127, e.get("item").getAsInt());
	}

	@Test
	public void noItemMeansNoItemField()
	{
		act.click("Walk here", "", MenuAction.WALK, 0, 50, 60, -1, null);
		assertFalse(only().has("item"));
	}

	@Test
	public void aPlayerOptionBlanksTheTargetAndDropsThePlayersIndex()
	{
		act.click("Trade with", "<col=ffffff>Bob Smith<col=ff00>  (level-90)", MenuAction.PLAYER_FOURTH_OPTION, 517, 0, 0,
			-1, ActorRef.player());
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertEquals("Trade with", e.get("opt").getAsString());
		assertEquals("PLAYER_FOURTH_OPTION", e.get("type").getAsString());
		assertFalse("the player's index is not sent", e.has("id"));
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
		act.click("Cast", "Wind Strike -> Bob Smith", MenuAction.WIDGET_TARGET_ON_PLAYER, 517, 0, 0, -1, null);
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertFalse(e.has("id"));
	}

	@Test
	public void anyEntryWhoseActorIsAnotherPlayerBlanksTheTarget()
	{
		act.click("Examine", "Bob Smith", MenuAction.EXAMINE_NPC, 517, 0, 0, -1, ActorRef.player());
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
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
		act.click("Lookup", "<col=ffffff>Stranger Name", MenuAction.RUNELITE, 2, 0, 0, -1, null);
		act.click("Note <col=ffffff>Stranger Name", "<col=ffffff>Stranger Name", MenuAction.RUNELITE_PLAYER, 517, 0, 0,
			-1, null);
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
		act.click("Enter house", "<col=ffffff>Stranger Name", MenuAction.CC_OP, 1, 4, InterfaceID.POH_BOARD << 16 | 9, -1,
			null);
		act.click("Kick", "<col=ffffff>Stranger Name", MenuAction.CC_OP, 1, 2, InterfaceID.TOB_PARTYDETAILS << 16 | 30, -1,
			null);
		act.click("Delete", "<col=ff9040>Someone Ignored", MenuAction.CC_OP, 2, 3, InterfaceID.IGNORE << 16 | 11, -1, null);
		act.click("Select", "Bob Smith", MenuAction.CC_OP, 1, 0, InterfaceID.GROUPING << 16 | 3, -1, null);
		for (JsonObject e : h.events("act"))
		{
			assertEquals(e.toString(), "", e.get("tgt").getAsString());
		}
		assertEquals(4, h.events("act").size());
		int[] lists = {InterfaceID.CHATBOX, InterfaceID.FRIENDS, InterfaceID.IGNORE, InterfaceID.CHATCHANNEL_CURRENT,
			InterfaceID.CLANS_SIDEPANEL, InterfaceID.PM_CHAT, InterfaceID.TOB_PARTYLIST};
		for (int group : lists)
		{
			assertFalse(String.valueOf(group), ActCollector.keepsTarget(MenuAction.CC_OP, group << 16 | 7, null));
		}
	}

	@Test
	public void theTradePartnersSideCarriesNoItemAndNoTarget()
	{
		act.click("Value", "<col=ff9040>Abyssal whip", MenuAction.CC_OP, 1, 3, InterfaceID.Trademain.OTHER_OFFER, 4151,
			null);
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertFalse("the partner's item is not sent", e.has("item"));
		assertEquals(Harness.sorted("k", "t", "tk", "opt", "tgt", "type", "id", "p0", "p1"), Harness.fields(e));
	}

	@Test
	public void anInterfaceOutsideTheFixedListCarriesNoItem()
	{
		act.click("Wield", "<col=ff9040>Abyssal whip", MenuAction.CC_OP, 2, 14,
			InterfaceID.PVP_ARENA_STAGINGAREA_SHARELOADOUT << 16 | 5, 4151, null);
		JsonObject e = only();
		assertFalse("a shared loadout's item is not sent", e.has("item"));
		assertEquals("", e.get("tgt").getAsString());
		assertEquals("Wield", e.get("opt").getAsString());
	}

	@Test
	public void aPluginEntryOnTheTradeScreenCarriesNoItem()
	{
		act.click("Check price", "<col=ff9040>Abyssal whip", MenuAction.RUNELITE, 0, 3,
			InterfaceID.Trademain.OTHER_OFFER, 4151, null);
		JsonObject e = only();
		assertFalse(e.has("item"));
		assertEquals("", e.get("opt").getAsString());
		assertEquals("", e.get("tgt").getAsString());
	}

	@Test
	@SuppressWarnings("deprecation")
	public void aTypeOffBothListsCarriesNoItem()
	{
		act.click("Wield", "<col=ff9040>Abyssal whip", MenuAction.ITEM_SECOND_OPTION, 4151, 3,
			InterfaceID.INVENTORY << 16, 4151, null);
		act.click("Trade with", "Bob Smith", MenuAction.PLAYER_FOURTH_OPTION, 517, 0, 0, 4151, null);
		for (JsonObject e : h.events("act"))
		{
			assertFalse(e.toString(), e.has("item"));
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
	public void aPlayerNameInTheOptionIsScrubbed()
	{
		h.game.names.add("Bob Smith");
		act.click("Follow Bob Smith", "x", MenuAction.CC_OP, 1, 0, InterfaceID.INVENTORY << 16, -1, null);
		assertEquals("Follow <player>", only().get("opt").getAsString());
	}
}
