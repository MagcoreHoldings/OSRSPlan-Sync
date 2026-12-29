package com.osrsplan.sync;

import com.google.common.html.HtmlEscapers;
import com.osrsplan.sync.ui.QrCode;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;
import static com.osrsplan.sync.PairingCoordinator.Status;
import static com.osrsplan.sync.PairingCoordinator.View;

final class OsrsplanSyncPanel extends PluginPanel
{
	private static final Color GOLD = new Color(0xffcb68);
	private static final Color MINT = new Color(0x77dbcd);
	private final PairingCoordinator sync;
	private final LinkSetting link;
	private final Timer timer;
	private final JLabel countdown = plain("", SwingConstants.CENTER);
	private View previous;
	private boolean waitingBefore;

	OsrsplanSyncPanel(PairingCoordinator sync, LinkSetting link)
	{
		this.sync = sync;
		this.link = link;
		render();
		timer = new Timer(500, event -> {
			link.refresh();
			render();
		});
		timer.start();
	}

	/** Shows the text as it is. Swing would read one that starts with an html tag as markup. */
	private static JLabel plain(String text, int alignment)
	{
		JLabel label = new JLabel("", alignment);
		label.putClientProperty("html.disable", Boolean.TRUE);
		label.setText(text);
		return label;
	}

	/** The only markup in this panel. Whatever the text holds, it is shown as text. */
	static String html(String before, String text, String after)
	{
		return "<html>" + before + HtmlEscapers.htmlEscaper().escape(text) + after + "</html>";
	}

	private void row(String text, String value)
	{
		JPanel row = new JPanel(new BorderLayout());
		row.setOpaque(false);
		row.add(plain(text, SwingConstants.LEADING), BorderLayout.WEST);
		JLabel detail = plain(value, SwingConstants.LEADING);
		detail.setForeground(value.equals("Active") ? MINT : Color.WHITE);
		row.add(detail, BorderLayout.EAST);
		add(row);
	}

	private JButton action(String name, Runnable work)
	{
		JButton button = new JButton(name);
		button.addActionListener(e -> {
			work.run();
			render();
		});
		add(button);
		return button;
	}

	private void remove(View v)
	{
		if (v.loginScreen)
		{
			message("At the login screen, this ends the link of every character on this computer.");
		}
		action(v.loginScreen ? "Disconnect all" : "Disconnect", link::disconnect);
	}

	private void message(String text)
	{
		add(new JLabel(html("<body style='width:145px'>", text, "</body>")));
	}

	private static String time(long at)
	{
		return at == 0 ? "—" : time(at, "HH:mm:ss");
	}

