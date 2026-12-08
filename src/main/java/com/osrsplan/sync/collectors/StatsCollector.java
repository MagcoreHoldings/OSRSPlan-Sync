package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.GameReader;
import com.osrsplan.sync.collect.SnapshotGate;
import com.osrsplan.sync.collect.StatTracker;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.collect.TickGroup;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.StatRow;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Skill;
import net.runelite.api.events.StatChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code stats} and {@code xp}. A full snapshot of every skill once the account has loaded after
 * a login or hop; then, for each {@code StatChanged} that differs from the known values, a row in
 * that tick's {@code stats} event and, when XP was gained, an {@code xp} event with the tile.
 *
 * <p>The snapshot is checked a few ticks later and corrected with ordinary {@code stats} rows
 * until a check finds nothing to correct ({@link SnapshotGate}). No {@code xp} event is sent until
 * then, so a late login burst of {@code StatChanged} can never look like XP gained.
 */
@Slf4j
public class StatsCollector implements Collector
{
	static final List<Skill> SKILLS = skills();

	private final SyncContext ctx;
	private final SnapshotGate gate = new SnapshotGate();
	private final StatTracker tracker = new StatTracker();
	private final TickGroup<StatRow> changes = new TickGroup<>();

	public StatsCollector(SyncContext ctx)
	{
		this.ctx = ctx;
	}

	@SuppressWarnings("deprecation")
	private static List<Skill> skills()
	{
		List<Skill> out = new ArrayList<>();
		for (Skill s : Skill.values())
		{
			if (s != Skill.OVERALL)
			{
				out.add(s);
			}
		}
		return Collections.unmodifiableList(out);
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
		tracker.reset();
		changes.clear();
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		if (!gate.hasSnapshot() || !SKILLS.contains(e.getSkill()))
		{
			return;
		}
		StatTracker.Change change = tracker.apply(new StatRow(e.getSkill().name(), e.getXp(), e.getLevel(), e.getBoostedLevel()));
		if (change == null)
		{
			return;
		}
		long now = ctx.now();
		int tick = ctx.tick();
		if (gate.isVerified() && change.getXpGain() > 0)
		{
			ctx.emit(Events.xp(now, tick, e.getSkill().name(), e.getXp(), change.getXpGain(), ctx.localTile()));
		}
		send(changes.add(change.getRow(), tick, now));
	}

	@Override
	public void onTick()
	{
		switch (gate.onTick(ctx.accountLoaded()))
		{
			case SNAPSHOT:
				List<StatRow> rows = read(ctx.game());
				tracker.snapshot(rows);
				changes.clear();
				ctx.emit(Events.stats(ctx.now(), ctx.tick(), true, rows));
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
		List<StatRow> corrections = new ArrayList<>();
		for (StatRow row : read(ctx.game()))
		{
			if (tracker.apply(row) != null)
			{
				corrections.add(row);
			}
		}
		if (!corrections.isEmpty())
		{
			log.debug("Stats snapshot check corrected {} skills", corrections.size());
			ctx.emit(Events.stats(ctx.now(), ctx.tick(), false, corrections));
		}
		gate.checked(corrections.size());
	}

	@Override
	public void flush()
	{
		send(changes.drain());
	}

	private void send(TickGroup.Group<StatRow> group)
	{
		if (group != null)
		{
			ctx.emit(Events.stats(group.getTime(), group.getTick(), false, group.getItems()));
		}
	}

	private static List<StatRow> read(GameReader game)
	{
		List<StatRow> rows = new ArrayList<>(SKILLS.size());
		for (Skill s : SKILLS)
		{
			rows.add(new StatRow(s.name(), game.experience(s), game.realLevel(s), game.boostedLevel(s)));
		}
		return rows;
	}
}
