package rt4;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyAllLevelsTest {
	@Test
	public void theLevelsBelowAreDrawnEvenWithVisibleLevelsOff() {
		boolean saved = Preferences.allLevelsVisible;
		try {
			Preferences.setAllVisibleLevels(false);
			assertTrue(SceneGraph.allLevelsAreVisible());
			assertTrue(!SceneGraph.levelsHidden);
		} finally {
			Preferences.setAllVisibleLevels(saved);
		}
	}
}
