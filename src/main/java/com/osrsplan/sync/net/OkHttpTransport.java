package com.osrsplan.sync.net;

import com.osrsplan.sync.Protocol;
import java.io.IOException;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * {@link HttpTransport} on the client's shared {@link OkHttpClient}. Every call is
 * {@code enqueue()}d, so nothing here blocks the calling thread.
 */
@Slf4j
public class OkHttpTransport implements HttpTransport
{
	static final MediaType JSON = MediaType.parse("application/json");

	private final OkHttpClient http;

	public OkHttpTransport(OkHttpClient http)
	{
		this.http = http;
	}

	@Override
	public void get(String url, Consumer<HttpResult> callback)
	{
		enqueue(getRequest(url), callback);
	}

	@Override
	public void postGzipJson(String url, byte[] gzipBody, Consumer<HttpResult> callback)
	{
		enqueue(submitRequest(url, gzipBody), callback);
	}

	static Request getRequest(String url)
	{
		return new Request.Builder()
			.url(url)
			.header("User-Agent", Protocol.USER_AGENT)
			.get()
			.build();
	}

	static Request submitRequest(String url, byte[] gzipBody)
	{
		return new Request.Builder()
			.url(url)
			.header("User-Agent", Protocol.USER_AGENT)
			.header("Content-Type", "application/json")
			.header("Content-Encoding", "gzip")
			.post(RequestBody.create(JSON, gzipBody))
			.build();
	}

	private void enqueue(Request request, Consumer<HttpResult> callback)
	{
		http.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				log.debug("Request to {} failed: {}", request.url(), e.toString());
				callback.accept(HttpResult.networkError());
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				HttpResult result;
				try (ResponseBody body = response.body())
				{
					String text = response.code() == 200 && body != null ? body.string() : null;
					result = new HttpResult(response.code(), text, response.header("Retry-After"));
				}
				catch (IOException e)
				{
					log.debug("Reading the response from {} failed: {}", request.url(), e.toString());
					result = HttpResult.networkError();
				}
				callback.accept(result);
			}
		});
	}
}
