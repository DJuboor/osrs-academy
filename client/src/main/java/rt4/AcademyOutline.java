package rt4;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * academy: RuneLite's ModelOutlineRenderer for the software renderer. The triangles a model drew this frame (SoftwareModel.render),
 * for the render keys a plugin asked an outline for, filled into a mask; the outline is every pixel outside the mask
 * within the width of it, faded over the feather as RuneLite's (MAX_FEATHER 4: at width 4, feather 4 the pixels 1, 2, 3
 * and 4 away get 100%, 71%, 43% and 14% of the colour's alpha).
 */
public final class AcademyOutline {
	private static final int MAX_WIDTH = 50, MAX_FEATHER = 4;

	/** A model's projected triangles this frame, three x, y pairs each, on the canvas. */
	private static final class Triangles {
		int[] xy = new int[6 * 256];
		int n;
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;

		void add(int x, int y) {
			if (n == xy.length) {
				xy = java.util.Arrays.copyOf(xy, n * 2);
			}
			xy[n++] = x;
			xy[n++] = y;
			minX = Math.min(minX, x);
			maxX = Math.max(maxX, x);
			minY = Math.min(minY, y);
			maxY = Math.max(maxY, y);
		}
	}

	// building now (the scene's draw), and the last drawn frame's; only for the keys asked in the last 50 frames
	private static Map<Long, Triangles> building = new HashMap<>();
	private static volatile Map<Long, Triangles> drawn = Collections.emptyMap();
	private static final Map<Long, Integer> wanted = new ConcurrentHashMap<>();

	/** SoftwareModel.render projected a model: keep its visible triangles if its key's outline is wanted. */
	static void modelProjected(long key, int count, int[] a, int[] b, int[] c, int[] info, int[] screenX, int[] screenY, int offsetX, int offsetY) {
		if (key == 0 || wanted.isEmpty() || !wanted.containsKey(key)) {
			return;
		}
		Triangles t = building.computeIfAbsent(key, k -> new Triangles()); // a model drawn in parts: one outline round them all
		for (int i = 0; i < count; i++) {
			if (info != null && info[i] == -2) {
				continue; // a hidden face
			}
			int va = a[i], vb = b[i], vc = c[i];
			if (screenX[va] == -5000 || screenX[vb] == -5000 || screenX[vc] == -5000) {
				continue; // behind the camera
			}
			t.add(AcademyHiRes.down(screenX[va]) + offsetX, AcademyHiRes.down(screenY[va]) + offsetY); // academy: the sharp 3D world's pixels as the game's
			t.add(AcademyHiRes.down(screenX[vb]) + offsetX, AcademyHiRes.down(screenY[vb]) + offsetY);
			t.add(AcademyHiRes.down(screenX[vc]) + offsetX, AcademyHiRes.down(screenY[vc]) + offsetY);
		}
	}

	/** The scene was drawn: its models' triangles are this frame's. */
	static void sceneDrawn() {
		drawn = building;
		building = new HashMap<>();
		if (client.loop % 50 == 0) {
			wanted.values().removeIf(asked -> client.loop - asked > 50);
		}
	}

	/** The render key of an NPC, as its hull's; 0 for anything else. */
	public static long key(net.runelite.api.Actor actor) {
		return actor instanceof AcademyNpc ? ((AcademyNpc) actor).key() : 0;
	}

