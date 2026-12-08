package com.osrsplan.sync.collect;

/**
 * Idle after 5 minutes without mouse or keyboard input, active again when input returns.
 * Input idle time is counted in client ticks of 20 ms.
 */
public class IdleTracker
{
	/** 5 minutes of 50 client ticks a second. */
	public static final int IDLE_CLIENT_TICKS = 5 * 60 * 50;

	public enum Change
	{
		NONE,
		IDLE,
		ACTIVE
	}

	private boolean idle;

	public Change update(int mouseIdleTicks, int keyboardIdleTicks)
	{
		boolean nowIdle = Math.min(mouseIdleTicks, keyboardIdleTicks) >= IDLE_CLIENT_TICKS;
		if (nowIdle == idle)
		{
			return Change.NONE;
		}
		idle = nowIdle;
		return nowIdle ? Change.IDLE : Change.ACTIVE;
	}

	public void reset()
	{
		idle = false;
	}
}
