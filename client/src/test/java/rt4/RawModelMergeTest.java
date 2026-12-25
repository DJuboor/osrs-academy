package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A worn item's or player's parts are merged into one model: a box-mapped texture (type 2) keeps its place on it. */
public class RawModelMergeTest {
	private static RawModel part(int u, int v) {
		RawModel m = new RawModel(3, 1, 1);
		m.vertexCount = 3;
		m.vertexX[1] = 10;
		m.vertexY[2] = 10;
		m.triangleCount = 1;
		m.triangleVertexB[0] = 1;
		m.triangleVertexC[0] = 2;
		m.triangleTextures[0] = 5;
		m.texturedCount = 1;
		m.textureTypes = new byte[]{2};
		m.textureFacesP = new short[1];
		m.textureFacesM = new short[1];
		m.textureFacesN = new short[1];
		m.texturesScaleX = new short[]{100};
		m.texturesScaleY = new short[]{100};
		m.texturesScaleZ = new short[]{100};
		m.textureRotationY = new byte[1];
		m.textureDirection = new byte[1];
		m.textureSpeed = new byte[]{7};
		m.textureTransU = new byte[]{(byte) u};
		m.textureTransV = new byte[]{(byte) v};
		return m;
	}

	@Test
	public void mergedPartsKeepTheirTexturesOffsets() {
		RawModel merged = new RawModel(new RawModel[]{part(20, -30), part(40, 50)}, 2);
		assertEquals(7, merged.textureSpeed[1]);
		assertEquals(20, merged.textureTransU[0]);
		assertEquals(-30, merged.textureTransV[0]);
		assertEquals(40, merged.textureTransU[1]);
		assertEquals(50, merged.textureTransV[1]);
	}
}