	/**
	 * Draws the outline of the model with this render key, as last drawn, inside the graphics' clip. False when there is
	 * none to draw (not drawn last frame, HD, or asked for the first time: it is kept from the next frame on).
	 */
	public static boolean draw(Graphics2D graphics, long key, int width, Color color, int feather) {
		if (key == 0 || width <= 0 || color.getAlpha() == 0) {
			return false;
		}
		wanted.put(key, client.loop);
		Triangles t = drawn.get(key);
		if (t == null || t.n == 0) {
			return false;
		}
		width = Math.min(width, MAX_WIDTH);
		feather = Math.max(0, Math.min(feather, MAX_FEATHER));
		java.awt.Rectangle clip = graphics.getClipBounds();
		int x0 = t.minX - width, y0 = t.minY - width, x1 = t.maxX + width + 1, y1 = t.maxY + width + 1;
		if (clip != null) {
			x0 = Math.max(x0, clip.x - width);
			y0 = Math.max(y0, clip.y - width);
			x1 = Math.min(x1, clip.x + clip.width + width);
			y1 = Math.min(y1, clip.y + clip.height + width);
		}
		int w = x1 - x0, h = y1 - y0;
		if (w <= 0 || h <= 0) {
			return false;
		}
		BufferedImage mask = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
		Graphics2D mg = mask.createGraphics();
		mg.setColor(Color.WHITE);
		mg.translate(-x0, -y0);
		int[] px = new int[3], py = new int[3];
		for (int i = 0; i < t.n; i += 6) {
			px[0] = t.xy[i];
			py[0] = t.xy[i + 1];
			px[1] = t.xy[i + 2];
			py[1] = t.xy[i + 3];
			px[2] = t.xy[i + 4];
			py[2] = t.xy[i + 5];
			mg.fillPolygon(px, py, 3);
			mg.drawPolygon(px, py, 3); // a sliver triangle still covers its pixels
		}
		mg.dispose();
		byte[] in = ((DataBufferByte) mask.getRaster().getDataBuffer()).getData();
		BufferedImage out = outline(in, w, h, width, color, feather);
		graphics.drawImage(out, x0, y0, null);
		return true;
	}

	/** The outline image of a mask (non-zero inside): RuneLite's distances and alphas. */
	static BufferedImage outline(byte[] in, int w, int h, int width, Color color, int feather) {
		List<int[]> offsets = offsets(width);
		double faded = (double) feather / MAX_FEATHER * (width - 0.5);
		float[] best = new float[w * h];
		java.util.Arrays.fill(best, Float.MAX_VALUE);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int i = y * w + x;
				if (in[i] == 0) {
					continue;
				}
				// an edge pixel: one beside it is outside
				boolean edge = x == 0 || y == 0 || x == w - 1 || y == h - 1 || in[i - 1] == 0 || in[i + 1] == 0 || in[i - w] == 0 || in[i + w] == 0;
				if (!edge) {
					continue;
				}
				for (int[] o : offsets) {
					int ox = x + o[0], oy = y + o[1];
					if (ox < 0 || oy < 0 || ox >= w || oy >= h) {
						continue;
					}
					int j = oy * w + ox;
					float d = Float.intBitsToFloat(o[2]);
					if (in[j] == 0 && d < best[j]) {
						best[j] = d;
					}
				}
			}
		}
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		int[] pixels = ((java.awt.image.DataBufferInt) out.getRaster().getDataBuffer()).getData();
		int rgb = color.getRGB() & 0xFFFFFF;
		for (int i = 0; i < pixels.length; i++) {
			if (best[i] == Float.MAX_VALUE) {
				continue;
			}
			double outer = width - best[i] + 0.5;
			double alpha = outer < faded ? outer / faded : 1.0;
			pixels[i] = (int) Math.round(color.getAlpha() * alpha) << 24 | rgb;
		}
		return out;
	}

	private static final Map<Integer, List<int[]>> OFFSETS = new ConcurrentHashMap<>();

	/** The pixel offsets within the width, with their distance (as a float's bits). */
	private static List<int[]> offsets(int width) {
		return OFFSETS.computeIfAbsent(width, wd -> {
			List<int[]> list = new ArrayList<>();
			for (int dy = -wd; dy <= wd; dy++) {
				for (int dx = -wd; dx <= wd; dx++) {
					double d = Math.hypot(dx, dy);
					if ((dx != 0 || dy != 0) && d <= wd) {
						list.add(new int[]{dx, dy, Float.floatToIntBits((float) d)});
					}
				}
			}
			return list;
		});
	}

	private AcademyOutline() {
	}
}
