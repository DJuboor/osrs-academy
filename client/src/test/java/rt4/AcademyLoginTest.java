package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyLoginTest {
	@Test
	public void theShrineCanShowTheOppositeBank() {
		assertTrue(AcademyLogin.CAPABILITIES.indexOf('Z') >= 0);
		assertTrue(AcademyLogin.CAPABILITIES.indexOf('F') >= 0);
		for (int delta = -32; delta <= 31; delta++) {
			assertEquals(delta, Protocol.signedNpcOffset(delta & 63));
		}
	}

	/** The create window checks 530's rules before it asks the world, with the world's own reply codes. */
	@Test
	public void theCreateWindowChecksTheWorldsRules() {
		assertNull(AcademyLogin.createProblem("Zander", "hunter22", "hunter22"));
		assertEquals(30, AcademyLogin.createReply("Zander", "abcd"));
		assertEquals(30, AcademyLogin.createReply("Zander", "a".repeat(51)));
		assertEquals(2, AcademyLogin.createReply("Zander", "hunter-22"));
		assertEquals(2, AcademyLogin.createReply("Zander", "Dapper-Quiz7 flank! ~{|}\\\"'"));
		assertEquals(2, AcademyLogin.createReply("Zander", "a".repeat(AcademyLogin.PASSWORD_MAX)));
		assertEquals(31, AcademyLogin.createReply("Zander", "hunter22 "));
		assertEquals(31, AcademyLogin.createReply("Zander", " hunter22"));
		assertEquals(31, AcademyLogin.createReply("Zander", "h\u00fcnter22"));
		assertEquals(33, AcademyLogin.createReply("Big Boss", "BIGBOSS"));
		assertEquals(33, AcademyLogin.createReply("Big Boss", "big boss"));
		assertEquals("The passwords do not match.", AcademyLogin.createProblem("Zander", "hunter22", "hunter23"));
		assertEquals("Names are 1-12 letters, numbers and spaces.", AcademyLogin.createProblem("Zander!", "hunter22", "hunter22"));
		assertEquals("Names are 1-12 letters, numbers and spaces.", AcademyLogin.createProblem("thirteenchars", "hunter22", "hunter22"));
	}

	/** The world's answers read as the box shows them; a made account has none. */
	@Test
	public void theWorldsAnswersAreNamed() {
		assertNull(AcademyLogin.createMessage(2));
		assertTrue(AcademyLogin.createMessage(20).startsWith("That username is not available."));
		assertTrue(AcademyLogin.createMessage(38).startsWith("Too many new accounts from here today."));
		assertEquals("Passwords must be 5 to 50 characters.", AcademyLogin.createMessage(30));
		assertEquals("Passwords may use letters, numbers, symbols and\nspaces, but not start or end with a space.", AcademyLogin.createMessage(31));
	}

	/** The login's and the create window's fields take every printable ASCII key, a password to the world's longest. */
	@Test
	public void aPasswordFieldTakesSymbolsAndSpacesToTheWorldsLongest() {
		for (int c = 32; c < 127; c++) {
			assertTrue(AcademyLogin.typeable(c, 0, false));
		}
		assertFalse(AcademyLogin.typeable(31, 0, false));
		assertFalse(AcademyLogin.typeable(127, 0, false));
		assertFalse(AcademyLogin.typeable(252, 0, false));
		assertTrue(AcademyLogin.typeable('!', AcademyLogin.PASSWORD_MAX - 1, false));
		assertFalse(AcademyLogin.typeable('!', AcademyLogin.PASSWORD_MAX, false));
		assertFalse(AcademyLogin.typeable('a', 12, true));
		StringBuilder pasted = new StringBuilder("ab");
		AcademyLogin.paste(pasted, "c\u00e9d!\t e" + "x".repeat(60), false);
		assertEquals("abcd! e" + "x".repeat(AcademyLogin.PASSWORD_MAX - 7), pasted.toString());
		assertEquals("a long password stays inside the box", 16, AcademyLogin.stars(AcademyLogin.PASSWORD_MAX).length());
		assertEquals(7, AcademyLogin.stars(7).length());
	}

	/** Every reply the world sends has its words (core.auth.AuthResponse, by its position): 14 is the world updating,
	 *  9 too many connections from an address, not the login server offline (not "code 14"). */
	@Test
	public void everyReplyTheWorldSendsHasItsWords() {
		assertEquals("The world is being updated. Try again in a minute.", AcademyLogin.loginMessage(14, "x"));
		assertEquals("Too many connections from your address. Please try again later.", AcademyLogin.loginMessage(9, "x"));
		assertEquals("Login server offline. Please try again.", AcademyLogin.loginMessage(8, "x"));
		for (int reply = 3; reply <= 21; reply++) {
			assertFalse("reply " + reply, AcademyLogin.loginMessage(reply, "refused").startsWith("Login failed, code"));
		}
		assertEquals("The world could not read that login. Please try again.", AcademyLogin.loginMessage(0, "x"));
		assertEquals("refused", AcademyLogin.loginMessage(6, "refused"));
		assertTrue(AcademyLogin.loginMessage(24, "x").startsWith("Enter the code"));
		assertTrue(AcademyLogin.loginMessage(25, "x").startsWith("That code is not right."));
	}

	/** The code's field takes an app's digits and a recovery code, and the client tells the world it can ask for one. */
	@Test
	public void aCodesFieldTakesDigitsAndARecoveryCode() {
		for (char c : "123456 abcde-FGHJK".toCharArray()) {
			assertTrue(AcademyLogin.codeKey(c, 0));
		}
		for (char c : "\n_!\u00e9".toCharArray()) {
			assertFalse(AcademyLogin.codeKey(c, 0));
		}
		assertFalse(AcademyLogin.codeKey('1', 16));
		assertTrue(AcademyLogin.CAPABILITIES.indexOf('C') >= 0);
		assertTrue(AcademyLinks.DISCORD.startsWith("https://discord.gg/"));
	}

	@Test
	public void theDiscordButtonOpensTheConfigsDiscordElseTheCommunitys() {
		GlobalJsonConfig was = GlobalJsonConfig.instance;
		try {
			GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson("{}", GlobalJsonConfig.class);
			assertEquals(AcademyLinks.DISCORD, GlobalJsonConfig.discordUrl());
			GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson("{\"discord_url\": \"https://discord.gg/abc\"}", GlobalJsonConfig.class);
			assertEquals("https://discord.gg/abc", GlobalJsonConfig.discordUrl());
		} finally {
			GlobalJsonConfig.instance = was;
		}
	}
}
