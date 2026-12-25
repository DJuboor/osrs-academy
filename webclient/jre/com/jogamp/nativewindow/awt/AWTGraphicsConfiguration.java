package com.jogamp.nativewindow.awt;

import com.jogamp.nativewindow.CapabilitiesImmutable;

public final class AWTGraphicsConfiguration {
	public final CapabilitiesImmutable asked;

	private AWTGraphicsConfiguration(CapabilitiesImmutable asked) {
		this.asked = asked;
	}

	public static AWTGraphicsConfiguration create(java.awt.GraphicsConfiguration on, CapabilitiesImmutable chosen, CapabilitiesImmutable asked) {
		return new AWTGraphicsConfiguration(asked);
	}

	public java.awt.GraphicsConfiguration getAWTGraphicsConfiguration() {
		return null;
	}
}
