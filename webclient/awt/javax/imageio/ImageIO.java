package javax.imageio;

import java.awt.image.BufferedImage;
import java.awt.image.RenderedImage;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;

/** Reads and writes PNGs (academy.awt.Png). */
public final class ImageIO {
	public static BufferedImage read(File file) throws IOException {
		try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
			return academy.awt.Png.decode(in);
		}
	}

	public static BufferedImage read(InputStream in) throws IOException {
		return academy.awt.Png.decode(new BufferedInputStream(in));
	}

	public static BufferedImage read(URL url) throws IOException {
		try (InputStream in = url.openStream()) {
			return read(in);
		}
	}

	public static boolean write(RenderedImage image, String format, File file) throws IOException {
		try (OutputStream out = new java.io.FileOutputStream(file)) {
			return write(image, format, out);
		}
	}

	public static boolean write(RenderedImage image, String format, OutputStream out) throws IOException {
		if (!"png".equalsIgnoreCase(format) || !(image instanceof BufferedImage)) {
			return false;
		}
		academy.awt.Png.encode((BufferedImage) image, out);
		return true;
	}

	public static void setUseCache(boolean useCache) {
	}

	private ImageIO() {
	}
}
