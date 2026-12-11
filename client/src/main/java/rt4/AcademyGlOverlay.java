package rt4;

import com.jogamp.opengl.GL2;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * academy: RuneLite's overlays in HD. A layer's Java2D draws into a transparent image the canvas's size; what it drew (the
 * box round its pixels) is then blended onto the GL frame where the software frame would have had it, and cleared for
 * the next layer.
 */
final class AcademyGlOverlay {
	private static BufferedImage image;
	private static int[] pixels;
	private static int width, height;

	/** Java2D over the transparent layer image, sized to the GL canvas. */
	static Graphics2D graphics() {
		int w = GlRenderer.canvasWidth, h = GlRenderer.canvasHeight;
		if (w <= 0 || h <= 0) {
			return null;
		}
		if (image == null || width != w || height != h) {
			image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
			pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
			width = w;
			height = h;
		}
		return image.createGraphics();
	}

	/** What the layer drew, blended onto the GL frame (overlays clip themselves, as in software), then cleared. */
	static void present() {
		if (pixels == null) {
			return;
		}
		int[] box = drawn(pixels, width, height);
		if (box == null) {
			return;
		}
		int left = box[0], top = box[1], w = box[2] - left + 1, h = box[3] - top + 1;
		GL2 gl = GlRenderer.gl;
		GlRenderer.begin2DNoTexture();
		boolean scissor = gl.glIsEnabled(GL2.GL_SCISSOR_TEST);
		gl.glDisable(GL2.GL_SCISSOR_TEST);
		gl.glEnable(GL2.GL_BLEND);
		gl.glPixelStorei(GL2.GL_UNPACK_ROW_LENGTH, width);
		gl.glPixelStorei(GL2.GL_UNPACK_SKIP_PIXELS, left);
		gl.glPixelStorei(GL2.GL_UNPACK_SKIP_ROWS, top);
		gl.glRasterPos2i(left, GlRenderer.canvasHeight - top);
		gl.glPixelZoom((float) GameShell.canvasScale, (float) -GameShell.canvasScale);
		gl.glDrawPixels(w, h, GL2.GL_BGRA, GlRenderer.bigEndian ? GL2.GL_UNSIGNED_INT_8_8_8_8_REV : GL2.GL_UNSIGNED_BYTE, IntBuffer.wrap(pixels));
		gl.glPixelZoom(1.0F, 1.0F);
		gl.glPixelStorei(GL2.GL_UNPACK_ROW_LENGTH, 0);
		gl.glPixelStorei(GL2.GL_UNPACK_SKIP_PIXELS, 0);
		gl.glPixelStorei(GL2.GL_UNPACK_SKIP_ROWS, 0);
		if (scissor) {
			gl.glEnable(GL2.GL_SCISSOR_TEST);
		}
		for (int y = top; y <= box[3]; y++) {
			Arrays.fill(pixels, y * width + left, y * width + left + w, 0);
		}
	}

	/** The box round the pixels drawn (any alpha): {left, top, right, bottom} inclusive, or null for none. */
	static int[] drawn(int[] px, int w, int h) {
		int left = w, right = -1, top = -1, bottom = -1;
		for (int y = 0; y < h; y++) {
			int row = y * w, x = 0;
			while (x < w && px[row + x] == 0) {
				x++;
			}
			if (x == w) {
				continue;
			}
			int r = w - 1;
			while (px[row + r] == 0) {
				r--;
			}
			left = Math.min(left, x);
			right = Math.max(right, r);
			if (top < 0) {
				top = y;
			}
			bottom = y;
		}
		return top < 0 ? null : new int[]{left, top, right, bottom};
	}

	private AcademyGlOverlay() {
	}
}
