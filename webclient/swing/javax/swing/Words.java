package javax.swing;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The little HTML the panels' labels and tips use: paragraphs, bold, colours, lists, a width and centred text. */
final class Words {
	private static final class Style {
		final Font font;
		final Color color;

		Style(Font font, Color color) {
			this.font = font;
			this.color = color;
		}
	}

	private static final class Word {
		String text;
		Style style;
		int x, width;
	}

	private final Font base;
	/** Lines as written, each a list of words; a word that begins with a space may start a line without it. */
	private final List<List<Word>> written = new ArrayList<>();
	private boolean centred, whole;
	private int width;

	private int laidAt = -1;
	private List<List<Word>> lines;
	private int[] heights;

	static boolean html(String s) {
		return s != null && s.regionMatches(true, 0, "<html>", 0, 6);
	}

	Words(String html, Font base) {
		this.base = base;
		ArrayDeque<Style> styles = new ArrayDeque<>();
		styles.push(new Style(base, null));
		written.add(new ArrayList<>());
		boolean space = false;
		for (int i = 0; i < html.length(); ) {
			char c = html.charAt(i);
			int end = c == '<' ? html.indexOf('>', i) : -1;
			if (end > 0) {
				tag(html.substring(i + 1, end).trim(), styles);
				i = end + 1;
				continue;
			}
			StringBuilder word = new StringBuilder();
			for (; i < html.length() && (html.charAt(i) != '<' || word.length() == 0 && html.indexOf('>', i) < 0); i++) {
				c = html.charAt(i);
				if (c == ' ' || c == '\n' || c == '\t' || c == '\r') {
					if (word.length() > 0) {
						break;
					}
					space = true;
					continue;
				}
				int semi = c == '&' ? html.indexOf(';', i) : -1;
				if (semi > 0 && semi - i < 9) {
					String named = entity(html.substring(i + 1, semi));
					if (named != null) {
						word.append(named);
						i = semi;
						continue;
					}
				}
				word.append(c);
			}
			if (word.length() > 0) {
				List<Word> line = written.get(written.size() - 1);
				Word w = new Word();
				w.text = (space && !line.isEmpty() ? " " : "") + word;
				w.style = styles.peek();
				line.add(w);
				space = false;
			}
		}
		while (written.size() > 1 && written.get(written.size() - 1).isEmpty()) {
			written.remove(written.size() - 1);
		}
	}

	private static String entity(String e) {
		switch (e) {
			case "amp": return "&";
			case "lt": return "<";
			case "gt": return ">";
			case "quot": return "\"";
			case "apos": return "'";
			case "nbsp": return "\u00a0";
			default:
		}
		try {
			return e.startsWith("#x") ? String.valueOf((char) Integer.parseInt(e.substring(2), 16)) : e.startsWith("#") ? String.valueOf((char) Integer.parseInt(e.substring(1))) : null;
		} catch (NumberFormatException x) {
			return null;
		}
	}

	private void line(boolean always) {
		if (always || !written.get(written.size() - 1).isEmpty()) {
			written.add(new ArrayList<>());
		}
	}

	private void tag(String t, ArrayDeque<Style> styles) {
		int cut = 0;
		while (cut < t.length() && t.charAt(cut) != ' ' && (t.charAt(cut) != '/' || cut == 0)) {
			cut++;
		}
		String name = t.substring(0, cut).toLowerCase(Locale.ROOT), rest = t.substring(cut);
		switch (name) {
			case "br":
				line(true);
				return;
			case "p": case "/p": case "div": case "/div": case "ul": case "/ul": case "/li":
				line(false);
				return;
			case "li":
				line(false);
				Word dot = new Word();
				dot.text = "\u2022 ";
				dot.style = styles.peek();
				written.get(written.size() - 1).add(dot);
				return;
			case "nobr":
				whole = true;
				return;
			case "b": case "span": case "font": case "body": case "i": case "u": case "a":
				Style now = styles.peek();
				Color color = color(value(rest, "color"));
				String wide = value(rest, "width");
				if (wide != null) {
					width = Integer.parseInt(wide.replaceAll("[^0-9]", ""));
				}
				centred |= "center".equals(value(rest, "text-align"));
				Font font = now.font;
				if (name.equals("b")) {
					Object bold = UIManager.get("boldFont");
					font = bold != null && font == UIManager.get("defaultFont") ? (Font) bold : new Font(font.getFamily(), Font.BOLD, font.getSize());
				}
				styles.push(new Style(font, color != null ? color : now.color));
				return;
			case "/b": case "/span": case "/font": case "/body": case "/i": case "/u": case "/a":
				if (styles.size() > 1) {
					styles.pop();
				}
				return;
			default:
		}
	}

