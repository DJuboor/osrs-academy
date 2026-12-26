package rt4;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * HD: two kinds of wall of one model, the second in another texture (Falador's castle, 11692 and 11837). The first kind's
 * colours are on the graphics card and let go from memory; making the second must leave them there, or the next draw of the
 * first has none to send and stops the client (a player's crash, walking up to the castle).
 */
public class SharedColorBufferTest {
	private static final int MODEL = 11657;

	private TextureProvider textures;
	private boolean enabled;
	private boolean lighting;

	@Before
	public void setUp() {
		textures = Rasteriser.textureProvider;
		enabled = GlRenderer.enabled;
		lighting = Preferences.highDetailLighting;
		// each texture has a brightness of its own, as its number
		Rasteriser.textureProvider = (TextureProvider) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{TextureProvider.class},
			(proxy, method, args) -> method.getName().equals("getTextureBrightness") ? args[0]
				: method.getReturnType() == boolean.class ? (Object) false : method.getReturnType() == int.class ? (Object) 0 : null);
		GlRenderer.enabled = true;
		LocTypeList.rawModelCache.clear();
		LocTypeList.staticEntityCache.clear();
	}

	@After
	public void tearDown() {
		LocTypeList.rawModelCache.clear();
		LocTypeList.staticEntityCache.clear();
		Rasteriser.textureProvider = textures;
		GlRenderer.enabled = enabled;
		Preferences.highDetailLighting = lighting;
	}

	private static LocType wall(int id, int texture) {
		Buffer b = new Buffer(32);
		b.p1(1); // its model for a straight wall
		b.p1(1);
		b.p2(MODEL);
		b.p1(0);
		if (texture != 92) {
			b.p1(41); // texture 92 becomes this one
			b.p1(1);
			b.p2(92);
			b.p2(texture);
		}
		b.p1(0);
		LocType loc = new LocType();
		loc.id = id;
		loc.decode(new Buffer(b.data));
		return loc;
	}

	private static GlModel place(LocType loc) {
		return (GlModel) loc.getStaticEntity(0, 0, null, 0, 0, null, false, null, false, 0).model;
	}

	private static Object field(GlModel model, String name) throws Exception {
		Field f = GlModel.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(model);
	}

	private static GlBuffer colors(GlModel model) throws Exception {
		return (GlBuffer) field(model, "colorBuffer");
	}

	private void anotherTextureLeavesTheFirstsColors() throws Exception {
		RawModel raw = new RawModel(3, 1, 0);
		raw.vertexCount = 3;
		raw.vertexX[1] = 10;
		raw.vertexY[2] = 10;
		raw.triangleCount = 1;
		raw.triangleVertexB[0] = 1;
		raw.triangleVertexC[0] = 2;
		raw.triangleTextures[0] = 92;
		raw.triangleTextureIndex[0] = -1;
		raw.calculateNormals();
		LocTypeList.rawModelCache.put(new GlModel(raw, 64, 768, false), MODEL);

		LocType plain = wall(11692, 92);
		colors(place(plain)).valid = true; // drawn once: its colours are on the graphics card
		GlModel next = place(plain); // the next area's
		assertTrue(colors(next).valid);

		GlModel other = place(wall(11837, 96));
		assertNotNull("the second kind has its own colours to send", field(other, "triangleColors"));
		assertTrue("the first kind has colours to draw with", colors(next).valid || field(next, "triangleColors") != null);
	}

	@Test
	public void aWallInAnotherTextureLeavesTheFirstsColors() throws Exception {
		Preferences.highDetailLighting = true;
		anotherTextureLeavesTheFirstsColors();
	}

	@Test
	public void soItIsWithoutDetailedLighting() throws Exception {
		Preferences.highDetailLighting = false;
		anotherTextureLeavesTheFirstsColors();
	}
}
