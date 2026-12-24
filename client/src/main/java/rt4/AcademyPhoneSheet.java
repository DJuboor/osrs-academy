package rt4;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import net.runelite.client.RuneLite;
import net.runelite.client.input.MouseListener;
import net.runelite.client.ui.FontManager;

/**
 * The phone's sheets: a window of the game's own make (its stone frame, a title bar with back and close, a list that
 * scrolls under the finger and runs on when flicked) drawn over the game in its canvas. What is in it is a Content:
 * the plugin list (AcademyPhonePlugins) or the world switcher (AcademyPhoneWorlds). A tap beside the sheet closes it.
 */
public final class AcademyPhoneSheet {
	public static final int NONE = 0, PLUGINS = 1, WORLDS = 2;
	/** Which sheet is up (an int so the test driver's setint can raise one). */
	public static volatile int open;

	/** What a sheet shows under its title bar. */
	interface Content {
		String title();

		/** The view before this one's name (the title bar's back button), or null. */
		String back();

		void goBack();

		/** A band that stays put under the title bar (column names): its height, 0 for none. */
		int band();

		void drawBand(Graphics2D g, int x, int y, int w);

		int height();

		/** The rows, the first at y (scrolled); only what lies in top..bottom is seen. */
		void draw(Graphics2D g, int x, int y, int w, int top, int bottom);

		/** A tap at x from the sheet's left, y from the first row's top. */
		void tap(int x, int y, int w);
	}

	static final int WIDTH = 520, MARGIN = 10, HEADER = 40, BUTTON = 28;
	static final Color BLACK = new Color(0x0c0b09), RIM = new Color(0x6b5f4e), STONE = new Color(0x463d31), DEEP = new Color(0x1e1a14), BODY = new Color(0x3e3529), ROW_ALT = new Color(0x38302a), LINE = new Color(0x2a241c);
	static final Color TITLE = new Color(0xff981f), TEXT = Color.WHITE, DIM = new Color(0xb8b0a0), CREAM = new Color(0xf2e3b5), PRESSED = new Color(255, 255, 255, 28);

	private static int width = 1, height = 1, sheetY = MARGIN, sheetH = 1; // the sheet's top and height as last drawn
	private static int pressX, pressY = -1, lastY;
	private static double scroll, pressScroll, speed; // speed: pixels a millisecond, the list running on after a flick
	private static long lastAt, drawnAt;
	private static boolean moved, listening;

	// a line being typed (a text setting, a number): what it is, the text so far, and where it goes when it is done.
	// The phone's keyboard is up meanwhile, so the sheet stands at the screen's top with the line under its title bar
	private static final int ENTRY = 46;
	private static volatile String typingLabel;
	private static StringBuilder typed = new StringBuilder();
	private static java.util.function.Consumer<String> typedDone;

	/** Asks for a line of text with the phone's keyboard; [done] gets it on Enter, on Done, or when the sheet goes. */
	static void type(String label, String initial, java.util.function.Consumer<String> done) {
		typed = new StringBuilder(initial == null ? "" : initial);
		typedDone = done;
		typingLabel = label;
		AcademyPhone.keyboard(true);
	}

	public static boolean typing() {
		return typingLabel != null;
	}

	/** The typed line's middle on the canvas. */
	static int typedLine() {
		return sheetY + HEADER + ENTRY / 2;
	}

	private static void typedEnd() {
		if (typingLabel == null) {
			return;
		}
		typingLabel = null;
		AcademyPhone.keyboard(false);
		if (typedDone != null) {
			typedDone.accept(typed.toString());
		}
	}

	/** A key while a line is typed (AcademyRuneLite.keyEvent: the game does not get it). */
	public static void key(java.awt.event.KeyEvent e) {
		char ch = e.getKeyChar();
		if (e.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER || ch == '\n') {
			typedEnd();
		} else if (e.getKeyCode() == java.awt.event.KeyEvent.VK_BACK_SPACE || ch == '\b') {
			if (typed.length() > 0) {
				typed.setLength(typed.length() - 1);
			}
		} else if (ch >= ' ' && ch < 0x7f && typed.length() < 400) {
			typed.append(ch);
		}
	}

