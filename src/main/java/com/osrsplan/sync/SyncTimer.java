package com.osrsplan.sync;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

interface SyncTimer
{
	long now();
	Runnable after(long millis, Runnable action);

	static SyncTimer using(ScheduledExecutorService executor)
	{
		return new SyncTimer()
		{
			@Override
			public long now()
			{
				return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
			}

			@Override
			public Runnable after(long millis, Runnable action)
			{
				ScheduledFuture<?> future = executor.schedule(action, millis, TimeUnit.MILLISECONDS);
				return () -> future.cancel(false);
			}
		};
	}
}
