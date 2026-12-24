package com.jogamp.opengl;

import com.jogamp.nativewindow.AbstractGraphicsDevice;
import com.jogamp.nativewindow.NativeSurface;
import com.jogamp.nativewindow.awt.JAWTWindow;

public final class GLDrawableFactory {
	private static final GLDrawableFactory ONLY = new GLDrawableFactory();

	public static GLDrawableFactory getFactory(GLProfile profile) {
		return ONLY;
	}

	public GLDrawable createGLDrawable(NativeSurface surface) {
		return new GLContext((JAWTWindow) surface);
	}

	/** A Mac's HD off the screen (rt4.AcademyOffscreen), which the page never turns on. */
	public GLDrawable createOffscreenDrawable(AbstractGraphicsDevice device, GLCapabilitiesImmutable capabilities, GLCapabilitiesChooser chooser, int w, int h) {
		throw new UnsupportedOperationException();
	}
}
