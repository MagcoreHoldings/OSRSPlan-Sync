package com.osrsplan.sync;

import java.util.EnumSet;
import java.util.Set;

public enum Scope
{
	GE("ge:write", "/api/ge/sync"),
	PROGRESS("progress:write", "/api/progress/sync");

	final String permission;
	final String path;

	Scope(String permission, String path)
	{
		this.permission = permission;
		this.path = path;
	}

	static Set<Scope> selected(OsrsplanSyncConfig config)
	{
		EnumSet<Scope> scopes = EnumSet.noneOf(Scope.class);
		if (config.enableGeSync())
		{
			scopes.add(GE);
		}
		if (config.enableProgressSync())
		{
			scopes.add(PROGRESS);
		}
		return Set.copyOf(scopes);
	}

	static String encode(Set<Scope> scopes)
	{
		if (scopes.isEmpty())
		{
			throw new IllegalArgumentException();
		}
		return scopes.size() == 2 ? GE.permission + " " + PROGRESS.permission : scopes.iterator().next().permission;
	}

	static Set<Scope> parse(String text)
	{
		if (GE.permission.equals(text))
		{
			return Set.of(GE);
		}
		if (PROGRESS.permission.equals(text))
		{
			return Set.of(PROGRESS);
		}
		if ((GE.permission + " " + PROGRESS.permission).equals(text))
		{
			return Set.of(GE, PROGRESS);
		}
		throw new IllegalArgumentException();
	}
}
