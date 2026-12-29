package com.osrsplan.sync;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.runelite.api.events.GrandExchangeOfferChanged;
import static com.osrsplan.sync.ApiTransport.Reply;
import static com.osrsplan.sync.ApiTransport.Ticket;
import static com.osrsplan.sync.SyncQueueGuard.Reason;

final class PairingCoordinator implements SyncTransport
{
	enum Status
	{
		IDLE("Not connected"), STARTING("Requesting a code"), WAITING("Waiting for browser approval"),
		LINKED("Linked, connecting"), CONNECTED("Connected"), PAUSED("Paused"), AWAY("Waiting for you to log in"),
		DISCONNECTED("Disconnected");
		final String label;
		Status(String label)
		{
			this.label = label;
		}
	}

	static final class View
	{
		final Status status;
		final Set<Scope> enabled, approved;
		final String note, code, uri, market;
		final long seconds, lastProgress;
		/** Seconds of the clock, or 0 for now. */
		final long nextProgress, askAgainAt;
		final boolean canSync, upToDate, progressFailed;
		final int pendingProgress;
		final boolean resumeAllowed;
		final long lastGeAt;
		final int pendingGe;
		final boolean reconcileNeeded, geHeld, retryGe, geStopped, geBlocked, elsewhere;
		/** The character in the game is linked. At the login screen: some character is linked on this computer. */
		final boolean linked;
		final boolean loginScreen, counted;

		private View(PairingCoordinator c)
		{
			status = c.status;
			enabled = c.enabled;
			approved = c.saved != null && c.session == null ? c.enabled : c.allowed;
			note = c.note;
			seconds = c.device == null ? 0 : Math.max(0, (c.deadline - c.timer.now() + 999) / 1000);
			code = seconds > 0 ? c.userCode : null;
			uri = seconds > 0 ? c.complete : null;
			market = c.saved == null ? null : c.binding.market;
			resumeAllowed = c.status == Status.PAUSED && c.paused;
			lastProgress = c.progress == null ? 0 : c.progress.receivedAt();
			pendingProgress = c.progress == null ? 0 : c.progress.pendingCount();
			nextProgress = c.progress == null ? 0 : c.progress.nextAt();
			askAgainAt = c.progress == null ? 0 : c.progress.askAgainAt();
			canSync = c.sendsProgress() && c.progress.canAsk();
			upToDate = c.progress != null && c.progress.upToDate();
			progressFailed = c.progress != null && c.progress.failed();
			lastGeAt = c.ge == null ? 0 : c.ge.receivedAt();
			pendingGe = c.ge == null ? 0 : c.ge.pendingCount();
			reconcileNeeded = c.ge != null && c.ge.needsReview();
			geHeld = c.ge != null && c.ge.held();
			retryGe = c.ge != null && c.ge.retryAvailable();
			geStopped = c.ge != null && c.ge.stopped();
			geBlocked = c.geBlocked;
			elsewhere = (c.ge != null && c.ge.elsewhere()) || (c.progress != null && c.progress.elsewhere());
			loginScreen = !c.inGame;
			counted = c.counted;
			linked = c.saved != null || (!c.inGame && c.anySaved);
		}
	}

