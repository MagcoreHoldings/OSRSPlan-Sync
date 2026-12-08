package com.osrsplan.sync.batch;

import com.google.gson.JsonObject;
import java.util.Collections;
import java.util.List;
import lombok.Getter;

/**
 * A batch that will take no more events: its id, sequence number, identity and the manifest
 * version it was collected under. {@code sentAt} and {@code dropped} are added by the uploader.
 */
@Getter
public final class ClosedBatch
{
	private final String batchId;
	private final int seq;
	private final Identity identity;
	private final int manifestVersion;
	private final List<JsonObject> events;

	public ClosedBatch(String batchId, int seq, Identity identity, int manifestVersion, List<JsonObject> events)
	{
		this.batchId = batchId;
		this.seq = seq;
		this.identity = identity;
		this.manifestVersion = manifestVersion;
		this.events = Collections.unmodifiableList(events);
	}
}
