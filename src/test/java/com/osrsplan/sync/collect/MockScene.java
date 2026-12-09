package com.osrsplan.sync.collect;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.ItemComposition;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.game.NpcUtil;

/**
 * A mocked client holding the game definitions a test puts in it, and the real {@link ClientGameReader}
 * over it. NPCs sit in world views by index, objects and items are looked up by id, widgets by
 * component id.
 */
public final class MockScene
{
	public final Client client = mock(Client.class);
	public final WorldView top = mock(WorldView.class);
	public final ClientGameReader reader = new ClientGameReader(client, mock(NpcUtil.class));

	private final Map<WorldView, List<NPC>> npcs = new HashMap<>();
	private final List<WorldView> inside = new ArrayList<>();

	public MockScene()
	{
		when(client.getTopLevelWorldView()).thenReturn(top);
		when(top.getId()).thenReturn(WorldView.TOPLEVEL);
		when(top.isTopLevel()).thenReturn(true);
		npcsOf(top);
		IndexedObjectSet<WorldView> views = set(inside);
		doReturnViews(top, views);
	}

	/** A world view inside the top-level one, such as a boat's. */
	public WorldView view(int id)
	{
		WorldView v = mock(WorldView.class);
		when(v.getId()).thenReturn(id);
		when(client.getWorldView(id)).thenReturn(v);
		npcsOf(v);
		inside.add(v);
		return v;
	}

	/** An NPC at {@code idx} in {@code view} whose composition has this name and these actions. */
	public NPC npc(WorldView view, int idx, String name, String... actions)
	{
		NPC n = mock(NPC.class);
		when(n.getIndex()).thenReturn(idx);
		NPCComposition c = npcComposition(name, actions);
		when(n.getComposition()).thenReturn(c);
		when(n.getTransformedComposition()).thenReturn(c);
		npcs.get(view).add(n);
		return n;
	}

	/** NPC type {@code id} as the client's cache holds it ({@code client.getNpcDefinition}). */
	public NPCComposition npcType(int id, String name, String... actions)
	{
		NPCComposition c = npcComposition(name, actions);
		when(c.getId()).thenReturn(id);
		when(client.getNpcDefinition(id)).thenReturn(c);
		return c;
	}

	public static NPCComposition npcComposition(String name, String... actions)
	{
		NPCComposition c = mock(NPCComposition.class);
		when(c.getName()).thenReturn(name);
		when(c.getActions()).thenReturn(actions);
		return c;
	}

	public ObjectComposition object(int id, String name, String... actions)
	{
		ObjectComposition c = objectComposition(name, actions);
		when(client.getObjectDefinition(id)).thenReturn(c);
		return c;
	}

	public static ObjectComposition objectComposition(String name, String... actions)
	{
		ObjectComposition c = mock(ObjectComposition.class);
		when(c.getName()).thenReturn(name);
		when(c.getActions()).thenReturn(actions);
		return c;
	}

	/** The players in {@code view}. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void players(WorldView view, Player... players)
	{
		IndexedObjectSet<Player> set = set(Arrays.asList(players));
		when((IndexedObjectSet) view.players()).thenReturn(set);
	}

	/**
	 * An item whose definition name ({@code getMembersName()}) is {@code name}. {@code getName()} is left
	 * unset, as a test that wants another plugin's rename sets it.
	 */
	public ItemComposition item(int id, String name, String... actions)
	{
		ItemComposition c = mock(ItemComposition.class);
		when(c.getMembersName()).thenReturn(name);
		when(c.getInventoryActions()).thenReturn(actions);
		when(c.getNote()).thenReturn(-1);
		when(c.getLinkedNoteId()).thenReturn(-1);
		when(c.getPlaceholderId()).thenReturn(-1);
		when(c.getPlaceholderTemplateId()).thenReturn(-1);
		when(client.getItemDefinition(id)).thenReturn(c);
		return c;
	}

	/**
	 * A noted item standing for {@code base}, whose own definition name is {@code name}: the client copies a
	 * noted item's name from its base item's {@code getName()}, so a test sets {@code name} to what another
	 * plugin renamed the base item to.
	 */
	public ItemComposition noted(int id, int base, String name)
	{
		ItemComposition c = item(id, name, null, null, null, null, "Drop");
		when(c.getNote()).thenReturn(ItemID.TEMPLATE_FOR_CERT);
		when(c.getLinkedNoteId()).thenReturn(base);
		return c;
	}

	/** A bank placeholder standing for {@code base}, whose own definition name is {@code name}, as for {@link #noted}. */
	public ItemComposition placeholder(int id, int base, String name)
	{
		ItemComposition c = item(id, name, null, null, null, null, "Release");
		when(c.getPlaceholderTemplateId()).thenReturn(ItemID.TEMPLATE_FOR_PLACEHOLDER);
		when(c.getPlaceholderId()).thenReturn(base);
		return c;
	}

	/** The widget with this component id. */
	public Widget widget(int component, String name, String... actions)
	{
		Widget w = widget(name, actions);
		when(w.getId()).thenReturn(component);
		when(client.getWidget(component)).thenReturn(w);
		return w;
	}

	/** A created child of {@code parent} at {@code index}; it carries its parent's component id. */
	public Widget child(Widget parent, int index, String name, String... actions)
	{
		Widget w = widget(name, actions);
		int id = parent.getId();
		when(w.getId()).thenReturn(id);
		when(parent.getChild(index)).thenReturn(w);
		return w;
	}

	/** Makes {@code w} the selected item or spell; null clears the selection. */
	public void select(Widget w)
	{
		when(client.isWidgetSelected()).thenReturn(w != null);
		when(client.getSelectedWidget()).thenReturn(w);
	}

	private static Widget widget(String name, String... actions)
	{
		Widget w = mock(Widget.class);
		when(w.getName()).thenReturn(name);
		when(w.getActions()).thenReturn(actions);
		when(w.getItemId()).thenReturn(-1);
		return w;
	}

	private void npcsOf(WorldView view)
	{
		List<NPC> list = new ArrayList<>();
		npcs.put(view, list);
		IndexedObjectSet<NPC> set = set(list);
		when(set.byIndex(anyInt())).thenAnswer(i ->
		{
			int idx = i.getArgument(0);
			for (NPC n : list)
			{
				if (n.getIndex() == idx)
				{
					return n;
				}
			}
			return null;
		});
		doReturnNpcs(view, set);
	}

	@SuppressWarnings("unchecked")
	private static <T> IndexedObjectSet<T> set(List<T> items)
	{
		IndexedObjectSet<T> set = mock(IndexedObjectSet.class);
		when(set.iterator()).thenAnswer(i -> new ArrayList<>(items).iterator());
		return set;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void doReturnNpcs(WorldView view, IndexedObjectSet<NPC> set)
	{
		when((IndexedObjectSet) view.npcs()).thenReturn(set);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void doReturnViews(WorldView view, IndexedObjectSet<WorldView> set)
	{
		when((IndexedObjectSet) view.worldViews()).thenReturn(set);
	}
}
