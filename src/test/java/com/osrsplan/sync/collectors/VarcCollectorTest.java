package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.Harness;
import java.util.Collections;
import java.util.List;
import net.runelite.api.events.VarClientIntChanged;
import net.runelite.api.events.VarClientStrChanged;
import org.junit.Before;
import org.junit.Test;

public class VarcCollectorTest
{
	private final Harness h = new Harness().with(VarcCollector::new);
	private VarcCollector varc;

	@Before
	public void setUp()
	{
		varc = h.get(VarcCollector.class);
		h.login();
	}

	@Test
	public void listedIntVarsAreReadAndSentOncePerTickInOrder()
	{
		h.manifest("{\"version\":1,\"varcInts\":[171,1112]}");
		h.game.varcInts.put(171, 3);
		h.game.varcInts.put(1112, 9);
		varc.onVarClientIntChanged(new VarClientIntChanged(1112));
		varc.onVarClientIntChanged(new VarClientIntChanged(171));
		varc.onVarClientIntChanged(new VarClientIntChanged(5));
		h.tick();
		List<JsonObject> sent = h.events("varc");
		assertEquals(1, sent.size());
		JsonObject e = Harness.wire(sent.get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "int"), Harness.fields(e));
		assertEquals("[[1112,9],[171,3]]", e.get("int").toString());
	}

	@Test
	public void theReadableStringVarsAreNone()
	{
		assertEquals("a string var joins only with a reason next to it and here", Collections.emptySet(),
			VarcCollector.READABLE_STRINGS);
	}

	@Test
	public void aStringVarIsNeverReadEvenWhenTheManifestNamesIt()
	{
		h.manifest("{\"version\":1,\"varcStrs\":[335,336,355,356,359,362,0,1]}");
		for (int id : new int[]{335, 336, 355, 356, 359, 362, 0, 1})
		{
			h.game.varcStrs.put(id, "Zezima");
			varc.onVarClientStrChanged(new VarClientStrChanged(id));
		}
		h.tick();
		assertTrue(h.game.varcStrReads.isEmpty());
		assertTrue(h.events("varc").isEmpty());
	}

	@Test
	public void withNoManifestNothingIsRead()
	{
		varc.onVarClientIntChanged(new VarClientIntChanged(171));
		h.tick();
		assertTrue(h.events("varc").isEmpty());
	}

	@Test
	public void aNewManifestVersionTakesEffect()
	{
		h.manifest("{\"version\":1,\"varcInts\":[171]}");
		h.manifest("{\"version\":2,\"varcInts\":[172]}");
		varc.onVarClientIntChanged(new VarClientIntChanged(171));
		varc.onVarClientIntChanged(new VarClientIntChanged(172));
		h.tick();
		assertEquals("[[172,0]]", h.events("varc").get(0).get("int").toString());
	}
}
