package academy.ios;

import java.awt.Font;
import org.robovm.apple.coregraphics.CGImage;
import org.robovm.apple.coregraphics.CGPoint;
import org.robovm.apple.coregraphics.CGSize;
import org.robovm.apple.foundation.NSAttributedString;
import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.uikit.NSAttributedStringAttributes;
import org.robovm.apple.uikit.UIColor;
import org.robovm.apple.uikit.UIFont;
import org.robovm.apple.uikit.UIGraphics;

/** Text for the AWT stand-in, drawn by UIKit: the client's loading screen and anything else that asks AWT for a font. */
final class Text implements academy.awt.Host.Text {
	private static UIFont font(String family, int style, int size) {
		boolean bold = (style & Font.BOLD) != 0;
		UIFont f = "Helvetica".equalsIgnoreCase(family) ? UIFont.getFont(bold ? "Helvetica-Bold" : "Helvetica", size) : null;
		return f != null ? f : bold ? UIFont.getBoldSystemFont(size) : UIFont.getSystemFont(size);
	}

	private static NSAttributedString string(String family, int style, int size, String s) {
		return new NSAttributedString(s, new NSAttributedStringAttributes().setFont(font(family, style, size)).setForegroundColor(UIColor.white()));
	}

	// each under its own pool: the game's thread, which asks, has none, and what UIKit hands back would never go

	@Override
	public int[] metrics(String family, int style, int size) {
		try (NSAutoreleasePool pool = new NSAutoreleasePool()) {
			UIFont f = font(family, style, size);
			return new int[] {(int) Math.ceil(f.getAscender()), (int) Math.ceil(-f.getDescender())};
		}
	}

	@Override
	public int width(String family, int style, int size, String s) {
		try (NSAutoreleasePool pool = new NSAutoreleasePool()) {
			return (int) Math.ceil(string(family, style, size, s).getSize().getWidth());
		}
	}

	/** White text on clear, one device pixel a point: premultiplied, so any channel is the coverage. */
	@Override
	public byte[] mask(String family, int style, int size, String s, int w, int h, int ascent) {
		NSAutoreleasePool pool = new NSAutoreleasePool();
		UIFont f = font(family, style, size);
		UIGraphics.beginImageContext(new CGSize(w, h), false, 1);
		try {
			string(family, style, size, s).draw(new CGPoint(0, ascent - f.getAscender()));
			CGImage image = UIGraphics.getImageFromCurrentImageContext().getCGImage();
			byte[] data = image.getDataProvider().getData().getBytes();
			int row = (int) image.getBytesPerRow();
			byte[] mask = new byte[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					mask[y * w + x] = data[y * row + x * 4 + 3];
				}
			}
			return mask;
		} finally {
			UIGraphics.endImageContext();
			pool.close();
		}
	}
}
