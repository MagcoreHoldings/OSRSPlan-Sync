package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.ScreenRow;
import com.osrsplan.sync.event.Tile;
import com.osrsplan.sync.scrub.NameScrubber;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemLayer;
import net.runelite.api.IterableHashTable;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Nameable;
import net.runelite.api.NameableContainer;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Prayer;
import net.runelite.api.Projectile;
import net.runelite.api.Skill;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanID;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetModelType;
import net.runelite.client.config.RuneScapeProfileType;
import net.runelite.client.game.NpcUtil;

/**
 * {@link GameReader} on the RuneLite client. Client thread only.
 */
public class ClientGameReader implements GameReader
{
	private final Client client;
	private final NpcUtil npcUtil;

	public ClientGameReader(Client client, NpcUtil npcUtil)
	{
		this.client = client;
		this.npcUtil = npcUtil;
	}

	@Override
	public long accountHash()
	{
		return client.getAccountHash();
	}

	@Override
	public String profile()
	{
		return RuneScapeProfileType.getCurrent(client).name();
	}

	@Override
	public int world()
	{
		return client.getWorld();
	}

	@Override
	public List<String> worldTypes()
	{
		List<String> names = new ArrayList<>();
		EnumSet<WorldType> types = client.getWorldType();
		if (types != null)
		{
			for (WorldType t : types)
			{
				names.add(t.name());
			}
		}
		return names;
	}

	@Override
	public String localName()
	{
		Player local = client.getLocalPlayer();
		return local == null ? null : local.getName();
	}

	@Override
	public int tickCount()
	{
		return client.getTickCount();
	}

	@Override
	public int[] varps()
	{
		return client.getVarps();
	}

	@Override
	public int experience(Skill skill)
	{
		return client.getSkillExperience(skill);
	}

	@Override
	public int realLevel(Skill skill)
	{
		return client.getRealSkillLevel(skill);
	}

	@Override
	public int boostedLevel(Skill skill)
	{
		return client.getBoostedSkillLevel(skill);
	}

	@Override
	public int mouseIdleTicks()
	{
		return client.getMouseIdleTicks();
	}

	@Override
	public int keyboardIdleTicks()
	{
		return client.getKeyboardIdleTicks();
	}

