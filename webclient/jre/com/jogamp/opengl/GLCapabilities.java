package com.jogamp.opengl;

public final class GLCapabilities implements GLCapabilitiesImmutable {
	int samples;

	public GLCapabilities(GLProfile profile) {
	}

	public void setSampleBuffers(boolean on) {
	}

	public void setOnscreen(boolean on) {
	}

	public void setNumSamples(int samples) {
		this.samples = samples;
	}
}
