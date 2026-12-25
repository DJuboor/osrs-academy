package java.awt;

public class Color implements Paint, java.io.Serializable {
	public static final Color white = new Color(255, 255, 255), WHITE = white;
	public static final Color lightGray = new Color(192, 192, 192), LIGHT_GRAY = lightGray;
	public static final Color gray = new Color(128, 128, 128), GRAY = gray;
	public static final Color darkGray = new Color(64, 64, 64), DARK_GRAY = darkGray;
	public static final Color black = new Color(0, 0, 0), BLACK = black;
	public static final Color red = new Color(255, 0, 0), RED = red;
	public static final Color pink = new Color(255, 175, 175), PINK = pink;
	public static final Color orange = new Color(255, 200, 0), ORANGE = orange;
	public static final Color yellow = new Color(255, 255, 0), YELLOW = yellow;
	public static final Color green = new Color(0, 255, 0), GREEN = green;
	public static final Color magenta = new Color(255, 0, 255), MAGENTA = magenta;
	public static final Color cyan = new Color(0, 255, 255), CYAN = cyan;
	public static final Color blue = new Color(0, 0, 255), BLUE = blue;

	private final int value;

	public Color(int r, int g, int b) {
		this(r, g, b, 255);
	}

	public Color(int r, int g, int b, int a) {
		value = (a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | b & 255;
	}

	public Color(int rgb) {
		value = 0xff000000 | rgb;
	}

	public Color(int rgba, boolean hasAlpha) {
		value = hasAlpha ? rgba : 0xff000000 | rgba;
	}

	public Color(float r, float g, float b) {
		this((int) (r * 255 + 0.5f), (int) (g * 255 + 0.5f), (int) (b * 255 + 0.5f));
	}

	public Color(float r, float g, float b, float a) {
		this((int) (r * 255 + 0.5f), (int) (g * 255 + 0.5f), (int) (b * 255 + 0.5f), (int) (a * 255 + 0.5f));
	}

	public int getRed() {
		return value >> 16 & 255;
	}

	public int getGreen() {
		return value >> 8 & 255;
	}

	public int getBlue() {
		return value & 255;
	}

	public int getAlpha() {
		return value >>> 24;
	}

	public int getRGB() {
		return value;
	}

	public Color brighter() {
		return new Color(Math.min(255, (int) (getRed() / 0.7) | 3), Math.min(255, (int) (getGreen() / 0.7) | 3), Math.min(255, (int) (getBlue() / 0.7) | 3), getAlpha());
	}

	public Color darker() {
		return new Color((int) (getRed() * 0.7), (int) (getGreen() * 0.7), (int) (getBlue() * 0.7), getAlpha());
	}

	public static int HSBtoRGB(float hue, float saturation, float brightness) {
		int r = 0, g = 0, b = 0;
		if (saturation == 0) {
			r = g = b = (int) (brightness * 255.0f + 0.5f);
		} else {
			float h = (hue - (float) Math.floor(hue)) * 6.0f, f = h - (float) Math.floor(h);
			float p = brightness * (1.0f - saturation), q = brightness * (1.0f - saturation * f), t = brightness * (1.0f - saturation * (1.0f - f));
			float[][] rgb = {{brightness, t, p}, {q, brightness, p}, {p, brightness, t}, {p, q, brightness}, {t, p, brightness}, {brightness, p, q}};
			float[] c = rgb[(int) h % 6];
			r = (int) (c[0] * 255.0f + 0.5f);
			g = (int) (c[1] * 255.0f + 0.5f);
			b = (int) (c[2] * 255.0f + 0.5f);
		}
		return 0xff000000 | r << 16 | g << 8 | b;
	}

	public static float[] RGBtoHSB(int r, int g, int b, float[] hsb) {
		if (hsb == null) {
			hsb = new float[3];
		}
		int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		float brightness = max / 255.0f, saturation = max != 0 ? (float) (max - min) / max : 0, hue = 0;
		if (saturation != 0) {
			float rc = (float) (max - r) / (max - min), gc = (float) (max - g) / (max - min), bc = (float) (max - b) / (max - min);
			hue = r == max ? bc - gc : g == max ? 2.0f + rc - bc : 4.0f + gc - rc;
			hue /= 6.0f;
			if (hue < 0) {
				hue += 1.0f;
			}
		}
		hsb[0] = hue;
		hsb[1] = saturation;
		hsb[2] = brightness;
		return hsb;
	}

	public static Color getHSBColor(float h, float s, float b) {
		return new Color(HSBtoRGB(h, s, b));
	}

	public static Color decode(String s) {
		return new Color(Integer.decode(s));
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Color && ((Color) o).value == value;
	}

	@Override
	public int hashCode() {
		return value;
	}

	@Override
	public String toString() {
		return "java.awt.Color[r=" + getRed() + ",g=" + getGreen() + ",b=" + getBlue() + "]";
	}
}
