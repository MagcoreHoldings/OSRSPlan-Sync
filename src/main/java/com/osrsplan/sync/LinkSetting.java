package com.osrsplan.sync;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;
import net.runelite.client.events.ConfigChanged;
import static com.osrsplan.sync.PairingCoordinator.Status;

/** Keeps the "Link to OSRSPlan" tick and the pairing in step. Settings are written on the Swing thread only. */
final class LinkSetting
{
	private final PairingCoordinator sync;
	private final OsrsplanSyncConfig config;
	private final BiConsumer<String, Boolean> store;
	private final Runnable openPanel;
	private final Consumer<Runnable> clientThread;
	private final Supplier<CharacterBindingGuard> context;
	private boolean waiting;
	private boolean writing;

	LinkSetting(PairingCoordinator sync, OsrsplanSyncConfig config, BiConsumer<String, Boolean> store, Runnable openPanel,
		Consumer<Runnable> clientThread, Supplier<CharacterBindingGuard> context)
	{
		this.sync = sync;
		this.config = config;
		this.store = store;
		this.openPanel = openPanel;
		this.clientThread = clientThread;
		this.context = context;
	}

	/** Connect was chosen, but no character is logged in yet. */
	synchronized boolean waiting()
	{
		return waiting;
	}

	private synchronized boolean busy()
	{
		Status status = sync.view().status;
		return waiting || (status != Status.IDLE && status != Status.DISCONNECTED);
	}

	private boolean active()
	{
		return busy() || sync.view().linked;
	}

	/**
	 * Makes the tick show the truth: whether this character is linked or, at the login screen, whether any character is linked on
	 * this computer. The tick itself is never read as a wish to link, so one saved in another profile or on another computer does nothing.
	 */
	void refresh()
	{
		if (!sync.view().counted)
		{
			return;
		}
		boolean active = active();
		if (config.linkToOsrsplan() != active)
		{
			write(OsrsplanSyncConfig.LINK, active);
		}
	}

	private void write(String key, boolean value)
	{
		writing = true;
		try
		{
			store.accept(key, value);
		}
		finally
		{
			writing = false;
		}
	}

	void changed(ConfigChanged event)
	{
		sync.configure(config, SwingUtilities.isEventDispatchThread());
		if (Scope.selected(config).isEmpty())
		{
			stopWaiting();
		}
		// The settings page changes options on the Swing thread. A profile change arrives on another thread,
		// and a tick saved in that profile is not a request to link.
		if (!SwingUtilities.isEventDispatchThread() || writing)
		{
			return;
		}
		if (event.getKey().equals(OsrsplanSyncConfig.LINK))
		{
			if (config.linkToOsrsplan())
			{
				openPanel.run();
				connect();
			}
			else
			{
				disconnect();
			}
		}
		else if ("true".equals(event.getNewValue()) && !active())
		{
			openPanel.run();
		}
	}

	void connect()
	{
		if (busy())
		{
			return;
		}
		if (Scope.selected(config).isEmpty())
		{
			write(OsrsplanSyncConfig.GE, true);
			write(OsrsplanSyncConfig.PROGRESS, true);
		}
		synchronized (this)
		{
			waiting = true;
		}
		clientThread.accept(this::startWhenInGame);
		refresh();
	}

	/** Call on the client thread. */
	synchronized void startWhenInGame()
	{
		if (!waiting || !context.get().inGame())
		{
			return;
		}
		waiting = false;
		sync.connect();
	}

	private synchronized void stopWaiting()
	{
		waiting = false;
	}

	/** Stops a link that is still being made. */
	void cancel()
	{
		synchronized (this)
		{
			Status status = sync.view().status;
			waiting = false;
			if (status == Status.STARTING || status == Status.WAITING)
			{
				sync.disconnect();
			}
		}
		refresh();
	}

	/** Ends the link of this character. At the login screen no character is meant, so every link on this computer ends. */
	void disconnect()
	{
		if (waiting())
		{
			cancel();
			return;
		}
		PairingCoordinator.View view = sync.view();
		if (view.linked && view.loginScreen)
		{
			sync.disconnectAll();
		}
		else if (busy())
		{
			sync.disconnect();
		}
		refresh();
	}

	void close()
	{
		stopWaiting();
		sync.close();
		refresh();
	}
}
