package java.awt;

public class BasicStroke implements Stroke {
	public static final int JOIN_MITER = 0, JOIN_ROUND = 1, JOIN_BEVEL = 2, CAP_BUTT = 0, CAP_ROUND = 1, CAP_SQUARE = 2;
	private final float width;
	private final int cap, join;

	public BasicStroke() {
		this(1, CAP_SQUARE, JOIN_MITER);
	}

	public BasicStroke(float width) {
		this(width, CAP_SQUARE, JOIN_MITER);
	}

	public BasicStroke(float width, int cap, int join) {
		this.width = width;
		this.cap = cap;
		this.join = join;
	}

	public BasicStroke(float width, int cap, int join, float miterLimit) {
		this(width, cap, join);
	}

	public BasicStroke(float width, int cap, int join, float miterLimit, float[] dash, float dashPhase) {
		this(width, cap, join);
	}

	public float getLineWidth() {
		return width;
	}

	public int getEndCap() {
		return cap;
	}

	public int getLineJoin() {
		return join;
	}
}
