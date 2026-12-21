package rt4;

import java.util.List;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class AcademySceneCopiesTest {
	@Test public void rotatesEveryCopyAcrossFloorsAndSkipsOtherChunks() {
		WorldPoint tile = new WorldPoint(2873, 5352, 2);
		int src = 2 << 24 | (2873 >> 3) << 14 | (5352 >> 3) << 3;
		int[][][] chunks = {{{-1, src, src | 2}}, {{src | 4, src | 6, src & 0xffffff}}};
		assertEquals(List.of(
			new WorldPoint(101, 208, 0), new WorldPoint(100, 222, 0),
			new WorldPoint(106, 207, 1), new WorldPoint(107, 209, 1)),
			AcademyRuneLiteClient.sceneCopies(tile, chunks, 100, 200));
	}
}
