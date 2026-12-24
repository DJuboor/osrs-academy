package java.net;
import academy.web.Wire;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
/** A connection to a world, over a WebSocket whose messages are the stream's bytes (the server's GameWebSocketServer). */
public class Socket implements java.io.Closeable {
	private Wire wire;
	private int timeout;

	public Socket() {
	}

	public Socket(InetAddress a, int port) throws IOException {
		connect(new InetSocketAddress(a, port), 15000);
	}

	public Socket(String host, int port) throws IOException {
		connect(new InetSocketAddress(host, port), 15000);
	}

	public void connect(SocketAddress a) throws IOException {
		connect(a, 15000);
	}

	public void connect(SocketAddress a, int ms) throws IOException {
		InetSocketAddress to = (InetSocketAddress) a;
		wire = new Wire(to.host, to.port);
		wire.open(ms <= 0 ? 15000 : ms);
	}

	public void setSoTimeout(int ms) {
		timeout = ms;
	}

	public void setTcpNoDelay(boolean on) {
	}

	public boolean isClosed() {
		return wire != null && wire.closed();
	}

	public boolean isConnected() {
		return wire != null;
	}

	public InputStream getInputStream() {
		return new InputStream() {
			@Override
			public int read() throws IOException {
				byte[] one = new byte[1];
				return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
			}

			@Override
			public int read(byte[] b, int off, int len) throws IOException {
				return len == 0 ? 0 : wire.read(b, off, len, timeout);
			}

			@Override
			public int available() throws IOException {
				return wire.available();
			}

			@Override
			public void close() {
				Socket.this.close();
			}
		};
	}

	public OutputStream getOutputStream() {
		return new OutputStream() {
			@Override
			public void write(int b) throws IOException {
				write(new byte[] {(byte) b}, 0, 1);
			}

			@Override
			public void write(byte[] b, int off, int len) throws IOException {
				wire.write(b, off, len);
			}

			@Override
			public void close() {
				Socket.this.close();
			}
		};
	}

	@Override
	public void close() {
		if (wire != null) {
			wire.close();
		}
	}
}
