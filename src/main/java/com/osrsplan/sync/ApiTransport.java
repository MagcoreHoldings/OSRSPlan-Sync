package com.osrsplan.sync;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okhttp3.Authenticator;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.CookieJar;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

interface ApiTransport
{
	interface Ticket
	{
		void cancel();
	}

	final class Reply
	{
		final int status;
		final String body;
		final String retryAfter;

		Reply(int status, String body, String retryAfter)
		{
			this.status = status;
			this.body = body;
			this.retryAfter = retryAfter;
		}
	}

	Ticket send(Request request, Consumer<Reply> done);

	static ApiTransport using(OkHttpClient injected)
	{
		OkHttpClient http = injected.newBuilder().cache(null).cookieJar(CookieJar.NO_COOKIES)
			.authenticator(Authenticator.NONE).followRedirects(false).followSslRedirects(false)
			.retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build();
		return (request, done) -> {
			Call call = http.newCall(request);
			http.dispatcher().executorService().execute(() -> {
				if (call.isCanceled())
				{
					return;
				}
				call.enqueue(new Callback()
				{
					@Override
					public void onFailure(Call ignored, IOException error)
					{
						done.accept(new Reply(0, "", null));
					}

					@Override
					public void onResponse(Call ignored, Response response)
					{
						Reply reply;
						try (ResponseBody body = response.body())
						{
							if (body == null || body.source().request(65537))
							{
								reply = new Reply(502, "", null);
							}
							else
							{
								reply = new Reply(response.code(), body.string(), response.header("Retry-After"));
							}
						}
						catch (IOException e)
						{
							reply = new Reply(0, "", null);
						}
						done.accept(reply);
					}
				});
			});
			return call::cancel;
		};
	}
}
