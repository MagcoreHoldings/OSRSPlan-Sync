package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.event.Tile;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.events.PlayerLootReceived;
import net.runelite.client.game.ItemStack;
import net.runelite.http.api.loottracker.LootRecordType;
import org.junit.Test;

public class LootCollectorTest
{
	private static final List<ItemStack> ITEMS = Arrays.asList(new ItemStack(526, 1), new ItemStack(995, 37));

	private final Harness h = new Harness().with(LootCollector::new).login();
	private final LootCollector loot = h.get(LootCollector.class);

	private JsonObject only()
	{
		List<JsonObject> events = h.events("loot");
		assertEquals(1, events.size());
		return Harness.wire(events.get(0));
	}

	@Test
	public void npcLootCarriesTheNpcAndItsTile()
	{
		loot.npcLoot(ActorRef.npc(3029, 41, ActorRef.TOP_LEVEL, "Goblin", 2, -1), new Tile(3250, 3240, 0, false), ITEMS);
		JsonObject e = only();
		assertEquals(Harness.sorted("k", "t", "tk", "src", "id", "name", "lvl", "items", "tile"), Harness.fields(e));
		assertEquals("npc", e.get("src").getAsString());
		assertEquals(3029, e.get("id").getAsInt());
		assertEquals("Goblin", e.get("name").getAsString());
		assertEquals(2, e.get("lvl").getAsInt());
		assertEquals("[[526,1],[995,37]]", e.get("items").toString());
		assertEquals("[3250,3240,0]", e.get("tile").toString());
	}

	@Test
	public void npcLootInAnInstanceUsesTheTemplateTileAndMarksIt()
	{
		loot.npcLoot(ActorRef.npc(2042, 3, ActorRef.TOP_LEVEL, "Zulrah", 725, -1), new Tile(2266, 3072, 0, true), ITEMS);
		assertTrue(only().get("inst").getAsBoolean());
	}

	@Test
	public void serverLootCarriesTheNpcAndThePlayersTile()
	{
		loot.serverLoot(3029, "Goblin", 2, ITEMS);
		JsonObject e = only();
		assertEquals(Harness.sorted("k", "t", "tk", "src", "id", "name", "lvl", "items", "tile"), Harness.fields(e));
		assertEquals("server", e.get("src").getAsString());
		assertEquals("[3222,3218,0]", e.get("tile").toString());
	}

	@Test
	public void eachLootTrackerTypeMapsToItsSourceAndNpcAndPlayerAreSkipped()
	{
		assertEquals("event", LootCollector.trackerSource(LootRecordType.EVENT));
		assertEquals("pickpocket", LootCollector.trackerSource(LootRecordType.PICKPOCKET));
		assertEquals("other", LootCollector.trackerSource(LootRecordType.UNKNOWN));
		assertEquals("other", LootCollector.trackerSource(null));
		assertNull(LootCollector.trackerSource(LootRecordType.NPC));
		assertNull(LootCollector.trackerSource(LootRecordType.PLAYER));

		loot.trackerLoot(LootRecordType.NPC, "Goblin", 2, ITEMS, 1, 3029);
		loot.trackerLoot(LootRecordType.PLAYER, "Bob Smith", 90, ITEMS, 1, null);
		assertTrue(h.events("loot").isEmpty());
	}

	@Test
	public void anEventCarriesItsNameMetaAndNoLevelWhenUnknown()
	{
		loot.trackerLoot(LootRecordType.EVENT, "Herbiboar", -1, ITEMS, 1, 77);
		JsonObject e = only();
		assertEquals(Harness.sorted("k", "t", "tk", "src", "name", "items", "tile", "meta"), Harness.fields(e));
		assertEquals("event", e.get("src").getAsString());
		assertEquals("Herbiboar", e.get("name").getAsString());
		assertEquals(77, e.get("meta").getAsInt());
	}

