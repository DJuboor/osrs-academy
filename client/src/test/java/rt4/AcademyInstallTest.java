package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The Windows client's place of its own: copied there whole, started from there, and nothing of the download changed (AcademyInstall). */
public class AcademyInstallTest {
	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();
	private File home;

	@Before
	public void up() {
		home = new File(tmp.getRoot(), "local/Rooscape/Game");
	}

	private static void write(File f, String s) throws Exception {
		f.getParentFile().mkdirs();
		Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
	}

	private static String read(File f) throws Exception {
		return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
	}

	/** A download of build [stamp] in a folder with the player's own things, whose game runs [script]. */
	private File download(String name, long stamp, String script) throws Exception {
		File dir = tmp.newFolder(name);
		File java = new File(dir, "runtime/bin/javaw.exe");
		write(java, "#!/bin/sh\necho " + stamp + " \"$PWD\" \"$@\" >> \"$0.ran\"\n" + script + "\n");
		assertTrue(java.setExecutable(true));
		write(new File(dir, "runtime/lib/modules"), "java " + stamp);
		write(new File(dir, "sprites/a/b.png"), "picture");
		write(new File(dir, "title/logo.png"), "logo");
		write(new File(dir, "title/accounts.json"), "a login");
		write(new File(dir, "config.json"), "{}");
		write(new File(dir, "holiday.jpg"), "not the game's");
		try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(new File(dir, "client.jar").toPath()))) {
			z.putNextEntry(new ZipEntry("academy-stamp.txt"));
			z.write((stamp + "\n").getBytes(StandardCharsets.US_ASCII));
		}
		return dir;
	}

	/** Copied files lose Unix's x bit, which Windows does not have. */
	private void put(File from) throws Exception {
		AcademyInstall.put(from, home);
		assertTrue(new File(home, "runtime/bin/javaw.exe").setExecutable(true));
	}

	@Test
	public void theGameAloneIsCopiedAndTheDownloadStaysAsItWas() throws Exception {
		File dir = download("Desktop", 5, "");
		assertEquals(-1, AcademyInstall.stamp(home));
		put(dir);
		assertEquals(5, AcademyInstall.stamp(home));
		assertEquals("java 5", read(new File(home, "runtime/lib/modules")));
		assertEquals("picture", read(new File(home, "sprites/a/b.png")));
		assertFalse("only the game", new File(home, "holiday.jpg").exists());
		assertFalse("no saved login", new File(home, "title/accounts.json").exists());
		assertEquals("a login", read(new File(dir, "title/accounts.json")));
		assertEquals("nothing half-done is left", Collections.singletonList("Game"), java.util.Arrays.asList(home.getParentFile().list()));
	}

	@Test
	public void aNewerDownloadTakesItsPlaceWhole() throws Exception {
		put(download("one", 5, ""));
		write(new File(home, "client.jar.old"), "left");
		put(download("two", 6, ""));
		assertEquals(6, AcademyInstall.stamp(home));
		assertEquals("java 6", read(new File(home, "runtime/lib/modules")));
		assertEquals(1, home.getParentFile().list().length);
	}

	@Test
	public void aGameThatIsNotWholeIsNoGame() throws Exception {
		put(download("one", 5, ""));
		assertTrue(new File(home, "installed.txt").delete()); // the copy was cut off
		assertEquals(-1, AcademyInstall.stamp(home));
		put(download("two", 5, ""));
		write(new File(home, "client.jar"), "cut");
		assertEquals(-1, AcademyInstall.stamp(home));
	}

	@Test
	public void anyOtherFolderStartsTheInstalledGameWithItsOwnArguments() throws Exception {
		Assume.assumeFalse(System.getProperty("os.name").startsWith("Windows")); // the stand-in for javaw.exe is a script
		put(download("one", 6, ""));
		File old = download("old", 5, "");
		write(new File(old, AcademyRelaunch.HANDOFF), "{}");
		assertTrue(AcademyInstall.moved(old, home, 5, new String[]{"--config", "config.json"}));
		assertEquals("an older download does not replace it", 6, AcademyInstall.stamp(home));
		String ran = read(new File(home, "runtime/bin/javaw.exe.ran"));
		assertTrue(ran, ran.startsWith("6 " + home.getCanonicalPath()) && ran.trim().endsWith("-jar client.jar --config config.json"));
		assertTrue("the login an update picks up goes along", new File(home, AcademyRelaunch.HANDOFF).isFile());
		assertFalse(new File(old, AcademyRelaunch.HANDOFF).exists());
	}

	@Test
	public void aGameThatDoesNotStartThereIsPlayedFromHere() throws Exception {
		put(download("one", 6, "exit 3"));
		File old = download("old", 5, ""), ran = new File(home, "runtime/bin/javaw.exe.ran");
		assertFalse(AcademyInstall.moved(old, home, 5, new String[0]));
		assertTrue(ran.delete());
		assertFalse("not tried again at every start", AcademyInstall.moved(old, home, 5, new String[0]));
		assertFalse(ran.exists());
		File failed = new File(home.getParentFile(), AcademyInstall.FAILED);
		assertTrue(failed.setLastModified(System.currentTimeMillis() - 25 * 60 * 60_000L));
		assertFalse(AcademyInstall.moved(old, home, 5, new String[0]));
		assertTrue("but a day later it is", ran.exists());
	}

	@Test
	public void theInstalledGamePlaysAndASecondClickWaitsForTheFirst() throws Exception {
		put(download("one", 6, ""));
		assertFalse("it is the one to play", AcademyInstall.moved(home, home, 6, new String[0]));
		try (java.nio.channels.FileChannel c = AcademyRelaunch.lock(home.getParentFile(), 0)) {
			assertTrue("another is at it and opens the game", AcademyInstall.moved(download("old", 5, ""), home, 5, new String[0]));
		}
		assertFalse(new File(home, "runtime/bin/javaw.exe.ran").exists());
	}

	@Test
	public void onlyThisGamesPinsThatLeadElsewhereAreChanged() throws Exception {
		File bar = tmp.newFolder("TaskBar");
		String[] words = {"C:\\Users\\Zoë\\AppData\\Local\\Rooscape\\Game", "Rooscape.Client"};
		Files.write(new File(bar, "Rooscape.lnk").toPath(), ("C:\\Downloads\\rooscape" + words[1]).getBytes(StandardCharsets.UTF_16LE));
		Files.write(new File(bar, "Here.lnk").toPath(), (words[0] + words[1]).getBytes(StandardCharsets.UTF_16LE));
		Files.write(new File(bar, "Chrome.lnk").toPath(), "C:\\Chrome".getBytes(StandardCharsets.UTF_16LE));
		assertEquals(Collections.singletonList(new File(bar, "Rooscape.lnk")), AcademyShortcut.stale(bar, words, words[1]));
		assertTrue(AcademyShortcut.stale(new File(bar, "none"), words, words[1]).isEmpty());
	}
}
