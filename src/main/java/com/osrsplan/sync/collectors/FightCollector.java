package com.osrsplan.sync.collectors;

import com.google.gson.JsonArray;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.Dialogue;
import com.osrsplan.sync.collect.GameReader;
import com.osrsplan.sync.collect.NpcView;
import com.osrsplan.sync.collect.ProjectileView;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.runelite.api.Hitsplat;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code fight}: one event a tick while in combat, which is from a combat signal until
 * {@link #WINDOW} ticks after the last one. The signals: a hitsplat on the local player, one of the
 * local player's own hitsplats on an NPC, and an NPC whose interacting target is the local player,
 * unless a conversation with that NPC is open (its chat head is shown, or the local player is
 * interacting with it while the chatbox shows a conversation): an NPC turns to face the player it
 * talks to.
 *
 * <p>Each event lists the NPCs the local player is interacting with or that are attacking the
 * local player ({@code [idx, id, anim, gfx, tile, wv]}: {@code gfx} every spot animation on the NPC,
 * {@code tile} null when unknown, {@code wv} -1 in the top-level world view); the projectiles that
 * {@link #listable} allows, each sent once, on the first tick it is seen
 * ({@code [id, srcTile, dstTile]}); the active prayers' varbit ids; and the special attack energy
 * in tenths of a percent.
 *
 * <p>Nothing about another player: no projectile that touches another player or could show where
 * one stands is listed, and hitsplats on other players are not signals. NPCs that
 * target the local player are learnt from {@code InteractingChanged} and dropped on despawn or once
 * they stop, so no tick scans the scene.
 */
public class FightCollector implements Collector
{
	/** Ticks after the last combat signal that still count as in combat. */
	static final int WINDOW = 10;

	private final SyncContext ctx;
	/** NPCs that targeted the local player, by key, until they stop or despawn. */
	private final Set<Long> attackers = new LinkedHashSet<>();
	/** Keys of the projectiles listed on the last fight tick. */
	private Set<Object> seen = new HashSet<>();
	private boolean signalled;
	private int lastSignal;

	public FightCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied e)
	{
		Hitsplat h = e.getHitsplat();
		if (h != null)
		{
			hitsplat(ctx.game().actor(e.getActor()), h.isMine());
		}
	}

	@Subscribe
	public void onInteractingChanged(InteractingChanged e)
	{
		ActorRef target = ctx.game().actor(e.getTarget());
		if (target != null && target.isSelf())
		{
			interacting(ctx.game().actor(e.getSource()), target);
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		ActorRef npc = ctx.game().actor(e.getNpc());
		if (npc != null && npc.isNpc())
		{
			attackers.remove(npc.key());
		}
	}

	void hitsplat(ActorRef on, boolean mine)
	{
		if (on != null && (on.isSelf() || (on.isNpc() && mine)))
		{
			signal();
		}
	}

	void interacting(ActorRef source, ActorRef target)
	{
		if (source != null && source.isNpc() && target != null && target.isSelf())
		{
			attackers.add(source.key());
		}
	}

	private void signal()
	{
		signalled = true;
		lastSignal = ctx.tick();
	}

	boolean inCombat()
	{
		return signalled && ctx.tick() - lastSignal <= WINDOW;
	}

	@Override
	public void onTick()
	{
		GameReader game = ctx.game();
		ActorRef target = game.localTarget();
		Long targetKey = target != null && target.isNpc() ? target.key() : null;
		if (attackers.isEmpty() && targetKey == null && !inCombat())
		{
			seen.clear();
			return;
		}

		Set<Long> keys = new LinkedHashSet<>(attackers);
		if (targetKey != null)
		{
			keys.add(targetKey);
		}
		JsonArray npcs = new JsonArray();
		Set<Long> listed = new HashSet<>();
		boolean inst = false;
		Dialogue dialogue = null;
		boolean dialogueRead = false;
		for (long key : keys)
		{
			NpcView v = game.npc(ActorRef.viewOf(key), ActorRef.idxOf(key));
			boolean targeting = v != null && v.isTargetsLocal();
			if (!targeting)
			{
				attackers.remove(key);
			}
			if (v == null)
			{
				continue;
			}
			boolean isTarget = targetKey != null && key == targetKey;
			boolean attacking = false;
			if (targeting)
			{
				if (!dialogueRead)
				{
					dialogue = game.dialogue();
					dialogueRead = true;
				}
				attacking = dialogue == null || !dialogue.isWith(v, isTarget);
			}
			if (attacking)
			{
				signal();
			}
			if (attacking || isTarget)
			{
				npcs.add(Events.fightNpc(v.getIdx(), v.getId(), v.getAnim(), v.getGfx(), v.getTile(), v.getView()));
				listed.add(key);
				inst |= v.getTile() != null && v.getTile().isInst();
			}
		}

		if (!inCombat())
		{
			seen.clear();
			return;
		}

		JsonArray proj = new JsonArray();
		Set<Object> now = new HashSet<>();
		int[] others = {-1};
		BooleanSupplier alone = () ->
		{
			if (others[0] < 0)
			{
				others[0] = game.otherPlayers();
			}
			return others[0] == 0;
		};
		for (ProjectileView p : game.projectiles())
		{
			if (!listable(p, listed, alone))
			{
				continue;
			}
			Object key = p.key();
			now.add(key);
			if (!seen.contains(key))
			{
				proj.add(Events.projectile(p.getId(), p.getSrcTile(), p.getDstTile()));
				inst |= p.getSrcTile().isInst() || p.getDstTile().isInst();
			}
		}
		seen = now;

		ctx.emit(Events.fight(ctx.now(), ctx.tick(), npcs, proj, game.activePrayers(), game.specEnergy(), inst));
	}

	/**
	 * Whether a projectile is listed, by what it is aimed at (both tiles must be known):
	 * <ul>
	 * <li>the local player: fired by the player, any NPC, or nothing;</li>
	 * <li>a listed NPC: fired by the player or a listed NPC;</li>
	 * <li>a tile: fired by the player, or by a listed NPC while no other player is in the scene, since
	 * a boss's tile attack in team content lands where a teammate stands.</li>
	 * </ul>
	 * Nothing else: not one aimed at or fired by another player, at an NPC outside the fight, or from
	 * an NPC outside the fight (another player's thrall) or from nothing (a cannon) at anything but
	 * the player.
	 *
	 * @param alone whether no other player is in the scene; read only for a listed NPC's tile attack
	 */
	static boolean listable(ProjectileView p, Set<Long> listed, BooleanSupplier alone)
	{
		if (p.getSrcTile() == null || p.getDstTile() == null)
		{
			return false;
		}
		ActorRef src = p.getSource();
		ActorRef dst = p.getTarget();
		boolean bySelf = src != null && src.isSelf();
		boolean byListed = src != null && src.isNpc() && listed.contains(src.key());
		if (dst == null)
		{
			return bySelf || (byListed && alone.getAsBoolean());
		}
		if (dst.isSelf())
		{
			return src == null || bySelf || src.isNpc();
		}
		if (dst.isNpc() && listed.contains(dst.key()))
		{
			return bySelf || byListed;
		}
		return false;
	}

	@Override
	public void onLogin()
	{
		reset();
	}

	@Override
	public void onHop()
	{
		reset();
	}

	@Override
	public void onLogout()
	{
		reset();
	}

	private void reset()
	{
		attackers.clear();
		seen = new HashSet<>();
		signalled = false;
	}
}