	private static final String UNCONFIRMED = "Removed from this computer, but OSRSPlan did not confirm it. Remove this computer there too, under Connections.";
	private static final String NOT_WRITTEN = "The link cannot be saved on this computer. Trying again.";
	private static final String NOT_REACHED = "OSRSPlan cannot be reached. Trying again.";
	private static final String REMOVING = "Removing the link…";
	private static final String NOT_REMOVED = "The saved link cannot be removed from this computer. Remove this computer on OSRSPlan, under Connections.";
	private static final Set<Scope> EVERY = Set.of(Scope.values());
	private static final SecureRandom RANDOM = new SecureRandom();
	private final DeviceAuthClient api;
	private final BrowserOpener browser;
	private final SyncTimer timer;
	private final Consumer<Runnable> clientThread;
	private final Supplier<CharacterBindingGuard> context;
	private final LinkStore store;
	private final Executor disk;
	private final List<SyncQueueGuard> queues = new ArrayList<>();
	private final List<Upload> uploads = new ArrayList<>();
	private final AtomicLong generation = new AtomicLong();
	private Status status = Status.IDLE;
	private String note = "";
	private Set<Scope> enabled = Set.of(), allowed = Set.of();
	private CharacterBindingGuard binding;
	private boolean closed;
	private String device, userCode, complete;
	private long deadline;
	private int interval, waitSeconds;
	private Ticket pairing, refreshing;
	private Runnable cancelDeadline, cancelPoll, cancelRefresh;
	// The link of the character in the binding: the name of its file, the keys in use and the keys known to be on the disk.
	private String file;
	private LinkStore.Link saved, written;
	private boolean paused, renewing, unscoped, counted, anySaved, inGame, looking;
	private long looks, lookAgainAt, renewAt;
	private int failures;
	private CharacterBindingGuard unlinked;
	private TokenSession session;
	// What the link still allows. The player takes from it, another RuneLite profile only hides it.
	private Set<Scope> granted = EVERY;
	private SyncSessionState state;
	private ProgressCollector progress;
	private GeCollector ge;
	private boolean geBlocked, loading;

	PairingCoordinator(DeviceAuthClient api, BrowserOpener browser, SyncTimer timer,
		Consumer<Runnable> clientThread, Supplier<CharacterBindingGuard> context, LinkStore store, Executor disk)
	{
		this.api = api;
		this.browser = browser;
		this.timer = timer;
		this.clientThread = clientThread;
		this.context = context;
		this.store = store;
		this.disk = disk;
	}

	/** Looks for links from before. Until one is found nothing asks which character is in the game. */
	void start()
	{
		disk.execute(this::count);
	}

	/** Disk thread. */
	private void count()
	{
		boolean any;
		try
		{
			any = !store.names().isEmpty();
		}
		catch (IOException unreadable)
		{
			any = false;
		}
		synchronized (this)
		{
			anySaved = any;
			counted = true;
		}
	}

	synchronized View view()
	{
		return new View(this);
	}

	@Override
	public synchronized void register(SyncQueueGuard queue)
	{
		queues.add(queue);
	}

	synchronized void attachProgress(ProgressCollector collector)
	{
		progress = collector;
		register(collector);
	}

	synchronized void attachGe(GeCollector collector)
	{
		ge = collector;
		register(collector);
	}

	synchronized void offerChanged(GrandExchangeOfferChanged event)
	{
		if (ge != null)
		{
			ge.changed(event);
		}
	}

	synchronized void retryGe()
	{
		if (ge != null && state != null && ge.retryAvailable())
		{
			onClient(generation.get(), () -> {
				if (ge != null && !geBlocked)
				{
					ge.retry();
				}
			});
		}
	}

	private boolean sendsProgress()
	{
		return progress != null && state != null && allowed.contains(Scope.PROGRESS);
	}

	/** The player asked for an upload of the present progress. */
	synchronized void syncProgress()
	{
		if (sendsProgress())
		{
			progress.ask();
		}
	}

	synchronized void gameTick()
	{
		contextChanged();
		if (progress != null)
		{
			progress.tick();
		}
		if (ge != null)
		{
			ge.tick();
		}
	}

	/** A choice of the player also takes the permission from the link. Another RuneLite profile only stops or starts it here. */
	synchronized void configure(OsrsplanSyncConfig config, boolean player)
	{
		Set<Scope> next = Scope.selected(config), before = enabled;
		if (closed || next.equals(enabled))
		{
			return;
		}
		enabled = next;
		if (saved == null)
		{
			if (binding != null || status == Status.STARTING)
			{
				disconnect();
			}
			return;
		}
		if (player)
		{
			granted = granted.stream().filter(scope -> next.contains(scope) || !before.contains(scope)).collect(Collectors.toUnmodifiableSet());
			if (next.isEmpty() || granted.isEmpty())
			{
				disconnect();
				return;
			}
		}
		allow();
		if (status == Status.AWAY)
		{
			return;
		}
		if (state == null)
		{
			proceed();
		}
		else if (session != null && !granted.equals(session.effectiveScope))
		{
			requestRefresh();
		}
	}

