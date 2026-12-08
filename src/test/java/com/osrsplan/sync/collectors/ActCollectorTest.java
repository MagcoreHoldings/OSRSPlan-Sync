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
		assertEquals("markup is removed by the scrub", "Goblin  (level-2)", e.get("tgt").getAsString());
		assertEquals("NPC_SECOND_OPTION", e.get("type").getAsString());
		assertEquals(1234, e.get("id").getAsInt());
		assertEquals(0, e.get("p0").getAsInt());
		assertEquals(0, e.get("p1").getAsInt());
	}

	@Test
	public void anItemOpCarriesTheItemId()
	{
		act.click("Eat", "<col=ff9040>Shark", MenuAction.CC_OP, 2, 5, InterfaceID.INVENTORY << 16, 385, null);
		JsonObject e = only();
		assertEquals(385, e.get("item").getAsInt());
		assertEquals("Shark", e.get("tgt").getAsString());
		assertEquals(InterfaceID.INVENTORY << 16, e.get("p1").getAsInt());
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
	public void everyActionNamingAPlayerBlanksTheTargetEvenWithoutAnActor()
	{
		for (MenuAction a : MenuAction.values())
		{
			if (a.name().contains("PLAYER"))
			{
				assertTrue(a.name(), ActCollector.targetsPlayer(a, 0, null));
			}
		}
		act.click("Cast", "Wind Strike -> Bob Smith", MenuAction.WIDGET_TARGET_ON_PLAYER, 517, 0, 0, -1, null);
		assertEquals("", only().get("tgt").getAsString());
	}

	@Test
	public void anyEntryWhoseActorIsAnotherPlayerBlanksTheTarget()
	{
		act.click("Examine", "Bob Smith", MenuAction.EXAMINE_NPC, 517, 0, 0, -1, ActorRef.player());
		assertEquals("", only().get("tgt").getAsString());
	}

	@Test
	public void theLocalPlayerAsActorKeepsTheTarget()
	{
		assertFalse(ActCollector.targetsPlayer(MenuAction.RUNELITE, 0, ActorRef.self(-1)));
	}

	@Test
	public void entriesOnInterfacesThatListPlayersBlankTheTarget()
	{
		int[] lists = {InterfaceID.CHATBOX, InterfaceID.FRIENDS, InterfaceID.IGNORE, InterfaceID.CHATCHANNEL_CURRENT,
			InterfaceID.CLANS_SIDEPANEL, InterfaceID.PM_CHAT};
		for (int group : lists)
		{
			assertTrue(String.valueOf(group), ActCollector.targetsPlayer(MenuAction.CC_OP, group << 16 | 7, null));
		}
		act.click("Delete", "<col=ff9040>Someone Ignored", MenuAction.CC_OP, 2, 3, InterfaceID.IGNORE << 16 | 11, -1, null);
		JsonObject e = only();
		assertEquals("", e.get("tgt").getAsString());
		assertEquals("Delete", e.get("opt").getAsString());
	}

	@Test
	public void otherInterfacesKeepTheTarget()
	{
		assertFalse(ActCollector.targetsPlayer(MenuAction.CC_OP, InterfaceID.INVENTORY << 16, null));
		assertFalse("an object's scene y is not an interface", ActCollector.targetsPlayer(MenuAction.GAME_OBJECT_FIRST_OPTION, 52,
			null));
	}

	@Test
	public void aPlayerNameInTheOptionIsScrubbed()
	{
		h.game.names.add("Bob Smith");
		act.click("Follow Bob Smith", "x", MenuAction.CC_OP, 1, 0, InterfaceID.INVENTORY << 16, -1, null);
		assertEquals("Follow <player>", only().get("opt").getAsString());
	}
}
