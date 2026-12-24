package javax.swing;

import java.awt.Image;
import java.io.InputStream;
import java.net.URL;

public class ImageIcon implements Icon {
	private Image image;

	public ImageIcon() {
	}

	public ImageIcon(byte[] file) {
		try {
			image = academy.awt.Png.decode(new java.io.ByteArrayInputStream(file));
		} catch (java.io.IOException | RuntimeException e) {
			image = null;
		}
	}

	public ImageIcon(URL url) {
		if (url != null) {
			try (InputStream in = url.openStream()) {
				image = academy.awt.Png.decode(in);
			} catch (java.io.IOException | RuntimeException e) {
				image = null;
			}
		}
	}

	public ImageIcon(Image image) {
		this.image = image;
	}

	public Image getImage() {
		return image;
	}

	public void setImage(Image image) {
		this.image = image;
	}

	@Override
	public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
		if (image != null) {
			g.drawImage(image, x, y, null);
		}
	}

	@Override
	public int getIconWidth() {
		return image == null ? -1 : image.getWidth(null);
	}

	@Override
	public int getIconHeight() {
		return image == null ? -1 : image.getHeight(null);
	}
}