	/** Brings what is sent in line with the link and the settings. */
	private void allow()
	{
		if (session == null)
		{
			return;
		}
		Set<Scope> keep = granted.stream().filter(enabled::contains).collect(Collectors.toUnmodifiableSet());
		if (keep.equals(allowed))
		{
			return;
		}
		allowed = keep;
		cancelUploads(keep);
		queues.forEach(q -> q.onScopeNarrowed(keep));
		if (state == null)
		{
			return;
		}
		if (keep.isEmpty())
		{
			suspend(Reason.PAUSE);
		}
		else
		{
			state = new SyncSessionState(session.market, allowed, state.epoch, file);
		}
	}

	synchronized void connect()
	{
		if (closed || enabled.isEmpty() || binding != null || status == Status.STARTING)
		{
			return;
		}
		long id = generation.incrementAndGet();
		status = Status.STARTING;
		note = "";
		Set<Scope> requested = enabled;
		clientThread.accept(() -> begin(id, requested));
	}

	private synchronized void begin(long id, Set<Scope> requested)
	{
		if (!current(id) || !requested.equals(enabled))
		{
			if (current(id))
			{
				reset("Permissions changed. Connect again.");
			}
			return;
		}
		binding = context.get();
		if (!validContext(binding))
		{
			return;
		}
		if (!binding.loggedIn)
		{
			reset("Wait for the map to load, then connect again.");
			return;
		}
		// This computer may have a link for this character already. A second one would leave the first behind on OSRSPlan.
		look(binding, link -> {
			if (!current(id))
			{
				return;
			}
			if (link != null)
			{
				adopt(link);
			}
			else
			{
				pair(id, requested);
			}
		}, () -> {
			if (current(id))
			{
				reset("The link on this computer cannot be read. Connect again later.");
			}
		});
	}

	private void pair(long id, Set<Scope> requested)
	{
		deadline = timer.now() + 600_000;
		cancelDeadline = timer.after(600_000, () -> expire(id));
		pairing = api.start(requested, reply -> onClient(id, () -> issued(id, reply)));
	}

	/** Reads the saved link of a character. Only the last question asked gets its answer. */
	private void look(CharacterBindingGuard character, Consumer<LinkStore.Link> found, Runnable unreadable)
	{
		long ticket = ++looks;
		String name = character.linkName();
		looking = true;
		disk.execute(() -> {
			LinkStore.Link link = null;
			boolean read = true;
			try
			{
				link = store.load(name);
			}
			catch (IOException error)
			{
				read = false;
			}
			synchronized (this)
			{
				if (closed || ticket != looks)
				{
					return;
				}
				looking = false;
				if (!read)
				{
					unreadable.run();
				}
				else
				{
					written = link;
					found.accept(link);
				}
			}
		});
	}

	/** Takes up a link from the disk. The access key was never saved, so the first thing is a new one. */
	private void adopt(LinkStore.Link link)
	{
		generation.incrementAndGet();
		stopRenewing();
		file = binding.linkName();
		saved = link;
		anySaved = true;
		granted = EVERY;
		allowed = Set.of();
		session = null;
		note = "";
		failures = 0;
		renewAt = 0;
		unscoped = false;
		proceed();
	}

	/** Client thread, with a character in the game that nothing is known about yet. */
	private void meet(CharacterBindingGuard now)
	{
		if (!now.ready() || looking || timer.now() < lookAgainAt || (unlinked != null && unlinked.mismatch(now) == null))
		{
			return;
		}
		look(now, link -> {
			if (binding != null || status == Status.STARTING)
			{
				return;
			}
			if (link == null)
			{
				unlinked = now;
			}
			else
			{
				binding = now;
				adopt(link);
			}
		}, () -> lookAgainAt = timer.now() + 10_000);
	}

