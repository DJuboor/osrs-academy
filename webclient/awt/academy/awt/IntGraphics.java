package academy.awt;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.GradientPaint;
import java.awt.Paint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.ImageObserver;

/**
 * Graphics2D over an int array of pixels, 0xRRGGBB (the window, the game's raster) or 0xAARRGGBB (an image with alpha):
 * what RuneLite's overlays draw with. Shapes are filled by exact coverage (each edge's signed area added into a row
 * buffer, summed along the row), smooth when antialiasing is asked for and cut at half coverage when not; a stroke is
 * its segments' boxes and round joints filled as one shape, or plain one-pixel lines when thin and not smooth. Colour
 * goes on by the composite's rule (source over, source, source atop, clear) and alpha. Text of the RuneScape fonts is
 * the desktop's own pixels (Glyphs); any other font is the host's.
 */
public final class IntGraphics extends Graphics2D {
	private static final ThreadLocal<float[]> SCRATCH = new ThreadLocal<>();
	/** The one picture whose drawn part is asked for (see touched), and the first and last pixel drawn on since it was. */
	private static int[] watched;
	private static int first, last;
	private final boolean watch;
	private final int[] dst;
	private final int dw, dh;
	private final boolean screen, alphaDst;
	private double m00 = 1, m10, m01, m11 = 1, m02, m12; // the user's space to the pixels'
	private int cx0, cy0, cx1, cy1; // the clip, in pixels
	private Color color = Color.black, background = Color.black;
	private Font font = new Font("Dialog", Font.PLAIN, 12);
	private Stroke stroke = new BasicStroke();
	private Composite composite = AlphaComposite.SrcOver;
	private int rule = AlphaComposite.SRC_OVER, extra = 256;
	private boolean smooth;

	public IntGraphics(int[] dst, int dw, int dh, int tx, int ty, int cw, int ch, boolean screen) {
		this(dst, dw, dh, tx, ty, cw, ch, screen, false);
	}

	public IntGraphics(int[] dst, int dw, int dh, int tx, int ty, int cw, int ch, boolean screen, boolean alphaDst) {
		this.dst = dst;
		watch = dst == watched;
		this.dw = dw;
		this.dh = dh;
		this.m02 = tx;
		this.m12 = ty;
		this.screen = screen;
		this.alphaDst = alphaDst;
		cx0 = Math.max(0, tx);
		cy0 = Math.max(0, ty);
		cx1 = Math.min(dw, tx + cw);
		cy1 = Math.min(dh, ty + ch);
	}

	/** The rows of [px], [w] wide and [h] high, drawn on since this was last asked: {first, the one after the last}. */
	public static int[] touched(int[] px, int w, int h) {
		int[] rows = watched != px ? new int[] {0, h} : last < 0 ? new int[] {0, 0} : new int[] {first / w, last / w + 1};
		watched = px;
		first = Integer.MAX_VALUE;
		last = -1;
		return rows;
	}

	private void touch(int from, int to) {
		if (watch) {
			first = Math.min(first, from);
			last = Math.max(last, to);
		}
	}

	private void drawn() {
		if (screen) {
			Host.present();
		}
	}

	private boolean plain() {
		return m00 == 1 && m11 == 1 && m01 == 0 && m10 == 0;
	}

	private int ox() {
		return (int) Math.floor(m02 + 0.5);
	}

	private int oy() {
		return (int) Math.floor(m12 + 0.5);
	}

	@Override
	public Graphics create() {
		IntGraphics g = new IntGraphics(dst, dw, dh, 0, 0, 0, 0, screen, alphaDst);
		g.m00 = m00;
		g.m10 = m10;
		g.m01 = m01;
		g.m11 = m11;
		g.m02 = m02;
		g.m12 = m12;
		g.cx0 = cx0;
		g.cy0 = cy0;
		g.cx1 = cx1;
		g.cy1 = cy1;
		g.color = color;
		g.background = background;
		g.font = font;
		g.stroke = stroke;
		g.composite = composite;
		g.rule = rule;
		g.extra = extra;
		g.smooth = smooth;
		return g;
	}

	// the state

	@Override
	public void translate(int x, int y) {
		translate((double) x, (double) y);
	}

	@Override
	public void translate(double x, double y) {
		m02 += m00 * x + m01 * y;
		m12 += m10 * x + m11 * y;
	}

	@Override
	public void rotate(double theta) {
		double c = Math.cos(theta), s = Math.sin(theta), a = m00 * c + m01 * s, b = m10 * c + m11 * s;
		m01 = m01 * c - m00 * s;
		m11 = m11 * c - m10 * s;
		m00 = a;
		m10 = b;
	}

