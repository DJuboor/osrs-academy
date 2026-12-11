package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

public class SoftwareModelViewportScaleTest {
	@After
	public void reset() {
		SoftwareModel.viewportScaleX = 256;
		SoftwareModel.viewportScaleY = 256;
	}

	// one vertex 100 right and 50 down of the camera, 512 in front: at scale 256 it lands at (100, 50) from the centre
	private static int[] project() {
		SoftwareModel model = new SoftwareModel();
		model.vertexCount = 1;
		model.vertexX = new int[] {100};
		model.vertexY = new int[] {50};
		model.vertexZ = new int[] {0};
		model.boundsValid = true;
		Rasteriser.centerX = 0;
		Rasteriser.centerY = 0;
		model.setCamera(0, 0, 0, 0, 0, 512, -1L);
		return new int[] {SoftwareModel.vertexScreenX[0], SoftwareModel.vertexScreenY[0]};
	}

	@Test
	public void fixedModeScaleLeavesTheProjectionAlone() {
		int[] p = project();
		assertEquals(100, p[0]);
		assertEquals(50, p[1]);
	}

	@Test
	public void resizableFadeStretchesToItsComponentOnEachAxis() {
		// fade to black (120:0) is 16807/16384 of its parent with a 525x389 model viewport; in a 1024x768 game view the
		// component is 1050x894, so SD scales the model by 512/256 across and 588/256 down as GL does
		SoftwareModel.viewportScaleX = (1050 << 8) / 525;
		SoftwareModel.viewportScaleY = (894 << 8) / 389;
		int[] p = project();
		assertEquals(200, p[0]);
		assertEquals(50 * 588 >> 8, p[1]);
	}

	@Test
	public void aModelPast530sFourThousandVerticesStillProjects() {
		// a player in full tier-90 gear has over 4096 vertices: 530's buffers threw and the player drew nothing
		int n = 5000;
		SoftwareModel model = new SoftwareModel();
		model.vertexCount = n;
		model.vertexX = new int[n];
		model.vertexY = new int[n];
		model.vertexZ = new int[n];
		for (int v = 0; v < n; v++) {
			model.vertexX[v] = v % 100;
		}
		model.boundsValid = true;
		Rasteriser.centerX = 0;
		Rasteriser.centerY = 0;
		model.setCamera(0, 0, 0, 0, 0, 512, -1L);
		assertEquals(99, SoftwareModel.vertexScreenX[n - 1]);
	}

	@Test
	public void aModelDeeperThan530sSixteenHundredIsDrawn() throws Exception {
		// a Polypore Dungeon floor is one model up to 4408 from near to far: 530 drew none of a model past 1600, so the
		// floors were missing and the level below showed through. A click on its triangle finds it only when drawn.
		SoftwareModel model = new SoftwareModel();
		model.vertexCount = 3;
		model.vertexX = new int[] {-100, 100, 0};
		model.vertexY = new int[] {-100, -100, 100};
		model.vertexZ = new int[] {0, 0, 0};
		set(model, "triangleCount", 1);
		set(model, "triangleVertexA", new int[] {0});
		set(model, "triangleVertexB", new int[] {1});
		set(model, "triangleVertexC", new int[] {2});
		set(model, "triangleInfo", new int[] {-1});
		set(model, "faceColorA", new int[] {0});
		set(model, "lengthXYZ", (short) 1500);
		model.boundsValid = true;
		Rasteriser.centerX = 0;
		Rasteriser.centerY = 0;
		GlModel.pickScreenX = 0;
		RawModel.pickScreenY = 0;
		MiniMenu.pickResultCount = 0;
		model.setCamera(0, 0, 0, 0, 0, 512, 7L);
		assertEquals(1, MiniMenu.pickResultCount);
	}

	private static void set(SoftwareModel model, String field, Object value) throws Exception {
		java.lang.reflect.Field f = SoftwareModel.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(model, value);
	}
}
