package java.awt;

public class Font implements java.io.Serializable {
	public static final int PLAIN = 0, BOLD = 1, ITALIC = 2, TRUETYPE_FONT = 0, TYPE1_FONT = 1;
	public static final String DIALOG = "Dialog", DIALOG_INPUT = "DialogInput", SANS_SERIF = "SansSerif", SERIF = "Serif", MONOSPACED = "Monospaced";
	protected String name;
	protected int style, size;

	public Font(String name, int style, int size) {
		this.name = name == null ? "Default" : name;
		this.style = style;
		this.size = size;
	}

	/**
	 * A font file's font: its family name (the file's name table), at one point. Its characters are drawn from
	 * academy.awt.Glyphs when the family is one of the RuneScape fonts, by the host's text otherwise.
	 */
	public static Font createFont(int format, java.io.InputStream in) throws FontFormatException, java.io.IOException {
		java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		for (int n; (n = in.read(buffer)) > 0; ) {
			all.write(buffer, 0, n);
		}
		byte[] b = all.toByteArray();
		try {
			int tables = u16(b, 4);
			for (int t = 0; t < tables; t++) {
				int record = 12 + t * 16;
				if (b[record] == 'n' && b[record + 1] == 'a' && b[record + 2] == 'm' && b[record + 3] == 'e') {
					int table = u16(b, record + 8) << 16 | u16(b, record + 10), count = u16(b, table + 2), strings = table + u16(b, table + 4);
					String family = null;
					for (int i = 0; i < count; i++) {
						int r = table + 6 + i * 12, platform = u16(b, r), id = u16(b, r + 6), length = u16(b, r + 8), at = strings + u16(b, r + 10);
						if (id == 1 && (family == null || platform == 3)) {
							family = new String(b, at, length, platform == 1 ? "ISO-8859-1" : "UTF-16BE");
						}
					}
					if (family != null) {
						return new Font(family, PLAIN, 1);
					}
				}
			}
		} catch (RuntimeException e) {
			throw new FontFormatException("not a font file: " + e);
		}
		throw new FontFormatException("a font file without a family name");
	}

	private static int u16(byte[] b, int at) {
		return (b[at] & 255) << 8 | b[at + 1] & 255;
	}

	public boolean canDisplay(char c) {
		return true;
	}

	public boolean canDisplay(int c) {
		return true;
	}

	public boolean isPlain() {
		return style == PLAIN;
	}

	@Override
	public String toString() {
		return "java.awt.Font[family=" + name + ",style=" + style + ",size=" + size + "]";
	}

	public String getName() {
		return name;
	}

	public String getFamily() {
		return name;
	}

	public String getFontName() {
		return name;
	}

	public int getStyle() {
		return style;
	}

	public int getSize() {
		return size;
	}

	public float getSize2D() {
		return size;
	}

	public boolean isBold() {
		return (style & BOLD) != 0;
	}

	public boolean isItalic() {
		return (style & ITALIC) != 0;
	}

	public Font deriveFont(float size) {
		return new Font(name, style, (int) (size + 0.5f));
	}

	public Font deriveFont(int style) {
		return new Font(name, style, size);
	}

	public Font deriveFont(int style, float size) {
		return new Font(name, style, (int) (size + 0.5f));
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Font && ((Font) o).name.equals(name) && ((Font) o).style == style && ((Font) o).size == size;
	}

	@Override
	public int hashCode() {
		return name.hashCode() ^ style ^ size;
	}
}
