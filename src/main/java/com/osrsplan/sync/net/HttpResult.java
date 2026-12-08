package com.osrsplan.sync.net;

import lombok.Getter;

/**
 * What came back from a request: the status code, the body when it was read, and the
 * {@code Retry-After} header. A network error has code {@link #NETWORK_ERROR}.
 */
@Getter
public final class HttpResult
{
	public static final int NETWORK_ERROR = -1;

	private final int code;
	private final String body;
	private final String retryAfter;

	public HttpResult(int code, String body, String retryAfter)
	{
		this.code = code;
		this.body = body;
		this.retryAfter = retryAfter;
	}

	public static HttpResult networkError()
	{
		return new HttpResult(NETWORK_ERROR, null, null);
	}
}
