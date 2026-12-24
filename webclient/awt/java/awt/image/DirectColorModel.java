package java.awt.image;

public class DirectColorModel extends ColorModel {
	private final int alphaMask;

	public DirectColorModel(int bits, int rmask, int gmask, int bmask) {
		this(bits, rmask, gmask, bmask, 0);
	}

	public DirectColorModel(int bits, int rmask, int gmask, int bmask, int amask) {
		if (rmask != 0xff0000 || gmask != 0xff00 || bmask != 0xff) {
			throw new IllegalArgumentException("only 0xRRGGBB pixels");
		}
		alphaMask = amask;
	}

	@Override
	public boolean hasAlpha() {
		return alphaMask != 0;
	}

	public int[] getMasks() {
		return alphaMask != 0 ? new int[] {0xff0000, 0xff00, 0xff, alphaMask} : new int[] {0xff0000, 0xff00, 0xff};
	}

	public int getRedMask() {
		return 0xff0000;
	}

	public int getGreenMask() {
		return 0xff00;
	}

	public int getBlueMask() {
		return 0xff;
	}

	public int getAlphaMask() {
		return alphaMask;
	}
}
