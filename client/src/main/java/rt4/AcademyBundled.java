package rt4;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * academy: a sprite or title file ("sprites/academy/bank/sort.png", "title/logo.png") from inside the jar, as it was built with it,
 * else from beside the jar. An update moves in only the jar, and the Mac app's launcher copied the download's own sprites
 * beside it at each start: a sprite renumbered since then drew blank (a player's bank Sort).
 */
public final class AcademyBundled {
	private AcademyBundled() {}

	/** [path] opened, or null where neither the jar nor the folder has it. */
	public static InputStream open(String path) throws IOException {
		InputStream in = AcademyBundled.class.getResourceAsStream("/bundled/" + path);
		if (in != null) {
			return in;
		}
		File f = new File(path);
		return f.isFile() ? new FileInputStream(f) : null;
	}

	/** [path] as an image, or null. */
	public static java.awt.image.BufferedImage image(String path) throws IOException {
		try (InputStream in = open(path)) {
			return in == null ? null : javax.imageio.ImageIO.read(in);
		}
	}

	/** [path] as text, or null. */
	public static String text(String path) throws IOException {
		try (InputStream in = open(path)) {
			return in == null ? null : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		}
	}
}
