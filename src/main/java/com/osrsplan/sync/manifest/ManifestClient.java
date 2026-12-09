package com.osrsplan.sync.manifest;

import com.google.gson.Gson;
import com.osrsplan.sync.net.HttpResult;
import com.osrsplan.sync.net.HttpTransport;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;

/**
 * Fetches the manifest and holds the last good one. Collectors read it through
 * {@link #current()}; until a manifest arrives that is {@link Manifest#EMPTY} (version 0).
 */
@Slf4j
public class ManifestClient
{
	private final HttpTransport transport;
	private final Gson gson;
	private final String url;
	private final AtomicBoolean fetching = new AtomicBoolean();
	private volatile Manifest current = Manifest.EMPTY;

	public ManifestClient(HttpTransport transport, Gson gson, String url)
	{
		this.transport = transport;
		this.gson = gson;
		this.url = url;
	}

	public Manifest current()
	{
		return current;
	}

	public int version()
	{
		return current.getVersion();
	}

	/**
	 * Starts a fetch unless one is already running. A failed or malformed fetch keeps the
	 * manifest held now.
	 */
	public void fetch()
	{
		if (!fetching.compareAndSet(false, true))
		{
			return;
		}
		try
		{
			transport.get(url, this::onResult);
		}
		catch (RuntimeException e)
		{
			fetching.set(false);
			log.debug("Manifest fetch could not start", e);
		}
	}

	private void onResult(HttpResult result)
	{
		try
		{
			if (result.getCode() != 200 || result.getBody() == null)
			{
				log.debug("Manifest fetch returned {}", result.getCode());
				return;
			}
			Manifest m = Manifest.parse(gson, result.getBody(), current);
			if (m == null)
			{
				log.debug("Manifest was malformed; keeping version {}", current.getVersion());
				return;
			}
			current = m;
		}
		finally
		{
			fetching.set(false);
		}
	}
}
