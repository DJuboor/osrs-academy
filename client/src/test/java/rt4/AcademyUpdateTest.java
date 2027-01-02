package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** A player's client stages the world's jar beside itself only when it differs, its sha256 checks out and the ships' key signed it, and starts it only from the title screen (AcademyUpdate). */
public class AcademyUpdateTest {
	private HttpServer server;
	private String base;
	private File dir, jar;
	private final byte[] shipped = "the shipped client".getBytes(StandardCharsets.UTF_8);
	private String announced; // the sha256 the version route gives
	private final AtomicInteger downloads = new AtomicInteger();
	private final AtomicInteger fileDownloads = new AtomicInteger(); // of the jar from the files' host (update_url)
	private String notesAsked;
	private java.security.PublicKey realKey;
	private java.security.KeyPair ships; // the test's stand-in for the key `just ship` signs with
	private String sig; // the signature the version route gives, over "stamp:sha256"
	private String jarSig; // the signature over the jar alone ("sig"), which the Mac launcher checks again before it runs it
	private long stamp = 2000; // the build stamp the version route gives (this client's is 1000)
	private long realStamp;

	private static String sign(java.security.PrivateKey key, byte[] b) throws Exception {
		java.security.Signature s = java.security.Signature.getInstance("SHA256withRSA");
		s.initSign(key);
		s.update(b);
		return java.util.Base64.getEncoder().encodeToString(s.sign());
	}

	private static void reply(com.sun.net.httpserver.HttpExchange ex, byte[] b) throws java.io.IOException {
		ex.sendResponseHeaders(200, b.length);
		ex.getResponseBody().write(b);
		ex.close();
	}

	@Before
	public void up() throws Exception {
		announced = AcademyUpdate.sha256(shipped);
		java.security.KeyPairGenerator g = java.security.KeyPairGenerator.getInstance("RSA");
		g.initialize(2048);
		ships = g.generateKeyPair();
		realKey = AcademyUpdate.updateKey;
		AcademyUpdate.updateKey = ships.getPublic();
		sig = sign(ships.getPrivate(), (stamp + ":" + announced).getBytes(StandardCharsets.US_ASCII));
		jarSig = sign(ships.getPrivate(), shipped);
		realStamp = AcademyUpdate.stamp;
		AcademyUpdate.stamp = 1000;
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api/client/version", ex -> reply(ex, version(announced)));
		// the files a public host serves apart from the world (deploy/client_files.py): the same answer, the jar under its build
		server.createContext("/files/version.json", ex -> reply(ex, version(announced)));
		server.createContext("/files/abc1234/client.jar", ex -> {
			fileDownloads.incrementAndGet();
			reply(ex, shipped);
		});
		server.createContext("/api/client/jar", ex -> {
			downloads.incrementAndGet();
			reply(ex, shipped);
		});
		server.createContext("/api/client/notes", ex -> {
			notesAsked = ex.getRequestURI().getQuery();
			reply(ex, "{\"lines\":[\"the friends' client\",\"bank tabs\"]}".getBytes(StandardCharsets.UTF_8));
		});
		server.start();
		base = "http://127.0.0.1:" + server.getAddress().getPort();
		dir = Files.createTempDirectory("labupdate").toFile();
		jar = new File(dir, "client.jar");
		Files.write(jar.toPath(), "an older client".getBytes(StandardCharsets.UTF_8));
	}

	@After
	public void down() {
		server.stop(0);
		AcademyUpdate.updateKey = realKey;
		AcademyUpdate.stamp = realStamp;
	}

	private byte[] version(String sha256) {
		return ("{\"build\":\"abc1234\",\"sha256\":\"" + sha256 + "\",\"size\":" + shipped.length + ",\"stamp\":" + stamp + ",\"note\":\"bank tabs\"" + (sig == null ? "" : ",\"stamp_sig\":\"" + sig + "\"") + (jarSig == null ? "" : ",\"sig\":\"" + jarSig + "\"") + "}").getBytes(StandardCharsets.UTF_8);
	}

	private File staged() {
		return new File(dir, AcademyUpdate.STAGED);
	}

