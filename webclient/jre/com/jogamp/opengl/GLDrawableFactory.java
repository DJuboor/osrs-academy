package com.jogamp.opengl;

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
}
