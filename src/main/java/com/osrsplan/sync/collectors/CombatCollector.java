package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.GameReader;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.runelite.api.Actor;
import net.runelite.api.Hitsplat;
import net.runelite.api.NPC;
import net.runelite.api.events.ActorDeath;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code hit}, {@code kill} and {@code death}.
 *
 * <p>{@code hit}: every hitsplat on the local player ({@code self}), and the local player's own
 * hitsplats ({@code isMine}) on an NPC ({@code npc}, with its id, index and world view). Other
 * players' hitsplats on NPCs, and any hitsplat on another player, are never sent.
 *
 * <p>{@code kill}: the death of an NPC that took at least one of the local player's own hitsplats
 * ({@code isMine}) since it spawned, with the number of those hitsplats and their damage. Counts are
 * kept per NPC and dropped when it spawns or despawns, and at every login, hop and logout.
 *
 * <p>A kill is sent once, when the NPC is really dying ({@link GameReader#isDying}, RuneLite's own
 * rule): at its {@code ActorDeath} when it is dying then, or else at its despawn when it is dying by
 * then. Some NPCs reach 0 hitpoints and wait to be finished off (gargoyles, rockslugs, lizards,
 * zygomites): their kill is sent at the despawn. Some die and come back as another form (the
 * Kalphite Queen's first phase, Vet'ion): no kill for the first form, one for the last, with the hits
 * on every form.
 *
 * <p>{@code death}: the local player's death, with their tile.
 */
public class CombatCollector implements Collector
{
	private final SyncContext ctx;
	/**
	 * Per NPC key: {@code [hits, damage, died]}, the local player's own hitsplats, and 1 once an
	 * {@code ActorDeath} came while the NPC was not yet dying.
	 */
	private final Map<Long, int[]> mine = new HashMap<>();

	public CombatCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied e)
	{
		Hitsplat h = e.getHitsplat();
		if (h != null)
		{
			hit(ctx.game().actor(e.getActor()), h.getHitsplatType(), h.getAmount(), h.isMine());
		}
	}

	@Subscribe
	public void onActorDeath(ActorDeath e)
	{
		Actor a = e.getActor();
		died(ctx.game().actor(a), () -> ctx.game().isDying(a), () -> ctx.game().tile(a));
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned e)
	{
		forget(ctx.game().actor(e.getNpc()));
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		NPC npc = e.getNpc();
		despawned(ctx.game().actor(npc), () -> ctx.game().isDying(npc), () -> ctx.game().tile(npc));
	}

	void hit(ActorRef to, int type, int amount, boolean isMine)
	{
		if (to == null || to.isPlayer())
		{
			return;
		}
		long now = ctx.now();
		int tick = ctx.tick();
		if (to.isSelf())
		{
			ctx.emit(Events.hitSelf(now, tick, amount, type, isMine));
			return;
		}
		if (!isMine)
		{
			return;
		}
		ctx.emit(Events.hitNpc(now, tick, to.getId(), to.getIdx(), to.getView(), amount, type, isMine));
		int[] c = mine.computeIfAbsent(to.key(), k -> new int[3]);
		c[0]++;
		c[1] += amount;
	}

	/**
	 * @param dying read only for an NPC the player hit
	 * @param tile read only when a kill is sent
	 */
	void died(ActorRef who, BooleanSupplier dying, Supplier<Tile> tile)
	{
		if (who == null)
		{
			return;
		}
		if (who.isSelf())
		{
			ctx.emit(Events.death(ctx.now(), ctx.tick(), ctx.localTile()));
		}
		else if (who.isNpc())
		{
			int[] c = mine.get(who.key());
			if (c == null)
			{
				return;
			}
			if (dying.getAsBoolean())
			{
				mine.remove(who.key());
				kill(who, tile, c);
			}
			else
			{
				c[2] = 1;
			}
		}
	}

	/**
	 * An NPC left the scene. When an {@code ActorDeath} came while it was not yet dying and it is
	 * dying now, its kill is sent. Its counts are dropped either way.
	 */
	void despawned(ActorRef npc, BooleanSupplier dying, Supplier<Tile> tile)
	{
		if (npc == null || !npc.isNpc())
		{
			return;
		}
		int[] c = mine.remove(npc.key());
		if (c != null && c[2] == 1 && dying.getAsBoolean())
		{
			kill(npc, tile, c);
		}
	}

	private void kill(ActorRef npc, Supplier<Tile> tile, int[] c)
	{
		ctx.emit(Events.kill(ctx.now(), ctx.tick(), npc.getId(), npc.getIdx(), npc.getView(), tile.get(), c[0], c[1]));
	}

	void forget(ActorRef npc)
	{
		if (npc != null && npc.isNpc())
		{
			mine.remove(npc.key());
		}
	}

	@Override
	public void onLogin()
	{
		mine.clear();
	}

	@Override
	public void onHop()
	{
		mine.clear();
	}

	@Override
	public void onLogout()
	{
		mine.clear();
	}

	int tracked()
	{
		return mine.size();
	}
}