	/** The same character is back. Another client on this computer may have renewed or ended the link meanwhile. */
	private void welcome(CharacterBindingGuard now)
	{
		if (looking || timer.now() < lookAgainAt)
		{
			return;
		}
		boolean onDisk = written != null;
		look(now, link -> {
			if (status != Status.AWAY)
			{
				return;
			}
			if (link == null && onDisk)
			{
				reset("This character is no longer linked on this computer.");
			}
			else if (link == null || link.equals(saved))
			{
				proceed();
			}
			else
			{
				adopt(link);
			}
		}, () -> lookAgainAt = timer.now() + 10_000);
	}

	/** Goes on with the link as far as the player and the settings want it. */
	private void proceed()
	{
		if (saved == null)
		{
			return;
		}
		if (session != null)
		{
			allow();
		}
		if (paused || enabled.isEmpty() || (session != null && allowed.isEmpty()))
		{
			status = Status.PAUSED;
		}
		else if (session != null)
		{
			activate();
		}
		else
		{
			status = Status.LINKED;
			requestRefresh();
		}
	}

	private boolean current(long id)
	{
		return !closed && generation.get() == id;
	}

	private void onClient(long id, Runnable work)
	{
		if (generation.get() != id)
		{
			return;
		}
		clientThread.accept(() -> {
			synchronized (this)
			{
				if (current(id) && validContext())
				{
					work.run();
				}
			}
		});
	}

	private void issued(long id, Reply reply)
	{
		pairing = null;
		if (timer.now() >= deadline)
		{
			expire(id);
			return;
		}
		if (reply.status != 200)
		{
			reset(reply.status == 429 ? "Too many requests. Try again later." : "Cannot get a code. Connect again later.");
			return;
		}
		try
		{
			Map<String, String> f = api.fields(reply);
			if (f.size() != 6 || !"600".equals(f.get("expires_in")))
			{
				throw new IllegalArgumentException();
			}
			interval = Integer.parseInt(f.get("interval"));
			if (interval < 5 || interval > 605)
			{
				throw new IllegalArgumentException();
			}
			String code = f.getOrDefault("user_code", "");
			complete = api.origin.verify(code, f.getOrDefault("verification_uri", ""), f.getOrDefault("verification_uri_complete", ""));
			device = DeviceAuthClient.secret(f, "device_code");
			userCode = code;
		}
		catch (IllegalArgumentException ex)
		{
			reset("Invalid pairing response. No link opened.");
			return;
		}
		status = Status.WAITING;
		schedulePoll(id, interval);
		openBrowser();
	}

	synchronized void openBrowser()
	{
		if (status == Status.WAITING && timer.now() < deadline)
		{
			browser.open(complete);
		}
	}

	synchronized void openExchange()
	{
		if (saved != null)
		{
			browser.open(api.origin.base + "/ge");
		}
	}

	private void schedulePoll(long id, int seconds)
	{
		waitSeconds = Math.max(interval, seconds);
		long delay = 1000L * waitSeconds;
		if (timer.now() + delay < deadline)
		{
			cancelPoll = timer.after(delay, () -> onClient(id, () -> {
				cancelPoll = null;
				if (timer.now() >= deadline)
				{
					expire(id);
					return;
				}
				pairing = api.poll(device, reply -> onClient(id, () -> polled(id, reply)));
			}));
		}
	}

	private int backoff(String retryAfter)
	{
		return retrySeconds(retryAfter, waitSeconds * 2);
	}

	static int retrySeconds(String retryAfter, int fallback)
	{
		return Math.min(600, retrySeconds(retryAfter, fallback, Instant.now()));
	}

	static int retrySeconds(String retryAfter, int fallback, Instant now)
	{
		if (retryAfter != null)
		{
			if (retryAfter.matches("[0-9]+"))
			{
				try
				{
					return Integer.parseInt(retryAfter);
				}
				catch (NumberFormatException tooLong)
				{
					return Integer.MAX_VALUE;
				}
			}
			try
			{
				Instant until = ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
				return (int) Math.min(Integer.MAX_VALUE, Math.max(0, until.getEpochSecond() - now.getEpochSecond()));
			}
			catch (DateTimeParseException ignored)
			{
			}
		}
		return Math.min(600, fallback);
	}

