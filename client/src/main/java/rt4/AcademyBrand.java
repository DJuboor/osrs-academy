package rt4;

import java.awt.Image;
import java.io.IOException;
import java.io.InputStream;
import javax.swing.ImageIcon;

/**
 * academy: what names the game's window apart from its title (GameShell.windowTitle): its icon, config's client_icon
 * (academy-icon.png, which the build puts in the jar) else the game's own, and on Linux its window class.
 */
public final class AcademyBrand {
	private AcademyBrand() {
	}

	/** The window's icon: academy-icon.png where the build put one there, else saradomin.png. */
	static Image icon() {
		return icon(resource("/academy-icon.png"));
	}

	/** [own] (a PNG's bytes) as the window's icon; empty: the game's own. */
	static Image icon(byte[] own) {
		return (own.length > 0 ? new ImageIcon(own) : new ImageIcon(AcademyBrand.class.getResource("/saradomin.png"))).getImage();
	}

	static byte[] resource(String name) {
		try (InputStream in = AcademyBrand.class.getResourceAsStream(name)) {
			return in == null ? new byte[0] : in.readAllBytes();
		} catch (IOException e) {
			return new byte[0];
		}
	}

	/**
	 * On Linux the window's class (WM_CLASS) is -Dacademy.window_class where the launcher names one (the Linux zip's: the
	 * server's name, its app menu entry's StartupWMClass). AWT names it after the main class, which every client of this
	 * code shares, so desktops grouped their windows together under one icon. Unset: AWT's.
	 */
	static void windowClass() {
		String name = System.getProperty("academy.window_class", "");
		if (name.isEmpty() || !System.getProperty("os.name", "").startsWith("Linux")) {
			return;
		}
		try {
			java.awt.Toolkit toolkit = java.awt.Toolkit.getDefaultToolkit();
			java.lang.reflect.Field field = toolkit.getClass().getDeclaredField("awtAppClassName");
			field.setAccessible(true);
			field.set(null, name);
		} catch (Throwable e) {
			System.out.println("brand: window class not set: " + e);
		}
	}
}
