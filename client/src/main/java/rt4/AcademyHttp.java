package rt4;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * academy: every read of a world's HTTP answer goes through here, capped: a hostile or broken world could otherwise fill the
 * disk or run the client (and the phone, which kills the app outright) out of memory.
 */
public final class AcademyHttp {
	/** The most any world answer but the client jar may be (the full price list is the largest, well under it). */
	public static final long MAX = 8L << 20;

	private AcademyHttp() {
	}

	/** [in], failing once more than [max] bytes have come. */
	public static InputStream capped(InputStream in, long max) {
		return new FilterInputStream(in) {
			private long read;

			@Override
			public int read() throws IOException {
				int b = super.read();
				if (b >= 0) {
					count(1);
				}
				return b;
			}

			@Override
			public int read(byte[] buf, int off, int len) throws IOException {
				int n = super.read(buf, off, len);
				if (n > 0) {
					count(n);
				}
				return n;
			}

			private void count(int n) throws IOException {
				read += n;
				if (read > max) {
					throw new IOException("the world's answer is over " + max + " bytes");
				}
			}
		};
	}

	/** [in] capped at [MAX]. */
	public static InputStream capped(InputStream in) {
		return capped(in, MAX);
	}

	/** The whole answer as text, at most [MAX] bytes; "" for no stream (an error without a body). */
	public static String text(InputStream in) throws IOException {
		return in == null ? "" : new String(capped(in).readAllBytes(), StandardCharsets.UTF_8);
	}
}
