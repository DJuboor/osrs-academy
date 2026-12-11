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
			string(out, "192.0.2.11");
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
}
