package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.ScreenRow;
import com.osrsplan.sync.event.Tile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Actor;
import net.runelite.api.Nameable;
import net.runelite.api.Skill;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;

/** A {@link GameReader} with plain fields a test sets. */
public class FakeGame implements GameReader
{
	public long accountHash = 8402115936220170631L;
	public String profile = "STANDARD";
	public int world = 302;
	public List<String> worldTypes = new ArrayList<>(Arrays.asList("MEMBERS"));
	public String localName = "Zezima";
	public int tick;
	public int[] varps = new int[16];
	public final Map<Skill, int[]> skills = new EnumMap<>(Skill.class);
	public int mouseIdle;
	public int keyboardIdle;
	public Tile tile = new Tile(3222, 3218, 0, false);
	/** Players in the scene. */
	public Set<String> names = new HashSet<>();
	public List<Nameable> friends = new ArrayList<>();
	public List<String> clan = new ArrayList<>();
	public List<Nameable> ignored = new ArrayList<>();
	public boolean loggedIn = true;
	/** NPCs in the scene, by {@link ActorRef#key(int, int)}. */
	public final Map<Long, NpcView> npcs = new HashMap<>();
	public ActorRef localTarget;
	public List<ProjectileView> projectiles = new ArrayList<>();
	public List<Integer> prayers = new ArrayList<>();
	public int spec = 1000;
	/** The open conversation, or null. */
	public Dialogue dialogue;
	public int dialogueReads;
	/** Players other than the local one in the scene. */
	public int others;
	public int otherPlayerReads;

	public FakeGame()
	{
		for (Skill s : Skill.values())
		{
			skills.put(s, new int[]{0, 1, 1});
		}
		skills.put(Skill.HITPOINTS, new int[]{1154, 10, 10});
	}

	public void skill(Skill s, int xp, int level, int boosted)
	{
		skills.put(s, new int[]{xp, level, boosted});
	}

	@Override
	public long accountHash()
	{
		return accountHash;
	}

	@Override
	public String profile()
	{
		return profile;
	}

	@Override
	public int world()
	{
		return world;
	}

	@Override
	public List<String> worldTypes()
	{
		return new ArrayList<>(worldTypes);
	}

	@Override
	public String localName()
	{
		return localName;
	}

	@Override
	public int tickCount()
	{
		return tick;
	}

	@Override
	public int[] varps()
	{
		return varps;
	}

	@Override
	public int experience(Skill skill)
	{
		return skills.get(skill)[0];
	}

	@Override
	public int realLevel(Skill skill)
	{
		return skills.get(skill)[1];
	}

	@Override
	public int boostedLevel(Skill skill)
	{
		return skills.get(skill)[2];
	}

	@Override
	public int mouseIdleTicks()
	{
		return mouseIdle;
	}

	@Override
	public int keyboardIdleTicks()
	{
		return keyboardIdle;
	}

	@Override
	public Tile localTile()
	{
		return tile;
	}

	@Override
	public boolean loggedIn()
	{
		return loggedIn;
	}

	/**
	 * Tests hand collectors {@link ActorRef}s directly. Client actors reach the fake only through a
	 * collector's event handler, and only when a test sets {@link #actors} to a reader over a mocked
	 * client.
	 */
	public GameReader actors;

	@Override
	public ActorRef actor(Actor actor)
	{
		return actors().actor(actor);
	}

	@Override
	public Tile tile(Actor actor)
	{
		return actors().tile(actor);
	}

	@Override
	public boolean isDying(Actor actor)
	{
		return actors().isDying(actor);
	}

	@Override
	public boolean stillDead(Actor actor)
	{
		return actors().stillDead(actor);
	}

	@Override
	public int otherPlayers()
	{
		otherPlayerReads++;
		return others;
	}

	private GameReader actors()
	{
		if (actors == null)
		{
			throw new UnsupportedOperationException("pass an ActorRef, or set actors");
		}
		return actors;
	}

	@Override
	public NpcView npc(int view, int idx)
	{
		return npcs.get(ActorRef.key(view, idx));
	}

	/** Puts an NPC in the top-level view, with one spot animation, or none for -1. */
	public NpcView npc(int idx, int id, int anim, int gfx, Tile tile, boolean targetsLocal)
	{
		return npc(ActorRef.TOP_LEVEL, idx, id, anim, gfx == -1 ? new ArrayList<>() : Arrays.asList(gfx), tile,
			targetsLocal);
	}

	/** Puts an NPC in a world view. */
	public NpcView npc(int view, int idx, int id, int anim, List<Integer> gfx, Tile tile, boolean targetsLocal)
	{
		NpcView v = new NpcView(idx, view, id, anim, gfx, tile, targetsLocal);
		npcs.put(v.key(), v);
		return v;
	}

	@Override
	public ActorRef localTarget()
	{
		return localTarget;
	}

	/** NPC definitions by {@link ActorRef#key(int, int)}. */
	public final Map<Long, Definition> npcDefs = new HashMap<>();
	/** NPC type definitions by NPC id. */
	public final Map<Integer, Definition> npcTypeDefs = new HashMap<>();
	/** Object definitions by id. */
	public final Map<Integer, Definition> objectDefs = new HashMap<>();
	/** Item definitions by id. */
	public final Map<Integer, Definition> itemDefs = new HashMap<>();
	/** Interface components by component id, then created child (-1 for the component itself). */
	public final Map<Long, Definition> widgetDefs = new HashMap<>();
	/** The selected item or spell's name, or null. */
	public String selected;
	/** Definition names of the NPCs in the scene. */
	public final List<String> sceneNpcs = new ArrayList<>();

