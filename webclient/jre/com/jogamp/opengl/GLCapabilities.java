package com.jogamp.opengl;

import com.jogamp.nativewindow.CapabilitiesImmutable;

public final class GLCapabilities implements CapabilitiesImmutable {
	int samples;

	public GLCapabilities(GLProfile profile) {
	}

	public void setSampleBuffers(boolean on) {
	}

	public void setNumSamples(int samples) {
		this.samples = samples;
	}
}
