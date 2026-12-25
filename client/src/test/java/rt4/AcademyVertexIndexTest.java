package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

/** Models are joined and smoothed by looking vertices up; the lookup finds what a scan of them all does, in its order. */
public class AcademyVertexIndexTest {
	@Test
	public void aLookupFindsWhatAScanDoes() {
		Random random = new Random(7);
		AcademyVertexIndex index = new AcademyVertexIndex();
		for (int n : new int[] {0, 1, 5, 300, 40, 2000}) {
			int[] x = new int[n], y = new int[n], z = new int[n];
			for (int i = 0; i < n; i++) {
				x[i] = (random.nextInt(9) - 4) * 32;
				y[i] = -random.nextInt(9) * 32;
				z[i] = (random.nextInt(9) - 4) * 32;
			}
			index.fill(x, y, z, n);
			for (int px = -160; px <= 160; px += 32) for (int py = -288; py <= 32; py += 32) for (int pz = -160; pz <= 160; pz += 32) {
				List<Integer> scan = new ArrayList<>(), found = new ArrayList<>();
				for (int i = 0; i < n; i++) if (x[i] == px && y[i] == py && z[i] == pz) scan.add(i);
				for (int i = index.first(px, py, pz); i != -1; i = index.after(i)) if (x[i] == px && y[i] == py && z[i] == pz) found.add(i);
				assertEquals(scan, found);
			}
		}
	}

	/** The old area's picture stays while the next one is built; a login, or a long wait, shows the loading box. */
	@Test
	public void theLoadingBoxIsForALongWait() {
		int state = client.gameState;
		long moved = LoginManager.movedAt;
		try {
			client.gameState = 25;
			LoginManager.movedAt = MonotonicClock.currentTimeMillis();
			assertTrue(LoginManager.moving());
			LoginManager.movedAt -= 5000L;
			assertFalse(LoginManager.moving());
			LoginManager.movedAt = 0L;
			assertFalse(LoginManager.moving());
		} finally {
			client.gameState = state;
			LoginManager.movedAt = moved;
		}
	}
}
