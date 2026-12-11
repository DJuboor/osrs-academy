package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;
import java.util.Random;
import org.junit.Test;

public class AcademyBugReportTest {
	@Test
	public void onlyBugIsTheClientsOwnCommand() {
		assertTrue(AcademyBugReport.command("::bug the door does nothing"));
		assertTrue(AcademyBugReport.command("::BUG the door does nothing"));
		assertFalse(AcademyBugReport.command("::bugs"));
		assertFalse(AcademyBugReport.command("::tele 3222 3218 0"));
	}

	/** A report's chat: public lines and the reporter's own clan lines, never a private message or another's clan line. */
	@Test
	public void theChatLeavesOutPrivateMessagesAndOthersClanLines() {
		Chat.add(JagString.of("Zander"), 2, JagString.of("hello all"));
		Chat.add(JagString.of("Zander"), 3, JagString.of("my pin is 1234"));
		Chat.add(JagString.of("Bug Hunter"), 6, JagString.of("to zander"));
		Chat.addClanChannelMessage(JagString.of("clan secret"), JagString.of("<img=1>Zander"), JagString.of("Clan"));
		Chat.addClanChannelMessage(JagString.of("my own clan line"), JagString.of("Bug Hunter"), JagString.of("Clan"));
		java.util.List<String> chat = AcademyBugReport.chat("bug_hunter");
		java.util.List<String> last = chat.subList(chat.size() - 2, chat.size());
		assertEquals(java.util.Arrays.asList("2 Zander: hello all", "9 Bug Hunter: my own clan line"), last);
		assertFalse(String.join("\n", chat).contains("1234") || String.join("\n", chat).contains("clan secret"));
	}

