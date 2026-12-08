package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.IterableHashTable;
import net.runelite.api.NPC;
import net.runelite.api.Nameable;
import net.runelite.api.NameableContainer;
import net.runelite.api.Player;
import net.runelite.api.Prayer;
import net.runelite.api.Projectile;
import net.runelite.api.Skill;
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
import net.runelite.api.gameval.VarPlayerID;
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
			return ActorRef.npc(npc.getId(), npc.getIndex(), viewId(npc), npc.getName(), npc.getCombatLevel(),
				npc.getAnimation());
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
		int n = countOthers(top, me);
		WorldView own = me == null ? null : me.getWorldView();
		if (own != null && own != top)
		{
			n += countOthers(own, me);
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
