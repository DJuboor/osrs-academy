package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.After;
import org.junit.Test;

/** A world without AI play (config.json ai_play false): the client shows none of it; on, everything stays (AcademyAiPlay). */
public class AcademyAiPlayTest {
	private final GlobalJsonConfig was = GlobalJsonConfig.instance;

	@After
	public void back() {
		GlobalJsonConfig.instance = was;
	}

	private static void config(String json) {
		GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson(json, GlobalJsonConfig.class);
	}

	@Test
	public void onUnlessTheConfigSaysFalse() {
		GlobalJsonConfig.instance = null;
		assertTrue(AcademyAiPlay.on());
		config("{}");
		assertTrue(AcademyAiPlay.on());
		config("{\"ai_play\": true}");
		assertTrue(AcademyAiPlay.on());
		config("{\"ai_play\": false}");
		assertFalse(AcademyAiPlay.on());
	}

	@Test
	public void offNoCopilotCommandsAndMcpIsUnknown() {
		config("{\"ai_play\": false}");
		Component[][] saved = InterfaceList.components;
		java.util.function.Consumer<String> send = AcademyChat.send, say = AcademyChat.say;
		java.util.function.BooleanSupplier inClan = AcademyChat.inClan;
		List<String> sent = new java.util.ArrayList<>(), said = new java.util.ArrayList<>();
		try {
			InterfaceList.components = new Component[800][];
			AcademyChat.send = sent::add;
			AcademyChat.say = said::add;
			AcademyChat.inClan = () -> false;
			assertTrue(AcademyChat.matches("/cop").isEmpty());
			assertTrue(AcademyChat.matches("/mcp").isEmpty());
			assertTrue(AcademyChat.runCommand("/copilot chop some logs"));
			assertTrue(AcademyChat.runCommand("/mcp chop some logs"));
			assertTrue("nothing reaches the world", sent.isEmpty());
			assertEquals("Unknown command: /mcp (try /help)", said.get(said.size() - 1));
			said.clear();
			AcademyChat.runCommand("/help");
			String help = said.toString().toLowerCase();
			assertFalse(help, help.contains("co-pilot") || help.contains("copilot") || help.contains("/mcp"));
		} finally {
			InterfaceList.components = saved;
			AcademyChat.send = send;
			AcademyChat.say = say;
			AcademyChat.inClan = inClan;
			VarcDomain.varcstrs[1] = null;
		}
	}

	@Test
	public void onTheCopilotCommandsStay() {
		config("{}");
		assertFalse(AcademyChat.matches("/cop").isEmpty());
		assertTrue(java.util.Arrays.stream(AcademyChat.commands()).anyMatch(c -> "Co-pilot".equals(c[4])));
	}

	@Test
	public void offNoCopilotTabEvenFromAnAccountsSyncedSettingAndNoCopilotFill() {
		config("{\"ai_play\": false}");
		boolean shown = AcademyCopilot.shown;
		try {
			AcademySettings.take(java.util.Collections.singletonMap("Co-pilot tab", 1));
			AcademyCopilot.shown = true;
			assertFalse(AcademyCopilot.on());
		} finally {
			AcademyCopilot.shown = shown;
		}
		assertFalse(AcademyAiPlay.kind(1));
		assertTrue(AcademyAiPlay.kind(0) && AcademyAiPlay.kind(2) && AcademyAiPlay.kind(3) && AcademyAiPlay.kind(4));
		config("{}");
		assertTrue(AcademyAiPlay.kind(1));
	}

	@Test
	public void offTheCopilotsKeyOpensTheIgnoreList() {
		config("{\"ai_play\": false}");
		assertEquals(AcademyCopilot.TAB_NAME, AcademyHotkeys.TABS[8]);
		assertEquals("Ignore List", AcademyAiPlay.tabKey(AcademyHotkeys.TABS[8]));
		assertEquals("Friends List", AcademyAiPlay.tabKey("Friends List"));
		config("{}");
		assertEquals(AcademyCopilot.TAB_NAME, AcademyAiPlay.tabKey(AcademyHotkeys.TABS[8]));
	}

