package rt4;

import static org.junit.Assert.assertEquals;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

/** Adding a character you already have from the client: its name and own password to /api/characters/link, once. */
public class AcademyCharactersTest {
	private static HttpServer world(int status, String answer, List<Map<?, ?>> asked) throws Exception {
		return world("/api/characters/link", status, answer, asked);
	}

	private static HttpServer world(String path, int status, String answer, List<Map<?, ?>> asked) throws Exception {
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext(path, ex -> {
			asked.add(new Gson().fromJson(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), Map.class));
			byte[] b = answer.getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(status, b.length);
			ex.getResponseBody().write(b);
			ex.close();
		});
		s.start();
		return s;
	}

	@Test
	public void anAddedCharacterJoinsTheListAndARefusalSaysWhoseItIs() throws Exception {
		List<Map<?, ?>> asked = new ArrayList<>();
		HttpServer ok = world(200, "{\"account\":\"zander\",\"characters\":[{\"name\":\"zander\",\"world\":\"express\",\"worldId\":6,\"number\":2},"
			+ "{\"name\":\"lumbyfisher\",\"world\":\"express\",\"worldId\":6,\"number\":2,\"driver\":\"nobody\"}]}", asked);
		BlockingQueue<String> done = new ArrayBlockingQueue<>(1);
		try {
			AcademyCharacters.link("http://127.0.0.1:" + ok.getAddress().getPort(), "zander", "T0ken", "lumbyfisher", "hunter22", why -> done.add(why == null ? "ok" : why));
			assertEquals("ok", done.poll(5, TimeUnit.SECONDS));
		} finally {
			ok.stop(0);
		}
		assertEquals("zander", asked.get(0).get("player"));
		assertEquals("T0ken", asked.get(0).get("token"));
		assertEquals("lumbyfisher", asked.get(0).get("character"));
		assertEquals("hunter22", asked.get(0).get("characterPassword"));
		assertEquals("lumbyfisher", AcademyCharacters.list.get(1).name);

		HttpServer refused = world(409, "{\"error\":\"lumbyfisher belongs to account greenthumb; unlink it there first\"}", asked);
		try {
			AcademyCharacters.link("http://127.0.0.1:" + refused.getAddress().getPort(), "zander", "T0ken", "lumbyfisher", "hunter22", why -> done.add(why == null ? "ok" : why));
			assertEquals("lumbyfisher belongs to account greenthumb; unlink it there first", done.poll(5, TimeUnit.SECONDS));
		} finally {
			refused.stop(0);
		}
		assertEquals("the list stands", 2, AcademyCharacters.list.size());
	}

	/** Deleting a character from the login screen: each of its worlds by name@world, its name as the confirm, with the
	 *  account's token and password; the account's list after it is the world's. */
	@Test
	public void aDeletedCharacterGoesFromEachOfItsWorlds() throws Exception {
		List<Map<?, ?>> asked = new ArrayList<>();
		HttpServer ok = world("/api/characters/delete", 200, "{\"ok\":true,\"characters\":[{\"name\":\"zander\",\"world\":\"express\",\"worldId\":6,\"number\":2,\"driver\":\"nobody\"}]}", asked);
		AcademyCharacters.Group gwen = AcademyCharacters.groups(java.util.Arrays.asList(
			new AcademyCharacters.Char("gwen", "express", 6, 2, 40, 500, false, "nobody"),
			new AcademyCharacters.Char("gwen", "normal", 5, 1, 3, 34, false, "nobody"))).get(0);
		BlockingQueue<Map<?, ?>> done = new ArrayBlockingQueue<>(1);
		try {
			AcademyCharacters.delete("http://127.0.0.1:" + ok.getAddress().getPort(), "zander", "T0ken", gwen, "hunter22", "", done::add);
			assertEquals(true, done.poll(5, TimeUnit.SECONDS).get("ok"));
		} finally {
			ok.stop(0);
		}
		assertEquals(2, asked.size());
		assertEquals("gwen@express", asked.get(0).get("character"));
		assertEquals("gwen@normal", asked.get(1).get("character"));
		assertEquals("gwen", asked.get(1).get("confirm"));
		assertEquals("T0ken", asked.get(1).get("token"));
		assertEquals("hunter22", asked.get(1).get("password"));
		assertEquals("zander", AcademyCharacters.list.get(0).name);
	}

	/** One group a character: its main world (the most progress) first, a never-played stub last (its combat and total
	 *  the lists show). */
	@Test
	public void aCharacterIsOneGroupWithItsMostProgressedWorldFirst() {
		AcademyCharacters.Char stub = new AcademyCharacters.Char("greenthumb", "normal", 5, 1, 3, 0, false, "nobody");
		AcademyCharacters.Char beta = new AcademyCharacters.Char("greenthumb", "beta", 9, 4, 3, 34, false, "nobody");
		AcademyCharacters.Char main = new AcademyCharacters.Char("greenthumb", "express", 6, 2, 138, 2443, false, "nobody");
		AcademyCharacters.Char gwen = new AcademyCharacters.Char("gwen", "express", 6, 2, 3, 34, true, "you");
		java.util.List<AcademyCharacters.Group> gs = AcademyCharacters.groups(java.util.Arrays.asList(stub, beta, gwen, main));
		assertEquals(2, gs.size());
		assertEquals("greenthumb", gs.get(0).name);
		assertEquals(java.util.Arrays.asList(main, beta, stub), gs.get(0).worlds);
		assertEquals(main, gs.get(0).main());
		assertEquals(true, AcademyCharacters.stub(stub) && AcademyCharacters.stub(beta) && !AcademyCharacters.stub(gwen));
	}

	/** Character first, then the world: choosing a world plays the chosen character there; one with no save there is
	 *  made there first; the one already played there is nothing to do; with none chosen, the hopper's own hop. */
	@Test
	public void choosingAWorldPlaysTheChosenCharacterThere() {
		java.util.List<AcademyCharacters.Char> chars = java.util.Arrays.asList(
			new AcademyCharacters.Char("zander", "express", 6, 2, 126, 2000, true, "you"),
			new AcademyCharacters.Char("zander", "normal", 5, 1, 40, 500, false, "nobody"),
			new AcademyCharacters.Char("gwen", "express", 6, 2, 3, 34, false, "nobody"));
		assertEquals(AcademyCharacters.Plan.HOP, AcademyCharacters.plan(null, "zander", 6, true, chars, 5));
		assertEquals(AcademyCharacters.Plan.NOTHING, AcademyCharacters.plan("zander", "zander", 6, true, chars, 6));
		assertEquals("its other world: played there", AcademyCharacters.Plan.PLAY, AcademyCharacters.plan("zander", "zander", 6, true, chars, 5));
		assertEquals("another character on this world: a hop as it", AcademyCharacters.Plan.PLAY, AcademyCharacters.plan("gwen", "zander", 6, true, chars, 6));
		assertEquals("a world it has no save on: made there, then played", AcademyCharacters.Plan.MAKE_THEN_PLAY, AcademyCharacters.plan("gwen", "zander", 6, true, chars, 5));
		assertEquals("from the login screen, its own world plays it", AcademyCharacters.Plan.PLAY, AcademyCharacters.plan("zander", "zander", 6, false, chars, 6));
	}

	@Test
	public void aWorldTheProxyCannotReachReadsAsPlainWords() throws Exception {
		List<Map<?, ?>> asked = new ArrayList<>();
		String down = "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32000,\"data\":{\"restarting\":true,\"retry_after\":30},"
			+ "\"message\":\"the world is restarting for an update: call again in 30 s; your character and task are kept\"}}";
		HttpServer s = world("/api/characters", 503, down, asked);
		try {
			Map<?, ?> m = AcademyCharacters.post("http://127.0.0.1:" + s.getAddress().getPort() + "/api/characters", AcademyCharacters.map("player", "a", "token", "t"));
			assertEquals("The world is restarting. Try again in a minute.", m.get("error"));
		} finally {
			s.stop(0);
		}
		assertEquals("The world did not answer. Try again.", AcademyCharacters.plain(new Gson().fromJson("{\"error\":{\"code\":-32000}}", Map.class)).get("error"));
		assertEquals("no such account", AcademyCharacters.plain(new Gson().fromJson("{\"error\":\"no such account\"}", Map.class)).get("error"));
	}
}
