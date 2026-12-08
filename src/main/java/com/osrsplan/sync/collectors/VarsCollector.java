package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.SnapshotGate;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.collect.TickGroup;
import com.osrsplan.sync.event.Events;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code vars}: a full snapshot of every non-zero varp once the account has loaded after a login
 * or hop, then every varp change, one event per tick. Changes before the snapshot are covered by
 * it and not sent.
 *
 * <p>A full snapshot means "absent is 0" to the server, so a snapshot read too early would wipe
 * state. To correct one, the varps are read again a few ticks later and every varp that differs
 * from the snapshot plus the changes since is sent as an ordinary change, until a read finds no
 * difference ({@link SnapshotGate}).
 */
@Slf4j
public class VarsCollector implements Collector
{
	private final SyncContext ctx;
	private final SnapshotGate gate = new SnapshotGate();
	private final TickGroup<int[]> changes = new TickGroup<>();
	/** What the server has been told: the snapshot plus every change since. */
	private int[] known;

	public VarsCollector(SyncContext ctx)
	{
		this.ctx = ctx;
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
		gate.reset();
		changes.clear();
		known = null;
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		if (!gate.hasSnapshot() || e.getVarbitId() != -1 || e.getVarpId() < 0)
		{
			return;
		}
		remember(e.getVarpId(), e.getValue());
		send(changes.add(new int[]{e.getVarpId(), e.getValue()}, ctx.tick(), ctx.now()));
	}

	@Override
	public void onTick()
	{
		switch (gate.onTick(ctx.accountLoaded()))
		{
			case SNAPSHOT:
				int[] varps = ctx.game().varps();
				known = varps == null ? new int[0] : varps.clone();
				changes.clear();
				ctx.emit(Events.vars(ctx.now(), ctx.tick(), true, nonZero(known)));
				break;
			case VERIFY:
				flush();
				verify();
				break;
			case LIVE:
				flush();
				break;
			default:
				break;
		}
	}

	private void verify()
	{
		int[] now = ctx.game().varps();
		List<int[]> corrections = differences(known, now == null ? new int[0] : now);
		for (int[] c : corrections)
		{
			remember(c[0], c[1]);
		}
		if (!corrections.isEmpty())
		{
			log.debug("Varp snapshot check corrected {} varps", corrections.size());
			ctx.emit(Events.vars(ctx.now(), ctx.tick(), false, corrections));
		}
		if (gate.checked(corrections.size()) && !corrections.isEmpty())
		{
			log.debug("Varp snapshot still changing after {} checks; going live", SnapshotGate.MAX_CORRECTING_CHECKS);
		}
	}

	@Override
	public void flush()
	{
		send(changes.drain());
	}

	private void send(TickGroup.Group<int[]> group)
	{
		if (group != null)
		{
			ctx.emit(Events.vars(group.getTime(), group.getTick(), false, group.getItems()));
		}
	}

	private void remember(int id, int value)
	{
		if (known == null)
		{
			return;
		}
		if (id >= known.length)
		{
			known = Arrays.copyOf(known, id + 1);
		}
		known[id] = value;
	}

	static List<int[]> nonZero(int[] varps)
	{
		List<int[]> out = new ArrayList<>();
		for (int i = 0; i < varps.length; i++)
		{
			if (varps[i] != 0)
			{
				out.add(new int[]{i, varps[i]});
			}
		}
		return out;
	}

	/** {@code [id, value]} for every varp whose value in {@code now} differs from {@code known}. */
	static List<int[]> differences(int[] known, int[] now)
	{
		List<int[]> out = new ArrayList<>();
		int n = Math.max(known.length, now.length);
		for (int i = 0; i < n; i++)
		{
			int was = i < known.length ? known[i] : 0;
			int is = i < now.length ? now[i] : 0;
			if (was != is)
			{
				out.add(new int[]{i, is});
			}
		}
		return out;
	}
}
