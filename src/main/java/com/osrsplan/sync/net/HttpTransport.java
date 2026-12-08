package com.osrsplan.sync.net;

import java.util.function.Consumer;

/**
 * The only way the plugin talks to the server. Both calls return at once; the callback runs
 * later on a network thread, exactly once, with the result or a network error.
 */
public interface HttpTransport
{
	void get(String url, Consumer<HttpResult> callback);

	/**
	 * POSTs a gzip-compressed JSON body.
	 */
	void postGzipJson(String url, byte[] gzipBody, Consumer<HttpResult> callback);
}
