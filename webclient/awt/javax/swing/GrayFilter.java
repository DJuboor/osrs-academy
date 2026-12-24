package javax.swing;

import java.awt.Image;
import java.awt.image.BufferedImage;

public class GrayFilter {
	/** The picture as a disabled control shows it: grey, lightened. */
	public static Image createDisabledImage(Image image) {
		int w = image.getWidth(null), h = image.getHeight(null);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		out.createGraphics().drawImage(image, 0, 0, null);
		int[] p = out.pixels();
		for (int i = 0; i < p.length; i++) {
			int grey = ((p[i] >> 16 & 255) * 30 + (p[i] >> 8 & 255) * 59 + (p[i] & 255) * 11) / 100;
			grey = 255 - (255 - grey) / 2;
			p[i] = p[i] & 0xff000000 | grey << 16 | grey << 8 | grey;
		}
		return out;
	}
}