	@Test
	public void theFilesHostSendsTheUpdateAndTheWorldIsNotAsked() throws Exception {
		Map<?, ?> v = AcademyUpdate.check(base + "/files", base, jar, false);
		assertEquals("abc1234", v.get("build"));
		assertArrayEquals(shipped, Files.readAllBytes(staged().toPath()));
		assertEquals("the jar came from the files' host", 1, fileDownloads.get());
		assertEquals("never from the world", 0, downloads.get());
	}

	@Test
	public void aJarTheFilesHostSendsIsCheckedAsTheWorldsIs() throws Exception {
		sig = null; // unsigned: the host is trusted with nothing
		try {
			AcademyUpdate.check(base + "/files", base, jar, false);
			fail("staged");
		} catch (AcademyUpdate.NotTaken expected) {
			// refused, and the world, which offers the same, is not asked
		}
		assertFalse(staged().exists());
		assertEquals(0, fileDownloads.get() + downloads.get());
	}

	@Test
	public void aFilesHostThatDoesNotServeLeavesTheUpdateToTheWorld() throws Exception {
		assertEquals("abc1234", AcademyUpdate.check(base + "/nothing-here", base, jar, false).get("build"));
		assertArrayEquals(shipped, Files.readAllBytes(staged().toPath()));
		assertEquals(1, downloads.get());
		assertEquals("and a client with no files' host asks the world as before", "abc1234", AcademyUpdate.check(null, base, jar, false).get("build"));
	}

	@Test
	public void aFilesHostThatSaysThisAddressAsksTooOftenIsWaitedOnNotGoneAround() throws Exception {
		server.createContext("/busy/version.json", ex -> {
			ex.sendResponseHeaders(429, -1);
			ex.close();
		});
		try {
			AcademyUpdate.check(base + "/busy", base, jar, false);
			fail("staged");
		} catch (AcademyUpdate.Limited expected) {
			// the next check comes with its growing wait
		}
		assertFalse(staged().exists());
		assertEquals(0, downloads.get());
	}

	@Test
	public void aClientTheWorldRefusedAsksTheWorldWhenTheFilesAreBehindIt() throws Exception {
		// the files still name this client's own jar; the world, which refused it at login, has the newer one
		server.createContext("/behind/version.json", ex -> reply(ex, version(AcademyUpdate.sha256(jar))));
		assertNull("not refused: this client is current as far as the files say", AcademyUpdate.check(base + "/behind", base, jar, false));
		assertEquals(0, downloads.get());
		assertEquals("abc1234", AcademyUpdate.check(base + "/behind", base, jar, true).get("build"));
		assertEquals(1, downloads.get());
	}

	@Test
	public void anOlderJarStagesTheWorldsBesideItselfAndKeepsRunningItsOwn() throws Exception {
		Map<?, ?> v = AcademyUpdate.check(base, jar);
		assertEquals("abc1234", v.get("build"));
		assertArrayEquals(shipped, Files.readAllBytes(staged().toPath()));
		assertEquals("its signature beside it, for the Mac launcher", jarSig, new String(Files.readAllBytes(new File(dir, AcademyUpdate.STAGED + ".sig").toPath()), StandardCharsets.US_ASCII));
		assertEquals("an older client", new String(Files.readAllBytes(jar.toPath()), StandardCharsets.UTF_8));
		assertEquals("A client update is ready: bank tabs. It applies when you log out.", AcademyUpdate.readyLine(v));
		assertEquals("a later check before the swap finds it staged", "abc1234", AcademyUpdate.check(base, jar).get("build"));
		assertEquals("and downloads nothing", 1, downloads.get());
	}

	@Test
	public void aDownloadWhoseSha256IsNotTheWorldsIsNotStaged() throws Exception {
		announced = AcademyUpdate.sha256("something else".getBytes(StandardCharsets.UTF_8));
		try {
			AcademyUpdate.check(base, jar);
		} catch (java.io.IOException expected) {
			// refused
		}
		assertFalse(staged().exists());
		assertFalse(new File(dir, AcademyUpdate.STAGED + ".part").exists());
	}

