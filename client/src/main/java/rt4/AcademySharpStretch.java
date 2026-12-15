package rt4;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * academy: Stretched Mode's smooth picture at a scale that is not a whole number (50%: one and a half times), drawn
 * sharp. Plain smooth enlarging blends every game pixel with its neighbours, so each edge is soft; nearest-neighbour
 * makes some pixels one screen pixel wide and some two, so text and lines are uneven. This is "sharp bilinear", as
 * emulators draw old games on modern screens: the picture as if enlarged to the next whole multiple (twice) with hard
 * pixels, then brought down to the window's size smoothly. Each game pixel keeps a solid middle and only the thin
 * border between two pixels is blended.
 *
 * Done in one step here, from the game's pixels straight to a picture the canvas's size, which is drawn without any
 * further scaling; only the part of the frame the game redrew is worked out again. A whole number scale is drawn
 * with hard pixels (AcademyStretch.graphics), and the fast option keeps nearest-neighbour: neither comes here.
 */
public final class AcademySharpStretch {
	private static int gameW, gameH, shownW, shownH;
	private static double scale;
	/** Per column and per row of the picture on screen: the two game pixels it blends and the second one's weight (0-256). */
	private static int[] x0, x1, xw, y0, y1, yw;
	/** Per game column: the first and the last screen column that samples it ([fillClean]). */
	private static int[] firstX, lastX;
	/** Per game row, where the game's frame is not the world's reduced copy: spanAt[row] .. spanAt[row + 1] in [spans], as start and end columns. */
	private static int[] spanAt = new int[0], spans = new int[1024];
	/** Dirty stretches of a game row nearer than this are taken as one. */
	static final int JOIN = 24;
	private static BufferedImage shown;
	private static int[] out;

	private AcademySharpStretch() {
	}

	/**
	 * For a screen pixel [i] (0 based) at [scale], sharp bilinear's blend: {first game pixel, second, weight of the
	 * second out of 256}. [n] game pixels. The picture is treated as enlarged by [k] (the next whole number up) with hard
	 * pixels, so a screen pixel whose middle is in a game pixel's middle (1 - 1/k) takes it whole; one nearer its edge
	 * blends the two pixels across that edge.
	 */
	static int[] tap(int i, double scale, int n) {
		int k = (int) Math.ceil(scale);
		double texel = (i + 0.5) / scale; // in game pixels, pixel p from p to p + 1
		double cell = Math.floor(texel), centre = texel - cell - 0.5; // -0.5 .. 0.5 from the pixel's middle
		double range = 0.5 - 0.5 / k;
		double f = (centre - Math.max(-range, Math.min(range, centre))) * k + 0.5; // 0 .. 1
		double q = cell + f - 0.5; // between pixel middles
		int a = (int) Math.floor(q);
		int w = (int) Math.round((q - a) * 256);
		if (w >= 256) {
			a++;
			w = 0;
		}
		int b = a + 1;
		a = Math.max(0, Math.min(n - 1, a));
		b = Math.max(0, Math.min(n - 1, b));
		return new int[] {a, b, w};
	}

	static void prepare(int gw, int gh, int sw, int sh, double s) {
		if (gw == gameW && gh == gameH && sw == shownW && sh == shownH && s == scale && shown != null) {
			return;
		}
		gameW = gw;
		gameH = gh;
		shownW = sw;
		shownH = sh;
		scale = s;
		x0 = new int[sw];
		x1 = new int[sw];
		xw = new int[sw];
		for (int i = 0; i < sw; i++) {
			int[] t = tap(i, s, gw);
			x0[i] = t[0];
			x1[i] = t[1];
			xw[i] = t[2];
		}
		y0 = new int[sh];
		y1 = new int[sh];
		yw = new int[sh];
		for (int i = 0; i < sh; i++) {
			int[] t = tap(i, s, gh);
			y0[i] = t[0];
			y1[i] = t[1];
			yw[i] = t[2];
		}
		// the spans of [fillClean]: per game column, the first and last screen column sampling it
		firstX = new int[gw];
		lastX = new int[gw];
		for (int c = 0, x = 0; c < gw; c++) {
			while (x < sw && x1[x] < c) {
				x++;
			}
			firstX[c] = x;
		}
		for (int c = gw - 1, x = sw - 1; c >= 0; c--) {
			while (x >= 0 && x0[x] > c) {
				x--;
			}
			lastX[c] = x;
		}
		shown = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
		out = ((DataBufferInt) shown.getRaster().getDataBuffer()).getData();
	}

	private static int mix(int a, int b, int w) {
		if (w == 0 || a == b) {
			return a;
		}
		int v = 256 - w;
		return ((((a >> 16) & 0xff) * v + ((b >> 16) & 0xff) * w) >> 8) << 16
			| ((((a >> 8) & 0xff) * v + ((b >> 8) & 0xff) * w) >> 8) << 8
			| (((a & 0xff) * v + (b & 0xff) * w) >> 8);
	}

