package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.awt.Rectangle;
import org.junit.Test;

public class AcademyHullTest {
	/** A model's hull is round the faces it draws: a vertex only a hidden face uses is left out (a player's report: the
	 *  Barbarian Outpost's crumbling walls had hulls twice their height). */
	@Test
	public void theHullLeavesOutWhatIsNotDrawn() {
		long key = 0x1234_5678L;
		AcademyRuneLite.hull(key); // a plugin asks for it
		int[] sx = {100, 110, 105, 500}, sy = {100, 100, 120, -400};
		int[] a = {0, 0}, b = {1, 1}, c = {2, 3}, info = {0, -2}; // the second face is hidden
		AcademyRuneLite.modelProjected(key, 4, sx, sy, 2, a, b, c, info);
		AcademyRuneLite.sceneDrawn(0, 0, 512, 334, 256, 256);
		java.awt.Shape hull = AcademyRuneLite.hull(key);
		assertNotNull(hull);
		Rectangle r = hull.getBounds();
		assertEquals(new Rectangle(100, 100, 10, 20), r);
	}
}