	/** An attribute's value (color="x") or a style's (color: x). */
	private static String value(String attributes, String name) {
		int i = attributes.indexOf(name);
		if (i < 0) {
			return null;
		}
		i += name.length();
		while (i < attributes.length() && " =:'\"".indexOf(attributes.charAt(i)) >= 0) {
			i++;
		}
		int to = i;
		while (to < attributes.length() && ";'\"".indexOf(attributes.charAt(to)) < 0) {
			to++;
		}
		return attributes.substring(i, to).trim();
	}

	private static Color color(String s) {
		if (s == null) {
			return null;
		}
		switch (s.toLowerCase(Locale.ROOT)) {
			case "white": return Color.white;
			case "black": return Color.black;
			case "red": return Color.red;
			case "green": return new Color(0, 128, 0);
			case "yellow": return Color.yellow;
			case "orange": return new Color(255, 165, 0);
			case "gray": case "grey": return Color.gray;
			default:
		}
		try {
			String hex = s.startsWith("#") ? s.substring(1) : s;
			if (hex.startsWith("rgb(")) {
				String[] p = hex.substring(4, hex.indexOf(')')).split(",");
				return new Color(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()));
			}
			if (hex.length() == 3) {
				hex = "" + hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
			}
			return new Color(Integer.parseInt(hex, 16));
		} catch (RuntimeException e) {
			return null;
		}
	}

	private void lay(int most) {
		if (width > 0) {
			most = width;
		}
		if (whole) {
			most = Integer.MAX_VALUE;
		}
		if (most == laidAt) {
			return;
		}
		laidAt = most;
		lines = new ArrayList<>();
		for (List<Word> from : written) {
			List<Word> line = new ArrayList<>();
			lines.add(line);
			int x = 0;
			for (Word w : from) {
				FontMetrics m = new FontMetrics(w.style.font);
				boolean spaced = w.text.charAt(0) == ' ';
				int wide = m.stringWidth(w.text);
				if (spaced && x > 0 && x + wide > most) {
					line = new ArrayList<>();
					lines.add(line);
					x = 0;
				}
				Word put = new Word();
				put.text = spaced && x == 0 ? w.text.substring(1) : w.text;
				put.style = w.style;
				put.x = x;
				put.width = put.text == w.text ? wide : m.stringWidth(put.text);
				line.add(put);
				x += put.width;
			}
		}
		heights = new int[lines.size()];
		for (int i = 0; i < heights.length; i++) {
			heights[i] = new FontMetrics(base).getHeight();
			for (Word w : lines.get(i)) {
				heights[i] = Math.max(heights[i], new FontMetrics(w.style.font).getHeight());
			}
		}
	}

	private static int right(List<Word> line) {
		return line.isEmpty() ? 0 : line.get(line.size() - 1).x + line.get(line.size() - 1).width;
	}

	/** Its size with lines of at most [most]. */
	Dimension size(int most) {
		lay(most);
		int w = width, h = 0;
		for (int i = 0; i < heights.length; i++) {
			w = Math.max(w, right(lines.get(i)));
			h += heights[i];
		}
		return new Dimension(w, h);
	}

	void paint(Graphics g, int x, int y, int w, Color color) {
		lay(w);
		for (int i = 0; i < heights.length; i++) {
			List<Word> line = lines.get(i);
			int in = centred ? Math.max(0, (Math.max(w, width) - right(line)) / 2) : 0;
			for (Word p : line) {
				g.setFont(p.style.font);
				g.setColor(p.style.color != null ? p.style.color : color);
				g.drawString(p.text, x + in + p.x, y + new FontMetrics(p.style.font).getAscent());
			}
			y += heights[i];
		}
	}
}
