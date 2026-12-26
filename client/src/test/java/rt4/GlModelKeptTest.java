package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Models and textures are kept from area to area, and what is on the card for a model is shared by all its copies. */
public class GlModelKeptTest {
	private final TextureProvider provider = Rasteriser.textureProvider;

	@Before
	public void textures() { // each texture as bright as its number
		Rasteriser.textureProvider = (TextureProvider) Proxy.newProxyInstance(TextureProvider.class.getClassLoader(), new Class<?>[] {TextureProvider.class}, (p, m, a) ->
			m.getReturnType() == boolean.class ? (Object) m.getName().equals("isOpaque") : m.getReturnType() == int.class ? (Object) (m.getName().equals("getTextureBrightness") ? a[0] : 0) : null);
	}

	@After
	public void restore() {
		Rasteriser.textureProvider = this.provider;
		Preferences.highDetailLighting = true;
		GlRenderer.enabled = false;
		LocTypeList.clear();
	}

	private static GlModel wall() {
		return wall(1);
	}

	private static GlModel wall(int texture) {
		RawModel m = new RawModel(3, 1, 0);
		m.vertexCount = 3;
		m.triangleCount = 1;
		m.vertexX = new int[] {0, 128, 0};
		m.vertexY = new int[] {0, 0, -128};
		m.vertexZ = new int[] {0, 0, 0};
		m.triangleVertexA = new int[] {0};
		m.triangleVertexB = new int[] {1};
		m.triangleVertexC = new int[] {2};
		m.triangleColors = new short[] {100};
		m.triangleTextures = new short[] {(short) texture};
		m.triangleTextureIndex = null;
		return new GlModel(m, 64, 768, false);
	}

	private static GlBuffer buffer(GlModel m, String name) throws Exception {
		Field f = GlModel.class.getDeclaredField(name);
		f.setAccessible(true);
		return (GlBuffer) f.get(m);
	}

	private static GlModel copy(GlModel m, boolean ownNormals, boolean shareTextures) {
		return m.deepCopy(true, true, true, true, true, !ownNormals, true, true, shareTextures);
	}

	@Test
	public void anotherTextureLeavesTheColoursOfTheRestAlone() throws Exception {
		GlModel kept = wall();
		buffer(kept, "colorBuffer").valid = true; // as once drawn: its other copies have let their colours go
		copy(kept, false, false).retexture((short) 1, (short) 2);
		assertTrue(buffer(kept, "colorBuffer").valid);
	}

	@Test
	public void aCopyKeepsItsVerticesUntilItsNeighboursAreJoined() throws Exception {
		GlModel kept = wall();
		buffer(kept, "vertexBuffer").valid = true; // as drawn in the area before
		GlModel copy = copy(kept, true, true);
		copy.mergeable = true;
		copy.uploadBuffers(true, true, true, true, true, false);
		assertTrue(copy.canMerge());
		copy.createModel();
		assertFalse(copy.canMerge());
	}

	/** A texture painted from another is finished as bright as the other left the paint, whether that one is painted now or was kept. */
	@Test
	public void aKeptTextureLeavesTheBrightnessThatPaintingItDoes() {
		byte[] fill = new byte[20]; // one operation, a plain fill, for the colour and the alpha
		fill[0] = 1;
		fill[3] = (byte) 255;
		GlTexture inner = new GlTexture(new Buffer(fill));
		int[] first = inner.getPixels(true, null, null);
		assertEquals(1.0D, Texture.brightness, 0.0D);
		Texture.setBrightness(0.7D); // as the next texture that is painted from it begins
		assertSame(first, inner.getPixels(true, null, null));
		assertEquals(1.0D, Texture.brightness, 0.0D);
	}

	private static final float[] VARROCK = {-50, -60, -50}, EXCHANGE = {18, -59, -31};

	/** A piece of scenery made of the wall above, as the scene asks for it under [sun]. */
	private static LocEntity scenery(float[] sun, boolean castShadow) {
		GlRenderer.enabled = true;
		FogManager.setLightPosition(sun[0], sun[1], sun[2]);
		if (LocTypeList.rawModelCache.get(1) == null) {
			LocTypeList.rawModelCache.put(wall(256), 1); // a texture of brightness 256 is as bright as the light on it
		}
		LocType loc = new LocType();
		loc.decode(new Buffer(new byte[] {5, 1, 0, 1, 0})); // model 1
		return loc.getStaticEntity(0, 0, null, 10, 0, null, false, null, castShadow, 0);
	}

	private static String shadow(float[] sun) {
		SoftwareIndexedSprite s = scenery(sun, true).sprite;
		return s.xOffset + "," + s.yOffset + " " + s.width + "x" + s.height + " " + Arrays.toString(s.pixels);
	}

	private static int colour(float[] sun) throws Exception {
		GlModel m = (GlModel) scenery(sun, true).model;
		m.uploadBuffers(true, true, true, true, true, true);
		GlBuffer colours = buffer(m, "colorBuffer");
		return colours.buffer.getInt(colours.pointer);
	}

	/** An area has its own sun: what is kept casts the shadow it would if made there. */
	@Test
	public void keptSceneryIsUnderTheSunOfTheAreaItIsIn() throws Exception {
		String varrock = shadow(VARROCK);
		LocTypeList.clear();
		String exchange = shadow(EXCHANGE);
		assertNotEquals(varrock, exchange);
		assertEquals(varrock, shadow(VARROCK));
		assertEquals(exchange, shadow(EXCHANGE));
	}

	@Test
	public void sceneryKeptWithoutAShadowCastsOneWhereItShould() {
		scenery(VARROCK, false); // as under water
		assertTrue(scenery(VARROCK, true).sprite != null);
	}

	@Test
	public void keptSceneryInLowLightingHasTheShadeOfItsArea() throws Exception {
		Preferences.highDetailLighting = false;
		int varrock = colour(VARROCK);
		LocTypeList.clear();
		int exchange = colour(EXCHANGE);
		assertNotEquals(varrock, exchange);
		assertEquals(varrock, colour(VARROCK));
		assertEquals(exchange, colour(EXCHANGE));
	}
}