	@Override
	public void rotate(double theta, double x, double y) {
		translate(x, y);
		rotate(theta);
		translate(-x, -y);
	}

	@Override
	public void scale(double sx, double sy) {
		m00 *= sx;
		m10 *= sx;
		m01 *= sy;
		m11 *= sy;
	}

	@Override
	public AffineTransform getTransform() {
		return new AffineTransform(m00, m10, m01, m11, m02, m12);
	}

	@Override
	public void setTransform(AffineTransform t) {
		if (t == null) {
			t = new AffineTransform();
		}
		m00 = t.getScaleX();
		m10 = t.getShearY();
		m01 = t.getShearX();
		m11 = t.getScaleY();
		m02 = t.getTranslateX();
		m12 = t.getTranslateY();
	}

	@Override
	public void transform(AffineTransform t) {
		AffineTransform now = getTransform();
		now.concatenate(t);
		setTransform(now);
	}

	@Override
	public Color getColor() {
		return color;
	}

	/** What fills a rectangle in place of the colour; other shapes take the colour. */
	private GradientPaint gradient;

	@Override
	public void setColor(Color c) {
		if (c != null) {
			color = c;
			gradient = null;
		}
	}

	@Override
	public Paint getPaint() {
		return gradient != null ? gradient : color;
	}

	@Override
	public void setPaint(Paint paint) {
		if (paint instanceof Color) {
			setColor((Color) paint);
		} else if (paint instanceof GradientPaint) {
			gradient = (GradientPaint) paint;
		}
	}

	@Override
	public Color getBackground() {
		return background;
	}

	@Override
	public void setBackground(Color c) {
		if (c != null) {
			background = c;
		}
	}

	@Override
	public Font getFont() {
		return font;
	}

	@Override
	public void setFont(Font f) {
		if (f != null) {
			font = f;
		}
	}

	@Override
	public FontMetrics getFontMetrics(Font f) {
		return new FontMetrics(f);
	}

	@Override
	public Stroke getStroke() {
		return stroke;
	}

	@Override
	public void setStroke(Stroke s) {
		if (s != null) {
			stroke = s;
		}
	}

	@Override
	public Composite getComposite() {
		return composite;
	}

	@Override
	public void setComposite(Composite c) {
		if (c instanceof AlphaComposite) {
			composite = c;
			rule = ((AlphaComposite) c).getRule();
			extra = Math.round(((AlphaComposite) c).getAlpha() * 256);
		}
	}

	@Override
	public void setRenderingHint(RenderingHints.Key key, Object value) {
		if (key == RenderingHints.KEY_ANTIALIASING) {
			smooth = value == RenderingHints.VALUE_ANTIALIAS_ON;
		}
	}

	@Override
	public Object getRenderingHint(RenderingHints.Key key) {
		return key == RenderingHints.KEY_ANTIALIASING ? (smooth ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF) : null;
	}

	@Override
	public Rectangle getClipBounds() {
		return new Rectangle(cx0 - ox(), cy0 - oy(), Math.max(0, cx1 - cx0), Math.max(0, cy1 - cy0));
	}

	@Override
	public Shape getClip() {
		return getClipBounds();
	}

	@Override
	public void clipRect(int x, int y, int w, int h) {
		cx0 = Math.max(cx0, x + ox());
		cy0 = Math.max(cy0, y + oy());
		cx1 = Math.min(cx1, x + ox() + w);
		cy1 = Math.min(cy1, y + oy() + h);
	}

	@Override
	public void setClip(int x, int y, int w, int h) {
		cx0 = Math.max(0, x + ox());
		cy0 = Math.max(0, y + oy());
		cx1 = Math.min(dw, x + ox() + w);
		cy1 = Math.min(dh, y + oy() + h);
	}

	@Override
	public void setClip(Shape s) {
		if (s == null) {
			cx0 = 0;
			cy0 = 0;
			cx1 = dw;
			cy1 = dh;
		} else {
			Rectangle r = s.getBounds();
			setClip(r.x, r.y, r.width, r.height);
		}
	}

	@Override
	public void clip(Shape s) {
		if (s != null) {
			Rectangle r = s.getBounds();
			clipRect(r.x, r.y, r.width, r.height);
		}
	}

	// a pixel

	static int blend(int d, int s, int a) {
		int rb = ((s & 0xff00ff) * a + (d & 0xff00ff) * (255 - a)) >>> 8 & 0xff00ff;
		int g = ((s & 0xff00) * a + (d & 0xff00) * (255 - a)) >>> 8 & 0xff00;
		return 0xff000000 | rb | g;
	}