	private void polled(long id, Reply reply)
	{
		pairing = null;
		if (timer.now() >= deadline)
		{
			expire(id);
			return;
		}
		if (reply.status == 0 || reply.status == 429 || reply.status == 503)
		{
			schedulePoll(id, backoff(reply.retryAfter));
			return;
		}
		try
		{
			Map<String, String> fields = api.fields(reply);
			if (reply.status == 200)
			{
				if (fields.containsKey("market") && !binding.market.equals(fields.get("market")))
				{
					String unused = DeviceAuthClient.secret(fields, "refresh_token");
					reset("The approved market does not match this world. Connect again.");
					api.revoke(unused, false, ok -> {});
					return;
				}
				TokenSession tokens = new TokenSession(fields, timer.now(), enabled, binding.market);
				clearPairing();
				generation.incrementAndGet();
				file = binding.linkName();
				if (progress != null)
				{
					progress.linked(file);
				}
				saved = new LinkStore.Link(tokens.refreshToken, null);
				anySaved = true;
				paused = false;
				session = tokens;
				granted = allowed = tokens.effectiveScope;
				persist();
				activate();
				return;
			}
			if (reply.status == 400)
			{
				switch (fields.getOrDefault("error", ""))
				{
					case "slow_down":
						int server = Integer.parseInt(fields.getOrDefault("interval", "5"));
						if (server < 5 || server > 605)
						{
							throw new IllegalArgumentException();
						}
						interval = Math.max(server, interval + 5);
						schedulePoll(id, interval);
						return;
					case "authorization_pending":
						schedulePoll(id, interval);
						return;
					case "access_denied":
						reset("Approval declined. Connect to try again.");
						return;
					case "expired_token":
						reset("Code expired. Connect again.");
						return;
					default:
						reset("Request rejected. Connect again.");
						return;
				}
			}
		}
		catch (IllegalArgumentException ignored)
		{
		}
		reset("Check your selected world and permissions, then connect again.");
	}

	private synchronized void expire(long id)
	{
		if (current(id))
		{
			reset("Code expired. Connect again.");
		}
	}

	private void clearPairing()
	{
		if (cancelDeadline != null)
		{
			cancelDeadline.run();
		}
		if (cancelPoll != null)
		{
			cancelPoll.run();
		}
		if (pairing != null)
		{
			pairing.cancel();
		}
		cancelDeadline = cancelPoll = null;
		pairing = null;
		device = userCode = complete = null;
	}

	synchronized void contextChanged()
	{
		if (closed)
		{
			return;
		}
		if (binding == null)
		{
			if (!anySaved || status == Status.STARTING)
			{
				return;
			}
			CharacterBindingGuard now = context.get();
			inGame = now.known();
			if (!inGame)
			{
				unlinked = null;
			}
			meet(now);
			return;
		}
		if (!validContext() || loading || geBlocked)
		{
			return;
		}
		for (Upload upload : new ArrayList<>(uploads))
		{
			if (upload.scope == Scope.GE && upload.deferred)
			{
				submit(upload);
			}
		}
	}

	private boolean validContext()
	{
		return binding != null && validContext(context.get());
	}

	private boolean validContext(CharacterBindingGuard now)
	{
		inGame = now.known();
		Reason reason = binding.mismatch(now);
		if (reason == null)
		{
			loading = !now.loggedIn;
			if (ge != null && loading && allowed.contains(Scope.GE))
			{
				ge.loading();
			}
			if (now.pvp && !geBlocked && allowed.contains(Scope.GE))
			{
				cancelUploads(Set.of(Scope.PROGRESS));
				if (ge != null)
				{
					ge.onContextInvalidated(Reason.ECONOMY);
				}
			}
			geBlocked = now.pvp;
			if (status == Status.AWAY && now.loggedIn)
			{
				welcome(now);
			}
			return true;
		}
		if (saved == null)
		{
			String challenge = device;
			reset("Sign in on the same character and a supported world, then connect again.");
			queues.forEach(q -> q.onContextInvalidated(reason));
			if (challenge != null)
			{
				api.revoke(challenge, true, ok -> {});
			}
		}
		else
		{
			if (status != Status.AWAY)
			{
				suspend(reason);
			}
			if (now.ready())
			{
				// Another character, or the other market: each has a link of its own.
				leave();
				meet(now);
			}
		}
		return false;
	}

