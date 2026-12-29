package com.osrsplan.sync;

import java.awt.Component;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.api.GameState;
import org.junit.Test;
import static org.junit.Assert.*;

public class PanelTest extends Fixture
{
	private static JButton button(OsrsplanSyncPanel panel, String label)
	{
		for (Component c : panel.getComponents())
		{
			if (c instanceof JButton && label.equals(((JButton)c).getText())) return (JButton)c;
		}
		return null;
	}

	private static boolean showsCode(OsrsplanSyncPanel panel)
	{
		boolean qr = false, code = false;
		for (Component c : panel.getComponents())
		{
			if (!(c instanceof JLabel)) continue;
			JLabel label = (JLabel)c;
			qr |= label.getIcon() != null;
			code |= "ABCD-EFGH".equals(label.getText());
		}
		assertEquals(qr, code);
		return code;
	}

	@Test public void headlessPanelFollowsSession() throws Exception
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
			finally { panel.close(); }
		}, SwingUtilities::invokeLater).get(15, TimeUnit.SECONDS);
	}

	private static boolean says(OsrsplanSyncPanel panel, String text)
	{
		for (Component c : panel.getComponents()) if (c instanceof JLabel && ((JLabel)c).getText().contains(text)) return true;
		return false;
	}

	@Test public void connectWithNothingChosenShowsTheWarningAndTicksTheSetting()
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
			finally { panel.close(); }
		});
	}

	@Test public void panelAsksToLogInFirst()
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
			finally { panel.close(); }
		});
	}
}
