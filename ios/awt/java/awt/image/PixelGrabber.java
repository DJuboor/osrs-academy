package java.awt.image;

import java.awt.Image;

public class PixelGrabber {
	private final BufferedImage image;
	private final int x, y, w, h, off, scansize;
	private final int[] pix;

	public PixelGrabber(Image image, int x, int y, int w, int h, int[] pix, int off, int scansize) {
		this.image = (BufferedImage) image;
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		this.pix = pix;
		this.off = off;
		this.scansize = scansize;
	}

	public boolean grabPixels() throws InterruptedException {
		image.getRGB(x, y, w, h, pix, off, scansize);
		return true;
	}

	public void setColorModel(ColorModel model) {
	}
}
