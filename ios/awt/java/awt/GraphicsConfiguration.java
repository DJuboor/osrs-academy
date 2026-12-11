package java.awt;

import java.awt.geom.AffineTransform;

public class GraphicsConfiguration {
	public GraphicsDevice getDevice() {
		return GraphicsEnvironment.DEVICE;
	}

	public AffineTransform getDefaultTransform() {
		return new AffineTransform();
	}

	public Rectangle getBounds() {
		return new Rectangle(0, 0, academy.awt.Host.width, academy.awt.Host.height);
	}
}
