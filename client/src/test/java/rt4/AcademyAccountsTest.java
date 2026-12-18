package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import org.junit.Test;

public class AcademyAccountsTest {
	private static File dir() throws Exception {
		File d = Files.createTempDirectory("accounts").toFile();
		new File(d, "title").mkdirs();
		return d;
	}

	private static String read(File dir) throws Exception {
		return new String(Files.readAllBytes(new File(dir, AcademyAccounts.FILE).toPath()), StandardCharsets.UTF_8);
	}

	/** An older client's last-login.json gives its name, once; its kept password is dropped with the file. */
	@Test
	public void lastLoginIsTakenOverWithoutItsPassword() throws Exception {
		File d = dir();
		Files.write(new File(d, AcademyAccounts.OLD_FILE).toPath(), "{\"username\": \"zander\", \"remember\": true, \"password\": \"hunter22\"}\n".getBytes(StandardCharsets.UTF_8));
		AcademyAccounts a = AcademyAccounts.load(d, "h:7");
		assertEquals(1, a.all("h:7").size());
		assertEquals("zander", a.all("h:7").get(0).name);
		assertNull(a.all("h:7").get(0).token);
		assertFalse(new File(d, AcademyAccounts.OLD_FILE).exists());
		assertFalse(read(d).contains("hunter22"));
		assertTrue(a.oneClick("h:7").isEmpty());
	}

	/** The file holds tokens: only this user may read or write it. */
	@Test
	public void theFileIsTheUsersAlone() throws Exception {
		File d = dir();
		AcademyAccounts a = AcademyAccounts.load(d, "h:7");
		a.played("h:7", "Woox", 1L);
		a.setToken("h:7", "woox", "A".repeat(20));
		a.save(d);
		assertEquals(EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
			Files.getPosixFilePermissions(new File(d, AcademyAccounts.FILE).toPath()));
		AcademyAccounts again = AcademyAccounts.load(d, "h:7");
		assertEquals("A".repeat(20), again.oneClick("h:7").get(0).token);
	}

	/** The last account played is first; each world keeps its own; removing one hands back its token for the world to revoke. */
	@Test
	public void accountsAreKeptPerWorldMostRecentFirst() {
		AcademyAccounts a = AcademyAccounts.parse("{}");
		a.played("h:7", "Woox", 1L);
		a.played("h:7", "Zander", 2L);
		a.setToken("h:7", "Zander", "Z".repeat(20));
		a.played("h:7", "woox", 3L);
		List<AcademyAccounts.Account> all = a.all("h:7");
		assertEquals("Woox", all.get(0).name);
		assertEquals(3L, all.get(0).lastPlayed);
		assertEquals(2, all.size());
		assertEquals(1, a.oneClick("h:7").size());
		assertTrue(a.all("h:8").isEmpty());
		assertEquals("Z".repeat(20), a.remove("h:7", "zander"));
		assertNull(a.find("h:7", "Zander"));
		assertNull(a.remove("h:7", "nobody"));
	}

	/** Worlds that take the same logins keep one list: Beta shows Express's accounts, and the file remembers the group
	 *  for the next start. A world outside the group keeps its own. */
	@Test
	public void aGroupsWorldsShareOneList() throws Exception {
		File d = dir();
		AcademyAccounts a = AcademyAccounts.load(d, "h:6");
		a.played("h:6", "Woox", 1L);
		a.setToken("h:6", "Woox", "W".repeat(20));
		a.played("h:9", "woox", 5L); // logged in on Beta before the client knew the group: no token there
		a.played("h:7", "Dev", 2L);
		assertTrue(a.group(java.util.Arrays.asList("h:5", "h:6", "h:9")));
		assertFalse(a.group(java.util.Arrays.asList("h:5", "h:6", "h:9")));
		for (String w : new String[] {"h:5", "h:6", "h:9"}) {
			assertEquals(1, a.all(w).size());
			assertEquals("W".repeat(20), a.oneClick(w).get(0).token);
			assertEquals(5L, a.all(w).get(0).lastPlayed);
		}
		assertEquals("Dev", a.all("h:7").get(0).name);
		a.save(d);
		AcademyAccounts again = AcademyAccounts.load(d, "h:9");
		assertEquals("Woox", again.oneClick("h:9").get(0).name);
	}

	/** A broken file is a fresh start, not a crash at the title screen; Remember me starts ticked. */
	@Test
	public void aBrokenFileIsAFreshStart() {
		AcademyAccounts a = AcademyAccounts.parse("{not json");
		assertTrue(a.all("h:7").isEmpty());
		assertTrue(a.remember());
	}

	/** On Windows the tokens leave the game's folder for %LOCALAPPDATA%\OSRS Academy, moved once; elsewhere they stay. */
	@Test
	public void windowsKeepsTheTokensInLocalAppData() throws Exception {
		File here = dir(), local = Files.createTempDirectory("localappdata").toFile();
		Files.write(new File(here, AcademyAccounts.FILE).toPath(), "{\"worlds\": {}}".getBytes(StandardCharsets.UTF_8));
		assertEquals(here, AcademyAccounts.dir("Mac OS X", local.getPath(), here));
		File win = AcademyAccounts.dir("Windows 11", local.getPath(), here);
		assertEquals(new File(local, "OSRS Academy"), win);
		assertTrue(new File(win, AcademyAccounts.FILE).isFile());
		assertFalse(new File(here, AcademyAccounts.FILE).exists());
		assertEquals(win, AcademyAccounts.dir("Windows 11", local.getPath(), here)); // and again, with nothing left to move
	}

	/** Another server's client keeps its tokens in a folder of its own name (config.json's brand). */
	@Test
	public void anotherServersClientKeepsItsOwnFolder() throws Exception {
		File here = dir(), local = Files.createTempDirectory("localappdata").toFile();
		GlobalJsonConfig.instance = new GlobalJsonConfig();
		GlobalJsonConfig.instance.brand = "Example World";
		try {
			assertEquals(new File(local, "Example World"), AcademyAccounts.dir("Windows 11", local.getPath(), here));
		} finally {
			GlobalJsonConfig.instance = null;
		}
	}

	/** The token that stands in for a two-factor code here is kept for the computer, with no account's name beside it. */
	@Test
	public void thisComputersTokenIsKeptAndNamesNoAccount() {
		AcademyAccounts a = AcademyAccounts.parse("{}");
		assertEquals("", a.computer());
		a.setComputer("abcdefghijklmnopqrstuvwxyz012345");
		AcademyAccounts again = AcademyAccounts.parse(a.json());
		assertEquals("abcdefghijklmnopqrstuvwxyz012345", again.computer());
		assertEquals(0, again.all("host:6").size());
	}
}
