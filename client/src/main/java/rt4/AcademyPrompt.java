package rt4;

import java.util.function.Consumer;

/**
 * academy: a one-line text prompt over the chat line, for RuneLite's chatbox input (ChatboxPanelManager.openTextInput):
 * the title, the text with a cursor; Enter gives the text to onDone, Escape closes it. It has the keyboard while open.
 */
public final class AcademyPrompt {
	private static String title;
	private static StringBuilder text;
	private static Consumer<String> done;
	private static Runnable closed;
	/** The longest text it takes: the chatbox input's 80, or what an opener asks (a bug report's line). */
	private static int max = 80;

	static int max() {
		return max;
	}

	public static boolean isOpen() {
		return title != null;
	}

	/** On the game thread (ClientThread), as RuneLite builds its chatbox input there. */
	public static void open(String prompt, String value, Consumer<String> onDone, Runnable onClose) {
		open(prompt, value, 80, onDone, onClose);
	}

	/** As open, taking up to [maxLength] characters; the box shows the end of a line too long for it. */
	public static void open(String prompt, String value, int maxLength, Consumer<String> onDone, Runnable onClose) {
		max = maxLength;
		title = prompt == null ? "" : prompt;
		text = new StringBuilder(value == null ? "" : value);
		done = onDone;
		closed = onClose;
	}

	public static void close() {
		Runnable r = closed;
		title = null;
		text = null;
		done = null;
		closed = null;
		changed = null;
		if (r != null) {
			r.run();
		}
	}

	/** The frame's keys, while open (AcademyChat.filterKeys hands them here). */
	public static void keys() {
		int n = InterfaceList.keyQueueSize;
		String before = text.toString();
		for (int i = 0; i < n && isOpen(); i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (code == 13) { // Escape
				close();
			} else if (code == Keyboard.KEY_ENTER) {
				Consumer<String> d = done;
				String value = text.toString();
				done = null;
				close();
				if (d != null) {
					d.accept(value);
				}
			} else if (code == Keyboard.KEY_BACK_SPACE) {
				if (text.length() > 0) {
					text.setLength(text.length() - 1);
				}
			} else if (c >= 32 && c < 127 && text.length() < max) {
				text.append((char) c);
			}
		}
		InterfaceList.keyQueueSize = 0;
		if (isOpen() && changed != null && !before.equals(text.toString())) {
			changed.accept(text.toString());
		}
	}

	/** Over the chat line, as the command list stands there. */
	public static void draw() {
		if (!isOpen() || Fonts.p12Full == null) {
			return;
		}
		int x = AcademyChat.lineX(), y = AcademyChat.lineY();
		if (x < 0) {
			return;
		}
		int w = 480, h = 34, y0 = y - h - 2;
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y0, w, h, 0x1d1913);
			GlRaster.drawRect(x, y0, w, h, 0x5d5447);
		} else {
			SoftwareRaster.fillRect(x, y0, w, h, 0x1d1913);
			SoftwareRaster.drawRect(x, y0, w, h, 0x5d5447);
		}
		Fonts.p12Full.renderLeft(JagString.of(title.replace('<', '(').replace('>', ')')), x + 4, y0 + 14, 0xff981f, 0);
		String shown = text.toString().replace('<', '(').replace('>', ')') + ((client.loop / 20 & 1) == 0 ? "*" : "");
		while (shown.length() > 1 && Fonts.p12Full.getStringWidth(JagString.of(shown)) > w - 8) {
			shown = shown.substring(1);
		}
		Fonts.p12Full.renderLeft(JagString.of(shown), x + 4, y0 + 29, 0xffffff, 0);
	}

	private AcademyPrompt() {
	}

	private static Consumer<String> changed;

	/** As open, with onChanged told the text after each frame's keys that change it (RuneLite's onChanged). */
	public static void open(String prompt, String value, Consumer<String> onDone, Runnable onClose, Consumer<String> onChanged) {
		open(prompt, value, onDone, onClose);
		changed = onChanged;
	}
}
