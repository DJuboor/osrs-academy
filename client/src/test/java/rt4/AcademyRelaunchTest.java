package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Before;
import org.junit.Test;

/** A staged update is moved in whole with the jar before it kept, taken out again when it does not start, and the client started as it was (AcademyRelaunch). */
public class AcademyRelaunchTest {
	private File dir, jar, staged;
	private final String java = AcademyRelaunch.java(System.getProperty("java.home"), System.getProperty("os.name", "").startsWith("Windows"));
	private long gone; // the pid of a process that has ended: the client that handed over

	private static void write(File f, String s) throws Exception {
		Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
	}

	private static String read(File f) throws Exception {
		return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
	}

	private File file(String name) {
		return new File(dir, name);
	}

	@Before
	public void up() throws Exception {
		Process ended = new ProcessBuilder(java, "-version").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		ended.waitFor();
		gone = ended.pid();
		AcademyRelaunch.patienceMs = 500;
		dir = Files.createTempDirectory("labrelaunch").toFile();
		jar = file("client.jar");
		staged = file(AcademyUpdate.STAGED);
		write(jar, "the old build");
		write(file("client.jar.sig"), "the old build's signature");
		write(staged, "the new build");
		write(file(AcademyUpdate.STAGED + ".sig"), "the new build's signature");
	}

	@Test
	public void theStagedJarMovesInWholeAndTheOneBeforeItIsKept() throws Exception {
		AcademyRelaunch.swap(jar, staged);
		assertEquals("the new build", read(jar));
		assertEquals("the Mac launcher runs only a jar whose signature is beside it", "the new build's signature", read(file("client.jar.sig")));
		assertEquals("the new build", read(staged));
		assertEquals("the rollback copy", "the old build", read(file("client.jar.old")));
		assertEquals("the old build's signature", read(file("client.jar.old.sig")));
		assertEquals("nothing half-written is left", 0, dir.list((d, n) -> n.endsWith(".part")).length);
	}

	@Test
	public void aMacAppKeepsItsNameAndIconInTheDock() throws Exception {
		File home = file("My Game.app/Contents/runtime/Contents/Home/bin"), icon = file("My Game.app/Contents/Resources/AppIcon.icns");
		assertTrue(home.mkdirs() && icon.getParentFile().mkdirs());
		write(icon, "icon");
		List<String> again = Arrays.asList(new File(home, "java").getPath(), "-jar", "client.jar");
		List<String> docked = AcademyRelaunch.dock(again);
		assertEquals(Arrays.asList(again.get(0), "-Xdock:name=My Game", "-Xdock:icon=" + icon.getPath(), "-jar", "client.jar"), docked);
		assertEquals("not twice", docked, AcademyRelaunch.dock(docked));
		List<String> elsewhere = Arrays.asList("/usr/lib/jvm/bin/java", "-jar", "client.jar");
		assertEquals(elsewhere, AcademyRelaunch.dock(elsewhere));
	}

	@Test
	public void aJarWithoutASignatureLeavesNoneBehind() throws Exception {
		assertTrue(file("client.jar.sig").delete()); // the app's own jar, which the Mac launcher takes as it is
		write(file("client.jar.old.sig"), "an earlier update's");
		AcademyRelaunch.swap(jar, staged);
		assertFalse("the rollback copy carries no other jar's signature", file("client.jar.old.sig").exists());
		AcademyRelaunch.rollback(jar);
		assertEquals("the old build", read(jar));
		assertFalse(file("client.jar.sig").exists());
	}

	@Test
	public void aSwapThatCannotBeDoneLeavesTheJarAsItWas() throws Exception {
		assertTrue(staged.delete());
		try {
			AcademyRelaunch.swap(jar, staged);
			fail("swapped nothing in");
		} catch (java.io.IOException expected) {
		}
		assertEquals("the old build", read(jar));
		assertEquals("the old build's signature", read(file("client.jar.sig")));
		assertEquals(0, dir.list((d, n) -> n.endsWith(".part")).length);
	}

	@Test
	public void rollbackPutsTheOldJarAndItsSignatureBack() throws Exception {
		AcademyRelaunch.swap(jar, staged);
		AcademyRelaunch.rollback(jar);
		assertEquals("the old build", read(jar));
		assertEquals("the old build's signature", read(file("client.jar.sig")));
	}

	@Test
	public void rollbackWithNothingToGoBackToSaysSo() throws Exception {
		try {
			AcademyRelaunch.rollback(jar);
			fail("rolled back to nothing");
		} catch (java.io.IOException expected) {
		}
		assertEquals("the old build", read(jar));
	}

