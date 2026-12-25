package java.awt;

import java.io.IOException;
import java.net.URI;

/** Web addresses open outside the game, by the platform. */
public class Desktop {
	public enum Action { BROWSE, APP_REQUEST_FOREGROUND }

	private static final Desktop DESKTOP = new Desktop();

	public static boolean isDesktopSupported() {
		return academy.awt.Host.desk != null;
	}

	public static Desktop getDesktop() {
		return DESKTOP;
	}

	public boolean isSupported(Action action) {
		return action == Action.BROWSE && academy.awt.Host.desk != null;
	}

	public void requestForeground(boolean allWindows) {
	}

	public void browse(URI uri) throws IOException {
		academy.awt.Host.Desk desk = academy.awt.Host.desk;
		if (desk == null) {
			throw new IOException("nothing here opens " + uri);
		}
		desk.open(uri.toString());
	}
}
