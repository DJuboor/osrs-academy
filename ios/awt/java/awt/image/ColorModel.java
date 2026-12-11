package java.awt.image;

public abstract class ColorModel {
	public abstract boolean hasAlpha();

	public SampleModel createCompatibleSampleModel(int w, int h) {
		return new SampleModel(w, h);
	}

	public int getNumComponents() {
		return hasAlpha() ? 4 : 3;
	}

	public int getPixelSize() {
		return hasAlpha() ? 32 : 24;
	}
}
