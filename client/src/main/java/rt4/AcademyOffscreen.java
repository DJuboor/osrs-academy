package rt4;

import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLCapabilities;
import com.jogamp.opengl.GLDrawable;
import com.jogamp.opengl.GLDrawableFactory;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/**
 * academy: HD on a Mac: drawn into a picture of our own, and that shown on the canvas as the standard renderer's frame is.
 * macOS has no OpenGL window under AWT: JOGL hangs a layer on it from the system's main thread, which waits for the context the
 * game's thread keeps for good, so the window stays black. The picture is as fine as the screen (GameShell.canvasScale) and
 * follows the canvas's size.
 */
final class AcademyOffscreen {
	/** -Dacademy.hd.offscreen=true: elsewhere too (the test client). */
	static final boolean ON = System.getProperty("os.name", "").startsWith("Mac") || Boolean.getBoolean("academy.hd.offscreen");

	private static final int[] drawn = new int[1], plain = new int[1], buffers = new int[3]; // framebuffers; colour, depth, the plain one's colour
	private static int width, height, samples;
	private static IntBuffer pixels;
	private static BufferedImage image;

	/** The context's own drawable, which nothing is drawn to. */
	static GLDrawable drawable(GLDrawableFactory factory, GLCapabilities capabilities) {
		capabilities.setOnscreen(false);
		return factory.createOffscreenDrawable(null, capabilities, null, 16, 16);
	}

	/** The context is new and current: a picture of the canvas's size with [wanted] samples, or as many as the card has. */
	static void start(GL2 gl, int wanted) {
		int[] most = new int[1];
		gl.glGetIntegerv(GL2.GL_MAX_SAMPLES, most, 0);
		samples = Math.min(wanted, most[0]);
		width = height = 0;
		gl.glGenFramebuffers(1, drawn, 0);
		gl.glGenFramebuffers(1, plain, 0);
		gl.glGenRenderbuffers(3, buffers, 0);
		fit(gl);
	}

	/** The picture at the canvas's size on the screen, drawn to from here on. */
	static void fit(GL2 gl) {
		int w = Math.max(1, (int) (GlRenderer.canvasWidth * GameShell.canvasScale + 0.5)), h = Math.max(1, (int) (GlRenderer.canvasHeight * GameShell.canvasScale + 0.5));
		if (w == width && h == height) {
			return;
		}
		width = w;
		height = h;
		storage(gl, buffers[0], samples, GL2.GL_RGBA8);
		storage(gl, buffers[1], samples, GL2.GL_DEPTH_COMPONENT24);
		storage(gl, buffers[2], 0, GL2.GL_RGBA8);
		gl.glBindFramebuffer(GL2.GL_FRAMEBUFFER, plain[0]);
		gl.glFramebufferRenderbuffer(GL2.GL_FRAMEBUFFER, GL2.GL_COLOR_ATTACHMENT0, GL2.GL_RENDERBUFFER, buffers[2]);
		gl.glBindFramebuffer(GL2.GL_FRAMEBUFFER, drawn[0]);
		gl.glFramebufferRenderbuffer(GL2.GL_FRAMEBUFFER, GL2.GL_COLOR_ATTACHMENT0, GL2.GL_RENDERBUFFER, buffers[0]);
		gl.glFramebufferRenderbuffer(GL2.GL_FRAMEBUFFER, GL2.GL_DEPTH_ATTACHMENT, GL2.GL_RENDERBUFFER, buffers[1]);
		int state = gl.glCheckFramebufferStatus(GL2.GL_FRAMEBUFFER);
		if (state != GL2.GL_FRAMEBUFFER_COMPLETE) {
			throw new IllegalStateException("no picture of " + w + "x" + h + " with " + samples + " samples: " + state);
		}
		gl.glClear(GL2.GL_COLOR_BUFFER_BIT | GL2.GL_DEPTH_BUFFER_BIT);
		pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
		image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
	}

	private static void storage(GL2 gl, int buffer, int samples, int format) {
		gl.glBindRenderbuffer(GL2.GL_RENDERBUFFER, buffer);
		if (samples > 0) {
			gl.glRenderbufferStorageMultisample(GL2.GL_RENDERBUFFER, samples, format, width, height);
		} else {
			gl.glRenderbufferStorage(GL2.GL_RENDERBUFFER, format, width, height);
		}
	}

	/** The frame is drawn: it goes on the canvas, and into GlRenderer.pixelData at the game's own size (bottom row first). */
	static void present(GL2 gl) {
		read(gl);
		Graphics graphics = GameShell.canvas.getGraphics();
		if (graphics != null) {
			((Graphics2D) graphics).setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			graphics.drawImage(image, 0, 0, GlRenderer.canvasWidth, GlRenderer.canvasHeight, null);
			graphics.dispose();
		}
		fit(gl); // the canvas may have moved to a screen of another density
	}

	/** The frame as a picture, top row first. */
	static BufferedImage read(GL2 gl) {
		gl.glBindFramebuffer(GL2.GL_READ_FRAMEBUFFER, drawn[0]);
		if (samples > 0) {
			gl.glBindFramebuffer(GL2.GL_DRAW_FRAMEBUFFER, plain[0]);
			boolean scissor = gl.glIsEnabled(GL2.GL_SCISSOR_TEST); // it cuts a blit
			gl.glDisable(GL2.GL_SCISSOR_TEST);
			gl.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL2.GL_COLOR_BUFFER_BIT, GL2.GL_NEAREST);
			if (scissor) {
				gl.glEnable(GL2.GL_SCISSOR_TEST);
			}
			gl.glBindFramebuffer(GL2.GL_READ_FRAMEBUFFER, plain[0]);
		}
		gl.glReadPixels(0, 0, width, height, GL2.GL_BGRA, GL2.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
		gl.glBindFramebuffer(GL2.GL_FRAMEBUFFER, drawn[0]);
		int[] rows = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		for (int y = 0; y < height; y++) {
			pixels.position((height - 1 - y) * width);
			pixels.get(rows, y * width, width);
		}
		pixels.rewind();
		int gameW = GlRenderer.canvasWidth, gameH = GlRenderer.canvasHeight;
		if (GlRenderer.pixelData == null || GlRenderer.pixelData.length != gameW * gameH) {
			GlRenderer.pixelData = new int[gameW * gameH];
		}
		for (int y = 0; y < gameH; y++) {
			int from = Math.min(height - 1, (int) ((gameH - 1 - y) * (long) height / gameH)) * width;
			for (int x = 0; x < gameW; x++) {
				GlRenderer.pixelData[y * gameW + x] = rows[from + (int) (x * (long) width / gameW)];
			}
		}
		return image;
	}

	private AcademyOffscreen() {
	}
}