	private void refused() {
		try {
			AcademyUpdate.check(base, jar);
			fail("staged");
		} catch (java.io.IOException expected) {
			// refused
		}
		assertFalse(staged().exists());
		assertFalse(new File(dir, AcademyUpdate.STAGED + ".part").exists());
	}

	@Test
	public void aJarOverTwiceThisOnesSizeIsNotStaged() throws Exception {
		Files.write(jar.toPath(), "old".getBytes(StandardCharsets.UTF_8)); // 6 bytes allowed; the world's is 18
		refused();
	}

	@Test
	public void anUnsignedJarIsNotStaged() {
		sig = null;
		refused();
	}

	@Test
	public void aJarSignedWithAnotherKeyIsNotStaged() throws Exception {
		java.security.KeyPairGenerator g = java.security.KeyPairGenerator.getInstance("RSA");
		g.initialize(2048);
		sig = sign(g.generateKeyPair().getPrivate(), (stamp + ":" + announced).getBytes(StandardCharsets.US_ASCII));
		refused();
	}

	@Test
	public void anOlderBuildSignedByTheShipsKeyIsNotStaged() throws Exception {
		// a rollback: a real ship's jar, older than this client
		stamp = 500;
		sig = sign(ships.getPrivate(), (stamp + ":" + announced).getBytes(StandardCharsets.US_ASCII));
		refused();
		assertEquals("nothing downloaded", 0, downloads.get());
	}

	@Test
	public void aStampTheShipsKeyDidNotSignIsNotStaged() throws Exception {
		// an older jar's signature, its stamp raised by the world
		sig = sign(ships.getPrivate(), (500 + ":" + announced).getBytes(StandardCharsets.US_ASCII));
		refused();
	}

	@Test
	public void aSignatureOverTheJarAloneIsNotEnough() throws Exception {
		// the format before stamps, which every jar shipped so far carries
		sig = sign(ships.getPrivate(), shipped);
		refused();
	}

	@Test
	public void aJarWhoseOwnSignatureIsNotTheShipsIsNotStaged() throws Exception {
		java.security.KeyPairGenerator g = java.security.KeyPairGenerator.getInstance("RSA");
		g.initialize(2048);
		jarSig = sign(g.generateKeyPair().getPrivate(), shipped);
		try {
			AcademyUpdate.check(base, jar);
			fail("a jar the ships' key did not sign was staged");
		} catch (java.io.IOException expected) {
		}
		assertFalse(staged().exists());
	}

	@Test
	public void aClientWithoutTheShipsKeyStagesNothing() {
		AcademyUpdate.updateKey = null;
		refused();
	}

	@Test
	public void theClientCarriesTheShipsPublicKey() {
		assertNotNull("academy-update-key.txt: `just client signing-key`", realKey);
	}

	/** The page has nothing to update, and its console no line about a key it could not read. */
	@Test
	public void theBrowserAsksForNoKey() {
		String os = System.getProperty("os.name");
		System.setProperty("os.name", "web");
		try {
			assertNull(AcademyUpdate.loadKey());
		} finally {
			System.setProperty("os.name", os);
		}
	}

	/** Another server's build trusts the key its config names (client_update_key); without one, the committed key. */
	@Test
	public void aConfiguredKeyIsTrustedInPlaceOfTheCommittedOne() {
		String mine = Base64.getEncoder().encodeToString(ships.getPublic().getEncoded());
		String committed = Base64.getEncoder().encodeToString(realKey.getEncoded());
		assertEquals(ships.getPublic(), AcademyUpdate.key(mine, committed));
		assertEquals(realKey, AcademyUpdate.key("", committed));
	}

	@Test
	public void theWorldsOwnJarDownloadsNothing() throws Exception {
		Files.write(jar.toPath(), shipped);
		assertNull(AcademyUpdate.check(base, jar));
		assertEquals(0, downloads.get());
		assertFalse(staged().exists());
	}

