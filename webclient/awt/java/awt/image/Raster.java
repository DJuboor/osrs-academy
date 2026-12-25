package java.awt.image;

import java.awt.Point;

public class Raster {
	final SampleModel model;
	final DataBuffer buffer;

	Raster(SampleModel model, DataBuffer buffer) {
		this.model = model;
		this.buffer = buffer;
	}

	public static WritableRaster createWritableRaster(SampleModel model, DataBuffer buffer, Point location) {
		return new WritableRaster(model, buffer);
	}

	public DataBuffer getDataBuffer() {
		return buffer;
	}

	public int getWidth() {
		return model.width;
	}

	public int getHeight() {
		return model.height;
	}

	public static WritableRaster createPackedRaster(DataBuffer buffer, int w, int h, int scanlineStride, int[] masks, Point location) {
		return new WritableRaster(new SampleModel(w, h), buffer);
	}
}
