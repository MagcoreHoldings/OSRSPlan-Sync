package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.runelite.api.NPC;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.gameval.NpcID;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code npc}: every NPC that appears or leaves, in every world view, with its id, index, world view
 * and tile.
 *
 * <p>An NPC that belongs to another player marks where that player is, so it is never sent:
 * <ul>
 * <li>whatever {@code GameReader.othersNpc} reports as theirs: an NPC on a boat another player owns,
 * another player's follower or pet, and an NPC that appears interacting with another player (the
 * monsters summoned for one player, such as a superior Slayer monster or a clue scroll's wizard,
 * attack that player as they appear);</li>
 * <li>every NPC of a class {@link #neverSent} names (thralls, random events, graves), whose owner the
 * client does not tell apart.</li>
 * </ul>
 * A summoned NPC's target is often set a tick after it appears, so an arrival is held until the end
 * of the tick after the one it came in, and decided then: it is dropped when by then the NPC belongs
 * to another player, or when it turned to another player at any point while held. An NPC that
 * leaves while held is sent neither arriving nor leaving. A held arrival keeps the time and tick it
 * came in.
 *
 * <p>An NPC leaving is sent only when its arrival was sent, so nothing left out on arrival is sent on
 * the way out, even when the client has stopped marking it as anyone's by then.
 */
public class NpcCollector implements Collector
{
	/**
	 * Thralls, own included: a thrall attacks whatever its owner attacks and carries no mark of its
	 * owner, so another player's cannot be told from the local player's. The ids are those RuneLite's
	 * entity hider treats as thralls, Leagues cosmetic overrides included, and every other NPC the game
	 * names as a player's thrall: the three Deadman cosmetic thralls and the three test imp thralls.
	 */
	static final Set<Integer> THRALLS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		NpcID.ARCEUUS_THRALL_GHOST_LESSER, NpcID.ARCEUUS_THRALL_SKELETON_LESSER, NpcID.ARCEUUS_THRALL_ZOMBIE_LESSER,
		NpcID.ARCEUUS_THRALL_GHOST_SUPERIOR, NpcID.ARCEUUS_THRALL_SKELETON_SUPERIOR,
		NpcID.ARCEUUS_THRALL_ZOMBIE_SUPERIOR,
		NpcID.ARCEUUS_THRALL_GHOST_GREATER, NpcID.ARCEUUS_THRALL_SKELETON_GREATER,
		NpcID.ARCEUUS_THRALL_ZOMBIE_GREATER,
		NpcID.THRALL_IMP_MAGIC_LESSER, NpcID.THRALL_IMP_RANGED_LESSER, NpcID.THRALL_IMP_MELEE_LESSER,
		NpcID.THRALL_IMP_MAGIC_SUPERIOR, NpcID.THRALL_IMP_RANGED_SUPERIOR, NpcID.THRALL_IMP_MELEE_SUPERIOR,
		NpcID.THRALL_IMP_MAGIC_GREATER, NpcID.THRALL_IMP_RANGED_GREATER, NpcID.THRALL_IMP_MELEE_GREATER,
		NpcID.DEADMAN_THRALL_ZOMBIE_GREATER_ZUK, NpcID.DEADMAN_THRALL_SKELETAL_GREATER_PRINCESS,
		NpcID.DEADMAN_THRALL_GHOSTLY_GREATER_WISP,
		NpcID.DEBUG_THRALL_IMP_MAGIC, NpcID.DEBUG_THRALL_IMP_RANGED, NpcID.DEBUG_THRALL_IMP_MELEE)));

	/**
	 * Random event NPCs, own included: each appears beside the player it was sent to and follows them,
	 * and its target is not always set as it appears. The ids are those RuneLite's random events plugin
	 * and entity hider treat as random events, and every other NPC the game names as part of one, found
	 * by each event's own name prefix: the {@code MACRO_}, {@code PATTERN_} and {@code PINBALL_} ids, the
	 * Evil Twin's twins ({@code GRAB_EVIL_TWIN_}, {@code GRAB_GOOD_TWIN_}), Prison Pete and his balloon
	 * animals ({@code PRISONPETE_}), the postman, the pillory's tramps, the evil chicken and the older
	 * Count Check id: the people and creatures inside each event, and the monsters an event sends to
	 * attack.
	 */
	static final Set<Integer> RANDOM_EVENTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
		NpcID.MACRO_JEKYLL, NpcID.MACRO_FROG_NOHAT, NpcID.MACRO_JEKYLL_UNDERWATER, NpcID.MACRO_MIME,
		NpcID.MACRO_DWARF, NpcID.MACRO_TRIFFIDSEED, NpcID.MACRO_MAZE_DATA, NpcID.MACRO_GENI,
		NpcID.MACRO_GENI_UNDERWATER, NpcID.MACRO_SWARM, NpcID.MACRO_THEATRE_SARADOMIN, NpcID.MACRO_THEATRE_GUTHIX,
		NpcID.MACRO_THEATRE_ZAMORAK, NpcID.MACRO_DRILLDEMON, NpcID.MACRO_FORESTER_M, NpcID.MACRO_PHEASANT_MODEL_1,
		NpcID.MACRO_PHEASANT_MODEL_3, NpcID.MACRO_HIGHWAYMAN, NpcID.MACRO_HIGHWAYMAN_UNDERWATER,
		NpcID.MACRO_MAGNESON, NpcID.MACRO_PILLORY_GUARD, NpcID.MACRO_EVIL_BOB_OUTSIDE, NpcID.MACRO_EVIL_BOB_ISLAND,
		NpcID.MACRO_EVIL_BOB_FEMALE_SERVANT, NpcID.MACRO_BEEKEEPER, NpcID.MACRO_COMBILOCK_PIRATE,
		NpcID.PINBALL_TROLL_LFT, NpcID.PINBALL_TROLL_RHT, NpcID.MACRO_FROG_CRIER, NpcID.MACRO_FROG_GENERIC,
		NpcID.MACRO_FROG_SULKING, NpcID.MACRO_FROG_NONCOMBAT, NpcID.MACRO_NILES, NpcID.MACRO_MILES,
		NpcID.MACRO_GILES, NpcID.MACRO_NILES_UNDERWATER, NpcID.MACRO_MILES_UNDERWATER, NpcID.MACRO_GILES_UNDERWATER,
		NpcID.MACRO_PIRATE, NpcID.MACRO_PHEASANT_FOURTAIL, NpcID.MACRO_PHEASANT_TWOTAIL,
		NpcID.MACRO_PHEASANT_ONETAIL, NpcID.MACRO_PHEASANT_MODEL_2, NpcID.MACRO_PHEASANT_THREETAIL,
		NpcID.MACRO_PHEASANT_MODEL_4, NpcID.PATTERN_IMP_DUNCE, NpcID.PATTERN_TEACHER, NpcID.PATTERN_GIANT_DESK,
		NpcID.PATTERN_MUMMY_DESK, NpcID.PATTERN_ZOMBIE_DESK, NpcID.PATTERN_GOBLIN1_DESK, NpcID.PATTERN_GOBLIN2_DESK,
		NpcID.MACRO_SANDWICH_LADY_NPC, NpcID.MACRO_FROG_0, NpcID.MACRO_FROG_1, NpcID.MACRO_FROG_2,
		NpcID.MACRO_FROG_3, NpcID.MACRO_FROG_4, NpcID.GRAB_POSTMAN, NpcID.MACRO_SHADE, NpcID.MACRO_ZOMBIE,
		NpcID.MACRO_CUBENPC, NpcID.MACRO_DRILLDEMON_INVITATION, NpcID.PINBALL_INVITATION, NpcID.MACRO_GRAVEDIGGER,
		NpcID.MACRO_GRAVEDIGGER_INVITATION, NpcID.MACRO_BEEKEEPER_INVITATION, NpcID.MACRO_FORESTER_INVITATION,
		NpcID.PATTERN_INVITATION, NpcID.MACRO_MYSTERIOUS_OLD_MAN, NpcID.MACRO_MYSTERIOUS_OLD_MAN_UNDERWATER,
		NpcID.MACRO_MAZE_INVITATION, NpcID.MACRO_MIME_INVITATION, NpcID.MACRO_EVIL_BOB_PRISON,
		NpcID.MACRO_MAGNESON_INVITATION, NpcID.MACRO_BEEKEEPER_BEES, NpcID.MACRO_SWARM_NOHUNT,
		NpcID.MACRO_COUNTCHECK_SURFACE, NpcID.MACRO_COUNTCHECK_UNDERWATER, NpcID.MACRO_FROG_PRIN_A,
		NpcID.MACRO_FROG_PRIN_B, NpcID.MACRO_FROG_PRIN_HE, NpcID.MACRO_FROG_PRIN_SHE,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FIVE_RED, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FIVE_GREEN,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FIVE_BLUE, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FIVE_YELLOW,
		NpcID.GRAB_GOOD_TWIN_ONE_RED, NpcID.GRAB_EVIL_TWIN_FOUR_BLUE, NpcID.GRAB_EVIL_TWIN_FOUR_YELLOW,
		NpcID.GRAB_EVIL_TWIN_FIVE_RED, NpcID.GRAB_EVIL_TWIN_THREE_RED, NpcID.GRAB_EVIL_TWIN_THREE_GREEN,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_THREE_YELLOW, NpcID.GRAB_EVIL_TWIN_TWO_RED, NpcID.GRAB_EVIL_TWIN_TWO_GREEN,
		NpcID.GRAB_EVIL_TWIN_TWO_BLUE, NpcID.GRAB_GOOD_TWIN_ONE_YELLOW, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FOUR_RED,
		NpcID.GRAB_EVIL_TWIN_FIVE_GREEN, NpcID.GRAB_EVIL_TWIN_FIVE_BLUE, NpcID.GRAB_GOOD_TWIN_TWO_BLUE,
		NpcID.GRAB_EVIL_TWIN_ONE_YELLOW, NpcID.GRAB_EVIL_TWIN_TWO_YELLOW, NpcID.GRAB_EVIL_TWIN_FIVE_YELLOW,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_ONE_RED, NpcID.GRAB_GOOD_TWIN_FOUR_RED, NpcID.GRAB_GOOD_TWIN_FOUR_GREEN,
		NpcID.GRAB_GOOD_TWIN_FOUR_BLUE, NpcID.GRAB_GOOD_TWIN_FIVE_RED, NpcID.GRAB_GOOD_TWIN_FIVE_GREEN,
		NpcID.GRAB_GOOD_TWIN_FIVE_BLUE, NpcID.GRAB_GOOD_TWIN_FIVE_YELLOW, NpcID.PRISONPETE_PETE,
		NpcID.PRISONPETE_BALLOON_MODEL_3B, NpcID.PRISONPETE_BALLOON_MODEL_1B, NpcID.PRISONPETE_BALLOON_MODEL_2B,
		NpcID.PILLORY_TRAMP_THROWER_VARROCK, NpcID.PILLORY_TRAMP_THROWER_SEERS,
		NpcID.PILLORY_TRAMP_THROWER_YANILLE, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_TWO_YELLOW,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_THREE_RED, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_THREE_GREEN,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_THREE_BLUE, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FOUR_BLUE,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FOUR_YELLOW, NpcID.GRAB_GOOD_TWIN_ONE_GREEN,
		NpcID.GRAB_EVIL_TWIN_FOUR_GREEN, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_ONE_GREEN,
		NpcID.GRAB_GOOD_TWIN_THREE_GREEN, NpcID.GRAB_EVIL_TWIN_ONE_RED, NpcID.GRAB_EVIL_TWIN_ONE_GREEN,
		NpcID.GRAB_EVIL_TWIN_ONE_BLUE, NpcID.GRAB_GOOD_TWIN_TWO_GREEN, NpcID.GRAB_EVIL_TWIN_WITH_CLAW_ONE_BLUE,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_FOUR_GREEN, NpcID.GRAB_GOOD_TWIN_ONE_BLUE,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_ONE_YELLOW, NpcID.GRAB_GOOD_TWIN_TWO_YELLOW,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_TWO_RED, NpcID.GRAB_GOOD_TWIN_TWO_RED,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_TWO_GREEN, NpcID.GRAB_GOOD_TWIN_THREE_RED,
		NpcID.GRAB_EVIL_TWIN_WITH_CLAW_TWO_BLUE, NpcID.GRAB_EVIL_TWIN_THREE_BLUE,
		NpcID.GRAB_EVIL_TWIN_THREE_YELLOW, NpcID.GRAB_EVIL_TWIN_FOUR_RED, NpcID.GRAB_GOOD_TWIN_THREE_BLUE,
		NpcID.GRAB_GOOD_TWIN_THREE_YELLOW, NpcID.GRAB_GOOD_TWIN_FOUR_YELLOW, NpcID.PRISONPETE_BALLOON_MODEL_1A,
		NpcID.PRISONPETE_BALLOON_MODEL_2A, NpcID.PRISONPETE_BALLOON1, NpcID.PRISONPETE_BALLOON_MODEL_4A,
		NpcID.PRISONPETE_BALLOON_MODEL_4B, NpcID.PRISONPETE_BALLOON_MODEL_3A, NpcID.PRISONPETE_BALLOON4,
		NpcID.PRISONPETE_BALLOON2, NpcID.PRISONPETE_BALLOON3, NpcID.EVIL_CHICKEN, NpcID.COUNT_CHECK)));

	/**
	 * Gravestones, own included: a grave stands where a player died, and the client does not say
	 * whose it is. Every style is one id in this range, from the first plain grave to the last angel.
	 */
	static boolean isGrave(int id)
	{
		return id >= NpcID.GRAVESTONE_DEFAULT && id <= NpcID.GRAVESTONE_ANGEL_255;
	}

	/** Classes never sent, for any owner. */
	static boolean neverSent(int id)
	{
		return THRALLS.contains(id) || RANDOM_EVENTS.contains(id) || isGrave(id);
	}

	/**
	 * How many tick ends an arrival is held for: the end of the tick it came in, then the end of the
	 * next one, where it is decided.
	 */
	static final int HOLD_TICKS = 2;

	/** An arrival waiting to be decided. */
	private static final class Held
	{
		final ActorRef npc;
		final Tile tile;
		final long t;
		final int tk;
		final BooleanSupplier others;
		int ticksLeft = HOLD_TICKS;
		boolean turnedToAnother;

		Held(ActorRef npc, Tile tile, long t, int tk, BooleanSupplier others)
		{
			this.npc = npc;
			this.tile = tile;
			this.t = t;
			this.tk = tk;
			this.others = others;
		}
	}

	private final SyncContext ctx;
	/** The id each NPC arrived with, for every NPC whose arrival was sent, by {@link ActorRef#key()}. */
	private final Map<Long, Integer> sent = new HashMap<>();
	/** Arrivals not yet decided, by {@link ActorRef#key()}, in the order they came. */
	private final Map<Long, Held> held = new LinkedHashMap<>();

	public NpcCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned e)
	{
		NPC npc = e.getNpc();
		spawned(ctx.game().actor(npc), ctx.game().tile(npc), () -> ctx.game().othersNpc(npc));
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		NPC npc = e.getNpc();
		gone(ctx.game().actor(npc), ctx.game().tile(npc));
	}

	@Subscribe
	public void onInteractingChanged(InteractingChanged e)
	{
		if (e.getSource() instanceof NPC)
		{
			interacting(ctx.game().actor(e.getSource()), ctx.game().actor(e.getTarget()));
		}
	}

	/** An arrival whose owner is known now and cannot change while it is held. */
	void spawned(ActorRef npc, Tile tile, boolean others)
	{
		spawned(npc, tile, () -> others);
	}

	/**
	 * @param others whether the NPC belongs to another player, read when the arrival is decided
	 */
	void spawned(ActorRef npc, Tile tile, BooleanSupplier others)
	{
		if (npc == null || !npc.isNpc())
		{
			return;
		}
		sent.remove(npc.key());
		held.remove(npc.key());
		if (neverSent(npc.getId()) || ctx.manifest().getExcludeNpcs().contains(npc.getId()))
		{
			return;
		}
		held.put(npc.key(), new Held(npc, tile, ctx.now(), ctx.tick(), others));
	}

	/** A held NPC that turns to another player is never sent. */
	void interacting(ActorRef source, ActorRef target)
	{
		if (source == null || !source.isNpc() || target == null || !target.isPlayer())
		{
			return;
		}
		Held h = held.get(source.key());
		if (h != null)
		{
			h.turnedToAnother = true;
		}
	}

	@Override
	public void onTick()
	{
		Iterator<Held> it = held.values().iterator();
		while (it.hasNext())
		{
			Held h = it.next();
			if (--h.ticksLeft > 0)
			{
				continue;
			}
			it.remove();
			if (h.turnedToAnother || h.others.getAsBoolean() || ctx.manifest().getExcludeNpcs().contains(h.npc.getId()))
			{
				continue;
			}
			sent.put(h.npc.key(), h.npc.getId());
			ctx.emit(Events.npc(h.t, h.tk, Events.EV_SPAWN, h.npc.getId(), h.npc.getIdx(), h.npc.getView(), h.tile));
		}
	}

	void gone(ActorRef npc, Tile tile)
	{
		if (npc == null || !npc.isNpc())
		{
			return;
		}
		held.remove(npc.key());
		Integer arrived = sent.remove(npc.key());
		if (arrived == null || ctx.manifest().getExcludeNpcs().contains(npc.getId()))
		{
			return;
		}
		ctx.emit(Events.npc(ctx.now(), ctx.tick(), Events.EV_GONE, npc.getId(), npc.getIdx(), npc.getView(), tile));
	}

	@Override
	public void onLogin()
	{
		clear();
	}

	@Override
	public void onHop()
	{
		clear();
	}

	@Override
	public void onLogout()
	{
		clear();
	}

	@Override
	public void onShutdown()
	{
		clear();
	}

	private void clear()
	{
		sent.clear();
		held.clear();
	}
}
