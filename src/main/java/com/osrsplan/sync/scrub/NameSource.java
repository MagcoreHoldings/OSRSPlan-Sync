package com.osrsplan.sync.scrub;

import java.util.List;
import net.runelite.api.Nameable;

/** The client's lists of other players, as {@link KnownNames} reads them. Client thread only. */
public interface NameSource
{
	/** Names of the players in the scene, including sub-world views. */
	List<String> scenePlayerNames();

	/** Friends and friends chat members. */
	List<Nameable> friendsAndChat();

	/** The ignore list. */
	List<Nameable> ignored();

	/** Members of the clan, the guest clan and the group, online or not. */
	List<String> clanMemberNames();
}
