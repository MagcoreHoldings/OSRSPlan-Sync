package com.osrsplan.sync;

import java.util.Map;
import java.util.Set;

final class TokenSession
{
	final String accessToken;
	final String refreshToken;
	final long accessExpiresAt;
	final Set<Scope> effectiveScope;
	final String market;

	TokenSession(Map<String, String> fields, long now, Set<Scope> maximum, String market)
	{
		accessToken = DeviceAuthClient.secret(fields, "access_token");
		refreshToken = DeviceAuthClient.secret(fields, "refresh_token");
		effectiveScope = Scope.parse(fields.get("scope"));
		if (fields.size() != 7 || !"Bearer".equals(fields.get("token_type")) || !"900".equals(fields.get("expires_in"))
			|| !DeviceAuthClient.CONSENT.equals(fields.get("consent_version")) || !market.equals(fields.get("market"))
			|| accessToken.equals(refreshToken) || !maximum.containsAll(effectiveScope))
		{
			throw new IllegalArgumentException();
		}
		this.market = market;
		accessExpiresAt = now + 900_000;
	}

	@Override
	public String toString()
	{
		return "TokenSession[redacted]";
	}
}
