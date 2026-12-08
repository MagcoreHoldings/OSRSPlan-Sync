package com.osrsplan.sync.collect;

/**
 * When to take a login snapshot and when to check it.
 *
 * <p>The snapshot is taken once the account has looked loaded for {@link #SNAPSHOT_DELAY_TICKS}
 * ticks past the first tick it did. {@link #VERIFY_DELAY_TICKS} ticks later the collector reads
 * the game again and sends a correction for anything that differs from the snapshot plus the
 * changes since; this repeats until a check finds nothing to correct, and then the snapshot is
 * verified. After {@link #MAX_CORRECTING_CHECKS} correcting checks in a row the gate goes live
 * anyway, so a value that keeps changing without an event cannot hold it shut.
 */
public class SnapshotGate
{
	public static final int SNAPSHOT_DELAY_TICKS = 2;
	public static final int VERIFY_DELAY_TICKS = 5;
	/** After this many checks in a row that each corrected something, the gate goes live anyway. */
	public static final int MAX_CORRECTING_CHECKS = 3;

	public enum Step
	{
		/** Not loaded yet, or waiting out the delay. */
		WAIT,
		/** Take the snapshot now. */
		SNAPSHOT,
		/** Read the game again and correct differences, then call {@link #checked}. */
		VERIFY,
		/** Snapshot taken; send changes. */
		LIVE
	}

	private int loadedTicks;
	private boolean snapshotTaken;
	private boolean verified;
	private int verifyIn;
	private int correctingChecks;

	public Step onTick(boolean loaded)
	{
		if (!snapshotTaken)
		{
			loadedTicks = loaded ? loadedTicks + 1 : 0;
			if (loadedTicks > SNAPSHOT_DELAY_TICKS)
			{
				snapshotTaken = true;
				verifyIn = VERIFY_DELAY_TICKS;
				return Step.SNAPSHOT;
			}
			return Step.WAIT;
		}
		if (!verified && --verifyIn <= 0)
		{
			return Step.VERIFY;
		}
		return Step.LIVE;
	}

	/**
	 * @param corrections how many values the check had to correct; zero verifies the snapshot,
	 * anything else schedules another check, up to {@link #MAX_CORRECTING_CHECKS} in a row
	 * @return true when the gate is now live: the check was clean, or the cap was reached
	 */
	public boolean checked(int corrections)
	{
		if (corrections == 0)
		{
			verified = true;
			return true;
		}
		if (++correctingChecks >= MAX_CORRECTING_CHECKS)
		{
			verified = true;
			return true;
		}
		verifyIn = VERIFY_DELAY_TICKS;
		return false;
	}

	public boolean hasSnapshot()
	{
		return snapshotTaken;
	}

	public boolean isVerified()
	{
		return verified;
	}

	public void reset()
	{
		loadedTicks = 0;
		snapshotTaken = false;
		verified = false;
		verifyIn = 0;
		correctingChecks = 0;
	}
}
