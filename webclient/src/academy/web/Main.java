package academy.web;

import academy.awt.Host;
import java.awt.Component;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSBuffer;
import org.teavm.jso.JSBufferType;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

/**
 * The client in a web page: the desktop's classes on the phone's AWT stand-in, its frame a canvas and its events the
 * page's (page.js). Its files are in memory, unpacked from files.pack before it starts.
 */
public final class Main {
	@JSFunctor
	interface Input extends JSObject {
		/** kind: 0 mouse (id, x, y, button, modifiers, clicks), 1 wheel (x, y, turn, modifiers), 2 key (id, code, char, modifiers), 3 size (w, h), 4 focus (on). */
		void on(int kind, int a, int b, int c, int d, int e, int f);
	}

	@JSFunctor
	interface Bytes extends JSObject {
		void on(byte[] b);
	}

	@JSBody(params = "input", script = "academyInput(input);")
	private static native void listen(Input input);

	@JSBody(params = {"pixels", "w", "h"}, script = "academyFrame(pixels, w, h);")
	private static native void frame(@JSBuffer(JSBufferType.UINT8) ByteBuffer pixels, int w, int h);

	@JSBody(params = {"name", "done"}, script = "academyFile(name).then(done, function(e) { console.error(e); done(null); });")
	private static native void fetch(String name, Bytes done);

	/** A file of the page's folder. */
	static byte[] file(String name) throws IOException {
		Later<byte[]> got = new Later<>();
		fetch(name, b -> new Thread(() -> got.set(b)).start());
		byte[] b = got.get();
		if (b == null) {
			throw new java.io.FileNotFoundException(name);
		}
		return b;
	}

	/** files.pack: for each file its name's length and name, its length and bytes (big-endian ints). */
	private static void unpack(byte[] pack, File home, Set<String> own) throws IOException {
		ByteBuffer b = ByteBuffer.wrap(pack);
		while (b.hasRemaining()) {
			byte[] name = new byte[b.getInt()];
			b.get(name);
			byte[] data = new byte[b.getInt()];
			b.get(data);
			File f = new File(home, new String(name, "UTF-8"));
			f.getParentFile().mkdirs();
			write(f, data);
			own.add(f.getPath());
		}
	}

	static void write(File f, byte[] data) throws IOException {
		try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
			out.write(data);
		}
	}

	private static ByteBuffer shown;

	private static void present(int[] pixels, int w, int h) {
		if (shown == null || shown.capacity() != w * h * 4) {
			shown = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN);
		}
		shown.asIntBuffer().put(pixels, 0, w * h);
		frame(shown, w, h);
	}

	private static void input(int kind, int a, int b, int c, int d, int e, int f) {
		if (kind == 3) {
			Host.width = a;
			Host.height = b;
			return;
		}
		Component on = rt4.GameShell.canvas;
		if (on == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (kind == 0) {
			on.dispatchEvent(new MouseEvent(on, a, now, e, b, c, f, d == MouseEvent.BUTTON3, d));
		} else if (kind == 1) {
			on.dispatchEvent(new MouseWheelEvent(on, MouseEvent.MOUSE_WHEEL, now, d, a, b, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, c));
		} else if (kind == 2) {
			on.dispatchEvent(new KeyEvent(on, a, now, d, b, (char) c));
		} else {
			on.dispatchEvent(new FocusEvent(on, a == 1 ? FocusEvent.FOCUS_GAINED : FocusEvent.FOCUS_LOST));
		}
	}

	public static void main(String[] args) {
		Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
			System.err.println("academy.web: thread " + t.getName() + " ended:");
			e.printStackTrace();
		});
		try {
			start(args);
		} catch (Throwable t) {
			t.printStackTrace();
		}
	}

	private static void start(String[] args) throws Exception {
		File home = new File("/client");
		home.mkdirs();
		// a file named without a folder is beside the client, as on a desktop
		((org.teavm.runtime.fs.memory.InMemoryVirtualFileSystem) org.teavm.runtime.fs.VirtualFileSystemProvider.getInstance()).setUserDir("/client");
		System.setProperty("user.home", "/client");
		System.setProperty("user.dir", "/client");
		System.setProperty("clientHomeOverride", "/client/");
		System.setProperty("os.name", "web");
		System.setProperty("os.arch", "wasm");
		System.setProperty("os.version", "1");
		System.setProperty("java.vendor", "TeaVM");
		System.setProperty("java.version", "17");
		byte[] pack = file("files.pack");
		Set<String> own = new HashSet<>(Collections.singleton("/client/config.json"));
		unpack(pack, home, own);
		write(new File(home, "config.json"), file("config.json"));
		Store.start(home, own);
		Host.width = Integer.parseInt(args[0]);
		Host.height = Integer.parseInt(args[1]);
		Host.screen = Main::present;
		Page page = new Page();
		Host.desk = page;
		Host.text = page;
		Host.audio = page;
		listen((k, a, b, c, d, e, f) -> new Thread(() -> input(k, a, b, c, d, e, f)).start());
		System.out.println("academy.web: files in place, starting the client");
		rt4.client.main(new String[] {"--config", "/client/config.json"});
	}

	private Main() {
	}
}
