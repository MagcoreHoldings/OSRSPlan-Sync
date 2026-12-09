package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.FakeGame;
import com.osrsplan.sync.collect.Harness;
import com.osrsplan.sync.collect.ProjectileView;
import com.osrsplan.sync.event.Tile;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.HitsplatID;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.game.ItemStack;
import net.runelite.http.api.loottracker.LootRecordType;
import org.junit.Test;

/** Every new kind together: nothing about another player reaches a batch. */
public class OtherPlayersTest
{
	private static final String SCENE = "Bob Smith";
	private static final String FRIEND = "Ann Lee";
	private static final String CLAN = "Kai Ro";
	private static final String IGNORED = "Ned Fox";
	private static final String IGNORED_BEFORE = "Zed Vale";
	private static final List<ItemStack> ITEMS = Collections.singletonList(new ItemStack(995, 1));

	private final Harness h = new Harness().with(ActCollector::new, AnimCollector::new, InvCollector::new,
		LootCollector::new, CombatCollector::new, FightCollector::new, GeCollector::new).login();

	@Test
	public void noOtherPlayersNameReachesAnyStringTheNewKindsRead()
	{
		h.game.names.add(SCENE);
		h.game.friends.add(FakeGame.friend(FRIEND, null));
		h.game.clan.add(CLAN);
		h.game.ignored.add(FakeGame.friend(IGNORED, IGNORED_BEFORE));

		ActCollector act = h.get(ActCollector.class);
		h.game.widgetDef(InterfaceID.INVENTORY << 16, 0, "<col=ff9040>" + FRIEND + "'s rune", "Follow " + SCENE);
		act.click("Follow " + SCENE, MenuAction.CC_OP, 1, 0, InterfaceID.INVENTORY << 16, 1, null);
		h.game.selected = "Bones -> " + CLAN + " / " + IGNORED_BEFORE;
		act.click("Use", MenuAction.WIDGET_TARGET_ON_PLAYER, 1, 0, 0, 526, null);

		LootCollector loot = h.get(LootCollector.class);
		h.game.npcDef(ActorRef.TOP_LEVEL, 2, SCENE + " (pet)");
		loot.npcLoot(ActorRef.npc(1, 2, ActorRef.TOP_LEVEL, 1, -1), null, ITEMS);
		h.game.npcTypeDef(1, FRIEND);
		loot.serverLoot(1, 1, ITEMS);
		Map<String, Object> meta = new HashMap<>();
		meta.put(CLAN, Arrays.asList(SCENE, 3));
		meta.put("by", FRIEND);
		meta.put("from", IGNORED + " and " + IGNORED_BEFORE);
		loot.trackerLoot(LootRecordType.EVENT, CLAN + "'s chest", -1, ITEMS, 1, meta);
		loot.trackerLoot(LootRecordType.UNKNOWN, "From " + SCENE, -1, ITEMS, 1, SCENE);

		List<JsonObject> events = h.events();
		assertEquals(6, events.size());
		String all = events.toString();
		assertFalse(all, all.contains("Bob"));
		assertFalse(all, all.contains("Ann"));
		assertFalse(all, all.contains("Kai"));
		assertFalse(all, all.contains("Ned"));
		assertFalse(all, all.contains("Zed"));
	}

	@Test
	public void eventsAboutAnotherPlayerCarryNothingOfTheirs()
	{
		CombatCollector combat = h.get(CombatCollector.class);
		combat.hit(ActorRef.player(), HitsplatID.DAMAGE_ME, 25, true);
		h.get(AnimCollector.class).changed(ActorRef.player());
		h.get(LootCollector.class).playerLoot(ITEMS);

		FightCollector fight = h.get(FightCollector.class);
		fight.hitsplat(ActorRef.self(-1), false);
		Tile theirs = new Tile(3001, 3002, 0, false);
		h.game.projectiles = Arrays.asList(
			new ProjectileView(1, ActorRef.player(), ActorRef.self(-1), theirs, new Tile(3222, 3218, 0, false), 1),
			new ProjectileView(2, ActorRef.self(-1), ActorRef.player(), new Tile(3222, 3218, 0, false), theirs, 1));
		h.tick();

		List<JsonObject> events = h.events();
		assertEquals("a player loot and a fight tick, no hit and no anim", 2, events.size());
		String all = events.toString();
		assertFalse(all, all.contains("3001"));
		JsonObject playerLoot = events.get(0);
		assertEquals(Harness.sorted("k", "t", "tk", "src", "items", "tile"), Harness.fields(playerLoot));
	}
}
