package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Definition;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.gameval.ItemID;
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
		h.game.npcDef(ActorRef.TOP_LEVEL, 41, "Goblin", "Attack");
		loot.npcLoot(ActorRef.npc(3029, 41, ActorRef.TOP_LEVEL, 2, -1), new Tile(3250, 3240, 0, false), ITEMS);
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
		loot.npcLoot(ActorRef.npc(2042, 3, ActorRef.TOP_LEVEL, 725, -1), new Tile(2266, 3072, 0, true), ITEMS);
		assertTrue(only().get("inst").getAsBoolean());
	}

	@Test
	public void serverLootCarriesTheNpcAndThePlayersTile()
	{
		h.game.npcTypeDef(3029, "Goblin", "Attack");
		loot.serverLoot(3029, 2, ITEMS);
		JsonObject e = only();
		assertEquals(Harness.sorted("k", "t", "tk", "src", "id", "name", "lvl", "items", "tile"), Harness.fields(e));
		assertEquals("server", e.get("src").getAsString());
		assertEquals("Goblin", e.get("name").getAsString());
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
		assertEquals(73, LootCollector.EVENT_NAMES.size());
		for (String name : Arrays.asList("Barrows", "Chambers of Xeric", "Theatre of Blood", "Tombs of Amascut",
			"Herbiboar", "Clue Scroll (Master)", "Reward pool (Tempoross)", "Redwood Bird House",
			"H.A.M. chest (silver)", "Zombie Pirate's Locker", "Motherlode Mine"))
		{
			assertTrue(name, LootCollector.EVENT_NAMES.contains(name));
		}
		assertFalse("names compare exactly", LootCollector.EVENT_NAMES.contains("barrows"));
		loot.trackerLoot(LootRecordType.EVENT, "Clue Scroll (Hard)", -1, ITEMS, 1, null);
		loot.trackerLoot(LootRecordType.EVENT, "Reward casket (hard)", -1, ITEMS, 1, null);
		List<JsonObject> events = h.events("loot");
		assertEquals("Clue Scroll (Hard)", events.get(0).get("name").getAsString());
		assertFalse("a name off the lists, naming no item record or NPC, is not sent", events.get(1).has("name"));
	}

	@Test
	public void theShadeChestAndSalvageNamesAreFixed()
	{
		assertEquals(25, LootCollector.SHADE_CHEST_NAMES.size());
		for (String metal : Arrays.asList("Bronze", "Steel", "Black", "Silver", "Gold"))
		{
			for (String trim : Arrays.asList("red", "brown", "crimson", "black", "purple"))
			{
				assertTrue(metal + " " + trim, LootCollector.SHADE_CHEST_NAMES.contains(metal + " key " + trim));
			}
		}
		assertEquals(Arrays.asList("Small salvage", "Fishy salvage", "Barracuda salvage", "Large salvage",
			"Plundered salvage", "Martial salvage", "Fremennik salvage", "Opulent salvage"),
			new ArrayList<>(LootCollector.SALVAGE_NAMES));
	}

	@Test
	public void theItemRecordsAreFixed()
	{
		assertArrayEquals(new int[]{
			ItemID.CAMDOZAAL_VAULT_CHEST_LOW, ItemID.CAMDOZAAL_VAULT_CHEST_MID, ItemID.CAMDOZAAL_VAULT_CHEST_HIGH,
			ItemID.TOA_RUNE_CACHE, ItemID.GOTR_INTRICATE_POUCH, ItemID.FROZEN_CACHE,
			ItemID.BH_EP_CRATE_2, ItemID.BH_EP_CRATE_3, ItemID.BH_EP_CRATE_4, ItemID.BH_EP_CRATE_5,
			ItemID.BH_EP_CRATE_6, ItemID.BH_EP_CRATE_7, ItemID.BH_EP_CRATE_8, ItemID.BH_EP_CRATE_9,
			ItemID.BH_EP_CRATE_10, ItemID.MM_POTION_PACK_LOW, ItemID.MM_POTION_PACK_MED, ItemID.MM_POTION_PACK_HIGH,
			ItemID.CASTLEWARS_CRATE, ItemID.FORGOTTEN_LOCKBOX, ItemID.YAMA_DOSSIER,
			ItemID.HG_LOOTSACK_DROPTRACKING, ItemID.HG_LOOTSACK_T0, ItemID.HG_LOOTSACK_T1, ItemID.HG_LOOTSACK_T2,
			ItemID.HG_LOOTSACK_T3,
			ItemID.TARNISHED_2H_SWORD, ItemID.TARNISHED_AMULET, ItemID.TARNISHED_BATTLEAXE,
			ItemID.TARNISHED_HALBERD, ItemID.TARNISHED_LONGSWORD, ItemID.TARNISHED_NECKLACE, ItemID.TARNISHED_RING,
			ItemID.TARNISHED_SPEAR, ItemID.TARNISHED_BRACELET,
			ItemID.ENT_TOTEMS_LOOT, ItemID.DIRTY_ARROWTIPS, ItemID.RUBIUM_GEODE,
			ItemID.TRAIL_REWARD_CASKET_BEGINNER, ItemID.TRAIL_REWARD_CASKET_EASY, ItemID.TRAIL_REWARD_CASKET_MEDIUM,
			ItemID.TRAIL_REWARD_CASKET_HARD, ItemID.TRAIL_REWARD_CASKET_ELITE, ItemID.TRAIL_REWARD_CASKET_MASTER},
			LootCollector.ITEM_RECORDS);
		assertArrayEquals(new int[]{
			ItemID.PORT_TASK_LOOTSACK_T0_CAIRN_ISLE, ItemID.PORT_TASK_LOOTSACK_T1_CAIRN_ISLE,
			ItemID.PORT_TASK_LOOTSACK_T2_CAIRN_ISLE, ItemID.PORT_TASK_LOOTSACK_T3_CAIRN_ISLE,
			ItemID.PORT_TASK_LOOTSACK_T4_CAIRN_ISLE,
			ItemID.PORT_TASK_LOOTSACK_T0_COINS, ItemID.PORT_TASK_LOOTSACK_T1_COINS,
			ItemID.PORT_TASK_LOOTSACK_T2_COINS, ItemID.PORT_TASK_LOOTSACK_T3_COINS,
			ItemID.PORT_TASK_LOOTSACK_T4_COINS}, LootCollector.COURIER_BAGS);
	}

	/** The item definition names the Loot Tracker reads, as a test client holds them. */
	private void items()
	{
		item(ItemID.CAMDOZAAL_VAULT_CHEST_MID, "Vault chest (medium)");
		item(ItemID.TOA_RUNE_CACHE, "Rune cache");
		item(ItemID.GOTR_INTRICATE_POUCH, "Intricate pouch");
		item(ItemID.FROZEN_CACHE, "Frozen cache");
		item(ItemID.BH_EP_CRATE_5, "Bounty crate tier 5");
		item(ItemID.MM_POTION_PACK_HIGH, "Mixology potion pack (high)");
		item(ItemID.CASTLEWARS_CRATE, "Castle wars supply crate");
		item(ItemID.FORGOTTEN_LOCKBOX, "Forgotten lockbox");
		item(ItemID.YAMA_DOSSIER, "Dossier");
		item(ItemID.HG_LOOTSACK_T2, "Expert loot sack");
		item(ItemID.TARNISHED_AMULET, "Tarnished amulet");
		item(ItemID.ENT_TOTEMS_LOOT, "Ent offerings");
		item(ItemID.DIRTY_ARROWTIPS, "Dirty arrowtips");
		item(ItemID.RUBIUM_GEODE, "Rubium geode");
		item(ItemID.TRAIL_REWARD_CASKET_HARD, "Reward casket (hard)");
		item(ItemID.PORT_TASK_LOOTSACK_T2_CAIRN_ISLE, "Medium port reward bag (Cairn Isle)");
		item(ItemID.PORT_TASK_LOOTSACK_T0_COINS, "Tiny port coin bag");
	}

	private void item(int id, String name)
	{
		h.game.itemDefs.put(id, new Definition(name, new String[]{"Open"}));
	}

	@Test
	public void recordsTheLootTrackerNamesAfterAnItemOrAFixedNameKeepTheirName()
	{
		items();
		List<String> kept = Arrays.asList("Vault chest (medium)", "Rune cache", "Intricate pouch", "Frozen cache",
			"Bounty crate tier 5", "Mixology potion pack (high)", "Castle wars supply crate", "Forgotten lockbox",
			"Dossier", "Expert loot sack", "Tarnished amulet", "Ent offerings", "Dirty arrowtips", "Rubium geode",
			"Reward casket (hard)", "Medium port reward bag", "Tiny port coin bag", "Gold key purple",
			"Opulent salvage", "Motherlode Mine");
		for (String name : kept)
		{
			loot.trackerLoot(LootRecordType.EVENT, name, -1, ITEMS, 1, null);
		}
		List<JsonObject> events = h.events("loot");
		assertEquals(kept.size(), events.size());
		for (int i = 0; i < kept.size(); i++)
		{
			assertEquals(kept.get(i), events.get(i).get("name").getAsString());
		}
	}

	@Test
	public void aNameCloseToAnItemRecordIsNotKept()
	{
		items();
		for (String name : Arrays.asList("Medium port reward bag (Cairn Isle)", "Medium port reward", "Tiny port coin",
			"rune cache", "Rune cache ", "Dossier (Bob Smith)", "Bob Smith salvage", "Gold key Bob Smith",
			"Barrows Bob Smith", "Motherlode Mine Bob Smith"))
		{
			loot.trackerLoot(LootRecordType.EVENT, name, -1, ITEMS, 1, null);
		}
		for (JsonObject e : h.events("loot"))
		{
			assertFalse(e.toString(), e.has("name"));
		}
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
