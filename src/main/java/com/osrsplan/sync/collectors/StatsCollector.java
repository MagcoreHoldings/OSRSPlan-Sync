package com.osrsplan.sync.collectors;

import com.osrsplan.sync.collect.Collector;
import com.osrsplan.sync.collect.StatTracker;
import com.osrsplan.sync.collect.SyncContext;
import com.osrsplan.sync.collect.TickGroup;
import com.osrsplan.sync.event.Events;
import com.osrsplan.sync.event.StatRow;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import net.runelite.api.events.StatChanged;
import net.runelite.client.eventbus.Subscribe;

/**
 * {@code stats} and {@code xp}. A full snapshot of every skill once the account has loaded after
 * a login or hop; then, for each {@code StatChanged} that differs from the known values, a row in
 * that tick's {@code stats} event and, when XP was gained, an {@code xp} event with the tile.
 * The burst of {@code StatChanged} the client fires at login repeats the snapshot and sends
 * nothing.
 */
public class StatsCollector implements Collector
{
	private static final List<Skill> SKILLS = skills();

	private final SyncContext ctx;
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
		tracker.reset();
		changes.clear();
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		if (!tracker.hasSnapshot() || !SKILLS.contains(e.getSkill()))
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
		if (change.getXpGain() > 0)
		{
			ctx.emit(Events.xp(now, tick, e.getSkill().name(), e.getXp(), change.getXpGain(), ctx.localTile()));
		}
		send(changes.add(change.getRow(), tick, now));
	}

	@Override
	public void onTick()
	{
		if (!tracker.hasSnapshot())
		{
			if (ctx.accountLoaded())
			{
				List<StatRow> rows = snapshot(ctx.client());
				tracker.snapshot(rows);
				changes.clear();
				ctx.emit(Events.stats(ctx.now(), ctx.tick(), true, rows));
			}
			return;
		}
		flush();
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

	private static List<StatRow> snapshot(Client client)
	{
		List<StatRow> rows = new ArrayList<>(SKILLS.size());
		for (Skill s : SKILLS)
		{
			rows.add(new StatRow(s.name(), client.getSkillExperience(s), client.getRealSkillLevel(s), client.getBoostedSkillLevel(s)));
		}
		return rows;
	}
}
