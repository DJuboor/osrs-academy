package rt4;

import java.util.Arrays;

/** A model's vertices by where they are, so that one is found without a look at all of them. */
final class AcademyVertexIndex {
	/** For each bucket, and after each vertex, the next vertex + 1 (0: none). */
	private int[] heads = new int[0];
	private int[] next = new int[0];
	private int mask;

	/** Empties the index, for up to [n] vertices. */
	void reset(int n) {
		int size = 16;
		while (size < n) size <<= 1;
		if (this.heads.length < size) this.heads = new int[size];
		else Arrays.fill(this.heads, 0, size, 0);
		if (this.next.length < n) this.next = new int[size];
		this.mask = size - 1;
	}

	/** The index of [n] vertices: those of one bucket come lowest first, as a scan meets them. */
	void fill(int[] x, int[] y, int[] z, int n) {
		this.reset(n);
		for (int i = n - 1; i >= 0; i--) this.add(i, x[i], y[i], z[i]);
	}

	void add(int vertex, int x, int y, int z) {
		int bucket = this.bucket(x, y, z);
		this.next[vertex] = this.heads[bucket];
		this.heads[bucket] = vertex + 1;
	}

	/** The first vertex that may be at this place, -1 for none; {@link #after} gives the others. */
	int first(int x, int y, int z) {
		return this.heads[this.bucket(x, y, z)] - 1;
	}

	int after(int vertex) {
		return this.next[vertex] - 1;
	}

	private int bucket(int x, int y, int z) {
		int hash = (x * 31 + y) * 31 + z;
		hash *= 0x9E3779B1;
		return (hash ^ hash >>> 15) & this.mask;
	}
}
