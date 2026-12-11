package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;

import org.junit.Test;

/**
 * Model ids past 65535, read back by the client's own classes from the cache tool's fixture
 * (server/src/test/resources/wide-cache, written by tools/cache/src/WideFixture.kt): archive 7's reference table in
 * protocol 7, model 70000 in OpenRS2's extended sectors, and loc, npc, obj, spot and interface component 0 naming it in
 * their wide opcodes; and a cache 530 shipped decodes as before (the definitions there use none of the new encodings).
 */
public class WideModelIdsTest {
	private static final int WIDE = 70000;
	private static final int NARROW = 5;
	private static final File FIXTURE = new File("../server/src/test/resources/wide-cache");

	private static byte[] container(int archive, int group) throws Exception {
		File data = new File(FIXTURE, "main_file_cache.dat2");
		File index = new File(FIXTURE, "main_file_cache.idx" + archive);
		Cache cache = new Cache(archive, new BufferedFile(new FileOnDisk(data, "r", -1L), 5200, 0),
			new BufferedFile(new FileOnDisk(index, "r", -1L), 6000, 0), 1000000);
		byte[] bytes = cache.read(group);
		assertTrue("group " + archive + "/" + group + " reads", bytes != null);
		return bytes;
	}

	/** The one file of group 0 of [archive], as the tool wrote it. */
	private static Buffer definition(int archive) throws Exception {
		return new Buffer(Js5Compression.uncompress(container(archive, 0)));
	}

	private static Object field(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	@Test
	public void archive7IndexAndSectorsCarryAGroupPast65535() throws Exception {
		byte[] raw = container(255, 7);
		Js5Index index = new Js5Index(raw, Buffer.crc32(raw, raw.length));
		assertTrue(Arrays.stream(index.groupIds).anyMatch(id -> id == WIDE));
		byte[] model = Js5Compression.uncompress(container(7, WIDE));
		assertEquals("a 530 model ends ff ff", -1, model[model.length - 1]);
		assertEquals(-1, model[model.length - 2]);
	}

	@Test
	public void definitionsNameAModelPast65535() throws Exception {
		LocType loc = new LocType();
		loc.decode(definition(16));
		assertArrayEquals(new int[]{WIDE, NARROW}, (int[]) field(loc, "models"));

		NpcType npc = new NpcType();
		npc.decode(definition(18));
		assertArrayEquals(new int[]{WIDE, NARROW}, (int[]) field(npc, "modelIndices"));
		assertArrayEquals(new int[]{WIDE}, (int[]) field(npc, "headmodels"));

		ObjType obj = new ObjType();
		obj.decode(definition(19));
		assertEquals(WIDE, field(obj, "model"));
		assertEquals(WIDE, obj.manwear);
		assertEquals(NARROW, obj.womanwear);

		SpotAnimType spot = new SpotAnimType();
		spot.decode(definition(21));
		assertEquals(WIDE, field(spot, "modelId"));

		Component component = new Component();
		component.decodeIf1(definition(3));
		assertEquals(6, component.type);
		assertEquals(WIDE, component.modelId);
	}

	@Test
	public void idkTwinsCarryFourByteIds() {
		// idk 152 (2 wide): two body models; 210 (60 wide): head 0
		Buffer b = new Buffer(16);
		b.p1(152); b.p1(2); b.p4(WIDE); b.p4(NARROW);
		b.p1(210); b.p4(WIDE + 1);
		b.p1(0);
		IdkType idk = new IdkType();
		idk.decode(new Buffer(Arrays.copyOf(b.data, b.offset)));
		try {
			assertArrayEquals(new int[]{WIDE, NARROW}, (int[]) field(idk, "model"));
			assertEquals(WIDE + 1, ((int[]) field(idk, "head"))[0]);
		} catch (Exception e) {
			throw new AssertionError(e);
		}
	}
}
