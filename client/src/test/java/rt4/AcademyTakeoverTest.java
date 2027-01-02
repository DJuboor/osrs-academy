package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** A second client started under a player (AcademyTakeover): how it is started, from which file, and when it is tried. */
public class AcademyTakeoverTest {
	/** The second client's own options never reach the third, or a relaunch: they name a client that has gone. */
	@Test
	public void theNextClientIsStartedAsThePlayersOwnWas() {
		File client = new File("/game/client.jar"), copy = new File("/game/client-run-abc.jar");
		String[] args = {"--config", "config.json"};
		List<String> first = Arrays.asList("-Xmx768m", "-Dacademy.driver=5300");
		List<String> second = AcademyTakeover.command("java", first, client, copy, args);
		assertEquals(Arrays.asList("java", "-Xmx768m", "-Dacademy.driver=5300", "-Dacademy.takeover=true", "-Dacademy.jar=/game/client.jar", "-jar", "/game/client-run-abc.jar", "--config", "config.json"), second);
		assertEquals(first, AcademyTakeover.own(second.subList(1, 5)));
	}

	@Test
	public void theNewClientRunsFromACopyOfTheCheckedJar() throws Exception {
		File dir = Files.createTempDirectory("takeover").toFile();
		byte[] jar = "the new build".getBytes("US-ASCII");
		String sha = AcademyUpdate.sha256(jar);
		File copy = AcademyTakeover.copy(dir, jar, sha);
		assertEquals(sha, AcademyUpdate.sha256(copy));
		Files.write(copy.toPath(), "something else".getBytes("US-ASCII"));
		assertEquals("a file of that name that is not it is not run", sha, AcademyUpdate.sha256(AcademyTakeover.copy(dir, jar, sha)));
		File old = AcademyTakeover.copy(dir, "an old build".getBytes("US-ASCII"), AcademyUpdate.sha256("an old build".getBytes("US-ASCII")));
		long later = System.currentTimeMillis() + 25 * 3600_000L;
		AcademyTakeover.clean(dir, copy, later);
		assertTrue("the running one stays", copy.isFile());
		assertFalse(old.exists());
	}

	@Test
	public void aBuildIsTriedThreeTimesAndNeverIntoARestart() {
		long now = 1_000_000L;
		assertTrue(AcademyTakeover.due("a", now, 0));
		assertFalse("the world restarts in 30 s", AcademyTakeover.due("a", now, 30 * 50));
		assertTrue("in 90 s", AcademyTakeover.due("a", now, 90 * 50));
		for (int i = 0; i < 3; i++) {
			assertTrue(AcademyTakeover.due("a", now, 0));
			AcademyTakeover.started();
			assertFalse("one at a time", AcademyTakeover.due("a", now, 0));
			assertEquals("the last one is told to the player", i == 2, AcademyTakeover.ended(now));
			assertFalse("not at once again", AcademyTakeover.due("a", now, 0));
			now += 3 * 60_000L;
		}
		assertFalse(AcademyTakeover.due("a", now, 0));
		assertTrue("the next build has its own tries", AcademyTakeover.due("b", now, 0));
	}

	/** HD's start anew in the restored window: the frames of the one before it, and those while the map loads again, are not the game drawn whole. */
	@Test
	public void theOtherClientGoesOnlyOnceHdHasDrawnTheGameAnew() {
		int n = 0;
		for (int i = 0; i < 50; i++) {
			n = AcademyTakeover.whole(n, false, true);
		}
		assertEquals(0, n);
		n = AcademyTakeover.whole(n, true, true);
		assertEquals(1, n);
		assertEquals("the map loads", 0, AcademyTakeover.whole(n, true, false));
		for (int i = 1; i < AcademyTakeover.WHOLE; i++) {
			n = AcademyTakeover.whole(n, true, true);
		}
		assertEquals(AcademyTakeover.WHOLE, n);
	}
}
