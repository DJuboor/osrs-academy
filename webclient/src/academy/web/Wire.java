package academy.web;
import java.io.IOException;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

/** One WebSocket to a world's game port, read as a stream: page.js's academyWire(host, port) says which address that is. */
public final class Wire {
	@JSFunctor
	interface Event extends JSObject {
		/** what: 0 open, 1 bytes, 2 closed. */
		void on(int what, byte[] bytes);
	}

	private final String host;
	private final int port;
	private final java.util.ArrayDeque<byte[]> chunks = new java.util.ArrayDeque<>();
	private JSObject socket;
	private int at, held;
	private boolean open, closed;

	public Wire(String host, int port) {
		this.host = host;
		this.port = port;
	}

	@JSBody(params = {"host", "port", "event"}, script = "return academyWire(host, port, event);")
	private static native JSObject connect(String host, int port, Event event);

	@JSBody(params = {"socket", "bytes"}, script = "socket.send(bytes);")
	private static native void send(JSObject socket, byte[] bytes);

	@JSBody(params = "socket", script = "socket.close();")
	private static native void close(JSObject socket);

	public synchronized void open(int ms) throws IOException {
		socket = connect(host, port, (what, bytes) -> new Thread(() -> event(what, bytes)).start());
		long end = System.currentTimeMillis() + ms;
		while (!open && !closed) {
			long left = end - System.currentTimeMillis();
			if (left <= 0) {
				close();
				break;
			}
			pause(left);
		}
		if (!open) {
			throw new IOException("no connection to " + host + ":" + port);
		}
	}

	private synchronized void event(int what, byte[] bytes) {
		if (what == 0) {
			open = true;
		} else if (what == 1) {
			chunks.add(bytes);
			held += bytes.length;
		} else {
			closed = true;
		}
		notifyAll();
	}

	private void pause(long ms) throws IOException {
		try {
			wait(ms);
		} catch (InterruptedException e) {
			throw new java.io.InterruptedIOException();
		}
	}

	public synchronized int read(byte[] b, int off, int len, int timeout) throws IOException {
		long end = System.currentTimeMillis() + timeout;
		while (held == 0) {
			if (closed) {
				return -1;
			}
			long left = timeout <= 0 ? 0 : end - System.currentTimeMillis();
			if (timeout > 0 && left <= 0) {
				throw new java.net.SocketTimeoutException("Read timed out");
			}
			pause(left);
		}
		int n = 0;
		while (n < len && held > 0) {
			byte[] c = chunks.peek();
			int k = Math.min(len - n, c.length - at);
			System.arraycopy(c, at, b, off + n, k);
			n += k;
			at += k;
			held -= k;
			if (at == c.length) {
				chunks.poll();
				at = 0;
			}
		}
		return n;
	}

	public synchronized int available() {
		return held;
	}

	public void write(byte[] b, int off, int len) throws IOException {
		if (closed) {
			throw new java.net.SocketException("closed");
		}
		send(socket, java.util.Arrays.copyOfRange(b, off, off + len));
	}

	public boolean closed() {
		return closed;
	}

	public synchronized void close() {
		if (socket != null) {
			close(socket);
		}
		closed = true;
		notifyAll();
	}
}
