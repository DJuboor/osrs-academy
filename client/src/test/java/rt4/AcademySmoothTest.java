package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.Random;

import org.junit.Test;

/** Smooth animations without broken poses (AcademySmooth, through Model.applyAnimation). */
public class AcademySmoothTest {
	/** One pivot (type 0, part 0), then a transform of each given type on part 1. */
	private static AnimBase base(int... types) {
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		int n = types.length + 1;
		b.write(n);
		b.write(0);
		for (int t : types) {
			b.write(t);
		}
		for (int i = 0; i < n; i++) {
			b.write(0); // shadow
		}
		for (int i = 0; i < n; i++) {
			b.write(0xFF); // parts
			b.write(0xFF);
		}
		for (int i = 0; i < n; i++) {
			b.write(1);
		}
		for (int i = 0; i < n; i++) {
			b.write(i == 0 ? 0 : 1);
		}
		return new AnimBase(1, b.toByteArray());
	}

	/** A frame of [base]: for each transform after the pivot x, y, z (angles in 2048, a multiple of 8) or null. */
	private static AnimFrame frame(AnimBase base, int[]... moves) {
		ByteArrayOutputStream flags = new ByteArrayOutputStream(), values = new ByteArrayOutputStream();
		flags.write(0);
		for (int i = 0; i < moves.length; i++) {
			flags.write(moves[i] == null ? 0 : 7);
			for (int k = 0; moves[i] != null && k < 3; k++) {
				int v = base.types[i + 1] == 2 ? (moves[i][k] & 0x7FF) >> 3 : moves[i][k];
				values.write(v + 0xC000 >> 8);
				values.write(v + 0xC000);
			}
		}
		ByteArrayOutputStream all = new ByteArrayOutputStream();
		all.write(0);
		all.write(1);
		all.write(moves.length + 1);
		all.write(flags.toByteArray(), 0, flags.size());
		all.write(values.toByteArray(), 0, values.size());
		return new AnimFrame(all.toByteArray(), base);
	}

	private static final int[][] BONES = {{0}, {1, 2, 3}};

	/** A pivot at the middle and three points round it. */
	private static SoftwareModel model() throws Exception {
		SoftwareModel m = new SoftwareModel();
		m.vertexCount = 4;
		m.vertexX = new int[] {0, 1000, 0, 0};
		m.vertexY = new int[] {0, 0, 1000, 0};
		m.vertexZ = new int[] {0, 0, 0, 1000};
		Field f = SoftwareModel.class.getDeclaredField("boneVertices");
		f.setAccessible(true);
		f.set(m, BONES);
		return m;
	}

	private static AnimFrameset set(AnimFrame... frames) throws Exception {
		Field u = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		u.setAccessible(true);
		AnimFrameset s = (AnimFrameset) ((sun.misc.Unsafe) u.get(null)).allocateInstance(AnimFrameset.class);
		Field f = AnimFrameset.class.getDeclaredField("frames");
		f.setAccessible(true);
		f.set(s, frames);
		return s;
	}

	private static int[][] play(AnimFrame a, AnimFrame b, int delta, int length, boolean authored) throws Exception {
		SoftwareModel m = model();
		AnimFrameset s = set(a, b);
		m.applyAnimation(s, 0, s, 1, delta, length, false, authored);
		return new int[][] {m.vertexX, m.vertexY, m.vertexZ};
	}

	private static double apart(int[][] p, int[][] q, int v) {
		return Math.sqrt(Math.pow(p[0][v] - q[0][v], 2) + Math.pow(p[1][v] - q[1][v], 2) + Math.pow(p[2][v] - q[2][v], 2));
	}

	@Test
	public void aTurnAboutSeveralAxesGoesTheShortestWay() throws Exception {
		AnimBase base = base(2);
		Random random = new Random(530);
		for (int n = 0; n < 2000; n++) {
			int[] from = {random.nextInt(256) * 8, random.nextInt(256) * 8, random.nextInt(256) * 8};
			int[] to = {random.nextInt(256) * 8, random.nextInt(256) * 8, random.nextInt(256) * 8};
			AnimFrame a = frame(base, from), b = frame(base, to);
			int[][] start = play(a, b, 0, 4, false), end = play(b, a, 0, 4, false);
			for (int q = 1; q < 4; q++) {
				int[][] way = play(a, b, q, 4, false);
				for (int v = 1; v < 4; v++) {
					double most = apart(start, end, v) + 25; // whole units and 2048ths of a turn
					assertTrue("never outside its two places", apart(way, start, v) <= most && apart(way, end, v) <= most);
				}
			}
		}
	}

