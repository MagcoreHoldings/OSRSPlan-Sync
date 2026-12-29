package com.osrsplan.sync;

import java.util.Optional;
import java.util.function.BiConsumer;

public interface SyncTransport
{
	void register(SyncQueueGuard queue);

	/** Call on the client thread immediately before sampling. */
	Optional<SyncSessionState> capture(Scope scope);

	/** Status zero means unavailable. Invalidated work is discarded via the queue guard instead. */
	void post(SyncSessionState capture, Scope scope, String json, BiConsumer<Integer, String> result);

	@FunctionalInterface
	interface UploadResult
	{
		void accept(int status, String body, String retryAfter);
	}

	default void post(SyncSessionState capture, Scope scope, String json, UploadResult result)
	{
		post(capture, scope, json, (status, body) -> result.accept(status, body, null));
	}
}
