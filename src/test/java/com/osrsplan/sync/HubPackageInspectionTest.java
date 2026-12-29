package com.osrsplan.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.api.GameState;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.events.GrandExchangeOfferChanged;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import org.junit.Test;
import static org.junit.Assert.*;

public class HubPackageInspectionTest extends Fixture
{
	private static final String WARNING = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers";
	private static final String ICON = "com/osrsplan/sync/icon.png";
	private static final String SERVICE = "META-INF/services/" + Plugin.class.getName();
	private static final long WHEN = 1700000000L;
	private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(WHEN), ZoneOffset.UTC);

	@Test
	public void standardPluginMetadata() throws Exception
	{
		Properties metadata = new Properties();
		try (InputStream in = Files.newInputStream(Path.of("runelite-plugin.properties")))
		{
			metadata.load(in);
		}
		assertEquals("standard", metadata.getProperty("build"));
		assertEquals("OSRSPlan", metadata.getProperty("author"));
		assertEquals("1.0.1", metadata.getProperty("version"));
		assertEquals("every request names this version", metadata.getProperty("version"), DeviceAuthClient.VERSION);
		assertEquals("OSRSPlan-Sync/1.0.1 (+https://osrsplan.com/contact)", DeviceAuthClient.USER_AGENT);
		assertEquals("com.osrsplan.sync.OsrsplanSyncPlugin", metadata.getProperty("plugins"));
		Class<?> type = Class.forName(metadata.getProperty("plugins"), false, getClass().getClassLoader());
		assertSame(OsrsplanSyncPlugin.class, type);
		assertTrue(Plugin.class.isAssignableFrom(type));
		PluginDescriptor descriptor = type.getAnnotation(PluginDescriptor.class);
		assertNotNull(descriptor);
		assertEquals("OSRSPlan Sync", descriptor.name());
		assertEquals(descriptor.name(), metadata.getProperty("displayName"));
		assertFalse(descriptor.description().isBlank());
		assertEquals(descriptor.description(), metadata.getProperty("description"));
		assertTrue(descriptor.tags().length > 0);
		assertArrayEquals(descriptor.tags(), metadata.getProperty("tags").split(","));
		String build = Files.readString(Path.of("build.gradle"));
		assertTrue(build.contains("group = 'com.osrsplan.sync'"));
		assertTrue(build.contains("options.release.set(11)"));
		assertTrue(build.contains("compileOnly group: 'net.runelite', name:'client'"));
		assertFalse(Pattern.compile("(?i)gson|guice|okhttp").matcher(build).find());
		assertEquals("rootProject.name = 'osrsplan-sync'", Files.readString(Path.of("settings.gradle")).trim());
	}

	@Test
	public void licenseAndIcon() throws Exception
	{
		String license = Files.readString(Path.of("LICENSE")).replace("\r\n", "\n");
		assertTrue(license.startsWith("BSD 2-Clause License\n\nCopyright (c) 2026, OSRSPlan\n"));
		assertEquals("198603483f0293d1288051c782399d4b99e78b0efee2eff31ba00454d9fceb6a",
			okio.ByteString.encodeUtf8(license).sha256().hex());
		byte[] png = Files.readAllBytes(Path.of("src/main/resources", ICON));
		assertEquals(0x89504e470d0a1a0aL, ByteBuffer.wrap(png).getLong());
		BufferedImage icon = ImageIO.read(new ByteArrayInputStream(png));
		assertNotNull(icon);
		assertEquals(24, icon.getWidth());
		assertEquals(24, icon.getHeight());
	}

	@Test
	public void everySettingRequiresExplicitConsent() throws Exception
	{
		OsrsplanSyncConfig defaults = new OsrsplanSyncConfig()
		{
		};
		Set<String> keys = new HashSet<>();
		for (Method method : OsrsplanSyncConfig.class.getDeclaredMethods())
		{
			ConfigItem item = method.getAnnotation(ConfigItem.class);
			if (item == null)
			{
				continue;
			}
			assertTrue(keys.add(item.keyName()));
			assertEquals(method.getName(), item.keyName());
			assertEquals(WARNING, item.warning());
			assertEquals(false, method.invoke(defaults));
			assertFalse(item.description(), item.description().contains("\u2014"));
			if (item.keyName().equals("linkToOsrsplan"))
			{
				assertEquals("Link to OSRSPlan", item.name());
			}
			assertEquals(item.keyName(), item.keyName().equals("linkToOsrsplan"), item.position() == 0);
			assertTrue(item.position() >= 0);
		}
		assertEquals(Set.of("linkToOsrsplan", "enableGeSync", "enableProgressSync"), keys);
	}

	private static final Pattern RESTRICTED = Pattern.compile(
		"Thread\\.sleep|java\\.lang\\.reflect|Class\\.forName|setAccessible|\\bUnsafe\\b|\\b(?:JNI|JNA|native)\\b|com\\.sun\\.jna|org\\.lwjgl"
		+ "|ProcessBuilder|\\bProcess\\b|Runtime(?:\\.getRuntime\\(\\))?\\.exec|ClassLoader|loadClass|System\\.load|java\\.beans\\.XMLDecoder"
		+ "|Object(?:Input|Output)Stream|HttpURLConnection|java\\.net\\.http|org\\.apache\\.http|Desktop\\.getDesktop|new(?:com\\.google\\.gson\\.)?Gson\\("
		+ "|awaitTermination|CountDownLatch|invokeAndWait|\\.execute\\(\\)|getItemContainer|getBoostedSkillLevel|getWorld\\(|getPlayers|getLocalPlayer"
		+ "|getWorldLocation|getLocalLocation|getEquipment|ChatMessage|StatChanged|TradeScreen|InventoryID|ExamplePlugin|ExampleConfig"
		+ "|\\.interrupt\\(|System\\.getenv|\\bRuntime\\b|java\\.lang\\.management|KeyboardFocusManager|java\\.awt\\.Robot|LinkBrowser(?:\\.|::)open"
		+ "|hopToWorld|menuAction|Filepath\\.Unchecked|setCanSendPackets|runScript|CharStreams|logback|OkHttpClient(?:\\.Builder)?\\(|VarbitChanged"
		// Files are opened by RuneLite's Filepath only. These two name what it is asked to do.
		+ "|java\\.nio\\.file\\.(?!StandardCopyOption;|StandardOpenOption;)|FileSystemException|NoSuchFile|FileNotFound|java\\.io\\.(?:File|RandomAccess)");

	@Test
	public void productionSourcesRespectClientRestrictions() throws Exception
	{
		Path root = Path.of("src/main/java");
		assertTrue(Files.isRegularFile(root.resolve("com/osrsplan/sync/OsrsplanSyncPlugin.java")));
		try (Stream<Path> files = Files.walk(root))
		{
			for (Path path : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator)
			{
				String code = Files.readString(path).replaceAll("\\s+", "");
				Matcher bad = RESTRICTED.matcher(code);
				if (bad.find())
				{
					fail(path + ": " + bad.group());
				}
				assertFalse(path.toString(), code.contains(SERVICE));
				// Swing reads a text that starts with an html tag as markup, so each label says which of the two it is.
				String labels = code.replace("newJLabel(html(", "").replace("newJLabel(newImageIcon(", "")
					.replace("newJLabel(\"\",alignment);label.putClientProperty(\"html.disable\",Boolean.TRUE);", "")
					.replace("newJLabel(\"OSRSPlanSync\")", "");
				assertFalse(path.toString(), labels.contains("newJLabel("));
				if (!path.endsWith("OsrsplanSyncPanel.java"))
				{
					assertFalse(path.toString(), code.contains("<html"));
				}
			}
		}
	}

	// Fingerprints let the check inspect its own source without exceptions for the test suite.
	private static final Set<Long> RESERVED = Set.of(
		0x053ea4804ef1bb33L, 0x487b91042c7cf27aL, 0x3ed415e95f6813caL, 0xcc0b91e252b85f49L,
		0x2d73e9abc9b41214L, 0x810c27e766995438L, 0x8fc16909b082ae47L, 0x9a8e2c8e259e17c6L,
		0x9c9089489cc8708eL, 0xcfb6ed68d0448155L, 0x1b6405d1ef5a8161L, 0x693b286515bd1dd0L,
		0x57de4cf40144bdf7L, 0xd4f0bc5a29de06b5L, 0xc857d09db23e6822L, 0x7d3194f79e645c42L,
		0x5d72436256ada538L, 0xd1d1e766147b7757L, 0xc70eca6b0f88f44dL, 0x5fabdd77d93d8acdL,
		0xd92f13c01f13a26aL, 0x7e9740a18d89aefaL, 0x0d085ff6beba403cL, 0x3ce7af66a344976fL);

	private static void inspect(String name, byte[] content) throws Exception
	{
		String text = (name + "\n" + new String(content, StandardCharsets.ISO_8859_1)).replace('\\', '/').toLowerCase(Locale.ROOT)
			// The name of a request header, and of the constant for it.
			.replace("user-agent", "").replace("user_agent", "");
		assertFalse(name, text.contains("com." + "example") || text.contains("com/" + "example"));
		byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
		MessageDigest sha = MessageDigest.getInstance("SHA-256");
		for (int width : new int[]{3, 4, 5, 6, 7, 9, 10, 11, 13, 22})
		{
			for (int i = 0; i <= bytes.length - width; i++)
			{
				if (bytes[i] < 'a' || bytes[i] > 'z')
				{
					continue;
				}
				sha.update(bytes, i, width);
				if (RESERVED.contains(ByteBuffer.wrap(sha.digest()).getLong()))
				{
					fail(name + ": reserved text at byte " + i);
				}
			}
		}
	}

	@Test
	public void publicFilesContainOnlyDistributionContent() throws Exception
	{
		for (String name : List.of("README.md", "PROTOCOL.md", "TESTING.md", "LICENSE", "runelite-plugin.properties", "build.gradle", "settings.gradle"))
		{
			inspect(name, Files.readAllBytes(Path.of(name)));
		}
		try (Stream<Path> files = Files.walk(Path.of("src")))
		{
			for (Path path : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator)
			{
				String name = path.toString().replace('\\', '/');
				assertFalse(name, name.endsWith(SERVICE) || name.endsWith(".class") || name.contains(".tmp"));
				inspect(name, Files.readAllBytes(path));
			}
		}
	}

	@Test
	public void jarContainsOnlyJavaElevenProductionClassesAndIcon() throws Exception
	{
		Path main = Path.of("build/classes/java/main");
		Set<String> expected = new HashSet<>();
		try (Stream<Path> files = Files.walk(main))
		{
			files.filter(Files::isRegularFile).forEach(p -> expected.add(main.relativize(p).toString().replace('\\', '/')));
		}
		assertTrue(expected.contains("com/osrsplan/sync/OsrsplanSyncPlugin.class"));
		try (JarFile jar = new JarFile("build/libs/osrsplan-sync.jar"))
		{
			assertNull(jar.getEntry(SERVICE));
			assertNotNull(jar.getEntry(ICON));
			for (JarEntry entry : (Iterable<JarEntry>) jar.stream()::iterator)
			{
				String name = entry.getName();
				byte[] data;
				try (InputStream in = jar.getInputStream(entry))
				{
					data = in.readAllBytes();
				}
				inspect(name, data);
				assertFalse(name, name.contains(".tmp"));
				if (entry.isDirectory() || name.equals("META-INF/MANIFEST.MF"))
				{
					continue;
				}
				if (name.equals(ICON))
				{
					assertArrayEquals(Files.readAllBytes(Path.of("src/main/resources", ICON)), data);
					continue;
				}
				assertTrue(name, name.startsWith("com/osrsplan/sync/") && name.endsWith(".class") && expected.remove(name));
				assertFalse(name, name.matches(".*(?:Test|Fixture|SyncLauncher)(?:\\$.*)?\\.class"));
				assertEquals(name, 55, ByteBuffer.wrap(data).getShort(6));
				assertArrayEquals(name, Files.readAllBytes(main.resolve(name)), data);
			}
		}
		assertTrue(expected.toString(), expected.isEmpty());
	}

	private static String example(String protocol, Scope scope)
	{
		String heading = "### `" + scope.path + "`\n";
		assertTrue(protocol.contains(heading));
		String section = protocol.substring(protocol.indexOf(heading) + heading.length()).split("\n##", 2)[0];
		Matcher block = Pattern.compile("(?ms)^```json\n(.+?)\n```$").matcher(section);
		assertTrue(scope.path, block.find());
		String json = block.group(1);
		assertFalse(block.find());
		assertEquals(json, GSON.fromJson(json, JsonObject.class).toString());
		return json;
	}

	/** A game in which only one value can be read. */
	private static int only(int id, int readable, int value)
	{
		if (id != readable)
		{
			throw new IllegalStateException();
		}
		return value;
	}

	@Test
	public void documentedRequestsMatchBothUploadFormats() throws Exception
	{
		String readme = Files.readString(Path.of("README.md")).replace("\r\n", "\n");
		String protocol = Files.readString(Path.of("PROTOCOL.md")).replace("\r\n", "\n");
		String testing = Files.readString(Path.of("TESTING.md")).replace("\r\n", "\n");
		assertEquals("https://osrsplan.com", ApiOrigin.PRODUCTION.base);
		assertTrue(protocol.contains("`" + ApiOrigin.PRODUCTION.base + "`"));
		assertTrue(readme.contains(WARNING));
		assertTrue(readme.contains("**Link to OSRSPlan**"));
		// The README is shown to players on runelite.net: no build steps, no request formats.
		for (String word : List.of("gradle", "checklist", "developer client", "```", "/api/"))
		{
			assertFalse(word, readme.toLowerCase(Locale.ROOT).contains(word));
		}
		for (String path : List.of("/api/oauth/device/code", "/connect", "/connect/runelite", "/api/oauth/token", "/api/oauth/revoke", "/api/ge/sync", "/api/progress/sync", "/ge"))
		{
			assertTrue(path, protocol.contains("`" + path + "`"));
		}
		assertTrue(testing.contains("./gradlew clean check build") && testing.contains("./gradlew run"));
		JsonObject row = GeWire.observation(WHEN, "change", GeWire.snapshot(0, offer(2)));
		row.addProperty("sequence", "9");
		JsonArray rows = new JsonArray();
		rows.add(row);
		JsonObject upload = new JsonObject();
		upload.addProperty("turn", "7");
		upload.add("observations", rows);
		assertEquals(upload.toString(), example(protocol, Scope.GE));
		assertEquals(24, ProgressMapping.SKILLS.size());
		ProgressSnapshot snapshot = ProgressSnapshot.read(skill -> skill == Skill.HITPOINTS ? 20000 : 10000,
			quest -> quest.getId() == 17 ? QuestState.FINISHED : quest.getId() == 4 ? QuestState.IN_PROGRESS : null,
			id -> id == VarbitID.IRONMAN ? 1 : only(id, VarbitID.ATJUN_EASY_BANANA, 5), id -> id == VarPlayerID.CA_TASK_COMPLETED_20 ? 1 : only(id, VarPlayerID.ATJUN_TASKS_4, 1 << 3),
			WHEN, ProgressMapping.ACTIVE).orElseThrow();
		assertEquals(snapshot.json("0", 1), example(protocol, Scope.PROGRESS));
	}

	@Test
	public void resetClearsWorldAndLoadingFlags() throws Exception
	{
		paired("ge:write");
		local = new CharacterBindingGuard(GameState.LOADING, HASH, Set.of(WorldType.PVP));
		sync.contextChanged();
		Field loading = PairingCoordinator.class.getDeclaredField("loading");
		loading.setAccessible(true);
		assertTrue(loading.getBoolean(sync));
		assertTrue(sync.view().geBlocked);
		sync.disconnect();
		assertFalse(loading.getBoolean(sync));
		assertFalse(sync.view().geBlocked);
	}

	private static GrandExchangeOffer offer(int filled)
	{
		return new GrandExchangeOffer()
		{
			@Override
			public GrandExchangeOfferState getState()
			{
				return GrandExchangeOfferState.BUYING;
			}
			@Override
			public int getItemId()
			{
				return 4151;
			}
			@Override
			public long getPrice()
			{
				return 2050000;
			}
			@Override
			public int getTotalQuantity()
			{
				return 5;
			}
			@Override
			public int getQuantitySold()
			{
				return filled;
			}
			@Override
			public long getSpent()
			{
				return filled * 2000000L;
			}
		};
	}

	private GrandExchangeOffer[] openOffers()
	{
		GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
		Arrays.fill(offers, offer(0));
		sync.attachGe(new GeCollector(sync, this, Runnable::run, CLOCK, () -> offers));
		paired("ge:write");
		for (int tick = 0; tick < 3; tick++)
		{
			sync.gameTick();
		}
		assertEquals(8, sync.view().pendingGe);
		return offers;
	}

	private static boolean shows(OsrsplanSyncPanel panel, String text)
	{
		for (Component c : panel.getComponents())
		{
			if (c instanceof JButton && text.equals(((JButton)c).getText()))
			{
				return true;
			}
			if (c instanceof JPanel)
			{
				for (Component label : ((JPanel)c).getComponents())
				{
					if (label instanceof JLabel && text.equals(((JLabel)label).getText()))
					{
						return true;
					}
				}
			}
		}
		return false;
	}

	@Test
	public void panelPausesImmediatelyButDefersRetryButton() throws Exception
	{
		openOffers();
		last().respond(503, "");
		advance(6000);
		last().respond(503, "");
		advance(11000);
		assertEquals(5, calls.size());
		SwingUtilities.invokeAndWait(() -> {
			OsrsplanSyncPanel panel = new OsrsplanSyncPanel(sync, link);
			try
			{
				assertTrue(shows(panel, "Active"));
				last().respond(503, "");
				panel.render();
				assertTrue(shows(panel, "Paused"));
				assertFalse(shows(panel, "Active"));
				assertFalse(shows(panel, "Retry GE sync"));
				advance(21000);
				panel.render();
				assertTrue(shows(panel, "Paused"));
				assertTrue(shows(panel, "Retry GE sync"));
			}
			finally
			{
				panel.close();
			}
		});
	}

	@Test
	public void reloadOverflowReopensAllEightSlotsFromOneSample()
	{
		GrandExchangeOffer[] offers = openOffers();
		for (int i = 0; i < 247; i++)
		{
			GrandExchangeOfferChanged change = new GrandExchangeOfferChanged();
			change.setSlot(0);
			change.setOffer(offer(1 + i % 2));
			sync.offerChanged(change);
		}
		assertEquals(255, sync.view().pendingGe);
		local = new CharacterBindingGuard(GameState.LOADING, HASH, Set.of());
		sync.contextChanged();
		Arrays.fill(offers, offer(3));
		local = new CharacterBindingGuard(GameState.LOGGED_IN, HASH, Set.of());
		sync.gameTick();
		last().respond(200, "{\"acceptedThrough\":\"8\",\"receivedAt\":1700000001,\"reconcile\":false,\"turn\":\"3\"}");
		JsonArray rows = GSON.fromJson(last().body, JsonObject.class).getAsJsonArray("observations");
		assertEquals(9, rows.size());
		assertEquals("gap", rows.get(0).getAsJsonObject().get("marker").getAsString());
		for (int slot = 0; slot < 8; slot++)
		{
			JsonObject row = rows.get(slot + 1).getAsJsonObject();
			assertEquals("baseline", row.get("marker").getAsString());
			assertEquals(GeWire.snapshot(slot, offers[slot]), row.get("offer"));
		}
		assertEquals(9, sync.view().pendingGe);
	}
}
