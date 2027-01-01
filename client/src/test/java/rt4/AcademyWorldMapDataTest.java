package rt4;

import org.junit.Test;

import static org.junit.Assert.*;

/** The floating world map's maps (worldmap/areas.json): where world tiles stand on them, and that their links lead somewhere. */
public class AcademyWorldMapDataTest {
	@Test
	public void theSurfaceHoldsItsOwnTilesOnly() {
		AcademyWorldMapData.Place surface = AcademyWorldMapData.place(AcademyWorldMapData.SURFACE);
		assertArrayEquals(new int[] {3222, 3222}, surface.toDisplay(3222, 3222, 0));
		assertArrayEquals(new int[] {3222, 3222}, surface.toDisplay(3222, 3222, 2)); // upstairs
		assertNull(surface.toDisplay(3222, 9622, 0)); // Lumbridge's cellar
		assertSame(surface, AcademyWorldMapData.at(3222, 3222, 0));
	}

	@Test
	public void everyMapsTilesComeBackTheSame() {
		assertTrue(AcademyWorldMapData.places().size() > 50);
		for (AcademyWorldMapData.Place p : AcademyWorldMapData.places()) {
			assertFalse(p.id, p.name.isEmpty());
			for (int[] s : p.sections) {
				int[] at = p.toDisplay(s[1], s[2], s[0]);
				assertNotNull(p.id, at);
				int[] back = p.toWorld(at[0], at[1]);
				assertNotNull(p.id, back);
				assertArrayEquals(p.id, new int[] {s[1], s[2], s[0]}, back);
			}
		}
	}

	@Test
	public void everyLinkOpensAMapThatIsThere() {
		for (AcademyWorldMapData.Place p : AcademyWorldMapData.places()) {
			for (Object[] l : p.links) {
				assertNotNull(p.id + " to " + l[2], AcademyWorldMapData.place((String) l[2]));
			}
		}
	}

	@Test
	public void aDungeonsTileIsOnItsMap() {
		assertEquals("Taverley Dungeon", AcademyWorldMapData.at(2884, 9798, 0).name);
		assertEquals("Wilderness Dungeons", AcademyWorldMapData.at(3233, 10341, 0).name); // Scorpia's cave
		AcademyWorldMapData.Place nowhere = AcademyWorldMapData.around(6464, 6464, 1);
		assertArrayEquals(new int[] {6464, 6464}, nowhere.toDisplay(6464, 6464, 1));
	}
}
