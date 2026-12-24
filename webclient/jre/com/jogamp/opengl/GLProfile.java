package com.jogamp.opengl;

public final class GLProfile {
	public static final String GL3bc = "GL3bc", GL2 = "GL2";
	private static final GLProfile ONLY = new GLProfile();

	public static GLProfile get(String[] names, boolean favorHardware) {
		return ONLY;
	}

	public static GLProfile getDefault() {
		return ONLY;
	}

	public static void shutdown() {
	}
}