	@Test
	public void theFirstRunAfterASwapAsksForTheShipLinesSinceTheOldBuild() throws Exception {
		assertNull("the first run ever: nothing to tell", AcademyUpdate.swapped(dir, "a1"));
		assertNull("the same build again", AcademyUpdate.swapped(dir, "a1"));
		assertEquals("a1", AcademyUpdate.swapped(dir, "b2"));
		assertNull("told once", AcademyUpdate.swapped(dir, "b2"));
		assertEquals(Arrays.asList("the friends' client", "bank tabs"), AcademyUpdate.notes(base, "a1", "b2"));
		assertEquals("from=a1&to=b2", notesAsked);
	}

	@Test
	public void theDownloadsProgressIsCountedAgainstTheWorldsSize() throws Exception {
		AcademyUpdate.check(base, jar);
		assertEquals(shipped.length, AcademyUpdate.got);
		assertEquals(shipped.length, AcademyUpdate.size);
		assertEquals("Updating: 50%", AcademyUpdate.banner(false, false, false, 9, 18, false, null, false, null));
	}

	@Test
	public void aBuildThatDidNotStartHereWaitsItsLeftoverGoesAndItIsStagedAgainLater() throws Exception {
		AcademyUpdate.check(base, jar);
		assertTrue(staged().exists());
		AcademyRelaunch.fail(dir, announced, "ended"); // the relaunch took it out again (AcademyRelaunch.apply)
		try {
			AcademyUpdate.check(base, jar);
			fail("staged again");
		} catch (AcademyUpdate.Later expected) {
		}
		assertFalse("no launcher moves it in at the next start", staged().exists());
		assertFalse(new File(dir, AcademyUpdate.STAGED + ".sig").exists());
		assertEquals("and it is not downloaded again", 1, downloads.get());
		assertTrue(new File(dir, AcademyRelaunch.FAILED).delete());
		AcademyRelaunch.fail(dir, announced, "ended", System.currentTimeMillis() - 6 * 60_000);
		AcademyUpdate.check(base, jar);
		assertTrue("tried again by itself", staged().exists());
	}

	@Test
	public void theJarLeftByTheRelaunchThatMovedItInGoes() throws Exception {
		AcademyUpdate.check(base, jar);
		Files.write(jar.toPath(), shipped); // moved in; Windows kept client.jar.new while the relaunch's JVM ran from it
		assertNull(AcademyUpdate.check(base, jar));
		assertFalse(staged().exists());
	}

	@Test
	public void anUpdateStartsOnlyFromTheTitleScreenAndNeverUnderAPlayer() {
		AcademyUpdate.Where title = AcademyUpdate.where(10, false);
		assertEquals(AcademyUpdate.Where.TITLE, title);
		assertEquals("a login in flight is not interrupted", AcademyUpdate.Where.BUSY, AcademyUpdate.where(10, true));
		for (int playing : new int[]{25, 30, 40}) { // loading into the game, in it, reconnecting to it
			assertEquals(AcademyUpdate.Where.PLAYING, AcademyUpdate.where(playing, false));
		}
		for (int loading : new int[]{0, 5, 28, 1000}) {
			assertEquals(AcademyUpdate.Where.BUSY, AcademyUpdate.where(loading, false));
		}
		assertEquals(AcademyUpdate.Do.APPLY, AcademyUpdate.decide(true, title, false));
		assertEquals("nothing staged: nothing to start", AcademyUpdate.Do.WAIT, AcademyUpdate.decide(false, title, false));
		assertEquals("in the game it waits for the logout", AcademyUpdate.Do.WAIT, AcademyUpdate.decide(true, AcademyUpdate.Where.PLAYING, false));
		assertEquals("even when the world has dropped the session: the reconnect comes first", AcademyUpdate.Do.WAIT, AcademyUpdate.decide(true, AcademyUpdate.Where.PLAYING, true));
		assertEquals(AcademyUpdate.Do.WAIT, AcademyUpdate.decide(true, AcademyUpdate.Where.BUSY, true));
		assertEquals("a dropped session or a refused login is logged back in", AcademyUpdate.Do.APPLY_AND_RESUME, AcademyUpdate.decide(true, title, true));
		assertEquals(AcademyUpdate.Do.WAIT, AcademyUpdate.decide(false, title, true));
	}

