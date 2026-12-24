package java.awt;

/** One colour turning into another along a line; past its ends, the end's. */
public class GradientPaint implements Paint {
	private final float x, y, dx, dy;
	private final Color from, to;

	public GradientPaint(float x1, float y1, Color from, float x2, float y2, Color to) {
		x = x1;
		y = y1;
		dx = x2 - x1;
		dy = y2 - y1;
		this.from = from;
		this.to = to;
	}

	public Color at(float px, float py) {
		float length = dx * dx + dy * dy, t = length == 0 ? 0 : Math.max(0, Math.min(1, ((px - x) * dx + (py - y) * dy) / length));
		return new Color(mix(from.getRed(), to.getRed(), t), mix(from.getGreen(), to.getGreen(), t), mix(from.getBlue(), to.getBlue(), t), mix(from.getAlpha(), to.getAlpha(), t));
	}

	private static int mix(int a, int b, float t) {
		return Math.round(a + (b - a) * t);
	}
}
