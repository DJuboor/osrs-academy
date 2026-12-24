package academy.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The client's random-access files (its cache), in blocks: a file grows without being copied. */
public final class Store {
	private static final int BLOCK = 1 << 16;
	private static final Map<String, Blocks> FILES = new HashMap<>();

	public static final class Blocks {
		private final List<byte[]> blocks = new ArrayList<>(); // null: never written, zeroes
		private long length;

		public long length() {
			return length;
		}

		public void setLength(long n) {
			length = n;
			while (blocks.size() > (n + BLOCK - 1) / BLOCK) {
				blocks.remove(blocks.size() - 1);
			}
		}

		public int read(long at, byte[] b, int off, int len) {
			if (len == 0) {
				return 0;
			}
			if (at >= length) {
				return -1;
			}
			int left = (int) Math.min(len, length - at), n = left;
			while (left > 0) {
				int i = (int) (at / BLOCK), from = (int) (at % BLOCK), k = Math.min(left, BLOCK - from);
				byte[] block = i < blocks.size() ? blocks.get(i) : null;
				if (block == null) {
					java.util.Arrays.fill(b, off, off + k, (byte) 0);
				} else {
					System.arraycopy(block, from, b, off, k);
				}
				at += k;
				off += k;
				left -= k;
			}
			return n;
		}

		public void write(long at, byte[] b, int off, int len) {
			length = Math.max(length, at + len);
			while (len > 0) {
				int i = (int) (at / BLOCK), to = (int) (at % BLOCK), k = Math.min(len, BLOCK - to);
				while (blocks.size() <= i) {
					blocks.add(null);
				}
				byte[] block = blocks.get(i);
				if (block == null) {
					blocks.set(i, block = new byte[BLOCK]);
				}
				System.arraycopy(b, off, block, to, k);
				at += k;
				off += k;
				len -= k;
			}
		}
	}

	/** The file of that path; null when it is not there and not to be made. */
	public static Blocks open(String path, boolean make) {
		Blocks f = FILES.get(path);
		if (f == null && make) {
			FILES.put(path, f = new Blocks());
		}
		return f;
	}

	private Store() {
	}
}