	@Override
	public Tile localTile()
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return null;
		}
		LocalPoint lp = local.getLocalLocation();
		if (lp == null)
		{
			return null;
		}
		return tile(client.getWorldView(lp.getWorldView()), () -> WorldPoint.fromLocalInstance(client, lp),
			local::getWorldLocation);
	}

	@Override
	public boolean loggedIn()
	{
		return client.getGameState() == GameState.LOGGED_IN;
	}

	@Override
	public ActorRef actor(Actor actor)
	{
		if (actor == null)
		{
			return null;
		}
		if (actor == client.getLocalPlayer())
		{
			return ActorRef.self(actor.getAnimation());
		}
		if (actor instanceof NPC)
		{
			NPC npc = (NPC) actor;
			return ActorRef.npc(npc.getId(), npc.getIndex(), viewId(npc), npc.getCombatLevel(), npc.getAnimation());
		}
		return ActorRef.player();
	}

	private static int viewId(Actor actor)
	{
		WorldView view = actor.getWorldView();
		return view == null || view.isTopLevel() ? ActorRef.TOP_LEVEL : view.getId();
	}

	@Override
	public Tile tile(Actor actor)
	{
		if (actor == null || (actor != client.getLocalPlayer() && !(actor instanceof NPC)))
		{
			return null;
		}
		LocalPoint lp = actor.getLocalLocation();
		if (lp == null)
		{
			return null;
		}
		return tile(client.getWorldView(lp.getWorldView()), () -> WorldPoint.fromLocalInstance(client, lp),
			actor::getWorldLocation);
	}

	@Override
	public NpcView npc(int view, int idx)
	{
		WorldView wv = view == ActorRef.TOP_LEVEL ? client.getTopLevelWorldView() : client.getWorldView(view);
		if (wv == null)
		{
			return null;
		}
		NPC npc = wv.npcs().byIndex(idx);
		if (npc == null)
		{
			return null;
		}
		Player local = client.getLocalPlayer();
		return new NpcView(idx, view, npc.getId(), npc.getAnimation(), spotAnims(npc), tile(npc),
			local != null && npc.getInteracting() == local);
	}

	/** Every spot animation on the actor, in the order the client lists them. */
	private static List<Integer> spotAnims(Actor actor)
	{
		List<Integer> ids = new ArrayList<>();
		IterableHashTable<ActorSpotAnim> anims = actor.getSpotAnims();
		if (anims != null)
		{
			for (ActorSpotAnim a : anims)
			{
				if (a != null)
				{
					ids.add(a.getId());
				}
			}
		}
		return ids;
	}

	@Override
	public ActorRef localTarget()
	{
		Player local = client.getLocalPlayer();
		return local == null ? null : actor(local.getInteracting());
	}

	@Override
	public Definition npcDefinition(int view, int idx)
	{
		WorldView wv = view == ActorRef.TOP_LEVEL ? client.getTopLevelWorldView() : client.getWorldView(view);
		NPC npc = wv == null ? null : wv.npcs().byIndex(idx);
		NPCComposition c = npc == null ? null : form(npc);
		return c == null ? null : new Definition(c.getName(), c.getActions());
	}

	@Override
	public Definition npcTypeDefinition(int id)
	{
		NPCComposition c = id < 0 ? null : client.getNpcDefinition(id);
		return c == null ? null : new Definition(c.getName(), c.getActions());
	}

	/** The NPC's current form: its transformed composition, or its base one when it has none. */
	private static NPCComposition form(NPC npc)
	{
		NPCComposition c = npc.getTransformedComposition();
		return c != null ? c : npc.getComposition();
	}

	@Override
	public Definition objectDefinition(int id)
	{
		ObjectComposition c = client.getObjectDefinition(id);
		if (c != null && c.getImpostorIds() != null)
		{
			ObjectComposition impostor = c.getImpostor();
			if (impostor != null)
			{
				c = impostor;
			}
		}
		return c == null ? null : new Definition(c.getName(), c.getActions());
	}

	/**
	 * Bought items: the client builds each from a template and copies its name from the item it was bought as,
	 * through that item's {@code getName()}, which a plugin can set. The API gives no way to find that item, so
	 * these carry no name. The 28 {@code BOUGHT_} items in {@code ItemID} as of RuneLite 1.13.10.
	 */
	static final Set<Integer> BOUGHT_ITEMS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		ItemID.BOUGHT_OSRS_BOND,
		ItemID.BOUGHT_TWITCH_JUN18_PACKAGE, ItemID.BOUGHT_TWITCH_JUN18_PACKAGE_UNBUY,
		ItemID.BOUGHT_TWISTED_LEAGUE_POINTS, ItemID.BOUGHT_TWISTED_LEAGUE_POINTS_NEGATIVE,
		ItemID.BOUGHT_DEATHRUNE,
		ItemID.BOUGHT_TRAILBLAZER_LEAGUE_POINTS, ItemID.BOUGHT_TRAILBLAZER_LEAGUE_POINTS_NEGATIVE,
		ItemID.BOUGHT_TWITCH_OCT20_PACKAGE, ItemID.BOUGHT_TWITCH_OCT20_PACKAGE_UNBUY,
		ItemID.BOUGHT_LEAGUE_3_LEAGUE_POINTS, ItemID.BOUGHT_LEAGUE_3_LEAGUE_POINTS_NEGATIVE,
		ItemID.BOUGHT_SPEEDRUN_POINTS, ItemID.BOUGHT_SPEEDRUN_TROPHIES_BRONZE, ItemID.BOUGHT_SPEEDRUN_TROPHIES_SILVER,
		ItemID.BOUGHT_SPEEDRUN_TROPHIES_GOLD, ItemID.BOUGHT_SPEEDRUN_TROPHIES_PLATINUM,
		ItemID.BOUGHT_SPEEDRUN_TROPHIES_DIAMOND,
		ItemID.BOUGHT_PVP_ARENA_RANKPOINTS,
		ItemID.BOUGHT_TRAILBLAZER_RELOADED_LEAGUE_POINTS, ItemID.BOUGHT_TRAILBLAZER_RELOADED_LEAGUE_POINTS_NEGATIVE,
		ItemID.BOUGHT_DEADMAN_POINTS,
		ItemID.BOUGHT_LEAGUE_5_LEAGUE_POINTS, ItemID.BOUGHT_LEAGUE_5_LEAGUE_POINTS_NEGATIVE,
		ItemID.BOUGHT_GRIDMASTER_POINTS, ItemID.BOUGHT_GRIDMASTER_POINTS_NEGATIVE,
		ItemID.BOUGHT_LEAGUE_6_LEAGUE_POINTS, ItemID.BOUGHT_LEAGUE_6_LEAGUE_POINTS_NEGATIVE)));

	/**
	 * The item's name is read through {@code getMembersName()}, which no plugin can change:
	 * {@code ItemComposition.setName} is public, so {@code getName()} can return whatever another plugin set.
	 * A noted item or a placeholder is named by the item it stands for, since the client copies its name from
	 * that item's {@code getName()}; a bought item ({@link #BOUGHT_ITEMS}) has no name.
	 */
	@Override
	public Definition itemDefinition(int id)
	{
		ItemComposition c = id < 0 ? null : client.getItemDefinition(id);
		return c == null ? null : new Definition(itemName(id, c), c.getInventoryActions());
	}

	private String itemName(int id, ItemComposition c)
	{
		if (BOUGHT_ITEMS.contains(id))
		{
			return null;
		}
		int base = c.getNote() != -1 ? c.getLinkedNoteId() : c.getPlaceholderTemplateId() != -1 ? c.getPlaceholderId() : -1;
		if (base == -1)
		{
			return c.getMembersName();
		}
		ItemComposition b = base < 0 ? null : client.getItemDefinition(base);
		return b == null ? null : b.getMembersName();
	}

	@Override
	public Definition widgetDefinition(int component, int child)
	{
		Widget w = client.getWidget(component);
		if (w != null && child >= 0)
		{
			w = w.getChild(child);
		}
		return w == null ? null : new Definition(w.getName(), w.getActions());
	}

	@Override
	public List<String> playerOptions()
	{
		return new Definition(null, client.getPlayerOptions()).getActions();
	}

	@Override
	public String selectedName(Set<Integer> interfaces)
	{
		if (!client.isWidgetSelected())
		{
			return null;
		}
		Widget w = client.getSelectedWidget();
		if (w == null || !interfaces.contains(w.getId() >>> 16))
		{
			return null;
		}
		if (w.getItemId() >= 0)
		{
			Definition item = itemDefinition(w.getItemId());
			return item == null ? null : item.getName();
		}
		return w.getName();
	}

	/** A trailing combat level as the menu shows it after an NPC's name. */
	private static final Pattern COMBAT_LEVEL = Pattern.compile("\\s*\\(level-\\d+\\)\\s*$");

	@Override
	public String sceneNpcName(String text)
	{
		if (text == null)
		{
			return null;
		}
		String wanted = COMBAT_LEVEL.matcher(NameScrubber.stripTags(text)).replaceFirst("").trim();
		if (wanted.isEmpty())
		{
			return null;
		}
		WorldView top = client.getTopLevelWorldView();
		if (top == null)
		{
			return null;
		}
		String found = npcNamed(top, wanted);
		if (found != null)
		{
			return found;
		}
		for (WorldView sub : top.worldViews())
		{
			found = npcNamed(sub, wanted);
			if (found != null)
			{
				return found;
			}
		}
		return null;
	}

	/** The definition name of an NPC in {@code view} equal to {@code wanted} ignoring case, or null. */
	private static String npcNamed(WorldView view, String wanted)
	{
		if (view == null)
		{
			return null;
		}
		for (NPC npc : view.npcs())
		{
			NPCComposition c = npc == null ? null : form(npc);
			String name = c == null ? null : Definition.name(c.getName());
			if (name != null && name.equalsIgnoreCase(wanted))
			{
				return name;
			}
		}
		return null;
	}

	@Override
	public boolean isDying(Actor actor)
	{
		return actor instanceof NPC && npcUtil.isDying((NPC) actor);
	}

	@Override
	public boolean stillDead(Actor actor)
	{
		if (!(actor instanceof NPC))
		{
			return false;
		}
		NPC npc = (NPC) actor;
		return npcUtil.isDying(npc) || npc.isDead() || npc.getHealthRatio() == 0;
	}

	@Override
	public int otherPlayers()
	{
		Player me = client.getLocalPlayer();
		WorldView top = client.getTopLevelWorldView();
		if (top == null)
		{
			return 0;
		}
		int n = countOthers(top, me);
		for (WorldView sub : top.worldViews())
		{
			n += countOthers(sub, me);
		}
		return n;
	}

	private static int countOthers(WorldView wv, Player me)
	{
		int n = 0;
		if (wv != null)
		{
			for (Player p : wv.players())
			{
				if (p != null && p != me)
				{
					n++;
				}
			}
		}
		return n;
	}

	@Override
	public Dialogue dialogue()
	{
		Widget head = shown(InterfaceID.ChatLeft.HEAD);
		if (head != null)
		{
			int type = head.getModelType();
			return new Dialogue(type == WidgetModelType.NPC_CHATHEAD ? head.getModelId() : -1,
				type == WidgetModelType.NPC_INDEX_CHATHEAD ? head.getModelId() : -1);
		}
		if (shown(InterfaceID.ChatLeft.UNIVERSE) != null || shown(InterfaceID.ChatRight.UNIVERSE) != null
			|| shown(InterfaceID.Chatmenu.UNIVERSE) != null)
		{
			return Dialogue.OPEN;
		}
		return null;
	}

	/** The component, when it is loaded and not hidden. */
	private Widget shown(int component)
	{
		Widget w = client.getWidget(component);
		return w == null || w.isHidden() ? null : w;
	}

	@Override
	public List<ProjectileView> projectiles()
	{
		List<ProjectileView> out = new ArrayList<>();
		WorldView top = client.getTopLevelWorldView();
		if (top == null)
		{
			return out;
		}
		for (Projectile p : client.getProjectiles())
		{
			out.add(new ProjectileView(p.getId(), actor(p.getSourceActor()), actor(p.getTargetActor()),
				point(top, p.getSourcePoint()), point(top, p.getTargetPoint()), p.getStartCycle()));
		}
		return out;
	}

	/** A world point in the top-level view as a tile: the template tile inside an instance. */
	private Tile point(WorldView top, WorldPoint wp)
	{
		if (wp == null)
		{
			return null;
		}
		if (!top.isInstance())
		{
			return Tile.of(wp, false);
		}
		LocalPoint lp = LocalPoint.fromWorld(top, wp.getX(), wp.getY());
		return lp == null ? null : Tile.of(WorldPoint.fromLocalInstance(client, lp, wp.getPlane()), true);
	}

	@Override
	public List<Integer> activePrayers()
	{
		List<Integer> out = new ArrayList<>();
		for (Prayer p : Prayer.values())
		{
			if (client.getVarbitValue(p.getVarbit()) == 1)
			{
				out.add(p.getVarbit());
			}
		}
		return out;
	}

	@Override
	public int specEnergy()
	{
		return client.getVarpValue(VarPlayerID.SA_ENERGY);
	}

	@Override
	public boolean othersNpc(Actor actor)
	{
		if (!(actor instanceof NPC))
		{
			return true;
		}
		NPC npc = (NPC) actor;
		if (ownedByAnotherPlayer(npc.getWorldView()))
		{
			return true;
		}
		NPCComposition c = npc.getComposition();
		if (c != null && c.isFollower() && npc != client.getFollower())
		{
			return true;
		}
		Actor target = npc.getInteracting();
		return target instanceof Player && target != client.getLocalPlayer();
	}

	/**
	 * Whether a world view belongs to another player's boat. The top-level view never does; a view
	 * whose owner cannot be read counts as another player's.
	 */
	private boolean ownedByAnotherPlayer(WorldView view)
	{
		if (view == null || view.isTopLevel())
		{
			return false;
		}
		WorldView top = client.getTopLevelWorldView();
		WorldEntity entity = top == null ? null : top.worldEntities().byIndex(view.getId());
		return entity == null || entity.getOwnerType() == WorldEntity.OWNER_TYPE_OTHER_PLAYER;
	}

	@Override
	public Tile ownCannon()
	{
		if (client.getVarpValue(VarPlayerID.DROPCANNON) == 0 || client.getVarbitValue(VarbitID.MCANNON_DECAYED) == 1)
		{
			return null;
		}
		int coord = client.getVarpValue(VarPlayerID.OWNEDMCANNON);
		return coord == 0 ? null : Tile.of(WorldPoint.fromCoord(coord), false);
	}

	@Override
	public ScenePoint objectPoint(TileObject object)
	{
		WorldView view = object.getWorldView();
		return ownedByAnotherPlayer(view) ? null : point(view, object.getLocalLocation(), object::getWorldLocation);
	}

	@Override
	public ScenePoint groundPoint(net.runelite.api.Tile tile)
	{
		LocalPoint lp = tile.getLocalLocation();
		ItemLayer layer = tile.getItemLayer();
		WorldView view = layer != null ? layer.getWorldView()
			: lp == null ? null : client.getWorldView(lp.getWorldView());
		return ownedByAnotherPlayer(view) ? null : point(view, lp, tile::getWorldLocation);
	}

	/** A point in {@code view}, or null when the view or point is unknown. */
	private ScenePoint point(WorldView view, LocalPoint lp, Supplier<WorldPoint> world)
	{
		if (view == null || lp == null)
		{
			return null;
		}
		Tile t = tile(view, () -> WorldPoint.fromLocalInstance(client, lp), world);
		return t == null ? null : new ScenePoint(t, view.isTopLevel() ? ActorRef.TOP_LEVEL : view.getId());
	}

	@Override
	public boolean othersItem(TileItem item)
	{
		int owner = item.getOwnership();
		return owner != TileItem.OWNERSHIP_NONE && owner != TileItem.OWNERSHIP_SELF;
	}

	@Override
	public int varcInt(int id)
	{
		return client.getVarcIntValue(id);
	}

	@Override
	public String varcStr(int id)
	{
		return client.getVarcStrValue(id);
	}

	/** More components than any interface has; a bound on one read. */
	static final int MAX_COMPONENTS = 4096;
	/** A bound on the rows one read returns. */
	static final int MAX_ROWS = 4096;

	@Override
	public List<ScreenRow> screen(int group)
	{
		if (client.getWidget(group, 0) == null)
		{
			return null;
		}
		List<ScreenRow> rows = new ArrayList<>();
		for (int child = 0; child < MAX_COMPONENTS && rows.size() < MAX_ROWS; child++)
		{
			Widget w = client.getWidget(group, child);
			if (w == null)
			{
				break;
			}
			if (w.isHidden())
			{
				continue;
			}
			addRow(rows, w, null);
			Widget[] created = w.getDynamicChildren();
			if (created != null)
			{
				for (int i = 0; i < created.length; i++)
				{
					Widget c = created[i];
					if (c != null && !c.isHidden() && rows.size() < MAX_ROWS)
					{
						addRow(rows, c, i);
					}
				}
			}
		}
		return rows;
	}

	/** @param child the created child's index, or null for a static component */
	private static void addRow(List<ScreenRow> rows, Widget w, Integer child)
	{
		String text = w.getText();
		boolean hasText = text != null && !text.isEmpty();
		int item = w.getItemId();
		boolean hasItem = item >= 0;
		if (hasText || hasItem)
		{
			rows.add(new ScreenRow(w.getId(), hasText ? text : null, hasItem ? item : null,
				hasItem ? w.getItemQuantity() : null, child));
		}
	}

	/** The collection log draws an obtained item fully opaque and a missing one faded. */
	static final int OBTAINED_OPACITY = 0;
	/** The page title is the first child of the header. */
	static final int PAGE_TITLE_CHILD = 0;

	@Override
	public CollectionPage collectionLog()
	{
		Widget items = client.getWidget(InterfaceID.Collection.ITEMS_CONTENTS);
		if (items == null || items.isHidden())
		{
			return null;
		}
		String page = null;
		Widget header = client.getWidget(InterfaceID.Collection.HEADER_TEXT);
		Widget title = header == null ? null : header.getChild(PAGE_TITLE_CHILD);
		if (title != null)
		{
			page = title.getText();
		}
		List<int[]> obtained = new ArrayList<>();
		Widget[] children = items.getChildren();
		if (children != null)
		{
			for (Widget c : children)
			{
				if (c != null && c.getItemId() >= 0 && c.getOpacity() == OBTAINED_OPACITY)
				{
					obtained.add(new int[]{c.getItemId(), c.getItemQuantity()});
				}
			}
		}
		return new CollectionPage(page, obtained);
	}

	/**
	 * The adventure log's title. Its fixed words mark the menu as an adventure log whoever owns it;
	 * the name after them is the owner's, and may be missing or unreadable.
	 */
	private static final Pattern ADVENTURE_LOG_TITLE = Pattern.compile("The\\s+Exploits\\s+of\\b(.*)");

	/**
	 * Null when no title's words are on show in either menu. Otherwise the log is the player's own
	 * only when every read that carries the words names the local player: a read with the words and
	 * no readable name after them, or with any other name, makes it another player's, whatever the
	 * other reads say.
	 */
	@Override
	public Boolean adventureLogIsOwn()
	{
		List<String> owners = new ArrayList<>();
		adventureLogOwners(InterfaceID.MenuNew.TITLE, owners);
		adventureLogOwners(InterfaceID.Menu.LJ_LAYER2, owners);
		if (owners.isEmpty())
		{
			return null;
		}
		String own = localName();
		if (own == null)
		{
			return false;
		}
		for (String owner : owners)
		{
			if (owner.isEmpty() || !foldName(owner).equals(foldName(own)))
			{
				return false;
			}
		}
		return true;
	}

	/**
	 * Adds every name in the adventure log's title read from the component and its children (the log
	 * opens in one of two menus, with the title at a different place in each): one entry per text that
	 * carries the title's words, empty when no name follows them.
	 */
	private void adventureLogOwners(int component, List<String> owners)
	{
		Widget w = client.getWidget(component);
		if (w == null)
		{
			return;
		}
		addOwner(owners, titleOwner(w.getText()));
		Widget[] children = w.getChildren();
		if (children != null)
		{
			for (Widget c : children)
			{
				if (c != null)
				{
					addOwner(owners, titleOwner(c.getText()));
				}
			}
		}
	}

	private static void addOwner(List<String> owners, String owner)
	{
		if (owner != null)
		{
			owners.add(owner);
		}
	}

	private static String titleOwner(String text)
	{
		if (text == null)
		{
			return null;
		}
		Matcher m = ADVENTURE_LOG_TITLE.matcher(NameScrubber.stripTags(text));
		return m.find() ? m.group(1).trim() : null;
	}

	/** A name in lower case, with every run of spaces, non-breaking spaces, underscores and hyphens as one space. */
	static String foldName(String name)
	{
		StringBuilder out = new StringBuilder();
		boolean gap = false;
		for (char c : name.trim().toCharArray())
		{
			if (c == ' ' || c == ' ' || c == '_' || c == '-')
			{
				gap = true;
				continue;
			}
			if (gap && out.length() > 0)
			{
				out.append(' ');
			}
			gap = false;
			out.append(Character.toLowerCase(c));
		}
		return out.toString();
	}

	/**
	 * Inside an instance (the player's world view says so) the template point, marked
	 * {@code inst}; elsewhere, or when the view is unknown, the world point.
	 */
	static Tile tile(WorldView view, Supplier<WorldPoint> template, Supplier<WorldPoint> world)
	{
		boolean instance = view != null && view.isInstance();
		return instance ? Tile.of(template.get(), true) : Tile.of(world.get(), false);
	}

	@Override
	public List<String> scenePlayerNames()
	{
		List<String> names = new ArrayList<>();
		WorldView top = client.getTopLevelWorldView();
		if (top != null)
		{
			addPlayers(names, top);
			for (WorldView sub : top.worldViews())
			{
				addPlayers(names, sub);
			}
		}
		return names;
	}

	private static void addPlayers(List<String> names, WorldView view)
	{
		if (view == null)
		{
			return;
		}
		for (Player p : view.players())
		{
			if (p != null)
			{
				names.add(p.getName());
			}
		}
	}

	@Override
	public List<Nameable> friendsAndChat()
	{
		List<Nameable> out = new ArrayList<>();
		addMembers(out, client.getFriendContainer());
		addMembers(out, client.getFriendsChatManager());
		return out;
	}

	@Override
	public List<Nameable> ignored()
	{
		List<Nameable> out = new ArrayList<>();
		addMembers(out, client.getIgnoreContainer());
		return out;
	}

	private static void addMembers(List<Nameable> out, NameableContainer<? extends Nameable> container)
	{
		Nameable[] members = container == null ? null : container.getMembers();
		if (members != null)
		{
			out.addAll(Arrays.asList(members));
		}
	}

	@Override
	public List<String> clanMemberNames()
	{
		List<String> names = new ArrayList<>();
		addChannel(names, client.getClanChannel());
		addSettings(names, client.getClanSettings());
		addChannel(names, client.getGuestClanChannel());
		addSettings(names, client.getGuestClanSettings());
		addChannel(names, client.getClanChannel(ClanID.GROUP_IRONMAN));
		addSettings(names, client.getClanSettings(ClanID.GROUP_IRONMAN));
		return names;
	}

	private static void addChannel(List<String> names, ClanChannel channel)
	{
		if (channel == null || channel.getMembers() == null)
		{
			return;
		}
		for (ClanChannelMember m : channel.getMembers())
		{
			if (m != null)
			{
				names.add(m.getName());
			}
		}
	}

	private static void addSettings(List<String> names, ClanSettings settings)
	{
		if (settings == null || settings.getMembers() == null)
		{
			return;
		}
		for (ClanMember m : settings.getMembers())
		{
			if (m != null)
			{
				names.add(m.getName());
			}
		}
	}
}
