package java.awt;

import academy.awt.Glyphs;
import academy.awt.Host;

public class FontMetrics implements java.io.Serializable {
	protected Font font;
	private int[] metrics;

	private final Glyphs glyphs;

	public FontMetrics(Font font) {
		this.font = font;
		glyphs = Glyphs.of(font);
	}

	private int[] metrics() {
		if (metrics == null && glyphs != null) {
			metrics = new int[] {glyphs.ascent, glyphs.descent};
		}
		if (metrics == null) {
			Host.Text text = Host.text;
			metrics = text == null ? new int[] {font.getSize(), font.getSize() / 4} : text.metrics(font.getFamily(), font.getStyle(), font.getSize());
		}
		return metrics;
	}

	public Font getFont() {
		return font;
	}

	public int getAscent() {
		return metrics()[0];
	}

	public int getDescent() {
		return metrics()[1];
	}

	public int getLeading() {
		return glyphs != null ? glyphs.leading : 0;
	}

	public java.awt.geom.Rectangle2D getStringBounds(String s, Graphics context) {
		return new java.awt.geom.Rectangle2D.Float(0, -getAscent(), stringWidth(s), getHeight());
	}

	public int[] getWidths() {
		int[] widths = new int[256];
		for (int c = 0; c < 256; c++) {
			widths[c] = charWidth((char) c);
		}
		return widths;
	}

	public int getMaxAscent() {
		return getAscent();
	}

	public int getMaxDescent() {
		return getDescent();
	}

	public int getHeight() {
		return getAscent() + getDescent() + getLeading();
	}

	public int charWidth(char c) {
		return stringWidth(String.valueOf(c));
	}

	public int charWidth(int c) {
		return stringWidth(new String(Character.toChars(c)));
	}

	public int stringWidth(String s) {
		if (glyphs != null) {
			return glyphs.width(s);
		}
		Host.Text text = Host.text;
		return text == null ? s.length() * font.getSize() / 2 : text.width(font.getFamily(), font.getStyle(), font.getSize(), s);
	}
}
