package com.jogamp.nativewindow.awt;

import com.jogamp.common.util.locks.RecursiveLock;
import com.jogamp.nativewindow.NativeSurface;
import java.awt.Component;

/** The game's canvas, as what HD draws to. */
public final class JAWTWindow implements NativeSurface {
	public final Component canvas;
	public final AWTGraphicsConfiguration config;

	public JAWTWindow(Component canvas, AWTGraphicsConfiguration config) {
		this.canvas = canvas;
		this.config = config;
	}

	public RecursiveLock getLock() {
		return () -> false;
	}

	public int lockSurface() {
		return 3;
	}

	public void unlockSurface() {
	}
}
