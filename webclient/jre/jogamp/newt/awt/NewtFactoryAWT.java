package jogamp.newt.awt;

import com.jogamp.nativewindow.awt.AWTGraphicsConfiguration;
import com.jogamp.nativewindow.awt.JAWTWindow;

public final class NewtFactoryAWT {
	public static JAWTWindow getNativeWindow(java.awt.Component c, AWTGraphicsConfiguration config) {
		return new JAWTWindow(c, config);
	}
}
