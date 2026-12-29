package com.osrsplan.sync;

import java.awt.Component;
import java.awt.Container;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.api.GameState;
import net.runelite.api.QuestState;
import org.junit.Test;
import static org.junit.Assert.*;

public class PanelTest extends Fixture
{
	private static JButton button(OsrsplanSyncPanel panel, String label)
	{
		for (Component c : panel.getComponents())
		{
			if (c instanceof JButton && label.equals(((JButton)c).getText()))
			{
				return (JButton)c;
			}
		}
		return null;
	}

	private static boolean showsCode(OsrsplanSyncPanel panel)
	{
		boolean qr = false, code = false;
		for (Component c : panel.getComponents())
		{
			if (!(c instanceof JLabel))
			{
				continue;
			}
			JLabel label = (JLabel)c;
			qr |= label.getIcon() != null;
			code |= "ABCD-EFGH".equals(label.getText());
		}
		assertEquals(qr, code);
		return code;
	}

	@Test
	public void headlessPanelFollowsSession() throws Exception
	{
		CompletableFuture.runAsync(() -> {
			OsrsplanSyncPanel panel = new OsrsplanSyncPanel(sync, link);
			try
			{
				assertNotNull(button(panel, "Connect"));
				select(false, true);
				panel.render();
				assertTrue(calls.isEmpty());
				button(panel, "Connect").doClick(0);
				assertFalse(showsCode(panel));
				last().respond(200, CHALLENGE);
				panel.render();
				assertTrue(showsCode(panel));
				assertNotNull(button(panel, "Copy code"));
				assertNotNull(button(panel, "Cancel"));
				button(panel, "Open browser").doClick(0);
				assertEquals(1, calls.size());
				advance(5000);
				last().respond(200, token("A", "R", "progress:write"));
				panel.render();
				assertFalse(showsCode(panel));
				button(panel, "Pause").doClick(0);
				button(panel, "Resume").doClick(0);
				button(panel, "Disconnect").doClick(0);
				last().respond(200, "");
				panel.render();
				assertEquals("", sync.view().note);
				assertNotNull(button(panel, "Connect"));
			}
			finally
			{
				panel.close();
			}
		}, SwingUtilities::invokeLater).get(15, TimeUnit.SECONDS);
	}

	private static boolean says(OsrsplanSyncPanel panel, String text)
	{
		for (Component c : panel.getComponents())
		{
			if (c instanceof JLabel && ((JLabel)c).getText().contains(text))
			{
				return true;
			}
		}
		return false;
	}

	@Test
	public void connectWithNothingChosenShowsTheWarningAndTicksTheSetting()
	{
		swing(() -> {
			OsrsplanSyncPanel panel = new OsrsplanSyncPanel(sync, link);
			try
			{
				assertTrue(says(panel, OsrsplanSyncConfig.WARNING));
				assertTrue(calls.isEmpty());
				button(panel, "Connect").doClick(0);
				assertTrue(settings.enableGeSync() && settings.enableProgressSync() && settings.linkToOsrsplan());
				assertEquals(1, calls.size());
				assertEquals(0, opened);
				last().respond(200, CHALLENGE);
				panel.render();
				assertTrue(showsCode(panel));
				button(panel, "Cancel").doClick(0);
				assertFalse(settings.linkToOsrsplan());
				assertNotNull(button(panel, "Connect"));
				assertFalse(says(panel, OsrsplanSyncConfig.WARNING));
			}
			finally
			{
				panel.close();
			}
		});
	}

	private int xp = 82;

	private void withProgress()
	{
		Clock clock = new Clock()
		{
			@Override
			public ZoneId getZone()
			{
				return ZoneOffset.UTC;
			}
			@Override
			public Clock withZone(ZoneId zone)
			{
				return this;
			}
			@Override
			public Instant instant()
			{
				return Instant.ofEpochSecond(1800000000L + time / 1000);
			}
		};
		sync.attachProgress(new ProgressCollector(sync, this, Runnable::run, clock, s -> xp, q -> QuestState.FINISHED, id -> 0, id -> 0));
		paired("progress:write");
	}

