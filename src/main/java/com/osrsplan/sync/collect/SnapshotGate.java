package com.osrsplan.sync.collect;

/**
 * When to take a login snapshot and when to check it.
 *
 * <p>The snapshot is taken once the account has looked loaded for {@link #SNAPSHOT_DELAY_TICKS}
 * ticks past the first tick it did. {@link #VERIFY_DELAY_TICKS} ticks later the collector reads
 * the game again and sends a correction for anything that differs from the snapshot plus the
 * changes since; this repeats until a check finds nothing to correct. Only then is the snapshot
 * verified.
 */
public class SnapshotGate
{
	public static final int SNAPSHOT_DELAY_TICKS = 2;
	public static final int VERIFY_DELAY_TICKS = 5;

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
	 * anything else schedules another check
	 */
	public void checked(int corrections)
	{
		if (corrections == 0)
		{
			verified = true;
		}
		else
		{
			verifyIn = VERIFY_DELAY_TICKS;
		}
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
	}
}
