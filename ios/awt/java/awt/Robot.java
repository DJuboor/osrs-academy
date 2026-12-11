package java.awt;

import java.awt.image.BufferedImage;

/** There is no pointer to move and no screen to read here: a Robot cannot be made. */
public class Robot {
	public Robot() throws AWTException {
		throw new AWTException("no Robot on this platform");
	}

	public Robot(GraphicsDevice screen) throws AWTException {
		this();
	}

	public void mouseMove(int x, int y) {
	}

	public BufferedImage createScreenCapture(Rectangle screenRect) {
		return null;
	}
}
