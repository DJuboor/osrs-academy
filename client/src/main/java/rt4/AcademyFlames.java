package rt4;

/**
 * academy: the 2004 title's torch flames (a port of LostCity's TitleFlames.ts), blended into a 766x503 frame at the two
 * torches of the 2004 title art. The 530 client's own Flames draws a short band; this is the tall fire of the era.
 * The cooling map carves the client's rune sprites (Flames.runes) into the fire, as the original did.
 */
public final class AcademyFlames {
	private static final int FW = 128, FH = 256, SIZE = 32768;
	private static int[] buffer0 = new int[SIZE], buffer1 = new int[SIZE], buffer2 = new int[SIZE], buffer3 = new int[SIZE];
	private static final int[] gradient = new int[256], gradient0 = new int[256], gradient1 = new int[256], gradient2 = new int[256];
	private static final int[] lineOffset = new int[FH];
	private static int coolingCycle, gradientCycle0, gradientCycle1, loopCycle;
	private static boolean ready;
	/** The shapes the fire forms in place of the client's runes: a holiday's (AcademySeason), or null. */
	static SoftwareIndexedSprite[] shapes;

	private static void setup() {
		for (int i = 0; i < 64; i++) {
			gradient0[i] = i * 262144;
			gradient0[i + 64] = i * 1024 + 0xff0000;
			gradient0[i + 128] = i * 4 + 0xffff00;
			gradient0[i + 192] = 0xffffff;
			gradient1[i] = i * 1024;
			gradient1[i + 64] = i * 4 + 0x00ff00;
			gradient1[i + 128] = i * 262144 + 0x00ffff;
			gradient1[i + 192] = 0xffffff;
			gradient2[i] = i * 4;
			gradient2[i + 64] = i * 262144 + 0x0000ff;
			gradient2[i + 128] = i * 1024 + 0xff00ff;
			gradient2[i + 192] = 0xffffff;
		}
		generateCoolingMap(null);
		ready = true;
	}

	private static long lastStep;

	/** Paced like the original: one tick of two updates every 35 ms, however often frames are drawn. */
	public static void update() {
		if (!ready) {
			setup();
		}
		long now = System.currentTimeMillis();
		if (lastStep == 0 || now - lastStep > 350) {
			lastStep = now - 35;
		}
		int ticks = 0;
		while (now - lastStep >= 35 && ticks < 10) {
			lastStep += 35;
			loopCycle++;
			updateFlames();
			updateFlames();
			ticks++;
		}
	}

	private static void updateFlames() {
		for (int x = 10; x < 117; x++) {
			if ((int) (Math.random() * 100.0) < 50) {
				buffer3[x + ((FH - 2) << 7)] = 255;
			}
		}
		for (int l = 0; l < 100; l++) {
			int x = (int) (Math.random() * 124.0) + 2, y = (int) (Math.random() * 128.0) + 128;
			buffer3[x + (y << 7)] = 192;
		}
		for (int y = 1; y < FH - 1; y++) {
			for (int x = 1; x < 127; x++) {
				int i = x + (y << 7);
				buffer2[i] = (buffer3[i - 1] + buffer3[i + 1] + buffer3[i - 128] + buffer3[i + 128]) / 4;
			}
		}
		coolingCycle += 128;
		if (coolingCycle > buffer0.length) {
			coolingCycle -= buffer0.length;
			SoftwareIndexedSprite[] runes = shapes != null ? shapes : Flames.runes;
			generateCoolingMap(runes != null && runes.length > 0 ? runes[(int) (Math.random() * runes.length)] : null);
		}
		for (int y = 1; y < FH - 1; y++) {
			for (int x = 1; x < 127; x++) {
				int i = x + (y << 7);
				int intensity = buffer2[i + 128] - buffer0[(i + coolingCycle) & (buffer0.length - 1)] / 5;
				buffer3[i] = Math.max(intensity, 0);
			}
		}
		System.arraycopy(lineOffset, 1, lineOffset, 0, FH - 1);
		lineOffset[FH - 1] = (int) (Math.sin(loopCycle / 14.0) * 16.0 + Math.sin(loopCycle / 15.0) * 14.0 + Math.sin(loopCycle / 16.0) * 12.0);
		if (gradientCycle0 > 0) {
			gradientCycle0 -= 4;
		}
		if (gradientCycle1 > 0) {
			gradientCycle1 -= 4;
		}
		if (gradientCycle0 == 0 && gradientCycle1 == 0) {
			int rand = (int) (Math.random() * 2000.0);
			if (rand == 0) {
				gradientCycle0 = 1024;
			} else if (rand == 1) {
				gradientCycle1 = 1024;
			}
		}
	}

