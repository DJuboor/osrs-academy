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
 * What the client keeps between visits, in the browser's IndexedDB (page.js): its random-access files but the game's
 * cache in blocks, each read back when it is first asked for, and its small files (settings) whole. Changes are written every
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
			if (b == FAR) {
				Later<Boolean> here = new Later<>();
				fetch(this, i / PIECE, () -> here.set(true), true);
				here.get();
				b = blocks.get(i);
			}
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

	// ---- the game's cache: the build's own (tools/cachepack.py), in pieces the page fetches (page.js academyCache) ----

	private static final String CACHE = "main_file_cache.";
	private static final int PIECE = 16; // in blocks
	private static final Map<String, Blocks> CACHED = new HashMap<>();
	private static final byte[] FAR = {}; // a block of a piece that is not here yet
	private static final Map<Integer, List<Runnable>> COMING = new HashMap<>();

	@JSBody(params = "done", script = "academyCache.open().then(done, function(e) { console.error(e); done(null); });")
	private static native void cache(Bytes done);

	@JSBody(params = {"n", "done"}, script = "academyCache.piece(n, true).then(done, function(e) { console.error(e); done(null); });")
	private static native void piece(int n, Bytes done);

	/** The cache's indexes, whole, and its data file's length; its pieces come as they are read. */
	private static void cache() {
		Later<byte[]> got = new Later<>();
		cache(b -> new Thread(() -> got.set(b)).start());
		if (got.get() == null) {
			return; // none beside this build: the world sends each group, as it does a desktop
		}
		java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(got.get());
		long length = in.getInt() * 520L;
		while (in.hasRemaining()) {
			Blocks f = cached("idx" + in.getInt());
			byte[] b = new byte[in.getInt()];
			in.get(b);
			f.write(0, b, 0, b.length);
		}
		Blocks data = cached("dat2");
		data.length = length;
		for (int i = 0; i < (length + BLOCK - 1) / BLOCK; i++) {
			data.blocks.add(FAR);
		}
		rt4.Cache.far = (from, len, then) -> {
			int[] left = {1};
			Runnable one = () -> {
				if (--left[0] == 0) {
					then.run();
				}
			};
			for (int i = (int) (from / BLOCK); i <= (from + len - 1) / BLOCK && i < data.blocks.size(); i++) {
				if (data.blocks.get(i) == FAR) {
					left[0]++;
					fetch(data, i / PIECE, one, false);
				}
			}
			if (left[0] == 1) {
				return true;
			}
			new Thread(one).start();
			return false;
		};
	}

	private static Blocks cached(String name) {
		return CACHED.computeIfAbsent(CACHE + name, k -> new Blocks(k));
	}

	/**
	 * Has piece [n] of the data file here and then runs [then]; one that fails is asked for again. [reading]: a thread in the
	 * middle of a read waits for it (a read goes on past its group's end), before any other: it holds the cache's lock, which theirs take.
	 */
	private static void fetch(Blocks data, int n, Runnable then, boolean reading) {
		List<Runnable> waiting = COMING.get(n);
		if (waiting != null) {
			waiting.add(reading ? 0 : waiting.size(), then);
			return;
		}
		COMING.put(n, new ArrayList<>(java.util.Collections.singletonList(then)));
		piece(n, b -> new Thread(() -> {
			if (b == null) {
				try {
					Thread.sleep(2000);
				} catch (InterruptedException e) {
					return;
				}
				List<Runnable> again = COMING.remove(n);
				for (Runnable r : again) {
					fetch(data, n, r, false);
				}
				return;
			}
			for (int i = 0; i * BLOCK < b.length; i++) {
				if (data.blocks.get(n * PIECE + i) == FAR) {
					data.blocks.set(n * PIECE + i, java.util.Arrays.copyOf(java.util.Arrays.copyOfRange(b, i * BLOCK, Math.min(b.length, (i + 1) * BLOCK)), BLOCK));
				}
			}
			for (Runnable r : COMING.remove(n)) {
				r.run();
			}
		}).start());
	}

	/** The file of that path; null when it is not there and not to be made. */
	public static Blocks open(String path, boolean make) {
		String name = path.substring(path.lastIndexOf('/') + 1);
		if (name.startsWith(CACHE)) {
			return cached(name.substring(CACHE.length()));
		}
		Blocks f = FILES.get(path);
		if (f == null && make) {
			FILES.put(path, f = new Blocks(path));
		}
		return f;
	}

	/** Puts the files of earlier visits back under [home], then keeps what changes there but [own], the page's. */
	static void start(File home, Set<String> own) throws IOException {
		cache();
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
