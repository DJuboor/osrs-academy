package java.awt.image;

public interface BufferedImageOp {
	BufferedImage filter(BufferedImage src, BufferedImage dst);
}