	/** The screen pixels [sx0, sx1) x [sy0, sy1) of the picture worked out from [px], the game's frame, rows [gw] long. */
	static void fill(int[] px, int gw, int[] dst, int sw, int sx0, int sy0, int sx1, int sy1) {
		fill(px, gw, dst, sw, sx0, sy0, sx1, sy1, AcademyHiRes.live() && AcademyHiRes.hiW == sw && AcademyHiRes.downW == gw);
	}

	/** As above; [live]: the sharp 3D world (AcademyHiRes) is shown: where nothing was drawn over the world, its own pixels. */
	static void fill(int[] px, int gw, int[] dst, int sw, int sx0, int sy0, int sx1, int sy1, boolean live) {
		int[] hi = AcademyHiRes.hi, down = AcademyHiRes.down;
		int hl = AcademyHiRes.hl, hr = AcademyHiRes.hr, ht = AcademyHiRes.ht, hb = AcademyHiRes.hb;
		for (int y = sy0; y < sy1; y++) {
			int r0 = y0[y] * gw, r1 = y1[y] * gw, wy = yw[y], o = y * sw;
			boolean world = live && y >= ht && y < hb;
			for (int x = sx0; x < sx1; x++) {
				int a = x0[x], b = x1[x], wx = xw[x];
				if (world && x >= hl && x < hr && px[r0 + a] == down[r0 + a] && (wx == 0 || px[r0 + b] == down[r0 + b])
					&& (wy == 0 || px[r1 + a] == down[r1 + a] && (wx == 0 || px[r1 + b] == down[r1 + b]))) {
					dst[o + x] = hi[o + x];
					continue;
				}
				int top = mix(px[r0 + a], px[r0 + b], wx);
				dst[o + x] = wy == 0 ? top : mix(top, mix(px[r1 + a], px[r1 + b], wx), wy);
			}
		}
	}

	/**
	 * For the game rows [g0, g1): the stretches of columns where the game's frame [px] differs from
	 * the world's reduced copy [down], rows [gw] long of which [cols] are the game's (something was drawn over the world there, or it is outside the world's viewport,
	 * where the copy holds -1). Rows are compared a machine word at a time (Arrays.mismatch), so a row nothing was
	 * drawn over costs almost nothing.
	 */
	static void findSpans(int[] px, int[] down, int gw, int cols, int g0, int g1) {
		if (spanAt.length < g1 + 1) {
			spanAt = new int[g1 + 1];
		}
		int n = 0;
		for (int r = g0; r < g1; r++) {
			spanAt[r] = n;
			int base = r * gw, c = 0, first = n;
			while (c < cols) {
				int m = java.util.Arrays.mismatch(px, base + c, base + cols, down, base + c, base + cols);
				if (m < 0) {
					break;
				}
				int a = c + m, b = a + 1;
				while (b < cols && px[base + b] != down[base + b]) {
					b++;
				}
				if (n > first && a - spans[n - 1] < JOIN) {
					spans[n - 1] = b;
				} else {
					if (n + 2 > spans.length) {
						spans = java.util.Arrays.copyOf(spans, spans.length * 2);
					}
					spans[n++] = a;
					spans[n++] = b;
				}
				c = b;
			}
		}
		spanAt[g1] = n;
	}

	/**
	 * As [fill] while the sharp 3D world is shown, and the same picture: where the game's two rows a screen row samples
	 * are the world's copy ([findSpans] found nothing), the screen row is the big picture's row, copied whole; only the
	 * stretches something was drawn over are worked out pixel by pixel, by [fill] itself.
	 */
	static void fillClean(int[] px, int gw, int[] dst, int sw, int sx0, int sy0, int sx1, int sy1) {
		int[] hi = AcademyHiRes.hi;
		int hl = Math.max(sx0, AcademyHiRes.hl), hr = Math.min(sx1, AcademyHiRes.hr), ht = AcademyHiRes.ht, hb = AcademyHiRes.hb;
		int[] at = spanAt, sp = spans;
		for (int y = sy0; y < sy1; y++) {
			if (y < ht || y >= hb || hl >= hr) {
				fill(px, gw, dst, sw, sx0, y, sx1, y + 1, true);
				continue;
			}
			if (sx0 < hl) {
				fill(px, gw, dst, sw, sx0, y, hl, y + 1, true);
			}
			if (hr < sx1) {
				fill(px, gw, dst, sw, hr, y, sx1, y + 1, true);
			}
			int ra = y0[y], rb = y1[y], o = y * sw;
			int i = at[ra], ie = at[ra + 1], j = at[rb], je = at[rb + 1];
			if (ra == rb) {
				j = je;
			}
			int x = hl; // the row is done up to here
			while (i < ie || j < je) {
				int c0, c1;
				if (j >= je || i < ie && sp[i] <= sp[j]) {
					c0 = sp[i];
					c1 = sp[i + 1];
					i += 2;
				} else {
					c0 = sp[j];
					c1 = sp[j + 1];
					j += 2;
				}
				int a = Math.max(x, firstX[c0]), b = Math.min(hr, lastX[c1 - 1] + 1);
				if (b <= a) {
					continue;
				}
				if (a > x) {
					System.arraycopy(hi, o + x, dst, o + x, a - x);
				}
				fill(px, gw, dst, sw, a, y, b, y + 1, true);
				x = b;
			}
			if (x < hr) {
				System.arraycopy(hi, o + x, dst, o + x, hr - x);
			}
		}
	}

