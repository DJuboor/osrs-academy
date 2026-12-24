package academy.web;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

/**
 * What the client keeps between visits, in the browser's IndexedDB (page.js): its random-access files (the game's cache)
 * in blocks, each read back when it is first asked for, and its small files (settings) whole. Changes are written every
 * few seconds, all of them in one transaction, so what is stored is always one moment's. A second tab only reads.
 */
public final class Store {
	private static final int BLOCK = 1 << 16;
	private static final Map<String, Blocks> FILES = new HashMap<>();

	@JSFunctor
	interface Text extends JSObject {
		void on(String s);
	}

	@JSFunctor
	interface Bytes extends JSObject {
		void on(byte[] b);
	}

	/** done hears a line for each file: its path, a tab, its length (a file in blocks) or nothing, a tab, its blocks' numbers. */
	@JSBody(params = "done", script = "academyStore.open().then(done, function(e) { console.error(e); done(''); });")
	private static native void list(Text done);

	@JSBody(params = {"key", "done"}, script = "academyStore.read(key).then(done, function(e) { console.error(e); done(null); });")
	private static native void read(String key, Bytes done);

	@JSBody(params = {"key", "bytes"}, script = "academyStore.put(key, bytes);")
	private static native void put(String key, byte[] bytes);

	@JSBody(params = {"path", "length"}, script = "academyStore.length(path, length);")
	private static native void length(String path, double length);

	@JSBody(params = "path", script = "academyStore.remove(path);")
	private static native void remove(String path);

	@JSBody(script = "academyStore.commit();")
	private static native void commit();

	private static byte[] load(String key) {
		Later<byte[]> got = new Later<>();
		read(key, b -> new Thread(() -> got.set(b)).start());
		return got.get();
	}

	private static final byte[] STORED = {}; // a block that is in the browser and not yet here

	public static final class Blocks {
		private final String path;
		private final List<byte[]> blocks = new ArrayList<>(); // null: never written, zeroes
		private final TreeSet<Integer> dirty = new TreeSet<>();
		private long length;

		Blocks(String path) {
			this.path = path;
		}

		private byte[] block(int i) {
			byte[] b = i < blocks.size() ? blocks.get(i) : null;
			if (b == STORED) {
				b = load(path + "#" + i);
				if (blocks.get(i) == STORED) { // else another thread has read it, and perhaps written to it, meanwhile
					blocks.set(i, b != null && b.length == BLOCK ? b : new byte[BLOCK]);
				}
				b = blocks.get(i);
			}
			return b;
		}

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
				byte[] block = block(i);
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
				byte[] block = block(i);
				if (block == null) {
					blocks.set(i, block = new byte[BLOCK]);
				}
				System.arraycopy(b, off, block, to, k);
				dirty.add(i);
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
			FILES.put(path, f = new Blocks(path));
		}
		return f;
	}

	/** Puts the files of earlier visits back under [home], then keeps what changes there but [own], the page's. */
	static void start(File home, Set<String> own) throws IOException {
		Later<String> got = new Later<>();
		list(t -> new Thread(() -> got.set(t)).start());
		for (String line : got.get().split("\n")) {
			String[] f = line.split("\t", 3);
			if (f.length < 3) {
				continue;
			}
			if (f[1].isEmpty()) {
				byte[] b = load(f[0]);
				if (b != null && !own.contains(f[0])) {
					File to = new File(f[0]);
					to.getParentFile().mkdirs();
					Main.write(to, b);
					KEPT.put(f[0], to.lastModified());
				}
				continue;
			}
			Blocks b = open(f[0], true);
			b.length = Long.parseLong(f[1]);
			for (String n : f[2].isEmpty() ? new String[0] : f[2].split(",")) {
				int i = Integer.parseInt(n);
				while (b.blocks.size() <= i) {
					b.blocks.add(null);
				}
				b.blocks.set(i, STORED);
			}
		}
		Thread t = new Thread(() -> {
			while (true) {
				try {
					Thread.sleep(3000);
				} catch (InterruptedException e) {
					return;
				}
				keep(home, own);
			}
		}, "store");
		t.setDaemon(true);
		t.start();
	}

	private static final Map<String, Long> KEPT = new HashMap<>(); // a small file's path: when it was last written, as stored

	private static void keep(File home, Set<String> own) {
		for (Blocks f : new ArrayList<>(FILES.values())) {
			if (!f.dirty.isEmpty()) {
				for (int i : f.dirty) {
					if (i < f.blocks.size()) {
						put(f.path + "#" + i, f.blocks.get(i));
					}
				}
				f.dirty.clear();
				length(f.path, f.length);
			}
		}
		Set<String> there = new HashSet<>();
		walk(home, own, there);
		for (String gone : new ArrayList<>(KEPT.keySet())) {
			if (!there.contains(gone)) {
				KEPT.remove(gone);
				remove(gone);
			}
		}
		commit();
	}

	private static void walk(File dir, Set<String> own, Set<String> there) {
		File[] files = dir.listFiles();
		for (File f : files == null ? new File[0] : files) {
			String path = f.getPath();
			if (f.isDirectory()) {
				if (!own.contains(path)) {
					walk(f, own, there);
				}
			} else if (!own.contains(path)) {
				there.add(path);
				long at = f.lastModified();
				if (!Long.valueOf(at).equals(KEPT.get(path))) {
					try (FileInputStream in = new FileInputStream(f)) {
						byte[] b = new byte[(int) f.length()];
						for (int n = 0, k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; n += k) {
						}
						put(path, b);
						KEPT.put(path, at);
					} catch (IOException e) {
						System.err.println("academy.web: not kept: " + path + ": " + e);
					}
				}
			}
		}
	}

	private Store() {
	}
}