	/** The colour (its alpha bits ignored) onto pixel o with alpha a (0 to 255), by the composite's rule. */
	private void put(int o, int rgb, int a) {
		touch(o, o);
		if (rule == AlphaComposite.SRC_OVER) {
			if (a <= 0) {
				return;
			}
			int d = dst[o];
			if (!alphaDst) {
				dst[o] = a >= 255 ? 0xff000000 | rgb : blend(d, rgb, a);
				return;
			}
			int da = d >>> 24;
			if (a >= 255 || da == 0) {
				dst[o] = Math.min(255, a) << 24 | rgb & 0xffffff;
				return;
			}
			int under = da * (255 - a) / 255, oa = a + under;
			int r = ((rgb >> 16 & 255) * a + (d >> 16 & 255) * under) / oa, g = ((rgb >> 8 & 255) * a + (d >> 8 & 255) * under) / oa, b = ((rgb & 255) * a + (d & 255) * under) / oa;
			dst[o] = oa << 24 | r << 16 | g << 8 | b;
		} else if (rule == AlphaComposite.SRC) {
			dst[o] = alphaDst ? Math.max(0, Math.min(255, a)) << 24 | rgb & 0xffffff : 0xff000000 | rgb;
		} else if (rule == AlphaComposite.SRC_ATOP || rule == AlphaComposite.SRC_IN) {
			int d = dst[o], da = alphaDst ? d >>> 24 : 255;
			if (da != 0 && a > 0) {
				dst[o] = da << 24 | blend(d, rgb, Math.min(255, a)) & 0xffffff;
			}
		} else if (rule == AlphaComposite.CLEAR) {
			dst[o] = alphaDst ? 0 : 0xff000000;
		} else if (rule != AlphaComposite.DST) {
			if (a > 0) {
				dst[o] = alphaDst ? Math.min(255, a) << 24 | rgb & 0xffffff : blend(dst[o], rgb, Math.min(255, a));
			}
		}
	}

	/** The colour's own alpha under the composite's. */
	private int alpha() {
		return color.getAlpha() * extra >> 8;
	}

	private void box(int x0, int y0, int x1, int y1) {
		x0 = Math.max(cx0, x0);
		y0 = Math.max(cy0, y0);
		x1 = Math.min(cx1, x1);
		y1 = Math.min(cy1, y1);
		if (x1 <= x0 || y1 <= y0) {
			return;
		}
		int rgb = color.getRGB() & 0xffffff, a = alpha();
		if (rule == AlphaComposite.SRC_OVER && a >= 255) {
			touch(y0 * dw + x0, (y1 - 1) * dw + x1 - 1);
			for (int y = y0; y < y1; y++) {
				java.util.Arrays.fill(dst, y * dw + x0, y * dw + x1, 0xff000000 | rgb);
			}
			return;
		}
		for (int y = y0; y < y1; y++) {
			for (int o = y * dw + x0, end = y * dw + x1; o < end; o++) {
				put(o, rgb, a);
			}
		}
	}

	// shapes

	private float[] device(float[] run, float shift) {
		float[] out = new float[run.length];
		out[0] = run[0];
		for (int i = 1; i + 1 < run.length; i += 2) {
			out[i] = (float) (m00 * run[i] + m01 * run[i + 1] + m02) + shift;
			out[i + 1] = (float) (m10 * run[i] + m11 * run[i + 1] + m12) + shift;
		}
		return out;
	}

	/** Polygons (pixel space, each {x0, y0, x1, y1, ...}, closed) filled as one shape with the colour. */
	private void fillPolygons(java.util.List<float[]> polygons) {
		float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
		for (float[] p : polygons) {
			for (int i = 0; i + 1 < p.length; i += 2) {
				minX = Math.min(minX, p[i]);
				maxX = Math.max(maxX, p[i]);
				minY = Math.min(minY, p[i + 1]);
				maxY = Math.max(maxY, p[i + 1]);
			}
		}
		int bx0 = Math.max(cx0, (int) Math.floor(minX)), by0 = Math.max(cy0, (int) Math.floor(minY)), bx1 = Math.min(cx1, (int) Math.ceil(maxX)), by1 = Math.min(cy1, (int) Math.ceil(maxY));
		int bw = bx1 - bx0, bh = by1 - by0;
		if (bw <= 0 || bh <= 0 || !(maxX >= minX)) {
			return;
		}
		int stride = bw + 2;
		float[] a = SCRATCH.get();
		if (a == null || a.length < stride * bh) {
			a = new float[Math.max(stride * bh, 4096)];
			SCRATCH.set(a);
		}
		java.util.Arrays.fill(a, 0, stride * bh, 0);
		for (float[] p : polygons) {
			int n = p.length / 2;
			for (int i = 0, j = n - 1; i < n; j = i++) {
				edge(a, stride, bw, bh, p[j * 2] - bx0, p[j * 2 + 1] - by0, p[i * 2] - bx0, p[i * 2 + 1] - by0);
			}
		}
		int rgb = color.getRGB() & 0xffffff, alpha = alpha();
		for (int y = 0; y < bh; y++) {
			float sum = 0;
			int row = y * stride, o = (by0 + y) * dw + bx0;
			for (int x = 0; x < bw; x++, o++) {
				sum += a[row + x];
				float cover = sum < 0 ? -sum : sum;
				if (cover > 0.003f) {
					int c = smooth ? (cover >= 1 ? 255 : (int) (cover * 255 + 0.5f)) : cover >= 0.5f ? 255 : 0;
					if (c != 0) {
						put(o, rgb, c == 255 ? alpha : alpha * c / 255);
					}
				}
			}
		}
	}

