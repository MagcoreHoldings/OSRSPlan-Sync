package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.ActorRef;
import com.osrsplan.sync.collect.Harness;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AnimCollectorTest
{
	private final Harness h = new Harness().with(AnimCollector::new).login();
	private final AnimCollector anim = h.get(AnimCollector.class);

	@Test
	public void onlyTheLocalPlayersAnimationsAreSentIncludingTheirEnd()
	{
		anim.changed(ActorRef.self(829));
		anim.changed(ActorRef.npc(3029, 12, ActorRef.TOP_LEVEL, "Goblin", 2, 6184));
		anim.changed(ActorRef.player());
		anim.changed(null);
		anim.changed(ActorRef.self(-1));

		List<String> ids = new ArrayList<>();
		for (JsonObject e : h.events("anim"))
		{
			JsonObject w = Harness.wire(e);
			assertEquals(Harness.sorted("k", "t", "tk", "id"), Harness.fields(w));
			ids.add(w.get("id").getAsString());
		}
		assertEquals(Harness.list("829", "-1"), ids);
	}
}
