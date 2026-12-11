package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

/**
 * A player's index is 14 bits on the wire (530's 11 held 2,000 players a world): the update's list of new players
 * names indices up to 16382 and ends on 16383, the slot the client keeps the local player in, and the per-index arrays
 * hold every index. The bits are written as the server's PlayerRenderer.addLocalPlayer writes them.
 */
public class WidePlayerIndexTest {
	private int bit;

	/** Bits most significant first, as the server's IoBuffer.putBits writes them. */
	private void put(int count, int value) {
		byte[] data = Protocol.inboundBuffer.data;
		for (int i = count - 1; i >= 0; i--, bit++) {
			if ((bit & 7) == 0) {
				data[bit >> 3] = 0;
			}
			data[bit >> 3] |= (value >> i & 1) << 7 - (bit & 7);
		}
	}

	private void added(int index, int dx, int dy) {
		put(14, index);
		put(1, 0); // no extended info
		put(5, dx & 31);
		put(3, 0); // facing
		put(1, 1); // placed, not walked
		put(5, dy & 31);
	}

	@Test
	public void theListOfNewPlayersNamesIndicesPast2047() {
		java.util.Arrays.fill(PlayerList.players, null);
		PlayerList.self = PlayerList.players[PlayerList.players.length - 1] = new Player();
		PlayerList.size = 0;
		PlayerList.self.movementQueueX[0] = 50;
		PlayerList.self.movementQueueY[0] = 50;
		bit = 0;
		added(2047, 1, 0); // 530's end marker is a player now
		added(2048, 0, 1);
		added(16382, -1, -1);
		put(14, 16383); // the end marker, extended info after it
		Protocol.length = (bit + 7) / 8;
		Protocol.inboundBuffer.offset = 0;
		Protocol.inboundBuffer.accessBits();

		Protocol.readNewPlayerInfo();

		assertEquals(3, PlayerList.size);
		assertEquals(2047, PlayerList.ids[0]);
		assertEquals(2048, PlayerList.ids[1]);
		assertEquals(16382, PlayerList.ids[2]);
		assertEquals(51, PlayerList.players[2047].movementQueueX[0]);
		assertEquals(51, PlayerList.players[2048].movementQueueY[0]);
		assertEquals(49, PlayerList.players[16382].movementQueueX[0]);
		assertEquals(49, PlayerList.players[16382].movementQueueY[0]);
		assertEquals("the reader stops after the end marker", Protocol.length, Protocol.inboundBuffer.offset);
		assertSame("the local player keeps the last slot", PlayerList.self, PlayerList.players[16383]);
	}

	@Test
	public void everyArrayAnIndexReadsHoldsThemAll() {
		assertEquals(16384, PlayerList.players.length);
		assertEquals(16384, PlayerList.appearanceCache.length);
	}
}
