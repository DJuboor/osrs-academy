package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** A client that plays on as its world moves to a newer cache: what its own cache has not is not shown, and never ends its game. */
public class CacheAheadTest {
	private static final int NEW = 9000;
	private Js5 anims, bases, seqs, spots, npcs, models, jingles;
	private Component[][] components;
	private boolean[] loaded;

	/** An archive with an index and none of the groups asked for here. */
	private static Js5 archive() throws Exception {
		File dir = new File("../server/src/test/resources/wide-cache");
		Cache c = new Cache(255, new BufferedFile(new FileOnDisk(new File(dir, "main_file_cache.dat2"), "r", -1L), 5200, 0),
			new BufferedFile(new FileOnDisk(new File(dir, "main_file_cache.idx255"), "r", -1L), 6000, 0), 1000000);
		byte[] raw = c.read(7);
		Js5Index index = new Js5Index(raw, Buffer.crc32(raw, raw.length));
		return new Js5(new Js5ResourceProvider() {
			@Override public Js5Index fetchIndex() { return index; }
			@Override public void prefetchGroup(int group) { }
			@Override public int getPercentageComplete(int group) { return 0; }
			@Override public byte[] fetchGroup(int group) { return null; }
		}, false, false);
	}

	@Before
	public void before() throws Exception {
		anims = SeqTypeList.animsArchive; bases = SeqTypeList.basesArchive; seqs = SeqTypeList.archive;
		spots = SpotAnimTypeList.archive; models = SpotAnimTypeList.modelsArchive; npcs = NpcTypeList.archive;
		components = InterfaceList.components; loaded = InterfaceList.interfaceLoaded;
		SeqTypeList.init(archive(), archive(), archive());
		SpotAnimTypeList.archive = SpotAnimTypeList.modelsArchive = NpcTypeList.archive = archive();
		InterfaceList.components = new Component[8][];
		InterfaceList.interfaceLoaded = new boolean[8];
		InterfaceList.interfaceProvider = archive();
	}

	@After
	public void after() {
		SeqTypeList.init(bases, seqs, anims);
		SpotAnimTypeList.archive = spots; SpotAnimTypeList.modelsArchive = models; NpcTypeList.archive = npcs;
		SeqTypeList.clear(); SpotAnimTypeList.clear(); NpcTypeList.clear();
		InterfaceList.components = components; InterfaceList.interfaceLoaded = loaded;
		InterfaceList.properties.clear();
		Protocol.socket = null;
		Protocol.opcode = -1;
	}

	@Test
	public void aNewAnimationMovesNothingAndEnds() {
		SeqType seq = SeqTypeList.get(NEW);
		assertNull(SeqTypeList.getAnimFrameset(seq.frames[0] >>> 16));
		assertNull(SeqTypeList.getAnimFrameset(seq.frames[0] >> 16));
		Npc npc = new Npc();
		npc.setNpcType(NpcTypeList.get(NEW));
		npc.seqId = NEW;
		npc.forceMoveCyclesToDest = client.loop + 9;
		NpcList.lerpToForceMoveDest(npc);
		for (int i = 0; i < 5; i++) {
			NpcList.processAnimations(npc);
		}
		assertEquals(-1, npc.seqId);
		Component c = new Component();
		c.type = 6;
		c.if3 = true;
		c.overlayer = -1;
		c.modelSeqId = NEW;
		int delta = Protocol.sceneDelta;
		Protocol.sceneDelta = 5;
		InterfaceList.updateAnimationsRecursive(-1, new Component[] {c});
		Protocol.sceneDelta = delta;
	}

	@Test
	public void aNewNpcAndGraphicAreNotDrawn() {
		assertNull(NpcTypeList.get(NEW).getBodyModel(null, 0, 0, 0, 0, 0, null, 0, null));
		assertNull(SpotAnimTypeList.get(NEW).constructModel(-1, 0, 0));
	}

	@Test
	public void aNewWindowIsNotOpened() {
		assertFalse(InterfaceList.load(NEW));
		InterfaceList.resetAnimations(NEW);
		InterfaceList.runOnLoadScripts(NEW);
		InterfaceList.unload(NEW);
	}

	@Test
	public void whatTheWorldSaysOfANewWindowIsLeftOut() throws Exception {
		try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
			 Socket client = new Socket(s.getInetAddress(), s.getLocalPort()); Socket world = s.accept()) {
			
			Protocol.socket = new BufferedSocket(client, null);
			for (int[] p : new int[][] {{ServerProt.UPDATE_INV_CLEAR, 0}, {ServerProt.IF_SETOBJECT, 0}, {ServerProt.WIDGETSTRUCT_SETTING, 0xFF}, {ServerProt.SET_INTERFACE_SETTINGS, 0xFF}}) {
				byte[] payload = new byte[Protocol.PACKET_LENGTHS[p[0]]];
				Arrays.fill(payload, (byte) p[1]);
				Protocol.opcode = p[0];
				Protocol.length = payload.length;
				world.getOutputStream().write(payload);
				while (Protocol.socket.available() < payload.length) {
					Thread.sleep(5);
				}
				Protocol.readPacketInternal();
				assertEquals(-1, Protocol.opcode);
			}
		}
	}
}
