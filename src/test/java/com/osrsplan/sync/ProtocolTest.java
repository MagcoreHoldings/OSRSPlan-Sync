package com.osrsplan.sync;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ProtocolTest
{
	@Test
	public void baseUrlDefaultsToTheSiteAndHonoursTheProperty()
	{
		assertEquals("https://osrsplan.com", Protocol.baseUrl(null));
		assertEquals("https://osrsplan.com", Protocol.baseUrl("  "));
		assertEquals("http://localhost:8092", Protocol.baseUrl("http://localhost:8092/"));
	}
}
