package com.osrsplan.sync.batch;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Who and where the events of a batch belong to: account, profile, name, world and world types.
 */
@Getter
@EqualsAndHashCode
public final class Identity
{
	/** {@code client.getAccountHash()} as a decimal string; never "-1". */
	private final String account;
	private final String profile;
	/** The local player's name, or null until it is known. */
	private final String name;
	private final int world;
	private final List<String> worldTypes;

	public Identity(String account, String profile, String name, int world, List<String> worldTypes)
	{
		this.account = Objects.requireNonNull(account);
		this.profile = Objects.requireNonNull(profile);
		this.name = name;
		this.world = world;
		this.worldTypes = worldTypes == null ? Collections.emptyList() : Collections.unmodifiableList(worldTypes);
	}

	/**
	 * True when both belong in the same batch: same account, profile and world. A batch never
	 * mixes accounts or profiles, and its world is the world its events happened on.
	 */
	public boolean sameBatchAs(Identity other)
	{
		return other != null && account.equals(other.account) && profile.equals(other.profile)
			&& world == other.world;
	}

	/** This identity, keeping a known name when this one has none. */
	Identity withNameFrom(Identity previous)
	{
		if (name != null || previous == null || previous.name == null)
		{
			return this;
		}
		return new Identity(account, profile, previous.name, world, worldTypes);
	}
}