	@Test
	public void metaIsSentOnlyAsAWholeNumber()
	{
		assertEquals("77", LootCollector.fixedMeta(77).toString());
		assertEquals("5000000000", LootCollector.fixedMeta(5_000_000_000L).toString());
		assertEquals("7", LootCollector.fixedMeta((short) 7).toString());
		assertEquals("3", LootCollector.fixedMeta((byte) 3).toString());
		assertNull(LootCollector.fixedMeta(null));
		assertNull(LootCollector.fixedMeta("77"));
		assertNull(LootCollector.fixedMeta(1.5));
		assertNull(LootCollector.fixedMeta(true));
		Map<String, Integer> levels = new LinkedHashMap<>();
		levels.put("HERBLORE", 77);
		assertNull("a map holds keys of any text", LootCollector.fixedMeta(levels));
		assertNull(LootCollector.fixedMeta(Arrays.asList(1, 2)));
		assertNull(LootCollector.fixedMeta(new Object()));
	}

	@Test
	public void theEventNamesKeptAsTheyAreAreFixed()
	{
		assertEquals(72, LootCollector.EVENT_NAMES.size());
		for (String name : Arrays.asList("Barrows", "Chambers of Xeric", "Theatre of Blood", "Tombs of Amascut",
			"Herbiboar", "Clue Scroll (Master)", "Reward pool (Tempoross)", "Redwood Bird House",
			"H.A.M. chest (silver)", "Zombie Pirate's Locker"))
		{
			assertTrue(name, LootCollector.EVENT_NAMES.contains(name));
		}
		assertFalse("names compare exactly", LootCollector.EVENT_NAMES.contains("barrows"));
		loot.trackerLoot(LootRecordType.EVENT, "Clue Scroll (Hard)", -1, ITEMS, 1, null);
		loot.trackerLoot(LootRecordType.EVENT, "Reward casket (hard)", -1, ITEMS, 1, null);
		List<JsonObject> events = h.events("loot");
		assertEquals("Clue Scroll (Hard)", events.get(0).get("name").getAsString());
		assertFalse("a name off the list and naming no NPC is not sent", events.get(1).has("name"));
	}

	@Test
	public void aPickpocketKeepsTheNameOfTheNpcInTheScene()
	{
		h.game.sceneNpcs.add("Master Farmer");
		loot.trackerLoot(LootRecordType.PICKPOCKET, "Master Farmer", 34, ITEMS, 1, 5730);
		loot.trackerLoot(LootRecordType.PICKPOCKET, "Bob Smith", 34, ITEMS, 1, 5730);
		List<JsonObject> events = h.events("loot");
		assertEquals("Master Farmer", events.get(0).get("name").getAsString());
		assertFalse(events.get(1).has("name"));
	}

	@Test
	public void aPickpocketKeepsItsLevelAndScalarMeta()
	{
		loot.trackerLoot(LootRecordType.PICKPOCKET, "Master Farmer", 34, ITEMS, 1, 5730);
		JsonObject e = only();
		assertEquals("pickpocket", e.get("src").getAsString());
		assertEquals(34, e.get("lvl").getAsInt());
		assertEquals(5730, e.get("meta").getAsInt());
	}

	@Test
	public void theItemsAreTheTotalsAsGivenAndAmountIsSentOnlyWhenNotOne()
	{
		loot.trackerLoot(LootRecordType.EVENT, "Reward casket (hard)", -1, ITEMS, 5, null);
		loot.trackerLoot(LootRecordType.EVENT, "Reward casket (hard)", -1, ITEMS, 1, null);
		List<JsonObject> events = h.events("loot");
		assertEquals(5, events.get(0).get("amount").getAsInt());
		assertEquals("items are not multiplied", "[[526,1],[995,37]]", events.get(0).get("items").toString());
		assertFalse(events.get(1).has("amount"));
	}

	@Test
	public void playerLootCarriesTheItemsAndTheLocalTileOnly()
	{
		loot.onPlayerLootReceived(new PlayerLootReceived(null, ITEMS));
		JsonObject e = only();
		assertEquals(Harness.sorted("k", "t", "tk", "src", "items", "tile"), Harness.fields(e));
		assertEquals("player", e.get("src").getAsString());
		assertEquals("the player's own tile", "[3222,3218,0]", e.get("tile").toString());
	}

	@Test
	public void anNpcLootWithoutAnNpcIsNotSent()
	{
		loot.npcLoot(ActorRef.player(), null, ITEMS);
		loot.npcLoot(null, null, ITEMS);
		assertTrue(h.events("loot").isEmpty());
	}
}