	/** One edge's signed area into the rows it crosses (the box is bw by bh, a row stride wide; x past the box counts at its side). */
	private static void edge(float[] a, int stride, int bw, int bh, float x0, float y0, float x1, float y1) {
		if (y0 == y1) {
			return;
		}
		float dir = 1;
		if (y0 > y1) {
			dir = -1;
			float t = x0;
			x0 = x1;
			x1 = t;
			t = y0;
			y0 = y1;
			y1 = t;
		}
		if (y1 <= 0 || y0 >= bh) {
			return;
		}
		float dxdy = (x1 - x0) / (y1 - y0), x = x0;
		int from = 0;
		if (y0 < 0) {
			x -= y0 * dxdy;
		} else {
			from = (int) y0;
		}
		int to = Math.min(bh, (int) Math.ceil(y1));
		for (int y = from; y < to; y++) {
			float dy = Math.min(y + 1, y1) - Math.max(y, y0), next = x + dxdy * dy, d = dy * dir;
			float xa = Math.max(0, Math.min(bw, Math.min(x, next))), xb = Math.max(0, Math.min(bw, Math.max(x, next)));
			int row = y * stride;
			float floor = (float) Math.floor(xa), ceil = (float) Math.ceil(xb);
			int ia = (int) floor, ib = (int) ceil;
			if (ib <= ia + 1) {
				float mid = 0.5f * (xa + xb) - floor;
				a[row + ia] += d - d * mid;
				a[row + ia + 1] += d * mid;
			} else {
				float s = 1 / (xb - xa), fa = xa - floor, a0 = 0.5f * s * (1 - fa) * (1 - fa), fb = xb - ceil + 1, am = 0.5f * s * fb * fb;
				a[row + ia] += d * a0;
				if (ib == ia + 2) {
					a[row + ia + 1] += d * (1 - a0 - am);
				} else {
					float a1 = s * (1.5f - fa);
					a[row + ia + 1] += d * (a1 - a0);
					for (int xi = ia + 2; xi < ib - 1; xi++) {
						a[row + xi] += d * s;
					}
					a[row + ib - 1] += d * (1 - (a1 + (ib - ia - 3) * s) - am);
				}
				a[row + ib] += d * am;
			}
			x = next;
		}
	}

	private void fillRuns(float[][] runs) {
		java.util.List<float[]> polygons = new java.util.ArrayList<>();
		for (float[] run : runs) {
			if (run.length >= 7) {
				float[] d = device(run, 0);
				polygons.add(java.util.Arrays.copyOfRange(d, 1, d.length));
			}
		}
		fillPolygons(polygons);
	}

	private static float[] counterTurned(float[] p) {
		double area = 0;
		int n = p.length / 2;
		for (int i = 0, j = n - 1; i < n; j = i++) {
			area += (double) p[j * 2] * p[i * 2 + 1] - (double) p[i * 2] * p[j * 2 + 1];
		}
		if (area < 0) {
			for (int i = 0; i < n / 2; i++) {
				int k = n - 1 - i;
				float x = p[i * 2], y = p[i * 2 + 1];
				p[i * 2] = p[k * 2];
				p[i * 2 + 1] = p[k * 2 + 1];
				p[k * 2] = x;
				p[k * 2 + 1] = y;
			}
		}
		return p;
	}