	@Test
	public void aNewBuildThatStaysUpIsKeptAndItsStagedCopyGoes() throws Exception {
		// "the client": a JVM that ends well at once (closed by the player inside the watch is no failure)
		assertTrue(AcademyRelaunch.apply(gone, jar, staged, Arrays.asList(java, "-version"), 30_000));
		assertEquals("the new build", read(jar));
		assertEquals("the old build", read(file("client.jar.old")));
		assertFalse(staged.exists());
		assertFalse(file(AcademyUpdate.STAGED + ".sig").exists());
		assertTrue(AcademyRelaunch.failed(dir).isEmpty());
	}

	@Test
	public void aNewBuildThatEndsWithAnErrorAtOnceIsRolledBackAndNotTriedAgain() throws Exception {
		String sha = AcademyUpdate.sha256(staged);
		// "the client": a JVM that cannot start (no such jar)
		assertFalse(AcademyRelaunch.apply(gone, jar, staged, Arrays.asList(java, "-jar", file("missing.jar").getPath()), 30_000));
		assertEquals("the old build", read(jar));
		assertEquals("the old build's signature", read(file("client.jar.sig")));
		assertEquals(Collections.singleton(sha), AcademyRelaunch.failed(dir));
		assertFalse("no launcher moves it in at the next start", staged.exists());
	}

	@Test
	public void aStagedJarThatCannotBeMovedInChangesNothingAndIsNotTriedAgain() throws Exception {
		String sha = AcademyUpdate.sha256(staged);
		assertTrue(jar.delete());
		assertTrue(jar.mkdir()); // nothing moves over a folder
		assertFalse(AcademyRelaunch.apply(gone, jar, staged, Arrays.asList(java, "-version"), 30_000));
		assertEquals(Collections.singleton(sha), AcademyRelaunch.failed(dir));
	}

	@Test
	public void theClientStartsAgainWithTheJavaTheOptionsAndTheArgumentsItHad() {
		List<String> again = AcademyRelaunch.command("/app/runtime/bin/java", Arrays.asList("-Xdock:name=OSRS Academy", "-Dacademy.driver=5300"), jar, new String[]{"--config", "config.json"});
		assertEquals(Arrays.asList("/app/runtime/bin/java", "-Xdock:name=OSRS Academy", "-Dacademy.driver=5300", "-jar", jar.getPath(), "--config", "config.json"), again);
		List<String> helper = AcademyRelaunch.helper("/app/runtime/bin/java", 41, jar, staged, again);
		assertEquals("the swap runs from the staged jar, with no window", Arrays.asList("/app/runtime/bin/java", "-Djava.awt.headless=true", "-cp", staged.getPath(), "rt4.AcademyRelaunch", "41", jar.getPath(), staged.getPath()),
			helper.subList(0, 8));
		assertEquals(again, helper.subList(8, helper.size()));
		assertTrue("Windows: no console window", AcademyRelaunch.java("C:\\game\\runtime", true).endsWith("javaw.exe"));
	}

	@Test
	public void theHandoffIsTakenOnceAndOnlyWhileFresh() throws Exception {
		AcademyRelaunch.Handoff h = new AcademyRelaunch.Handoff();
		h.x = 40;
		h.y = 60;
		h.w = 900;
		h.h = 700;
		h.account = "Zander";
		h.character = "zander_2";
		h.world = 6;
		AcademyRelaunch.leave(dir, h, 1_000_000);
		assertFalse("never the token: Remember me's file holds it", read(file(AcademyRelaunch.HANDOFF)).contains("token"));
		AcademyRelaunch.Handoff got = AcademyRelaunch.take(dir, 1_004_000);
		assertNotNull(got);
		assertEquals(900, got.w);
		assertEquals(700, got.h);
		assertEquals(40, got.x);
		assertTrue(got.resumes());
		assertEquals("zander_2", got.character);
		assertEquals(6, got.world);
		assertNull("taken once", AcademyRelaunch.take(dir, 1_004_000));
		AcademyRelaunch.leave(dir, h, 1_000_000);
		assertNull("left by a relaunch that never came: an ordinary start", AcademyRelaunch.take(dir, 1_000_000 + AcademyRelaunch.FRESH_MS + 1));
		assertFalse(file(AcademyRelaunch.HANDOFF).exists());
		write(file(AcademyRelaunch.HANDOFF), "{not json");
		assertNull(AcademyRelaunch.take(dir, 1_000_000));
		AcademyRelaunch.Handoff title = new AcademyRelaunch.Handoff();
		AcademyRelaunch.leave(dir, title, 1_000_000);
		assertFalse("the title screen: nothing to log back in", AcademyRelaunch.take(dir, 1_000_000).resumes());
	}

	@Test
	public void aClientFromBeforeTheRenameFindsItsUpdateHelper() throws Exception {
		// an old client starts its update as `java -cp client.jar.new rt4.LabRelaunch ...`: that main is still here
		assertEquals(void.class, Class.forName("rt4.LabRelaunch").getMethod("main", String[].class).getReturnType());
	}
}