	private static void generateCoolingMap(SoftwareIndexedSprite image) {
		java.util.Arrays.fill(buffer0, 0);
		for (int i = 0; i < 5000; i++) {
			buffer0[(int) (Math.random() * FW * FH)] = (int) (Math.random() * 256.0);
		}
		for (int i = 0; i < 20; i++) {
			for (int y = 1; y < FH - 1; y++) {
				for (int x = 1; x < 127; x++) {
					int idx = x + (y << 7);
					buffer1[idx] = (buffer0[idx - 1] + buffer0[idx + 1] + buffer0[idx - 128] + buffer0[idx + 128]) / 4;
				}
			}
			int[] last = buffer0;
			buffer0 = buffer1;
			buffer1 = last;
		}
		if (image != null && image.pixels != null) {
			// the sprite's pixel data covers either its inner size or its full size; take whichever the array holds
			int w = image.innerWidth, h = image.innerHeight;
			if (image.pixels.length != w * h) {
				w = image.width;
				h = image.height;
			}
			if (image.pixels.length != w * h) {
				return;
			}
			int off = 0;
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					if (image.pixels[off++] != 0) {
						int x0 = x + image.xOffset + 16, y0 = y + image.yOffset + 16;
						if (x0 >= 0 && x0 < FW && y0 >= 0 && y0 < FH) {
							buffer0[x0 + (y0 << 7)] = 0;
						}
					}
				}
			}
		}
	}

	/** Blend the two torches into a frame of the given stride: the left torch at x 0, the right one at x 637. */
	public static void draw(int[] frame, int stride, int height) {
		if (!ready) {
			setup();
		}
		if (gradientCycle0 > 0) {
			blend(gradientCycle0, gradient1);
		} else if (gradientCycle1 > 0) {
			blend(gradientCycle1, gradient2);
		} else {
			System.arraycopy(gradient0, 0, gradient, 0, 256);
		}
		drawSide(frame, stride, height, 0);
		drawSide(frame, stride, height, 1);
	}

	private static void drawSide(int[] frame, int stride, int height, int side) {
		int srcOffset = 0;
		int baseX = side == 0 ? 0 : 637 + 24;
		for (int y = 1; y < FH - 1; y++) {
			int offset = lineOffset[y] * (FH - y) / FH;
			int rowY = 8 + y;
			if (rowY >= height) {
				break;
			}
			if (side == 0) {
				int step = Math.max(offset + 22, 0);
				srcOffset += step;
				for (int x = step; x < FW; x++) {
					// the original writes source column `step` to destination column 0: the fire leans into the bowl
					blendPixel(frame, stride, baseX + x - step, rowY, srcOffset++);
				}
			} else {
				int step = 103 - offset;
				for (int x = 0; x < step; x++) {
					blendPixel(frame, stride, baseX + offset + x, rowY, srcOffset++);
				}
				srcOffset += FW - step;
			}
		}
	}

	private static void blendPixel(int[] frame, int stride, int x, int y, int srcOffset) {
		if (x < 0 || x >= stride) {
			return;
		}
		int value = buffer3[srcOffset];
		if (value == 0) {
			return;
		}
		int alpha = value, invAlpha = 256 - value;
		value = gradient[value];
		int i = x + y * stride;
		int background = frame[i];
		frame[i] = ((((value & 0xff00ff) * alpha + (background & 0xff00ff) * invAlpha) & 0xff00ff00)
			+ (((value & 0xff00) * alpha + (background & 0xff00) * invAlpha) & 0xff0000)) >>> 8;
	}

	private static void blend(int cycle, int[] target) {
		for (int i = 0; i < 256; i++) {
			if (cycle > 768) {
				gradient[i] = merge(gradient0[i], target[i], 1024 - cycle);
			} else if (cycle > 256) {
				gradient[i] = target[i];
			} else {
				gradient[i] = merge(target[i], gradient0[i], 256 - cycle);
			}
		}
	}

	private static int merge(int src, int dst, int alpha) {
		int invAlpha = 256 - alpha;
		return ((((src & 0xff00ff) * invAlpha + (dst & 0xff00ff) * alpha) & 0xff00ff00)
			+ (((src & 0xff00) * invAlpha + (dst & 0xff00) * alpha) & 0xff0000)) >>> 8;
	}

	private AcademyFlames() {
	}
}
