package java.awt.image;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.util.Hashtable;
import academy.awt.IntGraphics;

/** An image of int pixels: 0xRRGGBB (TYPE_INT_RGB) or 0xAARRGGBB (TYPE_INT_ARGB). */
public class BufferedImage extends Image implements RenderedImage {
	public static final int TYPE_INT_RGB = 1, TYPE_INT_ARGB = 2, TYPE_INT_ARGB_PRE = 3;
	private final int width, height, type;
	private final int[] pixels;

	public BufferedImage(int width, int height, int type) {
		this(width, height, type, new int[width * height]);
	}

	/** Over the caller's pixels, not a copy. */
	public BufferedImage(int width, int height, int type, int[] pixels) {
		if (type != TYPE_INT_RGB && type != TYPE_INT_ARGB && type != TYPE_INT_ARGB_PRE) {
			throw new IllegalArgumentException("image type " + type);
		}
		this.width = width;
		this.height = height;
		this.type = type;
		this.pixels = pixels;
	}

	public BufferedImage(ColorModel model, WritableRaster raster, boolean premultiplied, Hashtable<?, ?> properties) {
		this(raster.getWidth(), raster.getHeight(), model.hasAlpha() ? TYPE_INT_ARGB : TYPE_INT_RGB, ((DataBufferInt) raster.getDataBuffer()).getData());
	}

	/** The pixels themselves. */
	public int[] pixels() {
		return pixels;
	}

	public boolean hasAlpha() {
		return type != TYPE_INT_RGB;
	}

	public int getType() {
		return type;
	}

	@Override
	public int getWidth() {
		return width;
	}

	@Override
	public int getHeight() {
		return height;
	}

	@Override
	public int getWidth(ImageObserver observer) {
		return width;
	}

	@Override
	public int getHeight(ImageObserver observer) {
		return height;
	}

	public ColorModel getColorModel() {
		return new DirectColorModel(hasAlpha() ? 32 : 24, 0xff0000, 0xff00, 0xff, hasAlpha() ? 0xff000000 : 0);
	}

	public BufferedImage getSubimage(int x, int y, int w, int h) {
		BufferedImage out = new BufferedImage(w, h, type);
		for (int row = 0; row < h; row++) {
			System.arraycopy(pixels, (y + row) * width + x, out.pixels, row * w, w);
		}
		return out;
	}

	public WritableRaster getRaster() {
		return new WritableRaster(new SampleModel(width, height), new DataBufferInt(pixels, pixels.length));
	}

	public int getRGB(int x, int y) {
		int p = pixels[y * width + x];
		return type == TYPE_INT_RGB ? 0xff000000 | p : p;
	}

	public void setRGB(int x, int y, int rgb) {
		pixels[y * width + x] = rgb;
	}

	public int[] getRGB(int startX, int startY, int w, int h, int[] rgb, int offset, int scansize) {
		if (rgb == null) {
			rgb = new int[offset + h * scansize];
		}
		for (int y = 0; y < h; y++) {
			System.arraycopy(pixels, (startY + y) * width + startX, rgb, offset + y * scansize, w);
			if (type == TYPE_INT_RGB) {
				for (int x = 0, o = offset + y * scansize; x < w; x++) {
					rgb[o + x] |= 0xff000000;
				}
			}
		}
		return rgb;
	}

	public void setRGB(int startX, int startY, int w, int h, int[] rgb, int offset, int scansize) {
		for (int y = 0; y < h; y++) {
			System.arraycopy(rgb, offset + y * scansize, pixels, (startY + y) * width + startX, w);
		}
	}

	@Override
	public Graphics getGraphics() {
		return createGraphics();
	}

	public Graphics2D createGraphics() {
		return new IntGraphics(pixels, width, height, 0, 0, width, height, false, hasAlpha());
	}
}
