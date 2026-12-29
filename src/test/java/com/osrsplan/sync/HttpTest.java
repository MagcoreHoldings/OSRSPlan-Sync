package com.osrsplan.sync;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.Test;
import static org.junit.Assert.*;

public class HttpTest
{
	@Test
	public void injectedHttpUsesPinnedOriginAndDoesNotFollowRedirects() throws Exception
	{
		AtomicInteger hits = new AtomicInteger();
		CompletableFuture<Request> observed = new CompletableFuture<>();
		OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain -> {
			hits.incrementAndGet();
			observed.complete(chain.request());
			return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(307).message("Redirect")
				.header("Location", "https://localhost:9443/untrusted").header("Retry-After", "20")
				.body(ResponseBody.create(MediaType.get("application/json"), "{}")).build();
		}).build();
		try
		{
			DeviceAuthClient api = new DeviceAuthClient(ApiOrigin.forLocalTest(URI.create(Fixture.BASE)), ApiTransport.using(http), Fixture.GSON);
			CompletableFuture<ApiTransport.Reply> result = new CompletableFuture<>();
			api.start(Set.of(Scope.PROGRESS), result::complete);
			ApiTransport.Reply reply = result.get(5, TimeUnit.SECONDS);
			assertEquals(307, reply.status);
			assertEquals("20", reply.retryAfter);
			assertEquals(1, hits.get());
			assertEquals(Fixture.BASE + "/api/oauth/device/code", observed.get(5, TimeUnit.SECONDS).url().toString());
			assertEquals(List.of(DeviceAuthClient.USER_AGENT), observed.get().headers("User-Agent"));
		}
		finally
		{
			http.dispatcher().executorService().shutdownNow();
		}
	}
}
