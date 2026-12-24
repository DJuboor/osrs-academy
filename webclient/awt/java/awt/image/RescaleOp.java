package java.awt.image;

import java.awt.RenderingHints;

/** Each channel (red, green, blue, alpha) times a scale plus an offset. */
public class RescaleOp implements BufferedImageOp {
	private final float[] scales, offsets;

	public RescaleOp(float[] scales, float[] offsets, RenderingHints hints) {
		this.scales = scales;
		this.offsets = offsets;
	}

	public RescaleOp(float scale, float offset, RenderingHints hints) {
		this(new float[] {scale, scale, scale, 1}, new float[] {offset, offset, offset, 0}, hints);
	}

	@Override
	public BufferedImage filter(BufferedImage src, BufferedImage dst) {
		if (dst == null) {
			dst = new BufferedImage(src.getWidth(), src.getHeight(), src.getType());
		}
		int[] in = src.pixels(), out = dst.pixels();
		boolean alpha = src.hasAlpha();
		for (int i = 0; i < in.length && i < out.length; i++) {
			int p = in[i], q = 0;
			for (int c = 0; c < 4; c++) { // red, green, blue, alpha
				int shift = c == 3 ? 24 : 16 - c * 8, v = c == 3 && !alpha ? 255 : p >>> shift & 255;
				if (c < scales.length) {
					v = Math.max(0, Math.min(255, Math.round(v * scales[c] + offsets[Math.min(c, offsets.length - 1)])));
				} else if (scales.length == 1 && c < 3) {
					v = Math.max(0, Math.min(255, Math.round(v * scales[0] + offsets[0])));
				}
				q |= v << shift;
			}
			out[i] = q;
		}
		return dst;
	}
}
