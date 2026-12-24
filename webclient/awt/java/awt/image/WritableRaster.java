package java.awt.image;

public class WritableRaster extends Raster {
	WritableRaster(SampleModel model, DataBuffer buffer) {
		super(model, buffer);
	}
}
