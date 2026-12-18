package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Random;
import org.junit.After;
import org.junit.Test;

/** The scene's clear (AcademyClear) writes the very pixels SoftwareRaster.fillRect writes, and no others. */
public class AcademyClearTest {
	private final int[] pixels = SoftwareRaster.pixels;
	private final int width = SoftwareRaster.width, height = SoftwareRaster.height;
	private final int cl = SoftwareRaster.clipLeft, ct = SoftwareRaster.clipTop, cr = SoftwareRaster.clipRight, cb = SoftwareRaster.clipBottom;

	@After
	public void back() {
		if (pixels != null) {
			SoftwareRaster.setSize(pixels, width, height);
		} else {
			SoftwareRaster.pixels = null;
			SoftwareRaster.width = width;
			SoftwareRaster.height = height;
		}
		SoftwareRaster.clipLeft = cl;
		SoftwareRaster.clipTop = ct;
		SoftwareRaster.clipRight = cr;
		SoftwareRaster.clipBottom = cb;
	}

	private static int[] noise(int n, Random r) {
		int[] p = new int[n];
		for (int i = 0; i < n; i++) {
			p[i] = r.nextInt() | 1; // never the clear's black
		}
		return p;
	}

	/** One clear, the game's way and ours, on the same picture, clip and box. */
	private static void same(int w, int h, int[] clip, int[] box, Random r) {
		int[] before = noise(w * h + 1, r); // the frame's one pixel past its end, as BufferedImageFrameBuffer makes it
		int[] game = before.clone(), ours = before.clone();
		SoftwareRaster.setSize(game, w, h);
		SoftwareRaster.setClip(clip[0], clip[1], clip[2], clip[3]);
		SoftwareRaster.fillRect(box[0], box[1], box[2], box[3], 0);
		SoftwareRaster.setSize(ours, w, h);
		SoftwareRaster.setClip(clip[0], clip[1], clip[2], clip[3]);
		assertTrue("cleared " + Arrays.toString(box) + " in " + Arrays.toString(clip) + " of " + w + "x" + h,
			AcademyClear.scene(box[0], box[1], box[2], box[3]));
		assertArrayEquals("the same pixels for " + Arrays.toString(box) + " in " + Arrays.toString(clip) + " of " + w + "x" + h, game, ours);
	}

	@Test
	public void theClearWritesWhatTheGamesWrites() {
		Random r = new Random(61);
		// whole viewports at players' window sizes: the large ones are cleared in bands on all cores
		for (int[] s : new int[][] {{765, 503}, {1024, 768}, {1889, 1080}, {2560, 1400}, {3840, 2100}}) {
			same(s[0], s[1], new int[] {0, 0, s[0], s[1]}, new int[] {0, 0, s[0], s[1]}, r);
			same(s[0], s[1], new int[] {4, 4, s[0] - 253, s[1] - 169}, new int[] {4, 4, s[0] - 257, s[1] - 173}, r); // a fixed layout's viewport
		}
		// any box against any clip: partly or wholly outside it, empty, one pixel
		for (int k = 0; k < 400; k++) {
			int w = 1 + r.nextInt(700), h = 1 + r.nextInt(500);
			int l = r.nextInt(w), t = r.nextInt(h);
			int[] clip = {l, t, l + r.nextInt(w - l + 1), t + r.nextInt(h - t + 1)};
			int[] box = {r.nextInt(w + 40) - 20, r.nextInt(h + 40) - 20, r.nextInt(w + 40) - 10, r.nextInt(h + 40) - 10};
			same(w, h, clip, box, r);
		}
	}

	@Test
	public void theClearLeavesTheRestAlone() {
		Random r = new Random(62);
		int w = 2560, h = 1400;
		int[] before = noise(w * h + 1, r), ours = before.clone();
		SoftwareRaster.setSize(ours, w, h);
		SoftwareRaster.setClip(0, 0, w, h);
		assertTrue(AcademyClear.scene(300, 200, 1800, 1000));
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				boolean in = x >= 300 && x < 2100 && y >= 200 && y < 1200;
				if (ours[y * w + x] != (in ? 0 : before[y * w + x])) {
					throw new AssertionError("pixel " + x + "," + y);
				}
			}
		}
		assertEquals(before[w * h], ours[w * h]);
	}

	/** The scene's clear goes through AcademyClear, the game's own fillRect behind it. */
	@Test
	public void theSceneClearsThroughIt() throws Exception {
		String sr = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/ScriptRunner.java")), StandardCharsets.UTF_8);
		assertTrue(sr.contains("if (!AcademyClear.scene(left, top, width, height)) SoftwareRaster.fillRect(left, top, width, height, 0);"));
	}
}
