package com.osrsplan.sync.net;

import static org.junit.Assert.assertEquals;

import okhttp3.Request;
import okio.Buffer;
import org.junit.Test;

public class OkHttpTransportTest
{
	@Test
	public void submitRequestCarriesTheProtocolHeaders() throws Exception
	{
		byte[] body = {0x1f, (byte) 0x8b, 1, 2, 3};
		Request r = OkHttpTransport.submitRequest("https://osrsplan.com/api/plugin/submit", body);

		assertEquals("POST", r.method());
		assertEquals("https://osrsplan.com/api/plugin/submit", r.url().toString());
		assertEquals("application/json", r.header("Content-Type"));
		assertEquals("gzip", r.header("Content-Encoding"));
		assertEquals("OSRSPlanSync/1.0.0", r.header("User-Agent"));
		assertEquals("application/json", r.body().contentType().toString());

		Buffer sent = new Buffer();
		r.body().writeTo(sent);
		assertEquals(okio.ByteString.of(body), sent.readByteString());
	}

	@Test
	public void manifestRequestIsAGetWithTheUserAgent()
	{
		Request r = OkHttpTransport.getRequest("https://osrsplan.com/api/plugin/manifest.json");
		assertEquals("GET", r.method());
		assertEquals("OSRSPlanSync/1.0.0", r.header("User-Agent"));
	}
}
