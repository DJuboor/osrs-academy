package java.awt;

public final class DisplayMode {
	public static final int BIT_DEPTH_MULTI = -1, REFRESH_RATE_UNKNOWN = 0;
	private final int width, height, bitDepth, refreshRate;

	public DisplayMode(int width, int height, int bitDepth, int refreshRate) {
		this.width = width;
		this.height = height;
		this.bitDepth = bitDepth;
		this.refreshRate = refreshRate;
	}

	public int getWidth() {
		return width;
	}

	public int getHeight() {
		return height;
	}

	public int getBitDepth() {
		return bitDepth;
	}

	public int getRefreshRate() {
		return refreshRate;
	}

	public boolean equals(DisplayMode d) {
		return d != null && d.width == width && d.height == height && d.bitDepth == bitDepth && d.refreshRate == refreshRate;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof DisplayMode && equals((DisplayMode) o);
	}

	@Override
	public int hashCode() {
		return width * 31 + height;
	}
}
