package com.osrsplan.sync.collectors;

import com.google.gson.JsonObject;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
 * until a check finds nothing to correct ({@link SnapshotGate}). Until then {@code xp} events are
 * held; when the gate goes live they are sent, except gains on skills a check had to correct and
 * gains over {@link #MAX_HELD_GAIN}, which may have come from a snapshot read too early rather
 * than from XP gained ({@code stats} rows still carry the totals). Held events are dropped if the
 * session ends first.
 */
@Slf4j
public class StatsCollector implements Collector
{
	static final List<Skill> SKILLS = skills();
	/**
	 * The largest held gain sent: no single XP drop in the first seconds after login comes near
	 * it, while a skill whose snapshot row was read as 0 before it loaded does.
	 */
	static final int MAX_HELD_GAIN = 50_000;

	private final SyncContext ctx;
	private final SnapshotGate gate = new SnapshotGate();
	private final StatTracker tracker = new StatTracker();
	private final TickGroup<StatRow> changes = new TickGroup<>();
	/** xp events gained before the snapshot was verified. */
	private final List<JsonObject> held = new ArrayList<>();
	/** Skills a check has corrected since the snapshot. */
	private final Set<String> corrected = new HashSet<>();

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
		held.clear();
		corrected.clear();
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
		if (change.getXpGain() > 0)
		{
			JsonObject xp = Events.xp(now, tick, e.getSkill().name(), e.getXp(), change.getXpGain(), ctx.localTile());
			if (gate.isVerified())
			{
				ctx.emit(xp);
			}
			else
			{
				held.add(xp);
			}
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
				corrected.add(row.getSkill());
			}
		}
		if (!corrections.isEmpty())
		{
			log.debug("Stats snapshot check corrected {} skills", corrections.size());
			ctx.emit(Events.stats(ctx.now(), ctx.tick(), false, corrections));
		}
		if (gate.checked(corrections.size()))
		{
			if (!corrections.isEmpty())
			{
				log.debug("Stats snapshot still changing after {} checks; going live", SnapshotGate.MAX_CORRECTING_CHECKS);
			}
			release();
		}
	}

	/**
	 * Sends the held xp events, except gains on skills a check had to correct and gains over
	 * {@link #MAX_HELD_GAIN}, which come from a snapshot row read before the skill had loaded.
	 */
	private void release()
	{
		for (JsonObject xp : held)
		{
			String skill = xp.get("s").getAsString();
			int gain = xp.get("d").getAsInt();
			if (corrected.contains(skill))
			{
				continue;
			}
			if (gain > MAX_HELD_GAIN)
			{
				log.debug("Dropped a held {} xp gain of {} as a late login value", skill, gain);
				continue;
			}
			ctx.emit(xp);
		}
		held.clear();
		corrected.clear();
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
