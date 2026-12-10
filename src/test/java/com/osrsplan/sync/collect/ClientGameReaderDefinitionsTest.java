package com.osrsplan.sync.collect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.ItemComposition;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import org.junit.Test;

/** The game definitions the reader looks up by id, on a mocked client. */
public class ClientGameReaderDefinitionsTest
{
	private final MockScene scene = new MockScene();
	private final ClientGameReader reader = scene.reader;

	@Test
	public void anNpcIsReadInItsCurrentFormAndItsEmptyActionSlotsAreDropped()
	{
		NPC npc = scene.npc(scene.top, 41, "Goblin", null, "Attack", null, null, "Examine");
		assertEquals(new Definition("Goblin", new String[]{"Attack", "Examine"}),
			reader.npcDefinition(ActorRef.TOP_LEVEL, 41));
		NPCComposition werewolf = MockScene.npcComposition("Werewolf", "Attack");
		when(npc.getTransformedComposition()).thenReturn(werewolf);
		assertEquals("the form it has now", "Werewolf", reader.npcDefinition(ActorRef.TOP_LEVEL, 41).getName());
		when(npc.getTransformedComposition()).thenReturn(null);
		assertEquals("its base form when it has no other", "Goblin",
			reader.npcDefinition(ActorRef.TOP_LEVEL, 41).getName());
	}

	@Test
	public void anNpcIsLookedUpInItsOwnWorldViewAndAMissingOneIsNull()
	{
		WorldView boat = scene.view(7);
		scene.npc(boat, 12, "Ship's cat", "Pet");
		scene.npc(scene.top, 12, "Man", "Talk-to");
		assertEquals("Ship's cat", reader.npcDefinition(7, 12).getName());
		assertEquals("Man", reader.npcDefinition(ActorRef.TOP_LEVEL, 12).getName());
		assertNull(reader.npcDefinition(ActorRef.TOP_LEVEL, 13));
		assertNull("a view the client does not have", reader.npcDefinition(99, 12));
	}

	@Test
	public void anNpcTypeIsReadFromTheClientsCacheById()
	{
		scene.npcType(3029, "Goblin", null, "Attack");
		assertEquals(new Definition("Goblin", new String[]{"Attack"}), reader.npcTypeDefinition(3029));
		assertNull(reader.npcTypeDefinition(3030));
		assertNull(reader.npcTypeDefinition(-1));
		verify(scene.client, never()).getNpcDefinition(-1);
	}

	@Test
	public void anObjectIsReadThroughItsImpostor()
	{
		ObjectComposition base = scene.object(26662, "null");
		assertNull("the game's \"null\" is no name", reader.objectDefinition(26662).getName());

		ObjectComposition patch = MockScene.objectComposition("Herb patch", "Rake", "Inspect");
		when(base.getImpostorIds()).thenReturn(new int[]{1, 2});
		when(base.getImpostor()).thenReturn(patch);
		assertEquals(new Definition("Herb patch", new String[]{"Rake", "Inspect"}), reader.objectDefinition(26662));

		when(base.getImpostor()).thenReturn(null);
		assertEquals("no current form: the base definition", Arrays.asList(),
			reader.objectDefinition(26662).getActions());
		assertNull(reader.objectDefinition(26662).getName());
		assertNull(reader.objectDefinition(1));
	}

	@Test
	public void anObjectWithoutImpostorsIsNotAskedForOne()
	{
		ObjectComposition tree = scene.object(10822, "Yew tree", "Chop down");
		assertEquals("Yew tree", reader.objectDefinition(10822).getName());
		verify(tree, never()).getImpostor();
	}

	@Test
	public void anItemIsReadWithItsInventoryActionsAndNoIdIsNoItem()
	{
		scene.item(385, "Shark", null, "Eat", null, null, "Drop");
		assertEquals(new Definition("Shark", new String[]{"Eat", "Drop"}), reader.itemDefinition(385));
		assertNull(reader.itemDefinition(386));
		assertNull(reader.itemDefinition(-1));
		verify(scene.client, never()).getItemDefinition(-1);
	}

	@Test
	public void aNotedItemOrPlaceholderTakesItsNameFromItsItemAndKeepsItsOwnActions()
	{
		scene.item(ItemID.LOGS, "Logs", "Light");
		scene.noted(ItemID.Cert.LOGS, ItemID.LOGS, "Vexmoor");
		scene.placeholder(ItemID.Placeholder.LOGS, ItemID.LOGS, "Vexmoor");
		assertEquals(new Definition("Logs", new String[]{"Drop"}), reader.itemDefinition(ItemID.Cert.LOGS));
		assertEquals(new Definition("Logs", new String[]{"Release"}), reader.itemDefinition(ItemID.Placeholder.LOGS));
		scene.noted(ItemID.Cert.SHARK, ItemID.SHARK, "Vexmoor");
		assertNull("an item it stands for that cannot be read gives no name",
			reader.itemDefinition(ItemID.Cert.SHARK).getName());
	}