	private void strokeRuns(float[][] runs) {
		BasicStroke bs = stroke instanceof BasicStroke ? (BasicStroke) stroke : new BasicStroke();
		float width = (float) (bs.getLineWidth() * Math.sqrt(Math.abs(m00 * m11 - m01 * m10)));
		if (!smooth && width <= 1.5f) {
			int rgb = color.getRGB() & 0xffffff, a = alpha();
			for (float[] run : runs) {
				float[] d = device(run, 0);
				int n = (d.length - 1) / 2;
				boolean closed = d[0] != 0 && n > 2;
				for (int i = 0; i + 1 < n + (closed ? 1 : 0); i++) {
					int p = 1 + i * 2, q = 1 + (i + 1) % n * 2;
					// each line without its first pixel (the one before it drew that), but the first of an open run
					thin(Math.round(d[p]), Math.round(d[p + 1]), Math.round(d[q]), Math.round(d[q + 1]), rgb, a, i == 0 && !closed);
				}
				if (n == 1) {
					thin(Math.round(d[1]), Math.round(d[2]), Math.round(d[1]), Math.round(d[2]), rgb, a, true);
				}
			}
			return;
		}
		width = Math.max(width, 1);
		float half = width / 2, shift = Math.round(width) % 2 == 1 ? 0.5f : 0; // an odd width sits on the pixels' centres
		java.util.List<float[]> polygons = new java.util.ArrayList<>();
		for (float[] run : runs) {
			float[] d = device(run, shift);
			int n = (d.length - 1) / 2;
			boolean closed = d[0] != 0 && n > 2;
			int segments = closed ? n : n - 1;
			for (int i = 0; i < segments; i++) {
				int p = 1 + i * 2, q = 1 + (i + 1) % n * 2;
				float dx = d[q] - d[p], dy = d[q + 1] - d[p + 1], length = (float) Math.sqrt(dx * dx + dy * dy);
				if (length < 1e-4f) {
					continue;
				}
				dx /= length;
				dy /= length;
				float px = d[p], py = d[p + 1], qx = d[q], qy = d[q + 1];
				if (!closed && bs.getEndCap() == BasicStroke.CAP_SQUARE) { // an open run's two ends reach half a width further
					if (i == 0) {
						px -= dx * half;
						py -= dy * half;
					}
					if (i == segments - 1) {
						qx += dx * half;
						qy += dy * half;
					}
				}
				float nx = -dy * half, ny = dx * half;
				polygons.add(counterTurned(new float[] {px + nx, py + ny, qx + nx, qy + ny, qx - nx, qy - ny, px - nx, py - ny}));
			}
			if (width > 1.5f) { // the joints, and round ends: a disc
				for (int i = 0; i < n; i++) {
					boolean end = !closed && (i == 0 || i == n - 1);
					if (end && bs.getEndCap() != BasicStroke.CAP_ROUND) {
						continue;
					}
					int sides = Math.max(8, Math.min(32, (int) (width * 2)));
					float[] disc = new float[sides * 2];
					for (int k = 0; k < sides; k++) {
						double t = 2 * Math.PI * k / sides;
						disc[k * 2] = d[1 + i * 2] + (float) Math.cos(t) * half;
						disc[k * 2 + 1] = d[2 + i * 2] + (float) Math.sin(t) * half;
					}
					polygons.add(counterTurned(disc));
				}
			}
		}
		fillPolygons(polygons);
	}

	private void thin(int x0, int y0, int x1, int y1, int rgb, int a, boolean first) {
		int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, err = dx - dy;
		for (boolean draw = first; ; draw = true) {
			if (draw && x0 >= cx0 && x0 < cx1 && y0 >= cy0 && y0 < cy1) {
				put(y0 * dw + x0, rgb, a);
			}
			if (x0 == x1 && y0 == y1) {
				break;
			}
			int e2 = 2 * err;
			if (e2 > -dy) {
				err -= dy;
				x0 += sx;
			}
			if (e2 < dx) {
				err += dx;
				y0 += sy;
			}
		}
	}

	private static float[] ints(int[] xs, int[] ys, int n, boolean closed) {
		float[] run = new float[1 + n * 2];
		run[0] = closed ? 1 : 0;
		for (int i = 0; i < n; i++) {
			run[1 + i * 2] = xs[i];
			run[2 + i * 2] = ys[i];
		}
		return run;
	}

	private static float[] arc(double x, double y, double w, double h, double start, double extent, boolean pie) {
		int steps = Math.max(3, (int) Math.ceil(Math.abs(extent) / 360 * Math.max(16, Math.min(128, (w + h) * 1.2))));
		boolean whole = Math.abs(extent) >= 360;
		float[] run = new float[1 + (steps + (whole ? 0 : 1) + (pie && !whole ? 1 : 0)) * 2];
		run[0] = pie || whole ? 1 : 0;
		int n = 1;
		for (int i = 0; i < steps + (whole ? 0 : 1); i++) {
			double t = Math.toRadians(start + extent * i / steps);
			run[n++] = (float) (x + w / 2 + Math.cos(t) * w / 2);
			run[n++] = (float) (y + h / 2 - Math.sin(t) * h / 2);
		}
		if (pie && !whole) {
			run[n++] = (float) (x + w / 2);
			run[n] = (float) (y + h / 2);
		}
		return run;
	}

