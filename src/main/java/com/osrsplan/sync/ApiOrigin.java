package com.osrsplan.sync;

import java.net.URI;

final class ApiOrigin
{
	static final ApiOrigin PRODUCTION = new ApiOrigin("https://osrsplan.com");
	final String base;

	private ApiOrigin(String base)
	{
		this.base = base;
	}

	static ApiOrigin forLocalTest(URI uri)
	{
		int port = uri.getPort();
		String host = uri.getHost();
		if (port < 1 || port > 65535 || !("localhost".equals(host) || "127.0.0.1".equals(host))
			|| !uri.toString().equals("https://" + host + ":" + port))
		{
			throw new IllegalArgumentException();
		}
		return new ApiOrigin(uri.toString());
	}

	String verify(String code, String manual, String complete)
	{
		if (!code.matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}")
			|| !manual.equals(base + "/connect")
			|| !complete.equals(base + "/connect/runelite#" + code))
		{
			throw new IllegalArgumentException();
		}
		return complete;
	}
}