	private static String time(long at, String pattern)
	{
		return DateTimeFormatter.ofPattern(pattern).withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(at));
	}

	/** When progress goes out next, and the button that sends it now. */
	private void nextProgress(View v)
	{
		// Rounded up, so that it has happened once the clock shows this time.
		String when = v.nextProgress == 0 ? null : time(v.nextProgress + 59, "HH:mm");
		if (v.progressFailed)
		{
			message("The last progress sync did not get through. " + (when == null ? "Trying again." : "It is tried again at " + when + "."));
		}
		else
		{
			if (v.upToDate)
			{
				message("Up to date. Nothing has changed since the last sync.");
			}
			message(when == null ? "Your progress is sent in a moment." : "Next automatic sync: " + when + ", if something has changed by then.");
		}
		action("Sync now", sync::syncProgress).setEnabled(v.canSync);
		if (v.askAgainAt != 0)
		{
			message("You can sync again at " + time(v.askAgainAt) + ".");
		}
	}

	private static String permission(View v, Scope scope)
	{
		if (!v.enabled.contains(scope))
		{
			return "Off";
		}
		if (v.market == null)
		{
			return "On";
		}
		if (!v.approved.contains(scope))
		{
			return "Not linked";
		}
		if (scope == Scope.GE && (v.geBlocked || v.geStopped || v.geHeld))
		{
			return "Paused";
		}
		return v.status == Status.CONNECTED ? "Active" : "Paused";
	}

	void render()
	{
		View v = sync.view();
		if (v.code != null)
		{
			countdown.setText(String.format("Code expires in %d:%02d", v.seconds / 60, v.seconds % 60));
		}
		boolean waiting = link.waiting();
		if (previous != null && waitingBefore == waiting && previous.status == v.status && Objects.equals(previous.uri, v.uri)
			&& previous.note.equals(v.note) && previous.enabled.equals(v.enabled) && previous.approved.equals(v.approved)
			&& previous.lastProgress == v.lastProgress && previous.pendingProgress == v.pendingProgress
			&& previous.nextProgress == v.nextProgress && previous.askAgainAt == v.askAgainAt && previous.canSync == v.canSync
			&& previous.upToDate == v.upToDate && previous.progressFailed == v.progressFailed
			&& previous.lastGeAt == v.lastGeAt && previous.pendingGe == v.pendingGe && previous.geStopped == v.geStopped
			&& previous.reconcileNeeded == v.reconcileNeeded && previous.geHeld == v.geHeld && previous.retryGe == v.retryGe
			&& previous.geBlocked == v.geBlocked && previous.elsewhere == v.elsewhere && previous.linked == v.linked
			&& previous.loginScreen == v.loginScreen && previous.resumeAllowed == v.resumeAllowed && Objects.equals(previous.market, v.market))
		{
			return;
		}
		previous = v;
		waitingBefore = waiting;
		removeAll();
		JLabel title = new JLabel("OSRSPlan Sync");
		title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
		title.setBorder(BorderFactory.createEmptyBorder(4, 0, 5, 0));
		add(title);
		JLabel badge = new JLabel(html("<center>", waiting || (v.linked && v.market == null) ? "Waiting for you to log in" : v.status.label, "</center>"),
			SwingConstants.CENTER);
		badge.setOpaque(true);
		badge.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		badge.setForeground(v.status == Status.CONNECTED ? MINT : GOLD);
		badge.setBorder(BorderFactory.createEmptyBorder(7, 0, 7, 0));
		add(badge);
		row("GE offers", permission(v, Scope.GE));
		row("Calculator progress", permission(v, Scope.PROGRESS));
		if (!v.note.isEmpty() && !waiting)
		{
			message(v.note);
		}
		if (waiting)
		{
			message("Log in to the character you want to link. Your browser then opens by itself.");
			action("Cancel", link::cancel);
		}
		else if (v.status == Status.STARTING || v.status == Status.WAITING)
		{
			if (v.code != null)
			{
				message("Compare this code before approving. Scan or visit osrsplan.com/connect.");
				JLabel code = plain(v.code, SwingConstants.CENTER);
				code.setForeground(GOLD);
				code.setFont(new Font(Font.MONOSPACED, Font.BOLD, 23));
				add(code);
				add(new JLabel(new ImageIcon(new QrCode(v.uri).image())));
				add(countdown);
				action("Copy code", () -> {
					if (!v.uri.equals(sync.view().uri))
					{
						return;
					}
					try
					{
						Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(v.code), null);
					}
					catch (IllegalStateException busy)
					{
						countdown.setText("Clipboard busy. Try again.");
					}
				});
				action("Open browser", sync::openBrowser);
			}
			action("Cancel", link::cancel);
		}
		else if (v.market != null)
		{
			row("Market", v.market.equals("main") ? "Main" : "Hardcore");
			if (v.approved.contains(Scope.GE))
			{
				row("Last GE sync", time(v.lastGeAt));
				row("GE pending", Integer.toString(v.pendingGe));
				if (v.reconcileNeeded)
				{
					row("GE offers", "Needs review");
				}
				if (v.geStopped)
				{
					message("GE sync stopped. It starts again at your next login.");
				}
				else if (v.geBlocked)
				{
					message("GE sync is paused on PvP worlds.");
				}
				else if (v.retryGe && v.status == Status.CONNECTED)
				{
					action("Retry GE sync", sync::retryGe);
				}
			}
			if (v.approved.contains(Scope.PROGRESS))
			{
				row("Last progress sync", time(v.lastProgress));
				row("Progress pending", Integer.toString(v.pendingProgress));
				if (v.status == Status.CONNECTED && !v.elsewhere)
				{
					nextProgress(v);
				}
			}
			if (v.elsewhere)
			{
				message("Another computer is sending for this character. This one sends again after your next login here.");
			}
			if (!v.approved.containsAll(v.enabled))
			{
				message("Disconnect and connect again to request another permission.");
			}
			if (v.status == Status.AWAY)
			{
				message(v.loginScreen ? "It goes on by itself when you log in to a linked character."
					: "This world cannot be synced. It goes on by itself on your next ordinary world.");
			}
			else if (v.resumeAllowed)
			{
				action("Resume", sync::resume);
			}
			else if (v.status == Status.PAUSED)
			{
				message("Turn on a sharing option to go on.");
			}
			else
			{
				action("Pause", sync::pause);
			}
			remove(v);
			action("Open OSRSPlan Exchange", sync::openExchange);
		}
		else if (v.linked)
		{
			message("A character is linked on this computer. It goes on by itself when you log in.");
			action("Link another character", link::connect);
			remove(v);
		}
		else
		{
			if (v.enabled.isEmpty())
			{
				message("Connect turns on Grand Exchange offers and calculator progress. You choose which to share on osrsplan.com. No game data is sent before you approve.");
				message(OsrsplanSyncConfig.WARNING);
			}
			if (v.enabled.contains(Scope.GE))
			{
				message("Offer slot, state, item, price, quantities, coins and observation time.");
			}
			if (v.enabled.contains(Scope.PROGRESS))
			{
				message("Current XP for 24 skills, quests, miniquests, diary and combat tasks, account facts such as points, kill counts and unlocks, and observation time. Sent at most once an hour, or when you choose Sync now.");
			}
			message("Sign in to the character you want to link. Approve on osrsplan.com.");
			action("Connect", link::connect);
		}
		revalidate();
		repaint();
	}

	void close()
	{
		timer.stop();
		previous = null;
		removeAll();
	}
}