	/** The request: the text, the frame as a PNG of the same pixels, the client's output and what it knows. */
	@Test
	public void theBodyCarriesTheTextAPngOfTheFrameTheLogAndTheClientsView() throws Exception {
		int[] px = {0xff0000, 0x00ff00, 0x0000ff, 0xffffff, 0x123456, 0x000000};
		String longText = new String(new char[AcademyBugReport.TEXT_MAX + 100]).replace('\0', 'x');
		byte[] body = AcademyBugReport.body(AcademyBugReport.FEATURE, "bugger", longText, Collections.singletonMap("renderer", "software"), "started\n", px, 3, 2);
		Map<?, ?> m = new Gson().fromJson(new String(body, StandardCharsets.UTF_8), Map.class);
		assertEquals("bugger", m.get("player"));
		assertEquals("a feature request is tagged", "feature", m.get("kind"));
		assertEquals("anything else is a bug report", "bug", new Gson().fromJson(new String(AcademyBugReport.body("?", "bugger", "x", null, "", px, 3, 2), StandardCharsets.UTF_8), Map.class).get("kind"));
		assertTrue("room for a long report", AcademyBugReport.TEXT_MAX >= 4000);
		assertEquals(AcademyBugReport.TEXT_MAX, ((String) m.get("text")).length());
		assertEquals("started\n", m.get("log"));
		assertEquals("software", ((Map<?, ?>) m.get("client")).get("renderer"));
		BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode((String) m.get("screen"))));
		assertEquals(3, img.getWidth());
		int[] back = img.getRGB(0, 0, 3, 2, null, 0, 3);
		for (int i = 0; i < px.length; i++) {
			assertEquals(px[i], back[i] & 0xffffff);
		}
	}

	/** The Report a bug box takes a line as long as a report's text, not the chatbox input's 80 characters (the test
	 *  client's report through F12 was cut at "eighty charact"). */
	@Test
	public void theBoxTakesAReportsWholeLine() {
		String[] got = new String[1];
		AcademyPrompt.open("Report a bug", "", AcademyBugReport.TEXT_MAX, v -> got[0] = v, null);
		String line = new String(new char[AcademyBugReport.TEXT_MAX + 20]).replace('\0', 'y');
		for (int at = 0; at < line.length(); at += 100) { // a frame's keys at most fill the queue
			int n = Math.min(100, line.length() - at);
			for (int i = 0; i < n; i++) {
				InterfaceList.keyCodes[i] = 0;
				InterfaceList.keyChars[i] = line.charAt(at + i);
			}
			InterfaceList.keyQueueSize = n;
			AcademyPrompt.keys();
		}
		InterfaceList.keyCodes[0] = Keyboard.KEY_ENTER;
		InterfaceList.keyQueueSize = 1;
		AcademyPrompt.keys();
		assertEquals(AcademyBugReport.TEXT_MAX, got[0].length());
		AcademyPrompt.open("Name", "", v -> got[0] = v, null);
		assertEquals("other prompts keep the chatbox input's 80", 80, AcademyPrompt.max());
		AcademyPrompt.close();
	}

	/** GL reads the bottom row first. */
	@Test
	public void glRowsComeTopFirst() {
		assertArrayEquals(new int[]{5, 6, 3, 4, 1, 2}, AcademyBugReport.flip(new int[]{1, 2, 3, 4, 5, 6}, 2, 3));
	}

	/** A frame whose PNG is past the cap goes at half size, again until it fits. */
	@Test
	public void aFrameTooBigIsHalvedUntilItFits() throws Exception {
		int w = 1600, h = 1200;
		int[] px = new int[w * h];
		Random r = new Random(1);
		for (int i = 0; i < px.length; i++) {
			px[i] = r.nextInt(0x1000000);
		}
		byte[] png = AcademyBugReport.png(px, w, h);
		assertTrue(png.length <= AcademyBugReport.PNG_MAX);
		assertEquals(800, javax.imageio.ImageIO.read(new ByteArrayInputStream(png)).getWidth());
	}

	/** The output's last lines are kept; a settings line naming a password is left out. */
	@Test
	public void theOutputsLastLinesAreKeptAndSecretsLeftOut() {
		AcademyBugReport.Tail tail = new AcademyBugReport.Tail(2);
		PrintStream out = new PrintStream(tail.tee(new java.io.ByteArrayOutputStream()), true);
		out.println("one");
		out.println("two");
		out.print("three\r\nfour");
		assertEquals("two\nthree\nfour", tail.tail());
		assertEquals("zoom=600\n(left out)\n", AcademyBugReport.redact("zoom=600\nrememberlogin.password=hunter2"));
	}

	private static final String NEED_KEY = "{\"error\":\"this player's session key is needed (X-Academy-Key)\"}";

	/** A world that reads each request and answers {status, json} for its X-Academy-Key. */
	private static com.sun.net.httpserver.HttpServer world(java.util.function.Function<String, Object[]> answer) throws java.io.IOException {
		com.sun.net.httpserver.HttpServer s = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext("/api/bugreport", ex -> {
			ex.getRequestBody().readAllBytes();
			Object[] a = answer.apply(ex.getRequestHeaders().getFirst("X-Academy-Key"));
			byte[] out = ((String) a[1]).getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().set("Content-Type", "application/json");
			ex.sendResponseHeaders((int) a[0], out.length);
			ex.getResponseBody().write(out);
			ex.close();
		});
		s.start();
		return s;
	}

	private static void key(int hi, int lo) {
		VarpDomain.varp[3996] = hi; // the session key's varps (AcademySession, the server's Access)
		VarpDomain.varp[3997] = lo;
	}

	/** A refusal shows the world's reason, a 401's too (it showed "the world answered 401": in fixed-length streaming
	 *  mode HttpURLConnection drops a 401's body). */
	@Test
	public void aRefusalShowsTheWorldsReason() throws Exception {
		com.sun.net.httpserver.HttpServer s = world(k -> new Object[]{401, NEED_KEY});
		try {
			key(0x12345678, 0x1abcdef0);
			String[] r = AcademyBugReport.post("http://127.0.0.1:" + s.getAddress().getPort() + "/api/bugreport", new byte[3000]);
			assertEquals("Bug report not sent: this player's session key is needed (X-Academy-Key)", r[0]);
		} finally {
			s.stop(0);
			key(0, 0);
		}
	}

	/** A key the world no longer holds (a client kept through the world's restart) is refused once; the world sends
	 *  the current key again (the server's Access) and the report goes with that. */
	@Test
	public void aStaleKeyIsRetriedOnceWithTheKeyTheWorldSendsAgain() throws Exception {
		java.util.List<String> seen = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
		com.sun.net.httpserver.HttpServer s = world(k -> {
			seen.add(k);
			if (!"0000000200000002".equals(k)) {
				key(2, 2); // the world's resend lands
				return new Object[]{401, NEED_KEY};
			}
			return new Object[]{200, "{\"id\":\"20261128-000000-bugger\"}"};
		});
		try {
			key(1, 1);
			String[] r = AcademyBugReport.post("http://127.0.0.1:" + s.getAddress().getPort() + "/api/bugreport", new byte[3000]);
			assertEquals(java.util.Arrays.asList("0000000100000001", "0000000200000002"), seen);
			assertEquals(null, r[0]);
			assertEquals("20261128-000000-bugger", r[1]);
		} finally {
			s.stop(0);
			key(0, 0);
		}
	}
}