	private static String local(long at, String pattern)
	{
		return DateTimeFormatter.ofPattern(pattern).withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(at));
	}

	@Test
	public void progressSaysWhenItIsSentAndTheButtonSendsItNow()
	{
		swing(() -> {
			withProgress();
			OsrsplanSyncPanel panel = new OsrsplanSyncPanel(sync, link);
			try
			{
				assertTrue(says(panel, "Your progress is sent in a moment."));
				assertFalse(button(panel, "Sync now").isEnabled());
				for (int i = 0; i < 3; i++)
				{
					sync.gameTick();
				}
				last().respond(200, "{\"receivedAt\":1800000005,\"sequence\":\"1\",\"turn\":\"3\"}");
				panel.render();
				// Linked at second 5, so the hour ends within the minute after the next full one.
				assertTrue(says(panel, "Next automatic sync: " + local(1800003660L, "HH:mm") + ", if something has changed by then."));
				assertTrue(button(panel, "Sync now").isEnabled());
				button(panel, "Sync now").doClick(0);
				assertFalse(button(panel, "Sync now").isEnabled());
				assertTrue(says(panel, "You can sync again at " + local(1800000065L, "HH:mm:ss") + "."));
				sync.gameTick();
				panel.render();
				assertTrue(says(panel, "Up to date."));
				assertEquals(3, calls.size());
				advance(60_000);
				panel.render();
				assertTrue(button(panel, "Sync now").isEnabled());
				assertFalse(says(panel, "You can sync again"));
				xp++;
				button(panel, "Sync now").doClick(0);
				sync.gameTick();
				assertEquals(4, calls.size());
				panel.render();
				assertFalse(says(panel, "Up to date."));
				last().respond(422, "");
				panel.render();
				assertTrue(says(panel, "did not get through. It is tried again at " + local(1800003720L, "HH:mm") + "."));
				sync.pause();
				panel.render();
				assertNull(button(panel, "Sync now"));
				assertFalse(says(panel, "automatic sync"));
			}
			finally
			{
				panel.close();
			}
		});
	}

	private static void labels(Container parent, List<JLabel> found)
	{
		for (Component c : parent.getComponents())
		{
			if (c instanceof JLabel)
			{
				found.add((JLabel)c);
			}
			else if (c instanceof Container)
			{
				labels((Container)c, found);
			}
		}
	}

	@Test
	public void nothingFromTheSiteIsShownAsMarkup()
	{
		assertEquals("<html><p>&lt;img src=x&gt; &amp; &quot;more&quot;</p></html>", OsrsplanSyncPanel.html("<p>", "<img src=x> & \"more\"", "</p>"));
		String evil = "<html><b>evil";
		swing(() -> {
			for (int step = 0; step < 6; step++)
			{
				PanelTest f = new PanelTest();
				OsrsplanSyncPanel panel = new OsrsplanSyncPanel(f.sync, f.link);
				try
				{
					f.select(true, true);
					f.sync.connect();
					if (step == 0)
					{
						f.last().respond(200, CHALLENGE.replace("ABCD-EFGH", evil));
					}
					else
					{
						f.last().respond(200, CHALLENGE);
					}
					if (step > 0)
					{
						f.advance(5000);
					}
					if (step == 1)
					{
						f.last().respond(400, "{\"error\":\"" + evil + "\"}");
					}
					if (step == 2)
					{
						f.last().respond(200, token("A", "R", "progress:write").replace("main", evil));
					}
					if (step > 2)
					{
						f.last().respond(200, token("A", "R", "progress:write"));
						f.advance(840_000);
					}
					if (step == 3)
					{
						f.last().respond(400, "{\"error\":\"" + evil + "\"}");
					}
					if (step == 4)
					{
						f.last().respond(400, "{\"error\":\"invalid_grant\",\"why\":\"" + evil + "\"}");
					}
					panel.render();
					List<JLabel> labels = new ArrayList<>();
					labels(panel, labels);
					assertTrue(labels.size() > 3);
					for (JLabel label : labels)
					{
						String text = label.getText();
						assertFalse(text, text != null && text.contains("evil"));
						if (label.getClientProperty("html.disable") == null && label.getIcon() == null && !text.equals("OSRSPlan Sync"))
						{
							assertTrue(text, text.matches("<html><(body style='width:145px'|center)>[^<>]*</(body|center)></html>"));
						}
					}
				}
				finally
				{
					panel.close();
				}
			}
		});
	}

	@Test
	public void panelAsksToLogInFirst()
	{
		CharacterBindingGuard inGame = local;
		local = new CharacterBindingGuard(GameState.LOGIN_SCREEN, -1L, Set.of());
		swing(() -> {
			OsrsplanSyncPanel panel = new OsrsplanSyncPanel(sync, link);
			try
			{
				button(panel, "Connect").doClick(0);
				assertTrue(says(panel, "Log in to the character"));
				assertNull(button(panel, "Connect"));
				button(panel, "Cancel").doClick(0);
				assertFalse(settings.linkToOsrsplan());
				button(panel, "Connect").doClick(0);
				local = inGame;
				link.startWhenInGame();
				panel.render();
				assertFalse(says(panel, "Log in to the character"));
				last().respond(200, CHALLENGE);
				panel.render();
				assertTrue(showsCode(panel));
			}
			finally
			{
				panel.close();
			}
		});
	}
}