	/** A sheet of the phone's own is up: touches are its taps and drags. */
	static boolean up() {
		return open != NONE;
	}

	static void show(int which) {
		typedEnd();
		AcademyPhone.keyboard(false); // a sheet is the whole screen's: the chat's keyboard goes
		open = open == which ? NONE : which;
		scroll = 0;
		speed = 0;
		pressY = -1;
	}

	static void scrollTo(int y) {
		scroll = y;
		speed = 0;
	}

	static int scrolled() {
		return (int) scroll;
	}

	private static Content content() {
		return open == WORLDS ? AcademyPhoneWorlds.CONTENT : AcademyPhonePlugins.CONTENT;
	}

	private static int sheetWidth() {
		return Math.min(WIDTH, width - AcademyPhone.insetLeft - 2 * MARGIN);
	}

	private static int left() {
		return Math.max(AcademyPhone.insetLeft + MARGIN, (width - sheetWidth()) / 2);
	}

	private static int listTop() {
		return sheetY + HEADER + (typing() ? ENTRY : content().band());
	}

	/** Whether the finger is down, still, on the row at top (the screen's y) of this height: it lights up. */
	static boolean pressedIn(int top, int rowHeight) {
		return pressY >= top && pressY < top + rowHeight && !moved && pressY >= listTop();
	}

	private static void listen() {
		if (listening) {
			return;
		}
		listening = true;
		RuneLite.mouseManager().registerMouseListener(0, new MouseListener() {
			@Override
			public MouseEvent mousePressed(MouseEvent e) {
				if (up()) {
					pressX = e.getX();
					pressY = lastY = e.getY();
					pressScroll = scroll;
					lastAt = System.currentTimeMillis();
					speed = 0; // a finger down stops a list that is running on
					moved = false;
					e.consume();
				}
				return e;
			}

			@Override
			public MouseEvent mouseDragged(MouseEvent e) {
				if (up() && pressY >= 0) {
					long now = System.currentTimeMillis();
					int y = e.getY();
					if (Math.abs(y - pressY) > 10) {
						moved = true;
					}
					if (moved) {
						scroll = pressScroll - (y - pressY);
						if (now > lastAt) { // smoothed, so one jittery sample is not the flick's speed
							speed = 0.6 * speed + 0.4 * (lastY - y) / (double) (now - lastAt);
						}
					}
					lastY = y;
					lastAt = now;
					e.consume();
				}
				return e;
			}

			@Override
			public MouseEvent mouseReleased(MouseEvent e) {
				if (up() && pressY >= 0) {
					if (!moved) {
						speed = 0;
						tap(pressX, pressY);
					} else if (System.currentTimeMillis() - lastAt > 80) {
						speed = 0; // held still before letting go: no flick
					}
					pressY = -1;
					e.consume();
				}
				return e;
			}

			@Override
			public MouseEvent mouseClicked(MouseEvent e) {
				if (up()) {
					e.consume();
				}
				return e;
			}

			@Override
			public MouseEvent mouseEntered(MouseEvent e) {
				return e;
			}

			@Override
			public MouseEvent mouseExited(MouseEvent e) {
				return e;
			}

			@Override
			public MouseEvent mouseMoved(MouseEvent e) {
				return e;
			}
		});
		RuneLite.mouseManager().registerMouseWheelListener(0, e -> {
			if (up()) {
				scroll += e.getWheelRotation() * 44;
				e.consume();
			}
			return e;
		});
	}

	private static void tap(int x, int y) {
		int sx = left(), sw = sheetWidth();
		Content c = content();
		if (typing()) { // a tap anywhere ends the line (its Done button too), and is not a tap on what is under it
			typedEnd();
			return;
		}
		if (x < sx || x >= sx + sw || y < sheetY || y >= sheetY + sheetH) {
			open = NONE; // beside the sheet: away with it
			return;
		}
		if (y < sheetY + HEADER) {
			if (x >= sx + sw - 64) {
				open = NONE;
			} else if (x < sx + 90 && c.back() != null) {
				c.goBack();
			}
			return;
		}
		if (y >= listTop()) {
			c.tap(x - sx, y - listTop() + (int) scroll, sw);
		}
	}

