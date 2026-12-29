package com.osrsplan.sync;

import com.google.gson.JsonObject;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.runelite.api.GameState;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProgressCollectorTest extends Fixture
{
	private static final String BOTH = "ge:write progress:write";
	private static final String PROGRESS = "progress:write";
	private static final long NOW = 1800000000L;
	private int xp = 82, skillReads, questReads;
	private boolean missing;
	private QuestState state = QuestState.NOT_STARTED;

	private final ProgressCollector collector;
	private int flag, mask, taskReads;

	public ProgressCollectorTest()
	{
		this(ProgressMapping.ACTIVE);
	}

	private ProgressCollectorTest(ProgressMapping mapping)
	{
		collector = new ProgressCollector(sync, this, Runnable::run, Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC),
			s -> {
				skillReads++;
				if (missing && s == Skill.SAILING) throw new IllegalStateException();
				return s == Skill.ATTACK ? xp : 0;
			}, q -> { questReads++; return state; }, id -> { taskReads++; return flag; },
			id -> { taskReads++; return id == TaskCrosswalkTest.MASK ? mask : 0; }, mapping);
		sync.attachProgress(collector);
	}

	private void hint()
	{
		collector.onVarbitChanged(-1, TaskCrosswalkTest.MASK);
	}

	@Test public void coalescesFiftyMatchingHintsWithoutUploadingUnchangedData()
	{
		paired(PROGRESS);
		settle();
		ack(1);
		int before = tasks.size();
		for (int id : ProgressMapping.CHANGE_HINT_VARPS) assertTrue(ProgressMapping.ACTIVE.watches(-1, id));
		for (int id : ProgressMapping.CHANGE_HINT_VARBITS) assertTrue(ProgressMapping.ACTIVE.watches(id, -1));
		for (int i = 0; i < 50; i++)
			collector.onVarbitChanged(-1, i % 2 == 0 ? VarPlayerID.CA_TASK_COMPLETED_20 : TaskCrosswalkTest.MASK);
		assertEquals(before + 1, tasks.size());
		advance(1999);
		assertEquals(24, skillReads);
		assertEquals(3, calls.size());
		advance(1);
		assertEquals(48, skillReads);
		assertEquals(440, questReads);
		assertEquals("no facts before anything shows that the character has loaded", 2 * (492 + 655), taskReads);
		assertEquals(before, tasks.size());
		assertEquals(3, calls.size());
		state = QuestState.FINISHED;
		collector.onVarbitChanged(-1, VarPlayerID.CA_TASK_COMPLETED_0);
		advance(2000);
		assertEquals(4, calls.size());
		posted(2, 82);
	}

	@Test public void unrelatedOrUnmappedFlagsNeverScheduleWork()
	{
		paired(PROGRESS);
		settle();
		ack(1);
		int before = tasks.size(), captures = reads;
		xp++;
		collector.onVarbitChanged(VarbitID.CA_POINTS, VarPlayerID.CA_GENERAL);
		collector.onVarbitChanged(VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarPlayerID.ACHIEVEMENT_DIARY_REWARDS);
		collector.onVarbitChanged(VarbitID.ATJUN_EASY_REWARD, -1);
		collector.onVarbitChanged(-1, VarPlayerID.KOUREND_ACHIEVEMENT_DIARY_MULTISTAGE);
		collector.onVarbitChanged(-1, -1);
		assertEquals(before, tasks.size());
		advance(5000);
		assertEquals(captures, reads);
		assertEquals(24, skillReads);
		assertEquals(3, calls.size());
	}

	@Test public void gatesBeforeSchedulingAndAgainBeforeReading()
	{
		hint();
		assertTrue(tasks.isEmpty());
		select(false, true);
		hint();
		assertTrue(tasks.isEmpty());
		paired(PROGRESS);
		int before = tasks.size();
		sync.gameTick();
		sync.gameTick();
		hint();
		assertEquals(before, tasks.size());
		advance(2000);
		assertEquals(0, skillReads);
		sync.gameTick();
		ack(1);
		xp++;
		hint();
		assertEquals(before + 1, tasks.size());
		change(GameState.LOADING, HASH);
		advance(2000);
		hint();
		assertEquals(before, tasks.size());
		change(GameState.LOGGED_IN, HASH);
		advance(2000);
		assertEquals(24, skillReads);
		assertEquals(3, calls.size());
		hint();
		advance(2000);
		posted(2, 83);
	}

	@Test public void invalidationsCancelHintsAndFenceAlreadyQueuedReads()
	{
		List<Consumer<ProgressCollectorTest>> stops = List.of(
			f -> f.change(GameState.LOGIN_SCREEN, HASH), f -> f.change(GameState.HOPPING, HASH),
			f -> f.change(GameState.LOGGED_IN, HASH + 1), f -> f.change(GameState.LOGGED_IN, HASH, WorldType.HARDCORE_MAIN),
			f -> f.select(true, false), f -> f.sync.pause(), f -> f.sync.disconnect(), f -> f.sync.close());
		for (Consumer<ProgressCollectorTest> stop : stops)
		{
			ProgressCollectorTest f = new ProgressCollectorTest();
			f.paired(BOTH);
			f.settle();
			f.ack(1);
			f.xp++;
			f.hint();
			Task late = f.tasks.element();
			assertEquals(f.time + 2000, late.at);
			stop.accept(f);
			assertFalse(f.tasks.contains(late));
			int count = f.calls.size();
			late.run.run();
			f.hint();
			f.advance(3000);
			assertEquals(24, f.skillReads);
			assertEquals(count, f.calls.size());
		}
	}

	@Test public void oldHintCannotConsumeResumedSessionsTimer()
	{
		paired(PROGRESS);
		settle();
		ack(1);
		hint();
		Task stale = tasks.element();
		sync.pause();
		sync.resume();
		settle();
		ack(2);
		hint();
		xp++;
		stale.run.run();
		assertEquals(48, skillReads);
		advance(2000);
		posted(3, 83);
	}

	@Test public void individualFlagChangePostsOnceAndLatestPendingStateWins()
	{
		ProgressCollectorTest f = new ProgressCollectorTest(TaskCrosswalkTest.sampleMapping());
		f.state = QuestState.FINISHED;
		f.paired(PROGRESS);
		f.settle();
		f.ack(1);
		assertFalse(f.complete("combat"));
		f.flag = 1;
		f.collector.onVarbitChanged(TaskCrosswalkTest.FLAG, -1);
		f.flag = 0;
		f.advance(2000);
		assertEquals(3, f.calls.size());
		f.flag = 1;
		f.collector.onVarbitChanged(TaskCrosswalkTest.FLAG, -1);
		f.advance(1999);
		assertEquals(3, f.calls.size());
		f.advance(1);
		assertEquals(4, f.calls.size());
		f.posted(2, 82);
		assertTrue(f.complete("combat"));
		f.mask = 1;
		f.hint();
		f.advance(2000);
		assertEquals(2, f.collector.pendingCount());
		f.mask = 0;
		f.hint();
		f.advance(2000);
		assertEquals(1, f.collector.pendingCount());
		f.mask = 1;
		f.hint();
		f.advance(2000);
		assertEquals(4, f.calls.size());
		f.ack(2);
		f.posted(3, 82);
		assertTrue(f.complete("diaries"));
		f.last().respond(422, "");
		f.hint();
		f.advance(2000);
		assertEquals(5, f.calls.size());
	}

	private boolean complete(String section)
	{
		return GSON.fromJson(last().body, JsonObject.class).getAsJsonObject(section)
			.getAsJsonArray("entries").get(0).getAsJsonObject().get("complete").getAsBoolean();
	}

	private void settle()
	{
		for (int i = 0; i < 3; i++) sync.gameTick();
	}

	private void sample(int value)
	{
		xp = value;
		advance(60_000);
		sync.gameTick();
	}

	private void posted(int sequence, int value)
	{
		assertEquals("/api/progress/sync", last().request.url().encodedPath());
		JsonObject json = GSON.fromJson(last().body, JsonObject.class);
		assertEquals("\"" + sequence + "\"", json.get("sequence").toString());
		assertEquals(NOW, json.get("observedAt").getAsLong());
		assertEquals(value, json.getAsJsonArray("skills").get(0).getAsJsonObject().get("xp").getAsInt());
	}

	private void ack(int sequence)
	{
		last().respond(200, "{\"receivedAt\":" + NOW + ",\"sequence\":\"" + sequence + "\",\"turn\":\"3\"}");
	}

	@Test public void consentAndApprovalPrecedeEveryRead()
	{
		settle();
		select(false, true);
		settle();
		assertTrue(calls.isEmpty());
		start();
		settle();
		advance(5000);
		last().respond(200, token("A", "R", "ge:write"));
		settle();
		assertEquals(2, calls.size());
		assertEquals(0, skillReads + questReads);
	}

	@Test public void settledLoginAndChangedCurrentValuesOnly()
	{
		paired(PROGRESS);
		sync.contextChanged();
		sync.gameTick();
		sync.gameTick();
		assertEquals(0, skillReads + questReads);
		assertEquals(2, calls.size());
		sync.gameTick();
		posted(1, 82);
		assertEquals(24, skillReads);
		assertEquals(220, questReads);
		assertEquals(1, sync.view().pendingProgress);
		ack(1);
		assertEquals(NOW, sync.view().lastProgress);
		assertEquals(0, sync.view().pendingProgress);
		sample(82);
		assertEquals(3, calls.size());
		xp = 83;
		advance(59_999);
		settle();
		assertEquals(48, skillReads);
		assertEquals(3, calls.size());
		advance(1);
		sync.gameTick();
		posted(2, 83);
		ack(2);
		sample(84);
		posted(3, 84);
		ack(3);
		state = QuestState.FINISHED;
		sample(84);
		posted(4, 84);
		ack(4);
		sample(84);
		assertEquals(6, calls.size());
	}

	@Test public void valuesNotYetLoadedAreNotSentAsNothingDone()
	{
		paired(PROGRESS);
		settle();
		posted(1, 82);
		assertEquals("unknown", coverage("diaries"));
		assertEquals("unknown", coverage("combat"));
		ack(1);
		state = QuestState.FINISHED;
		mask = 1;
		hint();
		advance(2000);
		posted(2, 82);
		assertEquals("complete", coverage("diaries"));
		assertEquals("complete", coverage("combat"));
	}

	private String coverage(String section)
	{
		return GSON.fromJson(last().body, JsonObject.class).getAsJsonObject(section).get("coverage").getAsString();
	}

	@Test public void allZeroNeverUploads()
	{
		paired(PROGRESS);
		xp = 0;
		settle();
		assertEquals(24, skillReads);
		assertEquals(2, calls.size());
		assertEquals(0, questReads);
		xp = 1;
		advance(5000);
		sync.gameTick();
		posted(1, 1);
	}

	@Test public void invalidOrMissingSkillInvalidatesWholeSample()
	{
		paired(PROGRESS);
		xp = -1;
		settle();
		sample(200_000_001);
		missing = true;
		sample(1);
		assertEquals(0, questReads);
		assertEquals(2, calls.size());
		missing = false;
		sample(200_000_000);
		posted(1, 200_000_000);
	}

	@Test public void loadingPreservesSettlementAndDefersRetry()
	{
		paired(PROGRESS);
		settle();
		CharacterBindingGuard stable = local;
		Pending upload = last();
		local = new CharacterBindingGuard(GameState.LOADING, HASH, Set.of());
		sync.contextChanged();
		assertFalse(upload.cancelled);
		upload.respond(503, "");
		sample(91);
		assertEquals(3, calls.size());
		assertEquals(24, skillReads);
		local = stable;
		sync.gameTick();
		assertEquals(48, skillReads);
		assertEquals(4, calls.size());
		assertEquals(upload.body, last().body);
		ack(1);
		posted(2, 91);
	}

	@Test public void invalidationDropsPendingRetryAndLateCallback()
	{
		List<Consumer<ProgressCollectorTest>> stops = List.of(
			f -> f.change(GameState.LOGIN_SCREEN, HASH), f -> f.change(GameState.HOPPING, HASH),
			f -> f.change(GameState.LOGGED_IN, HASH + 1), f -> f.change(GameState.LOGGED_IN, -1),
			f -> f.change(GameState.LOGGED_IN, HASH, WorldType.HARDCORE_MAIN),
			f -> f.change(GameState.LOGGED_IN, HASH, WorldType.SEASONAL),
			f -> f.select(true, false), f -> f.sync.pause(), f -> f.sync.disconnect(), f -> f.sync.close());
		for (Consumer<ProgressCollectorTest> stop : stops)
		{
			for (boolean retry : List.of(true, false))
			{
				ProgressCollectorTest f = new ProgressCollectorTest();
				f.paired(BOTH);
				f.settle();
				Pending upload = f.last();
				f.sample(93);
				assertEquals(2, f.sync.view().pendingProgress);
				if (retry) upload.respond(503, "");
				Task task = f.tasks.element();
				if (retry) assertEquals(f.time + 5000, task.at);
				stop.accept(f);
				if (retry) assertFalse(f.tasks.contains(task));
				else assertTrue(upload.cancelled);
				assertEquals(0, f.sync.view().pendingProgress);
				int count = f.calls.size();
				if (retry) task.run.run();
				upload.respond(503, "");
				f.advance(120_000);
				f.settle();
				assertEquals(count, f.calls.size());
				assertEquals(48, f.skillReads);
			}
		}
	}

	private void change(GameState game, long hash, WorldType... types)
	{
		local = new CharacterBindingGuard(game, hash, Set.of(types));
		sync.contextChanged();
	}

	@Test public void retryAfterAndCoalescingRespectTheOutstandingSequence()
	{
		paired(PROGRESS);
		settle();
		String first = last().body;
		last().callback.accept(new Reply(429, "", "130"));
		sample(90);
		sample(100);
		advance(9999);
		assertEquals(3, calls.size());
		advance(1);
		assertEquals(4, calls.size());
		assertEquals(first, last().body);
		last().respond(0, "");
		advance(9999);
		assertEquals(4, calls.size());
		advance(1);
		assertEquals(first, last().body);
		last().respond(503, "");
		advance(20_000);
		assertEquals(6, calls.size());
		assertEquals(first, last().body);
		ack(1);
		assertEquals(7, calls.size());
		posted(2, 100);
		ack(2);
		sample(100);
		assertEquals(7, calls.size());
	}

	@Test public void aReversionSupersedesTheUnsentSlot()
	{
		paired(PROGRESS);
		settle();
		ack(1);
		sample(100);
		sample(101);
		sample(82);
		ack(2);
		posted(3, 82);
		sample(91);
		sample(82);
		ack(3);
		assertEquals(5, calls.size());
	}

	@Test public void retryBudgetStopsIncludingOnUnconfirmedSuccess()
	{
		paired(PROGRESS);
		settle();
		ack(9);
		for (int delay : List.of(5, 10, 20, 40))
		{
			advance(delay * 1000L);
			posted(1, 82);
			last().respond(503, "");
		}
		assertEquals(0, sync.view().lastProgress);
		assertEquals(0, sync.view().pendingProgress);
		sample(82);
		assertEquals(7, calls.size());
		sample(83);
		posted(1, 83);
		last().respond(409, "{\"ok\":false,\"error\":\"sequence_conflict\"}");
		assertEquals(8, calls.size());
		sample(84);
		posted(2, 84);
	}

	@Test public void permanentRejectionDropsBothSlotsWithoutConsumingSequence()
	{
		for (int status : List.of(400, 422, 401, 403))
		{
			ProgressCollectorTest f = new ProgressCollectorTest();
			f.paired(PROGRESS);
			f.settle();
			f.sample(92);
			f.last().respond(status, "");
			if (status == 401 || status == 403)
			{
				assertEquals("/api/oauth/token", f.last().request.url().encodedPath());
				f.last().respond(200, f.renewed("B", PROGRESS));
				f.posted(1, 82);
				f.last().respond(status, "");
				assertEquals("a refused upload does not end the link", PairingCoordinator.Status.CONNECTED, f.sync.view().status);
			}
			assertEquals(0, f.sync.view().pendingProgress);
			int count = f.calls.size();
			f.advance(10_000);
			assertEquals(count, f.calls.size());
			if (status == 400 || status == 422)
			{
				f.sample(82);
				assertEquals(count, f.calls.size());
				f.sample(93);
				f.posted(1, 93);
			}
		}
	}

	@Test public void resumeAndRotationPreserveGrantButReconnectStartsOver()
	{
		paired(BOTH);
		settle();
		ack(1);
		sync.pause();
		sync.resume();
		sync.gameTick();
		assertEquals(3, calls.size());
		settle();
		posted(2, 82);
		ack(2);
		select(false, true);
		last().respond(200, renewed("B", PROGRESS));
		sample(83);
		posted(3, 83);
		sync.disconnect();
		last().respond(200, "");
		paired(PROGRESS);
		settle();
		posted(1, 83);
	}

	private String turn() { return GSON.fromJson(last().body, JsonObject.class).get("turn").getAsString(); }

	@Test public void aNewStartAsksWhoseTurnItIs()
	{
		paired(PROGRESS);
		settle();
		posted(1, 82);
		assertEquals("0", turn());
		xp = 83;
		last().respond(409, GeCollectorTest.turn("7", "31"));
		sync.gameTick();
		posted(31, 83);
		assertEquals("7", turn());
		ack(31);
		sample(84);
		posted(32, 84);
		assertEquals("3", turn());
	}

	@Test public void whileAnotherComputerSendsThisOneIsSilentUntilItsNextLogin()
	{
		paired(PROGRESS);
		settle();
		ack(1);
		sample(83);
		last().respond(409, GeCollectorTest.turn("4", "2"));
		assertTrue(sync.view().elsewhere);
		int count = calls.size();
		sample(84);
		hint();
		advance(10_000);
		assertEquals(count, calls.size());
		CharacterBindingGuard character = local;
		change(GameState.LOGIN_SCREEN, HASH);
		local = character;
		settle();
		settle();
		posted(2, 84);
		// The other one replaced the snapshot, and the count began again with it.
		last().respond(409, GeCollectorTest.turn("4", "1"));
		sync.gameTick();
		posted(1, 84);
		assertEquals("4", turn());
		ack(1);
		assertFalse(sync.view().elsewhere);
		assertEquals(PairingCoordinator.Status.CONNECTED, sync.view().status);
	}

	@Test public void endlessTurnsStop()
	{
		paired(PROGRESS);
		settle();
		for (int i = 0; i < 20; i++)
		{
			if (last().body.contains("skills")) last().respond(409, GeCollectorTest.turn("" + (i + 1), "1"));
			sync.gameTick();
		}
		assertEquals(2 + 1 + GeCollector.TURNS, calls.size());
		assertTrue(sync.view().elsewhere);
	}
}