	/** A rounded rectangle's outline as one closed run (fillRoundRect's, and java.awt.geom.RoundRectangle2D's). */
	public static float[] round(double x, double y, double w, double h, double aw, double ah) {
		aw = Math.min(aw, w);
		ah = Math.min(ah, h);
		float[] run = new float[1 + 4 * 7 * 2];
		run[0] = 1;
		int n = 1;
		double[][] corners = {{x + w - aw / 2, y + ah / 2, 90}, {x + aw / 2, y + ah / 2, 180}, {x + aw / 2, y + h - ah / 2, 270}, {x + w - aw / 2, y + h - ah / 2, 0}};
		for (int c = 0; c < 4; c++) { // counterclockwise from the top right, each corner a quarter turn
			double from = c == 0 ? 0 : corners[c - 1][2];
			for (int i = 0; i < 7; i++) {
				double t = Math.toRadians(from + 90.0 * i / 6);
				run[n++] = (float) (corners[c][0] + Math.cos(t) * aw / 2);
				run[n++] = (float) (corners[c][1] - Math.sin(t) * ah / 2);
			}
		}
		return run;
	}

	@Override
	public void fill(Shape s) {
		if (s instanceof Rectangle && plain()) {
			Rectangle r = (Rectangle) s;
			box(r.x + ox(), r.y + oy(), r.x + ox() + r.width, r.y + oy() + r.height);
		} else if (s != null) {
			fillRuns(s.outline());
		}
		drawn();
	}

	@Override
	public void draw(Shape s) {
		if (s instanceof Rectangle) {
			Rectangle r = (Rectangle) s;
			drawRect(r.x, r.y, r.width, r.height);
			return;
		}
		if (s != null) {
			strokeRuns(s.outline());
		}
		drawn();
	}

	private boolean hairline() {
		return plain() && !smooth && (!(stroke instanceof BasicStroke) || ((BasicStroke) stroke).getLineWidth() <= 1.5f);
	}

	@Override
	public void fillRect(int x, int y, int w, int h) {
		if (gradient != null) {
			GradientPaint each = gradient;
			for (int py = y; py < y + h; py++) {
				for (int px = x; px < x + w; px++) {
					setColor(each.at(px, py));
					fillRect(px, py, 1, 1);
				}
			}
			gradient = each;
			return;
		}
		if (plain()) {
			box(x + ox(), y + oy(), x + ox() + w, y + oy() + h);
		} else {
			fillRuns(new float[][] {{1, x, y, x + w, y, x + w, y + h, x, y + h}});
		}
		drawn();
	}

	@Override
	public void clearRect(int x, int y, int w, int h) {
		Color was = color;
		int ruleWas = rule, extraWas = extra;
		color = background;
		rule = AlphaComposite.SRC;
		extra = 256;
		fillRect(x, y, w, h);
		color = was;
		rule = ruleWas;
		extra = extraWas;
	}

	@Override
	public void drawRect(int x, int y, int w, int h) {
		if (w < 0 || h < 0) {
			return;
		}
		if (hairline()) {
			int x0 = x + ox(), y0 = y + oy();
			box(x0, y0, x0 + w + 1, y0 + 1);
			if (h > 0) {
				box(x0, y0 + h, x0 + w + 1, y0 + h + 1);
			}
			box(x0, y0 + 1, x0 + 1, y0 + h);
			if (w > 0) {
				box(x0 + w, y0 + 1, x0 + w + 1, y0 + h);
			}
		} else {
			strokeRuns(new float[][] {{1, x, y, x + w, y, x + w, y + h, x, y + h}});
		}
		drawn();
	}

	@Override
	public void drawLine(int x0, int y0, int x1, int y1) {
		strokeRuns(new float[][] {{0, x0, y0, x1, y1}});
		drawn();
	}

	@Override
	public void drawOval(int x, int y, int w, int h) {
		strokeRuns(new float[][] {arc(x, y, w, h, 0, 360, false)});
		drawn();
	}

	@Override
	public void fillOval(int x, int y, int w, int h) {
		fillRuns(new float[][] {arc(x, y, w, h, 0, 360, true)});
		drawn();
	}