	private void suspend(Reason reason)
	{
		status = reason == Reason.PAUSE ? Status.PAUSED : Status.AWAY;
		state = null;
		stopRefreshTimer();
		cancelUploads(Set.of());
		queues.forEach(q -> q.onContextInvalidated(reason));
	}

	synchronized void pause()
	{
		if (status != Status.CONNECTED && status != Status.LINKED)
		{
			return;
		}
		paused = true;
		suspend(Reason.PAUSE);
	}

	synchronized void resume()
	{
		if (!paused)
		{
			return;
		}
		paused = false;
		onClient(generation.get(), () -> {
			if (status == Status.PAUSED)
			{
				proceed();
			}
		});
	}

	private void activate()
	{
		status = Status.CONNECTED;
		state = new SyncSessionState(session.market, allowed, new Object(), file);
		scheduleRefresh();
	}

	private void stopRefreshTimer()
	{
		if (cancelRefresh != null)
		{
			cancelRefresh.run();
		}
		cancelRefresh = null;
	}

	private void stopRenewing()
	{
		stopRefreshTimer();
		if (refreshing != null)
		{
			refreshing.cancel();
		}
		refreshing = null;
		renewing = false;
	}

	private void scheduleRefresh()
	{
		stopRefreshTimer();
		if (state == null || renewing)
		{
			return;
		}
		long delay = session.accessExpiresAt - timer.now() - 60_000;
		if (delay <= 0 || !granted.equals(session.effectiveScope))
		{
			requestRefresh();
		}
		else
		{
			refreshAfter(delay);
		}
	}

	private void refreshAfter(long delay)
	{
		long id = generation.get();
		cancelRefresh = timer.after(delay, () -> onClient(id, this::requestRefresh));
	}

	private boolean wanted()
	{
		return state != null || status == Status.LINKED;
	}

	/**
	 * Each key renews once. The next one is made here and saved together with the old one before OSRSPlan hears of it, so a crash
	 * or a lost answer costs nothing: the same question can be asked again, now or after a restart.
	 */
	private void requestRefresh()
	{
		if (!wanted() || renewing)
		{
			return;
		}
		stopRefreshTimer();
		if (timer.now() < renewAt)
		{
			refreshAfter(renewAt - timer.now());
			return;
		}
		renewing = true;
		if (saved.next == null)
		{
			saved = new LinkStore.Link(saved.key, newKey());
		}
		LinkStore.Link pair = saved;
		long id = generation.get();
		if (pair.equals(written))
		{
			renew(id, pair);
		}
		else
		{
			write(pair, ok -> {
				if (!current(id))
				{
					return;
				}
				if (ok)
				{
					renew(id, pair);
				}
				else
				{
					renewLater(NOT_WRITTEN, null);
				}
			});
		}
	}

