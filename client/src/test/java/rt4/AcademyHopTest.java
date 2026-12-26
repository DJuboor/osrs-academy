package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class AcademyHopTest {
	/** The world list as world 6 sends it (the server's core/net/lobby/WorldList.java): 6 and 8 listed, 7 unlisted. */
	private static byte[] worldList() throws IOException {
		return worldList("192.0.2.11");
	}

	private static byte[] worldList(String host) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		DataOutputStream out = new DataOutputStream(bytes);
		out.writeByte(1); // version
		out.writeByte(1); // the worlds follow
		String[][] worlds = {{"6", "OSRS Academy", "Express."}, {"7", "rs09.dev", "The bench world."}, {"8", "Questing", "Quest Speedruns."}};
		int[] flags = {0x1 | 0x8 | 0x20000, 0x1 | 0x8 | 0x10000, 0x1 | 0x8};
		out.writeByte(3); // countries: one per world, named for it
		for (String[] w : worlds) {
			smart(out, 225); // the USA, as the world sends every world
			string(out, w[1]);
		}
		out.writeByte(6); // min id
		out.writeByte(8); // max id
		out.writeByte(3);
		for (int i = 0; i < 3; i++) {
			out.writeByte(Integer.parseInt(worlds[i][0]) - 6);
			out.writeByte(i); // its country entry
			out.writeInt(flags[i]);
			string(out, worlds[i][2]);
			string(out, host);
		}
		out.writeInt(1234); // checksum
		int[] players = {3, 0, 65535};
		for (int i = 0; i < 3; i++) {
			out.writeByte(i);
			out.writeShort(players[i]);
		}
		return bytes.toByteArray();
	}

	private static void smart(DataOutputStream out, int v) throws IOException {
		if (v > 127) {
			out.writeShort(v + 32768);
		} else {
			out.writeByte(v);
		}
	}

	private static void string(DataOutputStream out, String s) throws IOException {
		out.writeByte(0);
		out.write(s.getBytes(StandardCharsets.ISO_8859_1));
		out.writeByte(0);
	}

	@Test
	public void decodesTheWorldList() throws IOException {
		List<AcademyHop.HopWorld> worlds = AcademyHop.decode(worldList());
		assertEquals(3, worlds.size());
		AcademyHop.HopWorld next = worlds.get(2);
		assertEquals(8, next.id);
		assertEquals("Questing", next.name);
		assertEquals("Quest Speedruns.", next.activity);
		assertEquals("192.0.2.11", next.host);
		assertEquals(-1, next.players); // 65535: not answering
		assertFalse(next.sameAccounts()); // a separate character
		assertTrue(worlds.get(0).sameAccounts());
		assertEquals(3, worlds.get(0).players);
		assertTrue(worlds.get(1).unlisted());
		assertFalse(next.unlisted());
	}

	@Test
	public void quickHopWrapsRound() throws IOException {
		List<AcademyHop.HopWorld> worlds = AcademyHop.decode(worldList());
		List<AcademyHop.HopWorld> six = Arrays.asList(worlds.get(0));
		List<AcademyHop.HopWorld> sixAndEight = Arrays.asList(worlds.get(0), worlds.get(2));
		assertEquals(8, AcademyHop.next(sixAndEight, 7, false));
		assertEquals(6, AcademyHop.next(sixAndEight, 8, false));
		assertEquals(8, AcademyHop.next(sixAndEight, 6, true));
		assertEquals(6, AcademyHop.next(six, 8, true));
		assertEquals(-1, AcademyHop.next(Arrays.asList(), 6, false));
	}

	/** The worlds that take the sender's logins, by id, own characters or not (Beta's 9 beside Express's 6); none from an older world. */
	@Test
	public void theLoginGroupIsTheFlaggedWorlds() {
		int login = AcademyHop.FLAG_SAME_LOGIN;
		List<AcademyHop.HopWorld> list = Arrays.asList(new AcademyHop.HopWorld(9, login, "Beta", "", "h"), new AcademyHop.HopWorld(7, AcademyHop.FLAG_UNLISTED, "Dev", "", "h"),
			new AcademyHop.HopWorld(6, login | AcademyHop.FLAG_SAME_ACCOUNTS, "Express", "", "h"));
		assertEquals(Arrays.asList(6, 9), AcademyHop.loginGroup(list));
		assertTrue(AcademyHop.loginGroup(Arrays.asList(new AcademyHop.HopWorld(6, AcademyHop.FLAG_SAME_ACCOUNTS, "Express", "", "h"))).isEmpty());
	}

	/** A world is shown by the number the list's top flag bits carry (Express 2 at id 6), its id where a world sends none. */
	@Test
	public void aWorldIsShownByItsNumber() {
		AcademyHop.HopWorld express = new AcademyHop.HopWorld(6, 2 << AcademyHop.NUMBER_SHIFT | AcademyHop.FLAG_SAME_LOGIN, "Express", "", "h");
		assertEquals(2, express.number);
		assertEquals(6, express.id);
		assertTrue((express.flags & AcademyHop.FLAG_SAME_LOGIN) != 0);
		assertEquals(7, new AcademyHop.HopWorld(7, AcademyHop.FLAG_UNLISTED, "Dev", "", "h").number);
	}

	@Test
	public void asksAWorldForItsList() throws Exception {
		byte[] payload = worldList();
		try (ServerSocket server = new ServerSocket(0)) {
			Thread world = new Thread(() -> {
				try (Socket s = server.accept()) {
					byte[] request = new byte[5];
					new java.io.DataInputStream(s.getInputStream()).readFully(request);
					assertEquals(255, request[0] & 0xff); // the lobby's world list opcode, then the client's list checksum
					DataOutputStream out = new DataOutputStream(s.getOutputStream());
					out.writeByte(0);
					out.writeShort(payload.length);
					out.write(payload);
				} catch (IOException e) {
					throw new RuntimeException(e);
				}
			});
			world.start();
			int[] ping = new int[1];
			byte[] got = AcademyHop.request("127.0.0.1", server.getLocalPort(), ping);
			world.join();
			assertEquals(payload.length, got.length);
			assertTrue(ping[0] >= 1);
		}
	}

	/** A world that answers its list until closed, counting those who ask. */
	private static ServerSocket world(int port, byte[] payload, java.util.concurrent.atomic.AtomicInteger asked) throws IOException {
		ServerSocket server = new ServerSocket(port);
		Thread t = new Thread(() -> {
			while (true) {
				try (Socket s = server.accept()) {
					asked.incrementAndGet();
					new java.io.DataInputStream(s.getInputStream()).readFully(new byte[5]);
					DataOutputStream out = new DataOutputStream(s.getOutputStream());
					out.writeByte(0);
					out.writeShort(payload.length);
					out.write(payload);
				} catch (IOException e) {
					if (server.isClosed()) {
						return;
					}
				}
			}
		});
		t.setDaemon(true);
		t.start();
		return server;
	}

	/** An unlisted world is asked for its players and its ping by a client that plays on it alone. */
	@Test
	public void anUnlistedWorldIsAskedOnlyFromItself() throws Exception {
		java.util.concurrent.atomic.AtomicInteger six = new java.util.concurrent.atomic.AtomicInteger(), seven = new java.util.concurrent.atomic.AtomicInteger();
		byte[] list = worldList("127.0.0.1");
		GlobalJsonConfig before = GlobalJsonConfig.instance;
		int world = client.worldListId;
		try (ServerSocket express = world(0, list, six); ServerSocket dev = world(express.getLocalPort() + 1, list, seven)) {
			GlobalJsonConfig.instance = new GlobalJsonConfig();
			GlobalJsonConfig.instance.ip_management = "127.0.0.1";
			GlobalJsonConfig.instance.server_port = express.getLocalPort() - 6;
			client.worldListId = 6;
			AcademyHop.refresh();
			assertEquals(3, AcademyHop.find(6).players);
			assertEquals(0, seven.get());
			client.worldListId = 7;
			AcademyHop.refresh();
			assertTrue(seven.get() > 0);
			assertEquals(0, AcademyHop.find(7).players);
		} finally {
			GlobalJsonConfig.instance = before;
			client.worldListId = world;
		}
	}

	/** A world's file server for one client: its handshake [hello] (-1: it hangs up, -2: silence), then a master index of 29 archives. */
	private static ServerSocket files(int hello) throws IOException {
		ServerSocket server = new ServerSocket(0);
		Thread t = new Thread(() -> {
			try (Socket s = server.accept()) {
				java.io.DataInputStream in = new java.io.DataInputStream(s.getInputStream());
				if (in.readUnsignedByte() != 15 || in.readInt() != 530 || hello == -1) {
					return;
				}
				if (hello == -2) {
					Thread.sleep(10_000);
				}
				DataOutputStream out = new DataOutputStream(s.getOutputStream());
				out.writeByte(hello);
				if (in.readInt() == 0x01ff00ff) {
					out.write(new byte[] {(byte) 255, 0, (byte) 255, 0});
					out.writeInt(29 * 8);
					for (int a = 0; a < 29; a++) {
						out.writeInt(1000 + a);
						out.writeInt(a);
					}
				}
			} catch (IOException | InterruptedException e) { // the client left
			}
		});
		t.setDaemon(true);
		t.start();
		return server;
	}

	private static AcademyHop.Answer answered(int port) throws InterruptedException {
		AcademyHop.Answer a = AcademyHop.ask("127.0.0.1", port);
		for (int i = 0; i < 500 && !a.done; i++) {
			Thread.sleep(10);
		}
		assertTrue(a.done);
		return a;
	}

	/** The world's master index comes as a file request's answer does, on a connection of the check's own; a world that is
	 *  down or hangs up is away and known at once, one that answers without files or says nothing is not. */
	@Test
	public void aWorldIsAskedForItsMasterIndex() throws Exception {
		try (ServerSocket world = files(0)) {
			byte[] master = answered(world.getLocalPort()).master;
			assertEquals(5 + 29 * 8, master.length);
			assertEquals(29, AcademyHop.changedArchives(master).length);
			Buffer b = new Buffer(master);
			b.offset = 5 + 16 * 8;
			assertEquals(1016, b.g4());
		}
		int closed;
		long start = System.currentTimeMillis();
		try (ServerSocket restarting = files(-1)) {
			closed = restarting.getLocalPort();
			AcademyHop.Answer a = answered(closed);
			assertTrue(a.away && a.master == null);
		}
		assertTrue(answered(closed).away);
		assertTrue("known at once", System.currentTimeMillis() - start < 2_000);
		try (ServerSocket full = files(7)) {
			AcademyHop.Answer a = answered(full.getLocalPort());
			assertTrue(!a.away && a.master == null);
		}
		try (ServerSocket silent = files(-2)) {
			AcademyHop.Answer a = answered(silent.getLocalPort());
			assertTrue(!a.away && a.master == null);
		}
	}

	private static void world(int port) {
		client.worldListId = 0;
		client.worldListHostname = "127.0.0.1";
		GlobalJsonConfig.instance = new GlobalJsonConfig();
		GlobalJsonConfig.instance.ip_management = "127.0.0.1";
		GlobalJsonConfig.instance.server_port = port;
		client.js5NetQueue = new Js5NetQueue();
	}

	private static void run() throws InterruptedException {
		for (int i = 0; i < 700 && AcademyHop.hopping(); i++) {
			AcademyHop.loop();
			Thread.sleep(10);
		}
		assertFalse(AcademyHop.hopping());
	}

	/** A login waits for the check, and one asked for meanwhile takes its place. With the world away a typed login goes to
	 *  say so and a rejoin's is left for the next try; a world that says nothing keeps neither out. */
	@Test
	public void aLoginGoesOnceTheWorldHasSaid() throws Exception {
		GlobalJsonConfig was = GlobalJsonConfig.instance;
		int[] logins = new int[3];
		try {
			try (ServerSocket up = files(0)) {
				world(up.getLocalPort());
				AcademyHop.checked(() -> logins[0]++, true);
				assertEquals(0, logins[0]);
				AcademyHop.checked(() -> logins[1]++, false);
				run();
				assertEquals(0, logins[0]);
				assertEquals(1, logins[1]);
			}
			AcademyHop.checked(() -> logins[0]++, true);
			run();
			assertEquals("a rejoin's try while the world is away", 0, logins[0]);
			AcademyHop.checked(() -> logins[1]++, false);
			run();
			assertEquals(2, logins[1]);
			try (ServerSocket silent = files(-2)) {
				world(silent.getLocalPort());
				AcademyHop.checked(() -> logins[2]++, true);
				run();
				assertEquals(1, logins[2]);
			}
		} finally {
			GlobalJsonConfig.instance = was;
		}
	}

	/** Archives that were still loading when a check or a hop ended are read again at the next one. */
	@Test
	public void unfinishedArchivesAreOwedTheirReading() {
		boolean[] now = {false, true, false};
		assertTrue(Arrays.equals(new boolean[] {true, true, false}, AcademyHop.either(now, new boolean[] {true, false, false, true})));
		assertTrue(Arrays.equals(now, AcademyHop.either(now, null)));
	}
}
