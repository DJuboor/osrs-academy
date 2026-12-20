package rt4;

import static org.junit.Assert.assertArrayEquals;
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

	@Test
	public void hdOmitsUnusedVerticesAndFacesOutsideTheDrawList() {
		RawModel m = new RawModel(6, 3, 0);
		m.vertexCount = 6;
		m.triangleVertexA = new int[] {0, 0, 0};
		m.triangleVertexB = new int[] {1, 1, 1};
		m.triangleVertexC = new int[] {2, 3, 4};
		int[] faces = {2, 1, 0}; // the first two are submitted, the last is outside the draw list
		int[] refs = {2, 2, 0, 1, 1, 0, 0};
		m.triangleAlpha = null;
		assertArrayEquals(new boolean[] {true, true, false, true, true, false}, GlModel.visibleVertices(m, faces, 2, refs));
		m.triangleAlpha = new byte[] {0, -1, 0};
		assertArrayEquals(new boolean[] {true, true, false, false, true, false}, GlModel.visibleVertices(m, faces, 2, refs));
	}
}
