package com.jogamp.opengl;

import academy.web.Main;
import com.jogamp.nativewindow.awt.JAWTWindow;
import java.awt.Component;

/** The page's one WebGL context and the canvas it shows on. */
public final class GLContext implements GLDrawable {
	private static GLContext current;
	private final JAWTWindow window;
	private int width, height;

	GLContext(JAWTWindow window) {
		this.window = window;
	}

	public static GLContext getCurrent() {
		return current;
	}

	public static GL getCurrentGL() {
		return Web.GL;
	}

	/** The page itself. */
	public int getDefaultDrawFramebuffer() {
		return 0;
	}

	public int makeCurrent() {
		if (current != this) {
			if (!Web.open(((GLCapabilities) window.config.asked).samples)) {
				throw new IllegalStateException("the browser has no WebGL 2");
			}
			current = this;
			size();
		}
		return 1;
	}

	public void release() {
	}

	public void destroy() {
		if (current == this) {
			current = null;
			Web.close();
			Main.hdOff();
		}
	}

	@Override
	public void setRealized(boolean on) {
	}

	@Override
	public GLContext createContext(GLContext shared) {
		return this;
	}

	private void size() {
		Component c = window.canvas;
		if (c.getWidth() != width || c.getHeight() != height) {
			width = c.getWidth();
			height = c.getHeight();
			Web.canvas(Math.max(1, width), Math.max(1, height));
		}
	}

	@Override
	public void swapBuffers() {
		Web.show();
		Main.hd(window.canvas.getX(), window.canvas.getY());
		size();
		Peers.free();
	}
}
