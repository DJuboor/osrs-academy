package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AcademyLoginTokenTest {
	/** A stand-in for the world's routes: a token only with the right key and login secret; revoke answers for the token it handed out. */
	private static HttpServer world(List<String> seen) throws Exception {
		HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		s.createContext("/api/login-token", ex -> {
			String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			seen.add(ex.getRequestURI() + " " + ex.getRequestHeaders().getFirst("X-Academy-Key") + " " + body);
			String answer;
			int code = 200;
			if (ex.getRequestURI().getPath().endsWith("/revoke")) {
				answer = "{\"revoked\": " + body.contains("T0k3nT0k3nT0k3nT0k3n") + "}";
			} else if ("00000000deadbeef".equals(ex.getRequestHeaders().getFirst("X-Academy-Key")) && SECRET.equals(ex.getRequestHeaders().getFirst("X-Academy-Login"))) {
				answer = "{\"token\": \"T0k3nT0k3nT0k3nT0k3n\"}";
			} else {
				answer = "{\"error\": \"this player's session key is needed\"}";
				code = 401;
			}
			byte[] out = answer.getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(code, out.length);
			ex.getResponseBody().write(out);
			ex.close();
		});
		s.start();
		return s;
	}

	private static final String SECRET = "0123456789abcdef0123456789abcdef";

	/** A token is asked for with the session key, the login's secret and the player's name; a refused or broken answer is no token. */
	@Test
	public void aTokenComesOnlyWithTheSessionKeyAndLoginSecret() throws Exception {
		List<String> seen = new ArrayList<>();
		HttpServer s = world(seen);
		String base = "http://127.0.0.1:" + s.getAddress().getPort();
		try {
			assertEquals("T0k3nT0k3nT0k3nT0k3n", AcademyLoginToken.issue(base, "big_boss", "00000000deadbeef", SECRET, "Mac OS X"));
			assertTrue(seen.get(0), seen.get(0).startsWith("/api/login-token?player=big_boss 00000000deadbeef {\"device\":\"Mac OS X\"}"));
			assertNull(AcademyLoginToken.issue(base, "big_boss", "0000000000000001", SECRET, "Mac OS X"));
			assertNull("the key alone, as an eavesdropper reads it off the varps", AcademyLoginToken.issue(base, "big_boss", "00000000deadbeef", "", "Mac OS X"));
			assertNull(AcademyLoginToken.issue("http://127.0.0.1:1", "big_boss", "00000000deadbeef", SECRET, "Mac OS X"));
		} finally {
			s.stop(0);
		}
	}

	/** Every login draws a new secret of 32 hex digits. */
	@Test
	public void everyLoginDrawsANewSecret() {
		String a = AcademySession.newLoginSecret();
		assertTrue(a, a.matches("[0-9a-f]{32}"));
		assertEquals(a, AcademySession.loginSecret());
		assertFalse(a.equals(AcademySession.newLoginSecret()));
	}

	/** Removing an account sends its token to be revoked, with no session key (the player is logged out). */
	@Test
	public void revokeSendsTheTokenItself() throws Exception {
		List<String> seen = new ArrayList<>();
		HttpServer s = world(seen);
		String base = "http://127.0.0.1:" + s.getAddress().getPort();
		try {
			assertTrue(AcademyLoginToken.revoke(base, "woox", "T0k3nT0k3nT0k3nT0k3n"));
			assertEquals("/api/login-token/revoke null {\"player\":\"woox\",\"token\":\"T0k3nT0k3nT0k3nT0k3n\"}", seen.get(0));
			assertFalse(AcademyLoginToken.revoke(base, "woox", "AAAAAAAAAAAAAAAAAAAA"));
		} finally {
			s.stop(0);
		}
	}
}
