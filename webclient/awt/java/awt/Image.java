package java.awt;

import java.awt.image.ImageObserver;

public abstract class Image {
	public abstract int getWidth(ImageObserver observer);

	public abstract int getHeight(ImageObserver observer);

	public abstract Graphics getGraphics();

	public void flush() {
	}

	public static final int SCALE_DEFAULT = 1, SCALE_FAST = 2, SCALE_SMOOTH = 4, SCALE_REPLICATE = 8, SCALE_AREA_AVERAGING = 16;

	/** A copy at another size; a negative width or height keeps the picture's proportions. */
	public Image getScaledInstance(int width, int height, int hints) {
		int w = getWidth(null), h = getHeight(null);
		if (width < 0 && height < 0) {
			width = w;
			height = h;
		} else if (width < 0) {
			width = Math.max(1, w * height / Math.max(1, h));
		} else if (height < 0) {
			height = Math.max(1, h * width / Math.max(1, w));
		}
		java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		out.createGraphics().drawImage(this, 0, 0, width, height, null);
		return out;
	}
}