	public void npcDef(int view, int idx, String name, String... actions)
	{
		npcDefs.put(ActorRef.key(view, idx), new Definition(name, actions));
	}

	public void npcTypeDef(int id, String name, String... actions)
	{
		npcTypeDefs.put(id, new Definition(name, actions));
	}

	public void widgetDef(int component, int child, String name, String... actions)
	{
		widgetDefs.put(((long) component << 32) | (child & 0xffffffffL), new Definition(name, actions));
	}

	/*
	 * Each definition read goes to the reader over a mocked client when a test sets {@link #actors},
	 * and to the maps above otherwise.
	 */

	@Override
	public Definition npcDefinition(int view, int idx)
	{
		return actors != null ? actors.npcDefinition(view, idx) : npcDefs.get(ActorRef.key(view, idx));
	}

	@Override
	public Definition npcTypeDefinition(int id)
	{
		return actors != null ? actors.npcTypeDefinition(id) : npcTypeDefs.get(id);
	}

	@Override
	public Definition objectDefinition(int id)
	{
		return actors != null ? actors.objectDefinition(id) : objectDefs.get(id);
	}

	@Override
	public Definition itemDefinition(int id)
	{
		return actors != null ? actors.itemDefinition(id) : itemDefs.get(id);
	}

	@Override
	public Definition widgetDefinition(int component, int child)
	{
		return actors != null ? actors.widgetDefinition(component, child)
			: widgetDefs.get(((long) component << 32) | ((child < 0 ? -1 : child) & 0xffffffffL));
	}

	/** The options the game set for clicking a player. */
	public List<String> playerOptions = new ArrayList<>();

	@Override
	public List<String> playerOptions()
	{
		return actors != null ? actors.playerOptions() : playerOptions;
	}

	/** Without {@link #actors}: {@link #selected}, whatever the interface; the client reader applies the list. */
	@Override
	public String selectedName(Set<Integer> interfaces)
	{
		return actors != null ? actors.selectedName(interfaces) : selected;
	}

	/**
	 * Without {@link #actors}: an exact name in {@link #sceneNpcs}, ignoring case, and nothing more.
	 * Tests of the rule itself (markup, the combat level) use the client reader.
	 */
	@Override
	public String sceneNpcName(String text)
	{
		if (actors != null)
		{
			return actors.sceneNpcName(text);
		}
		for (String n : sceneNpcs)
		{
			if (n.equalsIgnoreCase(text))
			{
				return n;
			}
		}
		return null;
	}

	@Override
	public Dialogue dialogue()
	{
		dialogueReads++;
		return dialogue;
	}

	@Override
	public List<ProjectileView> projectiles()
	{
		return new ArrayList<>(projectiles);
	}

	@Override
	public List<Integer> activePrayers()
	{
		return new ArrayList<>(prayers);
	}

	@Override
	public int specEnergy()
	{
		return spec;
	}

	@Override
	public List<String> scenePlayerNames()
	{
		return new ArrayList<>(names);
	}

	@Override
	public List<Nameable> friendsAndChat()
	{
		return new ArrayList<>(friends);
	}

	@Override
	public List<Nameable> ignored()
	{
		return new ArrayList<>(ignored);
	}

	@Override
	public List<String> clanMemberNames()
	{
		return new ArrayList<>(clan);
	}

	@Override
	public boolean othersNpc(Actor npc)
	{
		return actors().othersNpc(npc);
	}

	/** The south-west tile of the local player's cannon area, or null for none. */
	public Tile ownCannon;

	@Override
	public Tile ownCannon()
	{
		return ownCannon;
	}

	@Override
	public ScenePoint objectPoint(TileObject object)
	{
		return actors().objectPoint(object);
	}

	@Override
	public ScenePoint groundPoint(net.runelite.api.Tile tile)
	{
		return actors().groundPoint(tile);
	}

	@Override
	public boolean othersItem(TileItem item)
	{
		return actors().othersItem(item);
	}

	public final Map<Integer, Integer> varcInts = new HashMap<>();
	public final Map<Integer, String> varcStrs = new HashMap<>();
	/** Every client string var read, by id. */
	public final List<Integer> varcStrReads = new ArrayList<>();

	@Override
	public int varcInt(int id)
	{
		return varcInts.getOrDefault(id, 0);
	}

	@Override
	public String varcStr(int id)
	{
		varcStrReads.add(id);
		return varcStrs.get(id);
	}

	/** Open interfaces and their rows, by group. */
	public final Map<Integer, List<ScreenRow>> screens = new HashMap<>();
	/** Every interface read, by group. */
	public final List<Integer> screenReads = new ArrayList<>();

	@Override
	public List<ScreenRow> screen(int group)
	{
		screenReads.add(group);
		List<ScreenRow> rows = screens.get(group);
		return rows == null ? null : new ArrayList<>(rows);
	}

	/** The collection log page on screen, or null. */
	public CollectionPage collectionLog;
	public int collectionLogReads;

	@Override
	public CollectionPage collectionLog()
	{
		collectionLogReads++;
		return collectionLog;
	}

	/** What the adventure log's title says: see {@link GameReader#adventureLogIsOwn()}. */
	public Boolean adventureLogIsOwn;

	@Override
	public Boolean adventureLogIsOwn()
	{
		return adventureLogIsOwn;
	}

	/** A friend or friends chat member. */
	public static Nameable friend(String name, String prevName)
	{
		return new Nameable()
		{
			@Override
			public String getName()
			{
				return name;
			}

			@Override
			public String getPrevName()
			{
				return prevName;
			}

			@Override
			public int compareTo(Nameable o)
			{
				return name.compareTo(o.getName());
			}
		};
	}
}
