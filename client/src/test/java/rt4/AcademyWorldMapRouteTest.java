package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Rectangle;
import org.junit.Test;

/** The world map's Clear route button: at the bottom of the map, and never over the overview. */
public class AcademyWorldMapRouteTest {
	@Test
	public void theButtonIsInTheMapsBottomLeft() {
		Rectangle map = new Rectangle(150, 40, 350, 283), at = AcademyWorldMap.clearButton(map, null);
		assertTrue(map.contains(at));
		assertEquals(155, at.x);
		assertEquals(map.y + map.height - 5, at.y + at.height);
		assertEquals("beside an overview there is room", at, AcademyWorldMap.clearButton(map, new Rectangle(297, 120, 200, 200)));
	}

	@Test
	public void theOverviewOfASmallWindowMovesItUp() {
		Rectangle map = new Rectangle(150, 40, 252, 229), overview = new Rectangle(199, 126, 200, 140), at = AcademyWorldMap.clearButton(map, overview);
		assertTrue(map.contains(at));
		assertFalse(at.intersects(overview));
	}
}
