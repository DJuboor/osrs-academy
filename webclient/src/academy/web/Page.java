package academy.web;

import academy.awt.Host;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSObject;

/** The page's text, sound, clipboard and links, as the AWT stand-in asks for them. */
final class Page implements Host.Text, Host.Audio, Host.Desk {
	@JSBody(params = {"family", "style", "size", "what"}, script = "return academyText.metric(family, style, size, what);")
	private static native int metric(String family, int style, int size, int what);

	@JSBody(params = {"family", "style", "size", "s"}, script = "return academyText.width(family, style, size, s);")
	private static native int measure(String family, int style, int size, String s);

	@JSBody(params = {"family", "style", "size", "s", "w", "h", "ascent"}, script = "return academyText.mask(family, style, size, s, w, h, ascent);")
	private static native byte[] draw(String family, int style, int size, String s, int w, int h, int ascent);

	@JSBody(params = {"rate", "channels", "bytes"}, script = "return academySound(rate, channels, bytes);")
	private static native JSObject line(int rate, int channels, int bytes);

	@JSBody(params = {"line", "b"}, script = "line.write(b);")
	private static native void write(JSObject line, byte[] b);

	@JSBody(params = "line", script = "return line.available();")
	private static native int available(JSObject line);

	@JSBody(params = "line", script = "line.flush();")
	private static native void flush(JSObject line);

	@JSBody(params = "url", script = "window.open(url, '_blank', 'noopener');")
	private static native void link(String url);

	@JSBody(script = "return academyClipboard.text;")
	private static native String pasted();

	@JSBody(params = "text", script = "academyClipboard.copy(text);")
	private static native void copy(String text);

	@Override
	public int[] metrics(String family, int style, int size) {
		return new int[] {metric(family, style, size, 0), metric(family, style, size, 1)};
	}

	@Override
	public int width(String family, int style, int size, String s) {
		return measure(family, style, size, s);
	}

	@Override
	public byte[] mask(String family, int style, int size, String s, int w, int h, int ascent) {
		return draw(family, style, size, s, w, h, ascent);
	}

	@Override
	public Host.AudioLine open(int rate, int channels, int bufferBytes) {
		JSObject line = line(rate, channels, bufferBytes);
		return new Host.AudioLine() {
			@Override
			public void write(byte[] b, int off, int len) {
				Page.write(line, java.util.Arrays.copyOfRange(b, off, off + len));
			}

			@Override
			public int available() {
				return Page.available(line);
			}

			@Override
			public void flush() {
				Page.flush(line);
			}

			@Override
			public void close() {
				Page.flush(line);
			}
		};
	}

	@Override
	public void open(String url) {
		link(url);
	}

	@Override
	public String clipboard() {
		return pasted();
	}

	@Override
	public void clipboard(String text) {
		copy(text);
	}
}
