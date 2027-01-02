package rt4;

/**
 * academy: Smooth animations (Settings, Display) without broken poses. The setting blends every animation from one frame
 * to the next, also those drawn to be stepped through, and some of them have frames that do not blend. An animation
 * whose own data asks for blending (SeqType.tween) is left exactly as 530 blends it; for the others:
 *
 * - a part that turns about more than one axis turns the shortest way ([turn]). Blending the three angles each by
 *   itself, as 530 does, can send a limb right round between two poses that are almost the same;
 * - two frames whose poses on the way are nowhere between them ([breaks]: a drip that is put back at the top while it is
 *   scaled to nothing) are not blended: the first is held, as with the setting off;
 * - a part that is hidden or shown in one frame ([fades]) is so at once, not see-through on the way.
 */
final class AcademySmooth {
	/** From here on (of 2048) two angles changing together are turned the shortest way; below it there is no difference to see. */
	private static final int LEAST_TURN = 64;
	/** How far (128 a tile) past the distance between its two places a point may be, on the way, before the frames are held apart. */
	private static final int SLACK = 32;
	/** How many models a pair of frames is looked at on; an animation is shared by models of one build. */
	private static final int RIGS = 8;
	private static final double UNIT = Math.PI / 1024;

	private static final double[] from = new double[4], to = new double[4];

	private AcademySmooth() {
	}

	/** Whether the three angles' changes are to be turned together by [turn]: two or more of them change by enough to see. */
	static boolean turns(int dx, int dy, int dz) {
		int axes = Math.abs(dx) >= LEAST_TURN ? 1 : 0;
		axes += Math.abs(dy) >= LEAST_TURN ? 1 : 0;
		axes += Math.abs(dz) >= LEAST_TURN ? 1 : 0;
		return axes > 1;
	}

	/** The turn of a model's part (Model.transformBone's type 2: about z, then x, then y; its z runs the other way). */
	private static void quaternion(int x, int y, int z, double[] q) {
		double hx = x * UNIT / 2, hy = y * UNIT / 2, hz = -z * UNIT / 2;
		double sx = Math.sin(hx), cx = Math.cos(hx), sy = Math.sin(hy), cy = Math.cos(hy), sz = Math.sin(hz), cz = Math.cos(hz);
		q[0] = cy * cx * cz + sy * sx * sz;
		q[1] = cy * sx * cz + sy * cx * sz;
		q[2] = sy * cx * cz - cy * sx * sz;
		q[3] = cy * cx * sz - sy * sx * cz;
	}

	/** The turn [delta]/[length] of the shortest way from one to the other, packed: x, y << 11, z << 22 (each of 2048). */
	static long turn(int x1, int y1, int z1, int x2, int y2, int z2, int delta, int length) {
		quaternion(x1, y1, z1, from);
		quaternion(x2, y2, z2, to);
		double dot = from[0] * to[0] + from[1] * to[1] + from[2] * to[2] + from[3] * to[3];
		double sign = dot < 0 ? -1 : 1; // q and -q are one turn: the nearer of the two
		double t = (double) delta / length, angle = Math.acos(Math.min(1, dot * sign)), sin = Math.sin(angle);
		double a = sin < 1e-4 ? 1 - t : Math.sin((1 - t) * angle) / sin;
		double b = sign * (sin < 1e-4 ? t : Math.sin(t * angle) / sin);
		double w = a * from[0] + b * to[0], x = a * from[1] + b * to[1], y = a * from[2] + b * to[2], z = a * from[3] + b * to[3];
		double sinX = 2 * (w * x - y * z), rx, ry, rz;
		if (Math.abs(sinX) > 0.99999) { // straight up or down: y and z turn about one line, so y does it all
			rx = sinX > 0 ? Math.PI / 2 : -Math.PI / 2;
			ry = Math.atan2(2 * (w * y - x * z), 1 - 2 * (y * y + z * z));
			rz = 0;
		} else {
			rx = Math.asin(sinX);
			ry = Math.atan2(2 * (x * z + w * y), 1 - 2 * (x * x + y * y));
			rz = Math.atan2(2 * (x * y + w * z), 1 - 2 * (x * x + z * z));
		}
		return (Math.round(rx / UNIT) & 0x7FF) | (Math.round(ry / UNIT) & 0x7FF) << 11 | (Math.round(-rz / UNIT) & 0x7FF) << 22;
	}