	/** Whether [fillClean] can do [fill]'s work: the sharp 3D world is shown and its pictures are this frame's sizes. */
	static boolean clean(int[] px, int gw, int sw) {
		return AcademyHiRes.live() && AcademyHiRes.hiW == sw && AcademyHiRes.downW == gw && AcademyHiRes.down.length >= gw * gameH
			&& px.length >= gw * gameH && AcademyHiRes.hi.length >= sw * shownH;
	}

	/** Rows a piece of a big frame's work is cut into for the other cores ([fillRows]). */
	static final int BAND = 64;
	/** A redrawn area smaller than this (screen pixels) is worked out on the game's thread alone. */
	static final int SPLIT_AT = 1 << 18;

	/**
	 * As [fill], a large area cut into bands of rows worked out at once on the computer's cores (the common pool; each
	 * screen pixel depends only on the game's frame, so the bands are independent). The game waits for all of them.
	 */
	static void fillRows(int[] px, int gw, int[] dst, int sw, int sx0, int sy0, int sx1, int sy1) {
		int bands = (sy1 - sy0 + BAND - 1) / BAND;
		boolean clean = sx0 < sx1 && sy0 < sy1 && clean(px, gw, sw); // untouched world rows are copied whole
		if (clean) {
			findSpans(px, AcademyHiRes.down, gw, gameW, y0[sy0], y1[sy1 - 1] + 1);
		}
		if ((long) (sx1 - sx0) * (sy1 - sy0) < SPLIT_AT || bands < 2 || java.util.concurrent.ForkJoinPool.getCommonPoolParallelism() < 2) {
			if (clean) {
				fillClean(px, gw, dst, sw, sx0, sy0, sx1, sy1);
			} else {
				fill(px, gw, dst, sw, sx0, sy0, sx1, sy1);
			}
			return;
		}
		java.util.stream.IntStream.range(0, bands).parallel().forEach(b -> {
			int y0 = sy0 + b * BAND;
			if (clean) {
				fillClean(px, gw, dst, sw, sx0, y0, sx1, Math.min(sy1, y0 + BAND));
			} else {
				fill(px, gw, dst, sw, sx0, y0, sx1, Math.min(sy1, y0 + BAND));
			}
		});
	}

	/**
	 * The game's frame [px] ([gw] x [gh]) drawn on the canvas through [g] (AcademyStretch.graphics: scaled to the
	 * canvas), sharp, for the game's rectangle [x, y, w, h] it redrew. False when this is not the sharp case, and the
	 * caller draws as it always did.
	 */
	public static boolean draw(Graphics g, int[] px, int bw, int bh, int x, int y, int w, int h) {
		double s = AcademyStretch.scale;
		// the game's picture is its canvas's size; the frame holding it can be wider and taller (DisplayMode makes the
		// software frame the window's size, the game then draws in its top left corner): its width is the row length
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		if (!AcademyStretch.sharp() || !(g instanceof Graphics2D) || bw < gw || bh < gh || gw <= 0 || gh <= 0
			|| px == null || px.length < bw * gh) {
			return false;
		}
		int sw = AcademyStretch.shownW(gw), sh = AcademyStretch.shownH(gh);
		prepare(gw, gh, sw, sh, s);
		// the screen pixels that sample the redrawn game pixels (a pixel blends one neighbour each way)
		int sx0 = Math.max(0, (int) Math.floor((x - 1) * s)), sy0 = Math.max(0, (int) Math.floor((y - 1) * s));
		int sx1 = Math.min(sw, (int) Math.ceil((x + w + 1) * s)), sy1 = Math.min(sh, (int) Math.ceil((y + h + 1) * s));
		if (sx0 >= sx1 || sy0 >= sy1) {
			return true;
		}
		fillRows(px, bw, out, sw, sx0, sy0, sx1, sy1); // on all cores
		Graphics2D g2 = (Graphics2D) g;
		java.awt.geom.AffineTransform was = g2.getTransform();
		java.awt.Shape clip = g2.getClip();
		try {
			g2.scale(1 / s, 1 / s); // back to the canvas's own pixels (a high-DPI screen's own scaling stays)
			g2.setClip(sx0, sy0, sx1 - sx0, sy1 - sy0);
			g2.drawImage(shown, 0, 0, null); // only the clip's part is drawn
		} finally {
			g2.setTransform(was);
			g2.setClip(clip);
		}
		return true;
	}
}
