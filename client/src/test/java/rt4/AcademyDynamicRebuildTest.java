package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

/** A Dungeoneering door opens a room into the scene about the same zone; the client must see the scene changed. */
public class AcademyDynamicRebuildTest {
	/** The chunk bits as BuildDynamicScene writes them: a start room at (6, 6) on plane 0, and the opened room north of it if [opened]. */
	private static void packet(boolean opened) {
		byte[] data = Protocol.inboundBuffer.data;
		Arrays.fill(data, (byte) 0);
		int bit = 0;
		for (int level = 0; level < 4; level++) {
			for (int x = 0; x < 13; x++) {
				for (int y = 0; y < 13; y++) {
					int chunk = level != 0 ? -1 : x == 6 && y == 6 ? (78 * 8) << 3 | 8 << 14 : opened && x == 6 && y == 8 ? (30 * 8) << 3 | 8 << 14 | 1 << 1 : -1;
					bit = put(data, bit, 1, chunk == -1 ? 0 : 1);
					if (chunk != -1) bit = put(data, bit, 26, chunk);
				}
			}
		}
		Protocol.inboundBuffer.offset = 0;
	}

	private static int put(byte[] data, int bit, int n, int value) {
		for (int i = n - 1; i >= 0; i--, bit++) {
			if ((value >> i & 1) != 0) data[bit >> 3] |= (byte) (0x80 >> (bit & 7));
		}
		return bit;
	}

	@Test
	public void aRoomOpenedInPlaceChangesTheScene() {
		packet(false);
		Protocol.readBuildAreaChunks();
		packet(false);
		assertFalse("the same floor again is no change", Protocol.readBuildAreaChunks());
		packet(true);
		assertTrue("the opened room is", Protocol.readBuildAreaChunks());
		assertEquals((30 * 8) << 3 | 8 << 14 | 1 << 1, Protocol.buildAreaChunks[0][6][8]);
		assertEquals(-1, Protocol.buildAreaChunks[1][6][8]);
	}
}