	@Test
	public void offNoSettingAPlayerSeesNamesAiPlay() {
		config("{\"ai_play\": false}");
		java.util.regex.Pattern words = java.util.regex.Pattern.compile("\\bAIs?\\b|co-?pilot|\\bagents?\\b|\\bMCP\\b|\\bRL\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
		for (AcademySettings.Setting s : AcademySettings.SETTINGS) {
			// the tab keys' names are read once, at launch after the config (AcademyAiPlay.tabKey: Co-pilot is the Ignore List's)
			String name = "Tab keys".equals(s.section) ? AcademyAiPlay.tabKey(s.name) : s.name;
			if (s.shown.getAsBoolean()) {
				assertFalse(name, words.matcher(name + " " + s.about + " " + s.section).find());
			}
		}
	}

	@Test
	public void offTheBotsAreBots() {
		config("{\"ai_play\": false}");
		assertEquals("trained bot", AcademyAiPlay.kindLabel("RL"));
		assertEquals("resident", AcademyAiPlay.kindLabel("resident"));
		assertEquals("Trained bot", AcademyNameIcons.label(AcademyNameIcons.RL_AGENT, 0));
		assertEquals("Resident bot", AcademyNameIcons.label(AcademyNameIcons.RESIDENT, 0));
		assertEquals(50610, AcademyNameIcons.sprite(AcademyNameIcons.RL_AGENT));
		assertEquals(50611, AcademyNameIcons.sprite(AcademyNameIcons.RESIDENT));
		assertEquals(50607, AcademyNameIcons.sprite(AcademyNameIcons.BOT));
		config("{}");
		assertEquals("RL", AcademyAiPlay.kindLabel("RL"));
		assertEquals("RL agent", AcademyNameIcons.label(AcademyNameIcons.RL_AGENT, 0));
		assertEquals(50608, AcademyNameIcons.sprite(AcademyNameIcons.RL_AGENT));
	}

	/** Off, the trained and resident bots' chips carry the scripted bot's B, each in its own colour. */
	@Test
	public void theBotsChipsSayB() throws Exception {
		java.io.File dir = new java.io.File("sprites/academy/name_icons");
		java.awt.image.BufferedImage bot = javax.imageio.ImageIO.read(new java.io.File(dir, "bot.png"));
		for (String chip : new String[] {"rl_bot.png", "resident_bot.png"}) {
			java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(dir, chip));
			assertEquals(chip, bot.getWidth(), img.getWidth());
			assertEquals(chip, bot.getHeight(), img.getHeight());
			for (int y = 0; y < bot.getHeight(); y++) {
				for (int x = 0; x < bot.getWidth(); x++) {
					assertEquals(chip + " at " + x + "," + y, bot.getRGB(x, y) == 0xffffffff, img.getRGB(x, y) == 0xffffffff);
				}
			}
		}
		String json = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("sprites/sprites.json")), java.nio.charset.StandardCharsets.UTF_8);
		assertTrue(json.contains("\"50610\": \"academy/name_icons/rl_bot.png\""));
		assertTrue(json.contains("\"50611\": \"academy/name_icons/resident_bot.png\""));
	}

	@Test
	public void theBrandNamesTheWindowAndTheInvite() {
		config("{}");
		assertEquals("OSRS Academy - Express - Zander", GameShell.windowTitle("Express", null, "Zander"));
		assertEquals("Play OSRS Academy with me: https://example.org/download", AcademyFriends.invite("https://example.org", null, null));
		config("{\"brand\": \"Rooscape\"}");
		assertEquals("Rooscape - Zander", GameShell.windowTitle("Rooscape", null, "Zander"));
		assertEquals("Rooscape - Express", GameShell.windowTitle("Express", null, null));
		assertEquals("Play Rooscape with me: https://example.org/download", AcademyFriends.invite("https://example.org", null, null));
	}
}