	/** Whether a transparency (type 5, eighths of 256) goes all the way between two frames: a part hidden or shown. */
	static boolean fades(int alpha1, int alpha2) {
		return Math.abs(alpha1 - alpha2) >= 32;
	}

	/** What is known of blending a frame into the one after it, kept on the first (AnimFrame.seams). */
	static final class Seam {
		final AnimFrame next;
		final Seam more;
		boolean breaks;
		private final int[][][] rigs = new int[RIGS][][];
		private int seen;

		Seam(AnimFrame next, Seam more) {
			this.next = next;
			this.more = more;
		}
	}

	/**
	 * Whether [a] must not be blended into [b]: on one of the first models it is played on, a point on the way is
	 * further from one of its places than they are from each other, by half and a little more. Worked out once for a pair of frames and a model's [bones].
	 * [scale] is how many of the model's units make one of the animation's (HD's models are moved in sixteenths).
	 */
	static boolean breaks(AnimFrame a, AnimFrame b, int[][] bones, int[] x, int[] y, int[] z, int vertices, int scale) {
		Seam seam = a.seams;
		while (seam != null && seam.next != b) {
			seam = seam.more;
		}
		if (seam == null) {
			seam = a.seams = new Seam(b, a.seams);
		}
		if (seam.breaks || seam.seen == RIGS) {
			return seam.breaks;
		}
		for (int i = 0; i < seam.seen; i++) {
			if (seam.rigs[i] == bones) {
				return false;
			}
		}
		seam.rigs[seam.seen++] = bones;
		seam.breaks = overshoot(a, b, bones, x, y, z, vertices, scale) > SLACK;
		if (seam.breaks) {
			java.util.Arrays.fill(seam.rigs, null);
		}
		return seam.breaks;
	}

	/** The most any point, a quarter, half or three quarters of the way, is past one and a half times its two places' distance. */
	static double overshoot(AnimFrame a, AnimFrame b, int[][] bones, int[] x, int[] y, int[] z, int vertices, int scale) {
		double[] first = pose(a, a, 0, bones, x, y, z, vertices, scale);
		double[] last = pose(b, b, 0, bones, x, y, z, vertices, scale);
		double worst = 0;
		for (int quarters = 1; quarters < 4; quarters++) {
			double[] way = pose(a, b, quarters, bones, x, y, z, vertices, scale);
			for (int v = 0; v < first.length; v += 3) {
				double off = Math.max(distance(way, first, v), distance(way, last, v)) - 1.5 * distance(first, last, v);
				if (off > worst) {
					worst = off;
				}
			}
		}
		return worst;
	}

	private static double distance(double[] p, double[] q, int v) {
		double x = p[v] - q[v], y = p[v + 1] - q[v + 1], z = p[v + 2] - q[v + 2];
		return Math.sqrt(x * x + y * y + z * z);
	}

