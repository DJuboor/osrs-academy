package academy.ios;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.robovm.apple.coreanimation.CAFilter;
import org.robovm.apple.coregraphics.CGBitmapInfo;
import org.robovm.apple.coregraphics.CGColorRenderingIntent;
import org.robovm.apple.coregraphics.CGColorSpace;
import org.robovm.apple.coregraphics.CGDataProvider;
import org.robovm.apple.coregraphics.CGImage;
import org.robovm.apple.coregraphics.CGImageAlphaInfo;
import org.robovm.apple.dispatch.DispatchQueue;
import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.foundation.NSData;
import org.robovm.apple.foundation.NSObject;
import org.robovm.apple.uikit.UIImage;
import org.robovm.apple.uikit.UIView;

/**
 * The game's frame on the phone's screen: the client's pixels (0xRRGGBB ints) become the view's layer contents. Every
 * frame's native memory (about a megabyte) is let go by hand as the next replaces it: left to Java's collector it
 * piled up by tens of megabytes a second until the phone ended the app.
 */
public final class Screen implements academy.awt.Host.Screen {
	static volatile UIView view;
	private static final CGColorSpace RGB = CGColorSpace.createDeviceRGB();
	private static final CGBitmapInfo XRGB = new CGBitmapInfo(CGBitmapInfo.ByteOrder32Little.value() | CGImageAlphaInfo.NoneSkipFirst.value());
	private static ByteBuffer bytes;
	private static volatile boolean pending;
	private static CGImage shown; // the main thread's

	/** The window's pixels, from the game's thread; dropped while the last frame has not reached the screen. */
	@Override
	public void present(int[] pixels, int w, int h) {
		UIView v = view;
		if (v == null || pending) {
			return;
		}
		if (bytes == null || bytes.capacity() != w * h * 4) {
			bytes = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN);
		}
		bytes.asIntBuffer().put(pixels, 0, w * h);
		CGImage image;
		try (NSAutoreleasePool pool = new NSAutoreleasePool()) {
			NSData data = new NSData(bytes);
			CGDataProvider provider = CGDataProvider.create(data);
			image = CGImage.create(w, h, 8, 32, w * 4L, RGB, XRGB, provider, null, false, CGColorRenderingIntent.Default);
			provider.dispose(); // the image keeps what it needs of them
			data.dispose();
		}
		if (image == null) {
			return;
		}
		pending = true;
		DispatchQueue.getMainQueue().async(() -> {
			v.getLayer().setMagnificationFilter(CAFilter.Linear); // a game pixel is two and a bit screen pixels: smoothed
			v.getLayer().setMinificationFilter(CAFilter.Linear);
			NSObject contents = image.as(NSObject.class);
			v.getLayer().setContents(contents);
			contents.dispose();
			if (shown != null) {
				shown.dispose();
			}
			shown = image;
			pending = false;
		});
	}

	/** The frame on the screen now (a bug report's sheet shows it); on the main thread. */
	static UIImage picture() {
		return shown == null ? null : new UIImage(shown);
	}
}