	@Test
	public void theTitleScreenSaysWhatARequiredUpdateIsDoing() {
		assertNull("nothing to say", AcademyUpdate.banner(false, false, false, 0, 0, false, null, false, null));
		assertNull("a failed check that nothing waits on is tried again quietly", AcademyUpdate.banner(false, false, false, 0, 0, false, "java.net.ConnectException", false, null));
		assertEquals("Update ready: close the other game windows to install it.", AcademyUpdate.banner(false, false, true, 0, 0, false, null, false, null));
		assertEquals("Updating...", AcademyUpdate.banner(false, false, false, 0, 0, true, null, false, null));
		assertEquals("Updating: 0%", AcademyUpdate.banner(false, false, false, 0, 18, true, null, false, null));
		assertEquals("Updating: starting the new version...", AcademyUpdate.banner(true, false, false, 18, 18, true, null, false, null));
		assertEquals("Update ready: waiting for the world to come back...", AcademyUpdate.banner(false, true, false, 0, 0, false, null, false, null));
		assertEquals("Update required: it did not go through. Trying again...", AcademyUpdate.banner(false, false, false, 0, 0, true, "java.net.ConnectException", false, null));
		assertEquals("Update required, and it could not be installed: download the game again at https://example.org/download",
			AcademyUpdate.banner(false, false, false, 0, 0, true, "not signed", true, "https://example.org"));
		assertEquals("Update required, and it could not be installed: download the game again.", AcademyUpdate.banner(false, false, false, 0, 0, true, "not signed", true, null));
	}

	@Test
	public void aClientThatStagesNoJarIsToldToRestart() {
		assertEquals("Update required: restart the game", AcademyUpdate.refused("zander", "zander", 7));
	}

	@Test
	public void theWorldIsAskedBeforeAHandover() throws Exception {
		int port;
		try (java.net.ServerSocket world = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
			port = world.getLocalPort();
			assertTrue(AcademyUpdate.answers("127.0.0.1", port));
		}
		assertFalse("a world that is away: the update waits on the title screen", AcademyUpdate.answers("127.0.0.1", port));
	}

	@Test
	public void aFailedCheckComesAgainWithAGrowingWait() {
		assertEquals(30_000L, AcademyUpdate.retryIn(1, false));
		assertEquals(60_000L, AcademyUpdate.retryIn(2, false));
		assertEquals(240_000L, AcademyUpdate.retryIn(4, false));
		assertEquals("never slower than the checks themselves", 600_000L, AcademyUpdate.retryIn(9, false));
		assertEquals(600_000L, AcademyUpdate.retryIn(500, false));
		assertEquals("a player waiting on it: sooner", 5_000L, AcademyUpdate.retryIn(1, true));
		assertEquals(20_000L, AcademyUpdate.retryIn(3, true));
		assertEquals(60_000L, AcademyUpdate.retryIn(7, true));
	}

	@Test
	public void theClientsFilesAreAskedOfTheWorldUnlessTheConfigNamesTheirHostOrAWebsite() {
		GlobalJsonConfig was = GlobalJsonConfig.instance;
		try {
			GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson("{}", GlobalJsonConfig.class);
			assertNull(GlobalJsonConfig.updateUrl());
			GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson("{\"update_url\": \"http://127.0.0.1:9/\"}", GlobalJsonConfig.class);
			assertEquals("http://127.0.0.1:9", GlobalJsonConfig.updateUrl());
			// an install from before update_url: a public host's website serves them
			GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson("{\"site_url\": \"https://site.example/\"}", GlobalJsonConfig.class);
			assertEquals("https://site.example/client", GlobalJsonConfig.updateUrl());
		} finally {
			GlobalJsonConfig.instance = was;
		}
	}

	@Test
	public void theCheckIsOffUnlessTheConfigTurnsItOn() {
		GlobalJsonConfig was = GlobalJsonConfig.instance;
		try {
			GlobalJsonConfig.instance = new GlobalJsonConfig();
			assertFalse(GlobalJsonConfig.updateCheck());
			GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson("{\"update_check\": true}", GlobalJsonConfig.class);
			assertTrue(GlobalJsonConfig.updateCheck());
		} finally {
			GlobalJsonConfig.instance = was;
		}
	}
}