	private static String newKey()
	{
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private void write(LinkStore.Link link, Consumer<Boolean> done)
	{
		String name = file;
		disk.execute(() -> {
			boolean ok = true;
			try
			{
				store.save(name, link);
			}
			catch (IOException error)
			{
				ok = false;
			}
			synchronized (this)
			{
				if (ok && name.equals(file))
				{
					written = link;
				}
				done.accept(ok);
			}
		});
	}

	private void persist()
	{
		long id = generation.get();
		write(saved, ok -> {
			if (!ok && current(id))
			{
				note = NOT_WRITTEN;
			}
		});
	}

	private void renew(long id, LinkStore.Link pair)
	{
		if (!wanted())
		{
			renewing = false;
			return;
		}
		Set<Scope> had = session == null ? EVERY : session.effectiveScope;
		refreshing = api.refresh(pair, unscoped || granted.equals(had) ? null : granted, reply -> refreshed(id, pair, reply));
	}

	private void renewLater(String why, String retryAfter)
	{
		renewing = false;
		note = why;
		renewAt = timer.now() + 1000L * Math.max(Math.min(600, 5 << Math.min(failures++, 7)), retrySeconds(retryAfter, 0));
		requestRefresh();
	}

	private synchronized void refreshed(long id, LinkStore.Link pair, Reply reply)
	{
		if (!current(id))
		{
			return;
		}
		refreshing = null;
		TokenSession rotated;
		String error = "";
		try
		{
			Map<String, String> fields = api.fields(reply);
			if (reply.status == 400)
			{
				error = fields.getOrDefault("error", "");
			}
			if (reply.status != 200)
			{
				throw new IllegalArgumentException();
			}
			rotated = new TokenSession(fields, timer.now(), session == null ? EVERY : session.effectiveScope, binding.market);
			if (!rotated.refreshToken.equals(pair.next) || (session != null && rotated.accessToken.equals(session.accessToken)))
			{
				throw new IllegalArgumentException();
			}
		}
		catch (IllegalArgumentException ex)
		{
			// Only OSRSPlan's own word ends a link. Anything else is a fault on the way.
			if (error.equals("invalid_grant"))
			{
				wipe(file, pair.key);
				reset("This link was ended on OSRSPlan. Connect again to link this character.");
				return;
			}
			unscoped |= error.equals("invalid_scope");
			renewLater(NOT_REACHED, reply.retryAfter);
			return;
		}
		renewing = false;
		failures = 0;
		renewAt = 0;
		unscoped = false;
		note = "";
		session = rotated;
		saved = new LinkStore.Link(pair.next, null);
		persist();
		granted = granted.stream().filter(rotated.effectiveScope::contains).collect(Collectors.toUnmodifiableSet());
		if (granted.isEmpty())
		{
			disconnect();
			return;
		}
		allow();
		if (status == Status.LINKED)
		{
			proceed();
		}
		else
		{
			scheduleRefresh();
		}
		for (Upload upload : new ArrayList<>(uploads))
		{
			if (upload.ticket == null)
			{
				onClient(id, () -> submit(upload));
			}
		}
	}

	@Override
	public synchronized Optional<SyncSessionState> capture(Scope scope)
	{
		if (state == null || !allowed.contains(scope))
		{
			return Optional.empty();
		}
		CharacterBindingGuard now = context.get();
		return validContext(now) && now.loggedIn && (scope != Scope.GE || !geBlocked) ? Optional.of(state) : Optional.empty();
	}

	private static final class Upload
	{
		final Scope scope;
		final String json;
		final UploadResult done;
		Ticket ticket;
		boolean retried, deferred;

		Upload(Scope scope, String json, UploadResult done)
		{
			this.scope = scope;
			this.json = json;
			this.done = done;
		}
	}

	@Override
	public void post(SyncSessionState snapshot, Scope scope, String json, BiConsumer<Integer, String> done)
	{
		post(snapshot, scope, json, (status, body, retryAfter) -> done.accept(status, body));
	}

	@Override
	public synchronized void post(SyncSessionState snapshot, Scope scope, String json, UploadResult done)
	{
		if (state == null || snapshot.epoch != state.epoch || !snapshot.scopes.contains(scope) || !allowed.contains(scope))
		{
			return;
		}
		Upload upload = new Upload(scope, json, done);
		uploads.add(upload);
		onClient(generation.get(), () -> submit(upload));
	}

	private void submit(Upload upload)
	{
		if (!uploads.contains(upload) || upload.ticket != null || renewing || state == null)
		{
			return;
		}
		if (upload.scope == Scope.GE && (loading || geBlocked))
		{
			upload.deferred = true;
			return;
		}
		upload.deferred = false;
		if (timer.now() >= session.accessExpiresAt - 60_000)
		{
			requestRefresh();
			return;
		}
		long id = generation.get();
		TokenSession sent = session;
		upload.ticket = api.upload(sent.accessToken, upload.scope, upload.json, reply -> onClient(id, () -> {
			if (!uploads.contains(upload))
			{
				return;
			}
			upload.ticket = null;
			if ((reply.status == 401 || reply.status == 403) && !upload.retried)
			{
				upload.retried = true;
				if (sent == session)
				{
					requestRefresh();
				}
				else
				{
					submit(upload);
				}
				return;
			}
			uploads.remove(upload);
			upload.done.accept(reply.status, reply.body, reply.retryAfter);
		}));
	}

	private void cancelUploads(Set<Scope> keep)
	{
		uploads.removeIf(upload -> {
			if (keep.contains(upload.scope))
			{
				return false;
			}
			if (upload.ticket != null)
			{
				upload.ticket.cancel();
			}
			return true;
		});
	}

	/** Forgets the character. What is saved on the disk stays. */
	private void leave()
	{
		generation.incrementAndGet();
		clearPairing();
		stopRenewing();
		session = null;
		binding = unlinked = null;
		file = null;
		saved = written = null;
		granted = EVERY;
		allowed = Set.of();
		geBlocked = loading = false;
		failures = 0;
		renewAt = 0;
		unscoped = false;
		state = null;
		status = Status.IDLE;
		note = "";
		cancelUploads(Set.of());
		queues.forEach(SyncQueueGuard::onDisconnected);
	}

	private void reset(String message)
	{
		CharacterBindingGuard character = binding;
		leave();
		unlinked = character;
		paused = false;
		status = Status.DISCONNECTED;
		note = message;
	}

	/** Removes a saved link. With a key, only while the file still holds that one. */
	private void wipe(String name, String key)
	{
		disk.execute(() -> {
			boolean gone = true;
			try
			{
				LinkStore.Link link = key == null ? null : store.load(name);
				if (key == null || (link != null && link.key.equals(key)))
				{
					store.delete(name);
				}
			}
			catch (IOException error)
			{
				gone = false;
			}
			count();
			if (!gone)
			{
				synchronized (this)
				{
					note = NOT_REMOVED;
				}
			}
		});
	}

	/** Ends the link of this character on this computer, or the request for one. */
	synchronized void disconnect()
	{
		boolean challenge = saved == null;
		String proof = challenge ? device : saved.key, name = file;
		reset(proof == null ? "" : REMOVING);
		if (name != null)
		{
			wipe(name, null);
		}
		if (proof != null)
		{
			revoke(challenge, List.of(proof));
		}
	}

	/** Ends every link saved on this computer. */
	synchronized void disconnectAll()
	{
		if (closed)
		{
			return;
		}
		String own = saved == null ? null : saved.key;
		reset(REMOVING);
		disk.execute(() -> {
			Set<String> keys = new HashSet<>();
			if (own != null)
			{
				keys.add(own);
			}
			boolean gone = true;
			try
			{
				for (String name : store.names())
				{
					LinkStore.Link link = store.load(name);
					if (link != null)
					{
						keys.add(link.key);
					}
					store.delete(name);
				}
			}
			catch (IOException error)
			{
				gone = false;
			}
			count();
			synchronized (this)
			{
				if (!gone)
				{
					note = NOT_REMOVED;
				}
				revoke(false, List.copyOf(keys));
			}
		});
	}

	private void revoke(boolean challenge, List<String> proofs)
	{
		long id = generation.get();
		AtomicInteger open = new AtomicInteger(proofs.size());
		AtomicBoolean confirmed = new AtomicBoolean(true);
		for (String proof : proofs)
		{
			api.revoke(proof, challenge, ok -> {
				synchronized (this)
				{
					if (!ok)
					{
						confirmed.set(false);
					}
					if (open.decrementAndGet() == 0 && current(id) && note.equals(REMOVING))
					{
						note = confirmed.get() ? "" : UNCONFIRMED;
					}
				}
			});
		}
		if (proofs.isEmpty() && note.equals(REMOVING))
		{
			note = "";
		}
	}

	synchronized void close()
	{
		// The link stays for the next start. Only a request that is still waiting for approval ends here.
		if (saved == null)
		{
			disconnect();
		}
		else
		{
			leave();
		}
		closed = true;
		inGame = false;
		queues.clear();
		progress = null;
		ge = null;
	}
}