	@Test
	public void aBaseItemLinkedToItsNotedFormAndPlaceholderKeepsItsOwnName()
	{
		ItemComposition logs = scene.item(ItemID.LOGS, "Logs", "Light");
		when(logs.getLinkedNoteId()).thenReturn(ItemID.Cert.LOGS);
		when(logs.getPlaceholderId()).thenReturn(ItemID.Placeholder.LOGS);
		scene.noted(ItemID.Cert.LOGS, ItemID.LOGS, "Vexmoor");
		scene.placeholder(ItemID.Placeholder.LOGS, ItemID.LOGS, "Vexmoor");
		assertEquals(new Definition("Logs", new String[]{"Light"}), reader.itemDefinition(ItemID.LOGS));
	}

	@Test
	public void aBoughtItemHasNoName()
	{
		scene.item(ItemID.BOUGHT_OSRS_BOND, "Vexmoor", "Redeem");
		assertEquals(new Definition(null, new String[]{"Redeem"}), reader.itemDefinition(ItemID.BOUGHT_OSRS_BOND));
	}

	@Test
	public void theBoughtItemsAreFixed()
	{
		assertEquals(new HashSet<>(Arrays.asList(13191, 22539, 22540, 24368, 24415, 24427, 24972, 24974, 24995, 24997,
			26418, 26420, 26972, 26974, 26976, 26978, 26980, 27088, 27782, 28679, 28681, 29647, 30354, 30356, 31219,
			31221, 33215, 33217)), ClientGameReader.BOUGHT_ITEMS);
	}

	@Test
	public void aWidgetIsReadAsTheComponentOrItsChild()
	{
		Widget inv = scene.widget(InterfaceID.Inventory.ITEMS, "", "Use");
		scene.child(inv, 5, "<col=ff9040>Shark</col>", "Eat", "Use", "Drop");
		assertEquals(new Definition("", new String[]{"Use"}), reader.widgetDefinition(InterfaceID.Inventory.ITEMS, -1));
		assertEquals(new Definition("<col=ff9040>Shark</col>", new String[]{"Eat", "Use", "Drop"}),
			reader.widgetDefinition(InterfaceID.Inventory.ITEMS, 5));
		assertNull("no such child", reader.widgetDefinition(InterfaceID.Inventory.ITEMS, 6));
		assertNull("no such component", reader.widgetDefinition(InterfaceID.Bankmain.ITEMS, -1));
	}

	/** The interfaces the selection tests allow, standing in for the act collector's fixed list. */
	private static final Set<Integer> LISTED = new HashSet<>(Arrays.asList(InterfaceID.INVENTORY,
		InterfaceID.MAGIC_SPELLBOOK));

	@Test
	public void theSelectionIsNamedByItsItemDefinitionOrItsSpellsComponent()
	{
		assertNull("nothing selected", reader.selectedName(LISTED));

		Widget item = scene.widget(InterfaceID.Inventory.ITEMS, "<col=ff9040>Vexmoor's bones");
		when(item.getItemId()).thenReturn(526);
		scene.item(526, "Bones", "Bury");
		scene.select(item);
		assertEquals("the item's own name, not the widget's text", "Bones", reader.selectedName(LISTED));

		Widget spell = scene.widget(InterfaceID.MagicSpellbook.HIGH_ALCHEMY, "<col=00ff00>High Level Alchemy</col>");
		scene.select(spell);
		assertEquals("<col=00ff00>High Level Alchemy</col>", reader.selectedName(LISTED));

		when(scene.client.isWidgetSelected()).thenReturn(false);
		assertNull("a widget left over from an earlier selection", reader.selectedName(LISTED));
		when(scene.client.isWidgetSelected()).thenReturn(true);
		when(scene.client.getSelectedWidget()).thenReturn(null);
		assertNull(reader.selectedName(LISTED));
	}

	@Test
	public void thePlayerOptionsAreTheGamesInSlotOrderWithoutEmptySlots()
	{
		when(scene.client.getPlayerOptions()).thenReturn(new String[]{null, "Attack", "", "Trade with", "Follow"});
		assertEquals(Arrays.asList("Attack", "Trade with", "Follow"), reader.playerOptions());
		when(scene.client.getPlayerOptions()).thenReturn(null);
		assertEquals(Collections.emptyList(), reader.playerOptions());
	}

