package com.osrsplan.sync.upload;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;

/**
 * {@link Scheduler} on a {@link ScheduledExecutorService} the plugin owns. Work submitted after
 * the executor has shut down is dropped quietly.
 */
@Slf4j
public class ExecutorScheduler implements Scheduler
{
	private final ScheduledExecutorService executor;

	public ExecutorScheduler(ScheduledExecutorService executor)
	{
		this.executor = executor;
	}

	@Override
	public void execute(Runnable task)
	{
		try
		{
			executor.execute(guarded(task));
		}
		catch (RejectedExecutionException e)
		{
			log.debug("Scheduler is shut down; task dropped");
		}
	}

	@Override
	public Cancellable schedule(Runnable task, long delayMs)
	{
		try
		{
			ScheduledFuture<?> f = executor.schedule(guarded(task), delayMs, TimeUnit.MILLISECONDS);
			return () -> f.cancel(false);
		}
		catch (RejectedExecutionException e)
		{
			log.debug("Scheduler is shut down; task dropped");
			return () ->
			{
			};
		}
	}

	private static Runnable guarded(Runnable task)
	{
		return () ->
		{
			try
			{
				task.run();
			}
			catch (RuntimeException e)
			{
				log.warn("OSRSPlan Sync task failed", e);
			}
		};
	}
}
