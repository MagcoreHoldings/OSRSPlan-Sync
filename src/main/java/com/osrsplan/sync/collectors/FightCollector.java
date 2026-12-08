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
import com.osrsplan.sync.event.Tile;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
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
 * {@code tile} null when unknown, {@code wv} -1 in the top-level world view); the projectiles fired
 * by the local player or by one of those NPCs, or with no source and aimed at the local player, each
 * sent once, on the first tick it is seen ({@code [id, srcTile, dstTile]});
 * the active prayers' varbit ids; and the special attack energy in tenths of a percent.
 *
 * <p>Nothing about another player: a projectile fired by or aimed at another player is never
 * listed, nor one from an NPC outside the fight (another player's thrall) or with no source aimed
 * elsewhere (another player's cannon); and hitsplats on other players are not signals. NPCs that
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
		for (ProjectileView p : game.projectiles())
		{
			if (!listable(p, listed))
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
	 * A projectile is listed when it is not aimed at another player, both tiles are known, and it is
	 * fired by the local player or a listed NPC, or has no source and is aimed at the local player.
	 * Another player's projectile is never listed, since its source is neither.
	 */
	static boolean listable(ProjectileView p, Set<Long> listed)
	{
		ActorRef src = p.getSource();
		ActorRef dst = p.getTarget();
		if (dst != null && dst.isPlayer())
		{
			return false;
		}
		Tile a = p.getSrcTile();
		Tile b = p.getDstTile();
		if (a == null || b == null)
		{
			return false;
		}
		if (src != null)
		{
			return src.isSelf() || (src.isNpc() && listed.contains(src.key()));
		}
		return dst != null && dst.isSelf();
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