	@Test
	public void aSelectedSpellIsNamedByItsComponentNameNeverItsText()
	{
		Widget spell = scene.widget(InterfaceID.MagicSpellbook.HIGH_ALCHEMY, "High Level Alchemy");
		when(spell.getText()).thenReturn("Vexmoor");
		scene.select(spell);
		assertEquals("High Level Alchemy", reader.selectedName(LISTED));
		verify(spell, never()).getText();
	}

	@Test
	public void aSelectionOnAnInterfaceOffTheListHasNoName()
	{
		Widget offered = scene.widget(InterfaceID.Trademain.OTHER_OFFER, "Vexmoor's whip");
		when(offered.getItemId()).thenReturn(4151);
		scene.item(4151, "Abyssal whip", "Wield");
		scene.select(offered);
		assertNull(reader.selectedName(LISTED));
		verify(scene.client, never()).getItemDefinition(4151);
		verify(offered, never()).getName();

		Widget prayer = scene.widget(InterfaceID.PRAYERBOOK << 16 | 9, "Thick Skin");
		scene.select(prayer);
		assertNull("off the list given", reader.selectedName(LISTED));
		assertEquals("as a control, on the list given", "Thick Skin",
			reader.selectedName(Collections.singleton(InterfaceID.PRAYERBOOK)));
	}

	@Test
	public void anEmptyNameMatchesNoNpcAndNoSceneIsNoMatch()
	{
		scene.npc(scene.top, 5, "", "Attack");
		assertNull(reader.sceneNpcName(" (level-2)"));
		assertNull(reader.sceneNpcName("<col=ffff00></col>"));
		scene.npc(scene.top, 7, "null", "Attack");
		assertNull("the game's \"null\" names nothing", reader.sceneNpcName("null"));
		when(scene.client.getTopLevelWorldView()).thenReturn(null);
		scene.npc(scene.top, 6, "Man", "Talk-to");
		assertNull(reader.sceneNpcName("Man"));
		assertNull(reader.npcDefinition(ActorRef.TOP_LEVEL, 6));
	}

	@Test
	public void aSceneNpcIsFoundByItsNameAsTheMenuOrAMessageWritesIt()
	{
		scene.npc(scene.top, 3, "Master Farmer", "Talk-to", "Pickpocket");
		assertEquals("Master Farmer", reader.sceneNpcName("Master Farmer"));
		assertEquals("Master Farmer", reader.sceneNpcName("<col=ffff00>Master Farmer<col=ff00>  (level-2)"));
		assertEquals("its own name, whatever the case asked", "Master Farmer", reader.sceneNpcName("master farmer"));
		assertNull(reader.sceneNpcName("Master Farmers"));
		assertNull(reader.sceneNpcName("Farmer"));
		assertNull(reader.sceneNpcName("Vexmoor"));
		assertNull(reader.sceneNpcName(" (level-2)"));
		assertNull(reader.sceneNpcName(null));
	}

	@Test
	public void aSceneNpcOnABoatIsFoundToo()
	{
		WorldView boat = scene.view(7);
		scene.npc(boat, 1, "Ship's cat", "Pet");
		assertEquals("Ship's cat", reader.sceneNpcName("ship's cat"));
	}

	@Test
	public void playersAreNeverWhatASceneNpcNameMatches()
	{
		Player stranger = org.mockito.Mockito.mock(Player.class);
		when(stranger.getName()).thenReturn("Vexmoor");
		scene.players(scene.top, stranger);
		assertNull(reader.sceneNpcName("Vexmoor"));
		org.mockito.Mockito.verifyNoInteractions(stranger);
		scene.npc(scene.top, 9, "Vexmoor", "Attack");
		assertEquals("as a control, an NPC of that name is found", "Vexmoor", reader.sceneNpcName("Vexmoor"));
	}

	@Test
	public void anNpcWithNoCompositionIsSkipped()
	{
		NPC odd = scene.npc(scene.top, 2, "Man", "Talk-to");
		when(odd.getTransformedComposition()).thenReturn(null);
		when(odd.getComposition()).thenReturn(null);
		scene.npc(scene.top, 4, "Man", "Talk-to");
		assertEquals("Man", reader.sceneNpcName("Man"));
		assertNull(reader.npcDefinition(ActorRef.TOP_LEVEL, 2));
		assertEquals(Arrays.asList("Talk-to"), reader.npcDefinition(ActorRef.TOP_LEVEL, 4).getActions());
		verify(scene.client, never()).getWorldView(anyInt());
	}
}