	@Override
	public void drawArc(int x, int y, int w, int h, int start, int extent) {
		strokeRuns(new float[][] {arc(x, y, w, h, start, extent, false)});
		drawn();
	}

	@Override
	public void fillArc(int x, int y, int w, int h, int start, int extent) {
		fillRuns(new float[][] {arc(x, y, w, h, start, extent, true)});
		drawn();
	}

	@Override
	public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) {
		strokeRuns(new float[][] {round(x, y, w, h, aw, ah)});
		drawn();
	}

	@Override
	public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) {
		fillRuns(new float[][] {round(x, y, w, h, aw, ah)});
		drawn();
	}

	@Override
	public void drawPolyline(int[] xs, int[] ys, int n) {
		strokeRuns(new float[][] {ints(xs, ys, n, false)});
		drawn();
	}

	@Override
	public void drawPolygon(int[] xs, int[] ys, int n) {
		strokeRuns(new float[][] {ints(xs, ys, n, true)});
		drawn();
	}

	@Override
	public void fillPolygon(int[] xs, int[] ys, int n) {
		fillRuns(new float[][] {ints(xs, ys, n, true)});
		drawn();
	}

	// images

	@Override
	public boolean drawImage(Image image, int x, int y, ImageObserver observer) {
		if (!(image instanceof BufferedImage)) {
			return false;
		}
		BufferedImage src = (BufferedImage) image;
		if (!plain()) {
			return drawImage(image, AffineTransform.getTranslateInstance(x, y), observer);
		}
		int[] sp = src.pixels();
		int sw = src.getWidth(), sh = src.getHeight(), left = x + ox(), top = y + oy();
		int x0 = Math.max(cx0, left), y0 = Math.max(cy0, top), x1 = Math.min(cx1, left + sw), y1 = Math.min(cy1, top + sh);
		if (x1 > x0 && y1 > y0) {
			touch(y0 * dw + x0, (y1 - 1) * dw + x1 - 1);
			boolean alpha = src.hasAlpha(), fast = rule == AlphaComposite.SRC_OVER && extra >= 256;
			for (int py = y0; py < y1; py++) {
				int so = (py - top) * sw + (x0 - left), o = py * dw + x0;
				if (!alpha && fast && !alphaDst) {
					System.arraycopy(sp, so, dst, o, x1 - x0);
					continue;
				}
				for (int n = x1 - x0; n > 0; n--, so++, o++) {
					int s = sp[so], a = alpha ? s >>> 24 : 255;
					if (fast && a == 255) {
						dst[o] = 0xff000000 | s;
					} else {
						put(o, s & 0xffffff, a * extra >> 8);
					}
				}
			}
		}
		drawn();
		return true;
	}

	/** Scaled: each pixel the mean of the source pixels it covers when shrinking, the nearest when growing. */
	@Override
	public boolean drawImage(Image image, int x, int y, int width, int height, ImageObserver observer) {
		if (!(image instanceof BufferedImage) || width == 0 || height == 0) {
			return false;
		}
		BufferedImage src = (BufferedImage) image;
		int sw = src.getWidth(), sh = src.getHeight();
		if (sw == width && sh == height) {
			return drawImage(image, x, y, observer);
		}
		if (!plain() || width < 0 || height < 0) { // less than nothing: mirrored, to the left or upward
			AffineTransform t = AffineTransform.getTranslateInstance(x, y);
			t.scale(width / (double) sw, height / (double) sh);
			return drawImage(image, t, observer);
		}
		int[] sp = src.pixels();
		boolean alpha = src.hasAlpha();
		int left = x + ox(), top = y + oy();
		for (int py = 0; py < height; py++) {
			int dy = top + py;
			if (dy < cy0 || dy >= cy1) {
				continue;
			}
			int sy0 = py * sh / height, sy1 = Math.max(sy0 + 1, (py + 1) * sh / height);
			for (int px = 0; px < width; px++) {
				int dx = left + px;
				if (dx < cx0 || dx >= cx1) {
					continue;
				}
				int sx0 = px * sw / width, sx1 = Math.max(sx0 + 1, (px + 1) * sw / width), r = 0, g = 0, b = 0, as = 0, n = 0;
				for (int sy = sy0; sy < sy1; sy++) {
					for (int sx = sx0; sx < sx1; sx++) {
						int p = sp[sy * sw + sx], a = alpha ? p >>> 24 : 255;
						r += (p >> 16 & 255) * a;
						g += (p >> 8 & 255) * a;
						b += (p & 255) * a;
						as += a;
						n++;
					}
				}
				if (as != 0) {
					put(dy * dw + dx, r / as << 16 | g / as << 8 | b / as, as / n * extra >> 8);
				}
			}
		}
		drawn();
		return true;
	}

	/** Turned or scaled by a transform: each pixel under the image takes the source pixel its centre falls in. */
	@Override
	public boolean drawImage(Image image, AffineTransform t, ImageObserver observer) {
		if (!(image instanceof BufferedImage)) {
			return false;
		}
		BufferedImage src = (BufferedImage) image;
		int[] sp = src.pixels();
		int sw = src.getWidth(), sh = src.getHeight();
		AffineTransform all = getTransform();
		if (t != null) {
			all.concatenate(t);
		}
		double a = all.getScaleX(), b = all.getShearY(), c = all.getShearX(), d = all.getScaleY(), e = all.getTranslateX(), f = all.getTranslateY(), det = a * d - b * c;
		if (Math.abs(det) < 1e-9) {
			return true;
		}
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (int corner = 0; corner < 4; corner++) {
			double ux = (corner & 1) * sw, uy = (corner >> 1) * sh, px = a * ux + c * uy + e, py = b * ux + d * uy + f;
			minX = Math.min(minX, px);
			maxX = Math.max(maxX, px);
			minY = Math.min(minY, py);
			maxY = Math.max(maxY, py);
		}
		int x0 = Math.max(cx0, (int) Math.floor(minX)), y0 = Math.max(cy0, (int) Math.floor(minY)), x1 = Math.min(cx1, (int) Math.ceil(maxX)), y1 = Math.min(cy1, (int) Math.ceil(maxY));
		boolean alpha = src.hasAlpha();
		for (int py = y0; py < y1; py++) {
			for (int px = x0; px < x1; px++) {
				double dx = px + 0.5 - e, dy = py + 0.5 - f;
				int sx = (int) Math.floor((d * dx - c * dy) / det), sy = (int) Math.floor((a * dy - b * dx) / det);
				if (sx >= 0 && sy >= 0 && sx < sw && sy < sh) {
					int s = sp[sy * sw + sx];
					put(py * dw + px, s & 0xffffff, (alpha ? s >>> 24 : 255) * extra >> 8);
				}
			}
		}
		drawn();
		return true;
	}

	// text

	@Override
	public void drawString(String s, float x, float y) {
		drawString(s, Math.round(x), Math.round(y));
	}

	@Override
	public void drawString(String s, int x, int y) {
		if (s == null || s.isEmpty()) {
			return;
		}
		int left = (int) Math.floor(m00 * x + m01 * y + m02 + 0.5), base = (int) Math.floor(m10 * x + m11 * y + m12 + 0.5);
		int rgb = color.getRGB() & 0xffffff, alpha = alpha();
		Glyphs glyphs = Glyphs.of(font);
		if (glyphs != null) {
			for (int i = 0; i < s.length(); i++) {
				char ch = s.charAt(i);
				int c = ch < 256 ? ch : '?';
				byte[] bits = glyphs.bits[c];
				if (bits != null) {
					int gw = glyphs.gw[c], gh = glyphs.gh[c], gx = left + glyphs.gx[c], gy = base + glyphs.gy[c];
					for (int row = Math.max(0, cy0 - gy), rows = Math.min(gh, cy1 - gy); row < rows; row++) {
						for (int col = Math.max(0, cx0 - gx), cols = Math.min(gw, cx1 - gx); col < cols; col++) {
							int bit = row * gw + col;
							if ((bits[bit >> 3] >> (bit & 7) & 1) != 0) {
								put((gy + row) * dw + gx + col, rgb, alpha);
							}
						}
					}
				}
				left += glyphs.advance[c];
			}
			drawn();
			return;
		}
		Host.Text text = Host.text;
		if (text == null) {
			return;
		}
		int[] m = text.metrics(font.getFamily(), font.getStyle(), font.getSize());
		int w = text.width(font.getFamily(), font.getStyle(), font.getSize(), s) + 2, h = m[0] + m[1] + 2;
		byte[] mask = text.mask(font.getFamily(), font.getStyle(), font.getSize(), s, w, h, m[0]);
		if (mask == null) {
			return;
		}
		int top = base - m[0];
		for (int my = 0; my < h; my++) {
			int py = top + my;
			if (py < cy0 || py >= cy1) {
				continue;
			}
			for (int mx = 0; mx < w; mx++) {
				int px = left + mx, a = mask[my * w + mx] & 255;
				if (a != 0 && px >= cx0 && px < cx1) {
					put(py * dw + px, rgb, alpha * a / 255);
				}
			}
		}
		drawn();
	}

	@Override
	public void dispose() {
	}
}
