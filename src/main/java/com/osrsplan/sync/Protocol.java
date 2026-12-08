package com.osrsplan.sync;

/**
 * Fixed values from the wire protocol and the plugin's own version.
 */
public final class Protocol
{
	/** Protocol version sent as {@code v}. */
	public static final int VERSION = 1;

	/** Plugin version sent as {@code plugin} and in the User-Agent. */
	public static final String PLUGIN_VERSION = "1.0.0";

	public static final String USER_AGENT = "OSRSPlanSync/" + PLUGIN_VERSION;

	public static final String DEFAULT_BASE_URL = "https://osrsplan.com";
	public static final String BASE_URL_PROPERTY = "osrsplansync.baseUrl";
	public static final String MANIFEST_PATH = "/api/plugin/manifest.json";
	public static final String SUBMIT_PATH = "/api/plugin/submit";

	/** Largest gzip body the server accepts. */
	public static final long MAX_COMPRESSED_BYTES = 2_000_000L;
	/** Largest uncompressed body the server accepts. */
	public static final long MAX_UNCOMPRESSED_BYTES = 32_000_000L;
	/** Largest single event, serialized; a larger one is dropped before it is queued. */
	public static final int MAX_EVENT_BYTES = 4 * 1024 * 1024;
	/** Most arrays and objects ({@code [} and {@code {} in its text) a single event may hold. */
	public static final int MAX_EVENT_CONTAINERS = 100_000;
	/** Serialized size of unsent batches held in memory before the oldest is dropped. */
	public static final long QUEUE_CAP_BYTES = 64L * 1024 * 1024;

	/** An open batch closes when it is this old. */
	public static final long BATCH_MAX_AGE_MS = 5 * 60 * 1000L;
	public static final long MANIFEST_REFRESH_MS = 20 * 60 * 1000L;

	public static final long BACKOFF_INITIAL_MS = 30_000L;
	public static final long BACKOFF_MAX_MS = 30 * 60 * 1000L;
	public static final long RETRY_AFTER_DEFAULT_MS = 60_000L;
	/** A {@code Retry-After} shorter than this is raised to it. */
	public static final long RETRY_AFTER_MIN_MS = 5_000L;

	private Protocol()
	{
	}

	public static String baseUrl()
	{
		return baseUrl(System.getProperty(BASE_URL_PROPERTY));
	}

	static String baseUrl(String override)
	{
		String url = override == null ? "" : override.trim();
		if (url.isEmpty())
		{
			url = DEFAULT_BASE_URL;
		}
		while (url.endsWith("/"))
		{
			url = url.substring(0, url.length() - 1);
		}
		return url;
	}
}
