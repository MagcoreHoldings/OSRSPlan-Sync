package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.Tile;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.runelite.api.Actor;
import net.runelite.api.Hitsplat;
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
 * <p>{@code death}: the local player's death, with their tile.
 */
public class CombatCollector implements Collector
{
	private final SyncContext ctx;
	/** {@code [hits, damage]} of the local player's own hitsplats, per NPC key. */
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
		died(ctx.game().actor(a), () -> ctx.game().tile(a));
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned e)
	{
		forget(ctx.game().actor(e.getNpc()));
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		forget(ctx.game().actor(e.getNpc()));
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
		int[] c = mine.computeIfAbsent(to.key(), k -> new int[2]);
		c[0]++;
		c[1] += amount;
	}

	/**
	 * @param tile read only for an NPC the player hit
	 */
	void died(ActorRef who, Supplier<Tile> tile)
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
			int[] c = mine.remove(who.key());
			if (c != null)
			{
				ctx.emit(Events.kill(ctx.now(), ctx.tick(), who.getId(), who.getIdx(), who.getView(), tile.get(),
					c[0], c[1]));
			}
		}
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
