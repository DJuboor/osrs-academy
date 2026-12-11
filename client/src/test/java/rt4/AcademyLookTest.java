package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * A look patch (server UpdateMasks.lookPatch: start kept, dropped, put, the bytes put) rebuilds the look the world
 * would have sent whole, byte for byte, from the look the client holds; the patch is read to its end.
 */
public class AcademyLookTest {
	private static byte[] bytes(int... v) {
		byte[] b = new byte[v.length];
		for (int i = 0; i < v.length; i++) {
			b[i] = (byte) v[i];
		}
		return b;
	}

	private static void rebuilds(byte[] held, byte[] patch, byte[] look) {
		Buffer in = new Buffer(patch);
		assertArrayEquals(look, AcademyLook.patch(new Buffer(held), in));
		assertEquals("the whole patch read", patch.length, in.offset);
	}

	@Test
	public void aSwappedItem() {
		// a worn slot's two bytes change: 3 kept, 2 dropped, 2 put
		rebuilds(bytes(0, 0, 255, 1, 20, 9, 9), bytes(3, 2, 2, 1, 33), bytes(0, 0, 255, 1, 33, 9, 9));
	}

	@Test
	public void anItemPutOnAnEmptySlot() {
		// an empty slot's 0 becomes an item's two bytes: the look grows by one
		rebuilds(bytes(1, 2, 0, 7, 8), bytes(2, 1, 2, 2, 50), bytes(1, 2, 2, 50, 7, 8));
	}

	@Test
	public void anItemTakenOff() {
		rebuilds(bytes(1, 2, 2, 50, 7, 8), bytes(2, 2, 1, 0), bytes(1, 2, 0, 7, 8));
	}

	@Test
	public void aLookAllNew() {
		rebuilds(bytes(1, 2, 3), bytes(0, 3, 4, 9, 8, 7, 6), bytes(9, 8, 7, 6));
	}
}
