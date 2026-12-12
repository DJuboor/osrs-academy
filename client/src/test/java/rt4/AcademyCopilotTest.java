package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyCopilotTest {
	/** The tab asks only while logged in (a client at the title screen has no session key: the world refuses it), and
	 *  refusals in a row wait 2, 4, 8 ... seconds before the next, an answer going back to the plain interval. */
	@Test
	public void asksOnlyWhileLoggedInAndBacksOffAfterRefusals() {
		Player me = new Player();
		me.username = JagString.of("copilot");
		PlayerList.self = me; // a logout leaves the last player here
		int was = client.gameState;
		try {
			client.gameState = 10;
			AcademyCopilot.answered(true, 0);
			assertFalse("a logged-out client asked", AcademyCopilot.due(60_000));
			client.gameState = 30;
			assertTrue(AcademyCopilot.due(1_500));
			AcademyCopilot.answered(false, 10_000);
			assertFalse(AcademyCopilot.due(11_999));
			assertTrue(AcademyCopilot.due(12_000));
			AcademyCopilot.answered(false, 12_000);
			assertFalse(AcademyCopilot.due(15_999));
			assertTrue(AcademyCopilot.due(16_000));
			AcademyCopilot.answered(true, 16_000);
			assertTrue(AcademyCopilot.due(17_500));
		} finally {
			PlayerList.self = null;
			client.gameState = was;
			AcademyCopilot.answered(true, 0);
		}
	}

	/** A client watching another character asks nothing: the co-pilot is the watched player's, and the world refuses the
	 *  watcher's key for it (401). The watch's end asks again. */
	@Test
	public void asksNothingWhileWatching() {
		Player me = new Player();
		me.username = JagString.of("rook");
		PlayerList.self = me;
		int was = client.gameState;
		try {
			client.gameState = 30;
			AcademyCopilot.answered(true, 0);
			AcademyWatch.start(new String[] {"--config", "config.json", "--watch", "Rook@express"});
			assertFalse("a watching client asked", AcademyCopilot.due(60_000));
			AcademyWatch.loggedOutByPlayer();
			assertTrue(AcademyCopilot.due(60_000));
		} finally {
			AcademyWatch.loggedOutByPlayer();
			PlayerList.self = null;
			client.gameState = was;
			AcademyCopilot.answered(true, 0);
		}
	}

	/** The tab's online/offline is the world's /api/copilot/health "online"; a body that does not say leaves it unknown. */
	@Test
	public void theStatusLineIsTheHealthRoutesOnline() {
		assertEquals(Boolean.TRUE, AcademyCopilot.online("{\"online\":true,\"dispatcher\":true,\"model\":true}"));
		assertEquals(Boolean.FALSE, AcademyCopilot.online("{\"online\":false,\"dispatcher\":true,\"model\":false}"));
		assertNull(AcademyCopilot.online("{}"));
		assertNull(AcademyCopilot.online("<html>502 Bad Gateway</html>"));
		assertEquals("Co-pilot online", AcademyCopilot.status(true));
		assertEquals("Co-pilot offline: its model isn't running", AcademyCopilot.status(false));
	}

	/** My AI: the player's own AI shows as connected whatever the world's co-pilot does, a world with neither says where
	 *  to connect one, and the copied line is Claude Code's, with the world's /mcp and no token (it signs in). */
	@Test
	public void myAiCopiesItsSetupAndShowsAsConnected() {
		assertEquals("Your AI is connected", AcademyCopilot.status(false, true));
		assertEquals("Co-pilot online", AcademyCopilot.status(true, false));
		assertEquals("No AI here: connect yours under My AI", AcademyCopilot.status(false, false));
		assertTrue("one paste connects Claude Code and starts it waiting for goals", AcademyCopilot.claudeCommand("https://w6.example").endsWith(" && claude \"" + AcademyCopilot.START + "\""));
		assertEquals("a token, no calls: what to ask it", "Your AI is set up: in its chat, say \"take my goal\"", AcademyCopilot.status(false, false, true));
		assertEquals("Your AI is connected", AcademyCopilot.status(false, true, true));
		assertTrue(AcademyCopilot.claudeCommand("https://play.example").startsWith(
			"claude mcp remove runescape; claude mcp add --scope user --transport http runescape https://play.example/mcp && "));
	}

	/** My AI copies each app's setup for the world (no page to open), and names each connected AI: the player's own by
	 *  its client, a machine by its name and model; signed in but not calling says so. */
	@Test
	public void myAiCopiesEachAppsSetupAndNamesTheConnectedAis() {
		String w = "https://w6.example";
		assertEquals("https://w6.example/mcp", AcademyCopilot.mcpUrl(w));
		assertEquals("{\"mcpServers\":{\"runescape\":{\"url\":\"https://w6.example/mcp\"}}}", AcademyCopilot.cursorJson(w));
		assertEquals("uvx --from \"git+https://github.com/DJuboor/osrs-academy#subdirectory=research/agents\" osrs-agent copilot --world https://w6.example", AcademyCopilot.ownCommand(w));
		assertEquals("Your AI: Claude (connected)", AcademyCopilot.aiLine(ai("Claude", "player", null, true)));
		assertEquals("spark: Qwen3.6-35B (connected)", AcademyCopilot.aiLine(ai("spark", "manager", "Qwen3.6-35B", true)));
		assertEquals("spark (signed in)", AcademyCopilot.aiLine(ai("spark", "manager", null, false)));
		AcademyCopilot.Device v = new AcademyCopilot.Device();
		v.machine = "spark";
		v.what = "run your agents and be your co-pilot";
		v.from = "203.0.113.9";
		assertEquals("spark, from 203.0.113.9, asks to run your agents and be your co-pilot.", AcademyCopilot.deviceAsk(v));
	}

	private static AcademyCopilot.Ai ai(String name, String kind, String model, boolean connected) {
		AcademyCopilot.Ai a = new AcademyCopilot.Ai();
		a.name = name;
		a.kind = kind;
		a.model = model;
		a.connected = connected;
		return a;
	}
}
