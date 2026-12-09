package com.osrsplan.sync.collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.osrsplan.sync.collect.AdventureLogGuard;
import com.osrsplan.sync.collect.CollectionPage;
import com.osrsplan.sync.collect.Harness;
import java.util.Arrays;
import java.util.List;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.WidgetLoaded;
import org.junit.Before;
import org.junit.Test;

public class ClogCollectorTest
{
	private final Harness h = new Harness().with(AdventureLogGuard::new);
	private AdventureLogGuard guard;
	private ClogCollector clog;

	@Before
	public void setUp()
	{
		guard = h.get(AdventureLogGuard.class);
		clog = new ClogCollector(h.ctx, guard);
		h.login();
		h.game.collectionLog = new CollectionPage("Vorkath", Arrays.asList(new int[]{11286, 1}, new int[]{22006, 2}));
	}

	private void load(int group)
	{
		WidgetLoaded e = new WidgetLoaded();
		e.setGroupId(group);
		guard.onWidgetLoaded(e);
		clog.onWidgetLoaded(e);
	}

	private void drawn()
	{
		clog.onScriptPostFired(new ScriptPostFired(2731));
	}

	@Test
	public void ourOwnLogIsReadWhenThePageIsDrawn()
	{
		load(621);
		drawn();
		List<JsonObject> sent = h.events("clog");
		assertEquals(1, sent.size());
		JsonObject e = Harness.wire(sent.get(0));
		assertEquals(Harness.sorted("k", "t", "tk", "obtained", "page"), Harness.fields(e));
		assertEquals("[[11286,1],[22006,2]]", e.get("obtained").toString());
		assertEquals("Vorkath", e.get("page").getAsString());
	}

	@Test
	public void otherScriptsReadNothing()
	{
		clog.onScriptPostFired(new ScriptPostFired(2730));
		assertEquals(0, h.game.collectionLogReads);
	}

	@Test
	public void anotherPlayersLogIsNeverRead()
	{
		h.game.adventureLogIsOwn = false;
		load(947);
		h.tick();
		load(621);
		drawn();
		assertEquals(0, h.game.collectionLogReads);
		assertTrue(h.events("clog").isEmpty());
	}

	@Test
	public void theLogIsNotReadInTheTickTheAdventureLogOpens()
	{
		h.game.adventureLogIsOwn = true;
		load(187);
		drawn();
		assertEquals(0, h.game.collectionLogReads);
		h.tick();
		drawn();
		assertEquals(1, h.game.collectionLogReads);
	}

	@Test
	public void leavingTheHouseClearsTheMark()
	{
		h.game.adventureLogIsOwn = false;
		load(947);
		h.tick();
		GameStateChanged loading = new GameStateChanged();
		loading.setGameState(GameState.LOADING);
		guard.onGameStateChanged(loading);
		load(621);
		drawn();
		assertEquals(1, h.events("clog").size());
	}

	@Test
	public void anOtherMenuKeepsWhateverWasKnownBefore()
	{
		h.game.adventureLogIsOwn = false;
		load(947);
		h.tick();
		h.game.adventureLogIsOwn = null;
		load(187);
		h.tick();
		drawn();
		assertEquals("still another player's house", 0, h.game.collectionLogReads);

		GameStateChanged loading = new GameStateChanged();
		loading.setGameState(GameState.LOADING);
		guard.onGameStateChanged(loading);
		load(187);
		h.tick();
		drawn();
		assertEquals("a menu that is not an adventure log", 1, h.game.collectionLogReads);
	}

	@Test
	public void aPageDrawnAgainUnchangedIsSentOnce()
	{
		load(621);
		drawn();
		drawn();
		h.game.collectionLog = new CollectionPage("Zulrah", Arrays.asList(new int[]{12921, 1}));
		drawn();
		load(621);
		drawn();
		assertEquals(3, h.events("clog").size());
	}
}