	@Test
	public void straightUpAndDownTurnsToo() throws Exception { // where y and z turn about one line
		AnimBase base = base(2);
		for (int x : new int[] {512, 1536}) {
			AnimFrame a = frame(base, new int[] {x, 400, 0}), b = frame(base, new int[] {x, 200, 200});
			int[][] start = play(a, b, 0, 4, false), end = play(b, a, 0, 4, false);
			for (int v = 1; v < 4; v++) {
				assertTrue(apart(play(a, b, 2, 4, false), start, v) <= apart(start, end, v) + 25);
				assertTrue(apart(play(a, b, 2, 4, false), end, v) <= apart(start, end, v) + 25);
			}
		}
	}

	/** A windmill's or a wheel's loop: one axis, evenly, over the turn's end: blended just as 530 does. */
	@Test
	public void aSteadyTurnBlendsOverItsLoopAsBefore() throws Exception {
		AnimBase base = base(2);
		AnimFrame[] loop = new AnimFrame[32];
		for (int i = 0; i < loop.length; i++) {
			loop[i] = frame(base, new int[] {0, 0, i * 64});
		}
		int before = -1;
		for (int i = 0; i < loop.length; i++) {
			for (int d = 0; d < 4; d++) {
				int[][] p = play(loop[i], loop[(i + 1) % loop.length], d, 4, false);
				assertArrayEquals(play(loop[i], loop[(i + 1) % loop.length], d, 4, true), p);
				int angle = (int) Math.round(Math.atan2(-p[1][1], p[0][1]) * 1024 / Math.PI) & 0x7FF;
				if (before >= 0) {
					assertEquals("one even step, also over the loop", 16, angle - before & 0x7FF, 1);
				}
				before = angle;
			}
		}
	}

	/** What stays hidden does, moves that cancel out do on the way too, and a plain move still blends. */
	@Test
	public void framesThatBlendWellStillDo() throws Exception {
		AnimBase base = base(1, 3);
		AnimFrame bottom = frame(base, new int[] {0, 0, 0}, new int[] {0, 0, 0});
		AnimFrame top = frame(base, new int[] {0, -2000, 0}, new int[] {0, 0, 0});
		AnimFrame shown = frame(base, new int[] {0, 400, 0}, null);
		assertArrayEquals(play(bottom, top, 0, 4, false), play(bottom, top, 2, 4, false)); // both nothing: still nothing
		AnimBase away = base(1, 1);
		AnimFrame there = frame(away, new int[] {0, 2000, 0}, new int[] {0, -2000, 0}), here = frame(away, null, null);
		assertArrayEquals("no path: as it is", play(there, here, 0, 4, false), play(there, here, 2, 4, false));
		int[][] half = play(shown, frame(base, new int[] {0, 800, 0}, null), 2, 4, false);
		assertEquals("a plain move still blends", 600, half[1][1]);
	}

	/** Moved far off and scaled to nothing, then back in its place: on the way it is out there, half its size. */
	@Test
	public void anOvershootIsHeldUnlessTheAnimationAsksForBlending() throws Exception {
		AnimBase base = base(1, 3);
		AnimFrame a = frame(base, new int[] {0, 16000, 0}, new int[] {0, 0, 0}), b = frame(base, null, null);
		assertTrue(AcademySmooth.breaks(a, b, BONES, model().vertexX, model().vertexY, model().vertexZ, 4, 1));
		assertArrayEquals(play(a, b, 0, 4, false), play(a, b, 2, 4, false));
		assertTrue("530's own blend, as its data asks", apart(play(a, b, 0, 4, true), play(a, b, 2, 4, true), 1) > 500);
		int[] x = model().vertexX, y = model().vertexY, z = model().vertexZ;
		for (int i = 0; i < 4; i++) { // HD's models are moved in sixteenths
			x[i] <<= 4;
			y[i] <<= 4;
			z[i] <<= 4;
		}
		assertEquals(AcademySmooth.overshoot(a, b, BONES, model().vertexX, model().vertexY, model().vertexZ, 4, 1),
			AcademySmooth.overshoot(a, b, BONES, x, y, z, 4, 16), 0.001);
	}

	@Test
	public void aClockBeforeTheFramesFirstStepIsItsFirstStep() throws Exception {
		AnimBase base = base(1);
		AnimFrame a = frame(base, new int[] {0, 0, 0}), b = frame(base, new int[] {0, 400, 0});
		assertArrayEquals(play(a, b, 0, 4, false), play(a, b, -1, 4, false));
		assertArrayEquals("no time to blend in", play(a, b, 0, 4, false), play(a, b, 1, 0, false));
	}

	@Test
	public void aPartHiddenOrShownIsSoAtOnce() {
		assertTrue(AcademySmooth.fades(0, 32));
		assertTrue(AcademySmooth.fades(-600, 0));
		assertFalse("a glow that grows still does", AcademySmooth.fades(4, 12));
	}
}
