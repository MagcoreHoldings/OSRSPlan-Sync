package com.osrsplan.sync.upload;

/**
 * Runs the uploader's work off the client thread and its delayed retries.
 */
public interface Scheduler
{
	void execute(Runnable task);

	Cancellable schedule(Runnable task, long delayMs);

	interface Cancellable
	{
		void cancel();
	}
}