	static void shadowed(Graphics2D g, String s, int x, int y, Color c) {
		g.setColor(Color.BLACK);
		g.drawString(s, x + 1, y + 1);
		g.setColor(c);
		g.drawString(s, x, y);
	}

	static String fitted(FontMetrics fm, String s, int room) {
		if (fm.stringWidth(s) <= room) {
			return s;
		}
		while (s.length() > 1 && fm.stringWidth(s + "...") > room) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "...";
	}

	/** A button of the interface's stone (the strip's buttons' make): a dark rim, a light edge, the face. */
	static void stone(Graphics2D g, int x, int y, int w, int h, boolean down) {
		g.setColor(DEEP);
		g.fillRect(x, y, w, h);
		g.setColor(down ? DEEP : RIM);
		g.fillRect(x + 1, y + 1, w - 2, h - 2);
		g.setColor(new Color(0x2e2820));
		g.fillRect(x + 2, y + 2, w - 3, h - 3);
		g.setColor(down ? new Color(0x352e25) : STONE);
		g.fillRect(x + 2, y + 2, w - 4, h - 4);
	}

	/** The line being typed: what it is, the text in a dark field with its caret (the end of a long one), and Done. */
	private static void entry(Graphics2D g, String label, int x, int y, int w) {
		g.setColor(new Color(0x2b2419));
		g.fillRect(x, y, w, ENTRY);
		g.setColor(LINE);
		g.fillRect(x, y + ENTRY - 1, w, 1);
		int done = 64, fx = x + 12, fw = w - 24 - done - 8, fy = y + 18, fh = 22;
		g.setFont(FontManager.getRunescapeSmallFont());
		shadowed(g, fitted(g.getFontMetrics(), label, fw), fx, y + 13, TITLE);
		g.setColor(DEEP);
		g.fillRect(fx - 1, fy - 1, fw + 2, fh + 2);
		g.setColor(new Color(0x15120e));
		g.fillRect(fx, fy, fw, fh);
		g.setFont(FontManager.getRunescapeFont());
		FontMetrics fm = g.getFontMetrics();
		String text = typed.toString();
		while (text.length() > 1 && fm.stringWidth(text) > fw - 14) {
			text = text.substring(1);
		}
		shadowed(g, text, fx + 5, fy + 16, TEXT);
		if (System.currentTimeMillis() / 500 % 2 == 0) {
			g.setColor(CREAM);
			g.fillRect(fx + 6 + fm.stringWidth(text), fy + 4, 1, fh - 8);
		}
		stone(g, x + w - 12 - done, y + 8, done, ENTRY - 16, false);
		g.setFont(FontManager.getRunescapeBoldFont());
		fm = g.getFontMetrics();
		shadowed(g, "Done", x + w - 12 - done + (done - fm.stringWidth("Done")) / 2, y + ENTRY / 2 + 5, CREAM);
	}

