package academy.awt;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** A PNG as ARGB pixels: 8-bit grey, grey-alpha, RGB, RGBA and palette images, not interlaced. */
public final class Png {
	public static BufferedImage decode(InputStream stream) throws IOException {
		DataInputStream in = new DataInputStream(stream);
		if (in.readLong() != 0x89504e470d0a1a0aL) {
			return null;
		}
		int w = 0, h = 0, depth = 0, type = 0;
		byte[] palette = null, trns = null;
		ByteArrayOutputStream idat = new ByteArrayOutputStream();
		for (; ; ) {
			int len = in.readInt(), chunk = in.readInt();
			byte[] data = new byte[len];
			in.readFully(data);
			in.readInt(); // crc
			if (chunk == 0x49484452) { // IHDR
				w = i32(data, 0);
				h = i32(data, 4);
				depth = data[8];
				type = data[9];
				if (data[12] != 0 || depth != 8 && depth != 16 && !(depth < 8 && (type == 0 || type == 3))) {
					throw new IOException("png: depth " + depth + ", interlace " + data[12]);
				}
			} else if (chunk == 0x504c5445) { // PLTE
				palette = data;
			} else if (chunk == 0x74524e53) { // tRNS
				trns = data;
			} else if (chunk == 0x49444154) { // IDAT
				idat.write(data);
			} else if (chunk == 0x49454e44) { // IEND
				break;
			}
		}
		// a pixel's samples (grey, a palette index: 1; grey with alpha: 2; colour: 3, with alpha: 4), each depth bits
		int channels = type == 0 || type == 3 ? 1 : type == 4 ? 2 : type == 2 ? 3 : 4, wide = depth == 16 ? 2 : 1;
		int bpp = Math.max(1, channels * depth / 8), stride = (w * channels * depth + 7) / 8;
		byte[] raw = new byte[(stride + 1) * h];
		Inflater inflater = new Inflater();
		inflater.setInput(idat.toByteArray());
		try {
			for (int n = 0; n < raw.length; ) {
				int got = inflater.inflate(raw, n, raw.length - n);
				if (got == 0 && (inflater.finished() || inflater.needsInput())) {
					break;
				}
				n += got;
			}
		} catch (DataFormatException e) {
			throw new IOException(e);
		} finally {
			inflater.end();
		}
		byte[] line = new byte[stride], prev = new byte[stride];
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			int o = y * (stride + 1), filter = raw[o];
			for (int i = 0; i < stride; i++) {
				int a = i >= bpp ? line[i - bpp] & 255 : 0, b = prev[i] & 255, c = i >= bpp ? prev[i - bpp] & 255 : 0, x = raw[o + 1 + i] & 255;
				switch (filter) {
					case 1: x += a; break;
					case 2: x += b; break;
					case 3: x += (a + b) >> 1; break;
					case 4: {
						int p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
						x += pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
						break;
					}
					default:
				}
				line[i] = (byte) x;
			}
			for (int x = 0; x < w; x++) {
				int i = x * bpp, argb;
				if (depth < 8) { // packed: a grey level or a palette index, the first pixel in a byte's high bits
					int bit = x * depth, v = (line[bit >> 3] & 255) >> (8 - depth - (bit & 7)) & (1 << depth) - 1;
					if (type == 0) {
						boolean clear = trns != null && trns.length >= 2 && (trns[1] & 255) == v;
						argb = (clear ? 0 : 0xff000000) | v * 255 / ((1 << depth) - 1) * 0x010101;
					} else {
						int alpha = trns != null && v < trns.length ? trns[v] & 255 : 255;
						argb = alpha << 24 | (palette[v * 3] & 255) << 16 | (palette[v * 3 + 1] & 255) << 8 | palette[v * 3 + 2] & 255;
					}
				} else if (type == 0) {
					int v = line[i] & 255;
					argb = 0xff000000 | v * 0x010101;
				} else if (type == 4) {
					int v = line[i] & 255;
					argb = (line[i + wide] & 255) << 24 | v * 0x010101;
				} else if (type == 3) {
					int p = line[i] & 255, alpha = trns != null && p < trns.length ? trns[p] & 255 : 255;
					argb = alpha << 24 | (palette[p * 3] & 255) << 16 | (palette[p * 3 + 1] & 255) << 8 | palette[p * 3 + 2] & 255;
				} else { // 16 bits a sample: its high byte
					int alpha = type == 6 ? line[i + 3 * wide] & 255 : 255;
					argb = alpha << 24 | (line[i] & 255) << 16 | (line[i + wide] & 255) << 8 | line[i + 2 * wide] & 255;
				}
				out[y * w + x] = argb;
			}
			byte[] t = prev;
			prev = line;
			line = t;
		}
		return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB, out);
	}

	/** An image as an 8-bit RGB (or RGBA) PNG. */
	public static void encode(BufferedImage image, java.io.OutputStream out) throws IOException {
		int w = image.getWidth(), h = image.getHeight(), bpp = image.hasAlpha() ? 4 : 3;
		int[] px = image.pixels();
		byte[] raw = new byte[(w * bpp + 1) * h];
		for (int y = 0, o = 0; y < h; y++) {
			raw[o++] = 0; // no filter
			for (int x = 0; x < w; x++) {
				int p = px[y * w + x];
				raw[o++] = (byte) (p >> 16);
				raw[o++] = (byte) (p >> 8);
				raw[o++] = (byte) p;
				if (bpp == 4) {
					raw[o++] = (byte) (p >>> 24);
				}
			}
		}
		java.util.zip.Deflater deflater = new java.util.zip.Deflater();
		deflater.setInput(raw);
		deflater.finish();
		ByteArrayOutputStream packed = new ByteArrayOutputStream();
		byte[] buffer = new byte[65536];
		while (!deflater.finished()) {
			packed.write(buffer, 0, deflater.deflate(buffer));
		}
		deflater.end();
		java.io.DataOutputStream data = new java.io.DataOutputStream(out);
		data.writeLong(0x89504e470d0a1a0aL);
		java.nio.ByteBuffer header = java.nio.ByteBuffer.allocate(13);
		header.putInt(w).putInt(h).put((byte) 8).put((byte) (bpp == 4 ? 6 : 2)).put((byte) 0).put((byte) 0).put((byte) 0);
		chunk(data, "IHDR", header.array());
		chunk(data, "IDAT", packed.toByteArray());
		chunk(data, "IEND", new byte[0]);
		data.flush();
	}

	private static void chunk(java.io.DataOutputStream out, String type, byte[] body) throws IOException {
		byte[] name = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
		java.util.zip.CRC32 crc = new java.util.zip.CRC32();
		crc.update(name);
		crc.update(body);
		out.writeInt(body.length);
		out.write(name);
		out.write(body);
		out.writeInt((int) crc.getValue());
	}

	private static int i32(byte[] b, int o) {
		return (b[o] & 255) << 24 | (b[o + 1] & 255) << 16 | (b[o + 2] & 255) << 8 | b[o + 3] & 255;
	}

	private Png() {
	}
}
