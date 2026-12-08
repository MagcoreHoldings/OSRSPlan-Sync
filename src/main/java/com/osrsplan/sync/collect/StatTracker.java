package com.osrsplan.sync.collect;

import com.osrsplan.sync.event.StatRow;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Getter;

/**
 * The last known xp, real level and boosted level of each skill. Nothing counts as a change until
 * the login snapshot is taken; after it, a {@code StatChanged} that repeats the known values (as
 * the login burst does) is not a change.
 */
public class StatTracker
{
	private final Map<String, StatRow> last = new HashMap<>();
	private boolean snapshotTaken;

	public void reset()
	{
		last.clear();
		snapshotTaken = false;
	}

	public boolean hasSnapshot()
	{
		return snapshotTaken;
	}

	public void snapshot(List<StatRow> rows)
	{
		last.clear();
		for (StatRow r : rows)
		{
			last.put(r.getSkill(), r);
		}
		snapshotTaken = true;
	}

	/**
	 * @return the change, or null when nothing changed or the snapshot has not been taken
	 */
	public Change apply(StatRow now)
	{
		if (!snapshotTaken)
		{
			return null;
		}
		StatRow prev = last.put(now.getSkill(), now);
		if (now.equals(prev))
		{
			return null;
		}
		int gain = prev == null ? 0 : Math.max(0, now.getXp() - prev.getXp());
		return new Change(now, gain);
	}

	@Getter
	public static final class Change
	{
		private final StatRow row;
		/** XP gained; 0 when the change was to a level only. */
		private final int xpGain;

		Change(StatRow row, int xpGain)
		{
			this.row = row;
			this.xpGain = xpGain;
		}
	}
}