	/** Where the points are [quarters] of the way from [a] to [b], in the animation's units; a frame alone: to itself, 0. */
	private static double[] pose(AnimFrame a, AnimFrame b, int quarters, int[][] bones, int[] x, int[] y, int[] z, int vertices, int scale) {
		double[] p = new double[vertices * 3];
		for (int v = 0; v < vertices; v++) {
			p[v * 3] = (double) x[v] / scale;
			p[v * 3 + 1] = (double) y[v] / scale;
			p[v * 3 + 2] = (double) z[v] / scale;
		}
		AnimBase base = a.base;
		double[] origin = new double[3];
		int ia = 0, ib = 0;
		for (int i = 0; i < base.transforms; i++) {
			boolean inA = ia < a.length && a.indices[ia] == i, inB = ib < b.length && b.indices[ib] == i;
			if (!inA && !inB) {
				continue;
			}
			int type = base.types[i], none = type == 3 ? 128 : 0;
			int x1 = inA ? a.x[ia] : none, y1 = inA ? a.y[ia] : none, z1 = inA ? a.z[ia] : none;
			int x2 = inB ? b.x[ib] : none, y2 = inB ? b.y[ib] : none, z2 = inB ? b.z[ib] : none;
			int pivot = inA && a.prevOriginIndices[ia] != -1 ? a.prevOriginIndices[ia] : inB ? b.prevOriginIndices[ib] : -1;
			boolean held = inA && (a.flags[ia] & 0x2) != 0 || inB && (b.flags[ib] & 0x1) != 0;
			ia += inA ? 1 : 0;
			ib += inB ? 1 : 0;
			if (type > 3) {
				continue;
			}
			double bx, by, bz;
			double t = quarters / 4.0;
			if (quarters == 0 || held) {
				bx = x1; by = y1; bz = z1;
			} else if (type == 2) {
				int dx = nearest(x2 - x1), dy = nearest(y2 - y1), dz = nearest(z2 - z1);
				if (turns(dx, dy, dz)) {
					long turn = turn(x1, y1, z1, x2, y2, z2, quarters, 4);
					bx = turn & 0x7FF; by = turn >> 11 & 0x7FF; bz = turn >> 22 & 0x7FF;
				} else {
					bx = x1 + dx * t; by = y1 + dy * t; bz = z1 + dz * t;
				}
			} else {
				bx = x1 + (x2 - x1) * t; by = y1 + (y2 - y1) * t; bz = z1 + (z2 - z1) * t;
			}
			if (pivot != -1) {
				move(p, 0, base.bones[pivot], bones, origin, 0, 0, 0);
			}
			move(p, type, base.bones[i], bones, origin, bx, by, bz);
		}
		return p;
	}

	/** The nearer way round from one angle to another, as Model.applyAnimationBlend takes it. */
	static int nearest(int angle) {
		int d = angle & 0x7FF;
		return d >= 1024 ? d - 2048 : d;
	}

	/** Model.transformBone's types 0 to 3 on [p]. */
	private static void move(double[] p, int type, int[] labels, int[][] bones, double[] origin, double x, double y, double z) {
		if (type == 0) {
			double ox = 0, oy = 0, oz = 0;
			int count = 0;
			for (int label : labels) {
				if (label < bones.length) {
					for (int v : bones[label]) {
						ox += p[v * 3];
						oy += p[v * 3 + 1];
						oz += p[v * 3 + 2];
						count++;
					}
				}
			}
			int n = Math.max(1, count);
			origin[0] = ox / n + x;
			origin[1] = oy / n + y;
			origin[2] = oz / n + z;
			return;
		}
		double sx = Math.sin(x * UNIT), cx = Math.cos(x * UNIT), sy = Math.sin(y * UNIT), cy = Math.cos(y * UNIT), sz = Math.sin(z * UNIT), cz = Math.cos(z * UNIT);
		for (int label : labels) {
			if (label >= bones.length) {
				continue;
			}
			for (int v : bones[label]) {
				int i = v * 3;
				if (type == 1) {
					p[i] += x;
					p[i + 1] += y;
					p[i + 2] += z;
					continue;
				}
				double px = p[i] - origin[0], py = p[i + 1] - origin[1], pz = p[i + 2] - origin[2], t;
				if (type == 2) {
					t = py * sz + px * cz;
					py = py * cz - px * sz;
					px = t;
					t = py * cx - pz * sx;
					pz = py * sx + pz * cx;
					py = t;
					t = pz * sy + px * cy;
					pz = pz * cy - px * sy;
					px = t;
				} else {
					px = px * x / 128;
					py = py * y / 128;
					pz = pz * z / 128;
				}
				p[i] = px + origin[0];
				p[i + 1] = py + origin[1];
				p[i + 2] = pz + origin[2];
			}
		}
	}
}