	/** The sheet, over the frame. */
	static void draw(Graphics2D g, int w, int h) {
		if (!up()) {
			return;
		}
		width = w;
		height = h;
		listen();
		Content c = content();
		// as high as what is in it, to the screen's height, and always from the screen's top: the title bar's back and
		// close stay where they are from view to view (a second tap on Back never lands beside a sheet grown short)
		int band = c.band(), content = c.height();
		String label = typingLabel;
		if (label != null) {
			band = ENTRY;
		}
		int sx = left(), sw = sheetWidth(), sh = Math.min(h - 2 * MARGIN, HEADER + band + Math.max(content, 150)), sy = MARGIN;
		sheetY = sy;
		sheetH = sh;
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setStroke(new BasicStroke(1));
		g.setColor(new Color(0, 0, 0, 150)); // the game behind, dimmed
		g.fillRect(0, 0, w, h);
		// the frame: black, the stone's light edge, its body, a dark line, then the sheet
		Color[] frame = {BLACK, RIM, STONE, STONE, DEEP};
		for (int i = 0; i < frame.length; i++) {
			int o = frame.length - i;
			g.setColor(frame[i]);
			g.fillRect(sx - o, sy - o, sw + 2 * o, sh + 2 * o);
		}
		g.setColor(BODY);
		g.fillRect(sx, sy, sw, sh);
		// the rows, under the title bar and the band
		int top = sy + HEADER + band, room = sy + sh - top;
		long now = System.currentTimeMillis();
		if (pressY < 0 && speed != 0) { // running on after a flick, slowing
			long dt = Math.min(100, now - drawnAt);
			scroll += speed * dt;
			speed *= Math.pow(0.996, dt);
			if (Math.abs(speed) < 0.03) {
				speed = 0;
			}
		}
		drawnAt = now;
		int most = Math.max(0, content - room);
		if (scroll < 0 || scroll > most) {
			scroll = Math.max(0, Math.min(most, scroll));
			speed = 0;
		}
		java.awt.Shape clip = g.getClip();
		g.setClip(sx, top, sw, room);
		c.draw(g, sx, top - (int) scroll, sw, top, sy + sh);
		if (content > room) { // where the list is: a bar at the right
			int bar = Math.max(28, room * room / content), at = (int) ((room - bar) * scroll / Math.max(1, most));
			g.setColor(new Color(0, 0, 0, 90));
			g.fillRect(sx + sw - 6, top, 6, room);
			g.setColor(RIM);
			g.fillRect(sx + sw - 5, top + at, 4, bar);
		}
		g.setClip(clip);
		if (label != null) {
			entry(g, label, sx, sy + HEADER, sw);
		} else if (band > 0) {
			c.drawBand(g, sx, sy + HEADER, sw);
		}
		// the title bar: back, the title, close
		for (int i = 0; i < HEADER; i++) { // a little lighter at the top
			int v = 0x30 - i * 0x0c / HEADER;
			g.setColor(new Color(v + 6, v, v - 10));
			g.fillRect(sx, sy + i, sw, 1);
		}
		g.setColor(DEEP);
		g.fillRect(sx, sy + HEADER - 2, sw, 1);
		g.setColor(RIM);
		g.fillRect(sx, sy + HEADER - 1, sw, 1);
		Font plain = FontManager.getRunescapeFont(), bold = FontManager.getRunescapeBoldFont();
		int by = sy + (HEADER - 2 - BUTTON) / 2, mid = by + BUTTON / 2;
		boolean header = pressY >= sy && pressY < sy + HEADER && !moved;
		int titleRoom = sw - 2 * (BUTTON + 16);
		String back = c.back();
		g.setStroke(new BasicStroke(2));
		if (back != null) {
			stone(g, sx + 6, by, BUTTON, BUTTON, header && pressX < sx + 90);
			g.setColor(CREAM);
			g.drawLine(sx + 6 + 16, mid - 6, sx + 6 + 10, mid);
			g.drawLine(sx + 6 + 10, mid, sx + 6 + 16, mid + 6);
			g.setFont(plain);
			shadowed(g, back, sx + 6 + BUTTON + 8, mid + 5, DIM);
			titleRoom = sw - 2 * (BUTTON + 24 + g.getFontMetrics().stringWidth(back));
		}
		int cx = sx + sw - 6 - BUTTON;
		stone(g, cx, by, BUTTON, BUTTON, header && pressX >= sx + sw - 64);
		g.setColor(CREAM);
		g.drawLine(cx + 9, mid - 5, cx + BUTTON - 10, mid + 4);
		g.drawLine(cx + BUTTON - 10, mid - 5, cx + 9, mid + 4);
		g.setStroke(new BasicStroke(1));
		g.setFont(bold);
		FontMetrics fm = g.getFontMetrics();
		String title = fitted(fm, c.title(), Math.max(80, titleRoom));
		shadowed(g, title, sx + (sw - fm.stringWidth(title)) / 2, mid + 5, TITLE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
	}

	private AcademyPhoneSheet() {
	}
}
