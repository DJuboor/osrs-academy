package academy.ios;

import java.io.File;
import org.robovm.apple.coregraphics.CGRect;
import org.robovm.apple.foundation.NSData;
import org.robovm.apple.foundation.NSPathUtilities;
import org.robovm.apple.uikit.UIGraphics;
import org.robovm.apple.uikit.UIImage;
import org.robovm.apple.uikit.UIView;

/**
 * The screen as the phone shows it (the game and the app's own buttons), kept as one picture under the app's folder
 * and replaced every few seconds: what is looked at from the Mac while the app is being worked on. Off unless asked
 * for (a picture every five seconds costs a frame and some memory): -Dacademy.eyes=on, or a file named "on" beside the
 * picture, which a Mac can put on a phone and take off again:
 * xcrun devicectl device copy to|from --domain-type appDataContainer --domain-identifier lab.rsacademy.client
 *   ... "Library/Application Support/client/shots/on" | "Library/Application Support/client/shots/screen.png"
 */
final class Eyes {
	private static final File DIR = new File(NSPathUtilities.getHomeDirectory(), "Library/Application Support/client/shots");

	static void watch(UIView view) {
		DIR.mkdirs();
		look(view);
	}

	private static void look(UIView view) {
		GameController.after(5000, () -> {
			if ("on".equals(System.getProperty("academy.eyes")) || new File(DIR, "on").exists()) {
				try {
					CGRect bounds = view.getBounds();
					UIGraphics.beginImageContext(bounds.getSize(), true, 1);
					view.drawViewHierarchy(bounds, false);
					UIImage image = UIGraphics.getImageFromCurrentImageContext();
					UIGraphics.endImageContext();
					if (image != null) { // written by the system's own hand: the picture never enters Java's memory
						NSData png = image.toPNGData();
						File part = new File(DIR, "screen.png.part");
						png.write(part, true);
						part.renameTo(new File(DIR, "screen.png"));
						png.dispose();
						image.dispose();
					}
				} catch (RuntimeException e) {
					e.printStackTrace();
				}
			}
			look(view);
		});
	}

	private Eyes() {
	}
}
