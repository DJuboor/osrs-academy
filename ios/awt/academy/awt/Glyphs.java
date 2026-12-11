package academy.awt;

import java.awt.Font;
import java.util.ArrayList;
import java.util.List;

/**
 * The RuneScape fonts' characters as the desktop draws them at 16 pixels, each a small picture of bits: FontData (which
 * tools/FontAtlas.java writes at build time, with the build's own AWT, from the client's three .ttf files) unpacked.
 * A font of one of these families is measured and drawn from here, the same pixels as on the desktop, with no text
 * engine under it.
 */
public final class Glyphs {
	private static final List<Glyphs> ALL = new ArrayList<>();
	public final String family;
	public final int style, size, ascent, descent, leading;
	public final int[] advance = new int[256], gx = new int[256], gy = new int[256], gw = new int[256], gh = new int[256];
	/** A character's rows, a bit a pixel, the first at the top left; null for one the font has not. */
	public final byte[][] bits = new byte[256][];

	static {
		try {
			StringBuilder all = new StringBuilder();
			for (String part : FontData.DATA) {
				all.append(part);
			}
			int[] at = {0};
			int fonts = all.charAt(at[0]++);
			for (int i = 0; i < fonts; i++) {
				ALL.add(new Glyphs(all, at));
			}
		} catch (RuntimeException | LinkageError e) {
			System.err.println("academy.awt: the RuneScape fonts' pictures were not read: " + e);
		}
	}

	private Glyphs(CharSequence s, int[] at) {
		StringBuilder name = new StringBuilder();
		for (int n = s.charAt(at[0]++); n > 0; n--) {
			name.append(s.charAt(at[0]++));
		}
		family = name.toString();
		style = s.charAt(at[0]++);
		size = s.charAt(at[0]++);
		ascent = s.charAt(at[0]++);
		descent = s.charAt(at[0]++);
		leading = s.charAt(at[0]++);
		for (int c = 32; c < 256; c++) {
			advance[c] = s.charAt(at[0]++);
			gx[c] = (byte) s.charAt(at[0]++);
			gy[c] = (byte) s.charAt(at[0]++);
			gw[c] = s.charAt(at[0]++);
			gh[c] = s.charAt(at[0]++);
			int n = (gw[c] * gh[c] + 7) / 8;
			if (n > 0) {
				bits[c] = new byte[n];
				for (int i = 0; i < n; i++) {
					bits[c][i] = (byte) s.charAt(at[0]++);
				}
			}
		}
	}

	/** The pictures for a font: its family's, in its style where there are two; null for any other family. */
	public static Glyphs of(Font font) {
		Glyphs found = null;
		for (Glyphs g : ALL) {
			if (g.family.equalsIgnoreCase(font.getFamily()) && (found == null || g.style == font.getStyle())) {
				found = g;
			}
		}
		return found;
	}

	public static String familyOf(String name) {
		for (Glyphs g : ALL) {
			if (g.family.equalsIgnoreCase(name)) {
				return g.family;
			}
		}
		return null;
	}

	public int width(String s) {
		int w = 0;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			w += advance[c < 256 ? c : '?'];
		}
		return w;
	}
}
