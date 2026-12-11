package java.awt.image;

import java.awt.geom.AffineTransform;

/** An image turned, moved or scaled into a new one as large as the turned picture reaches. */
public class AffineTransformOp implements BufferedImageOp {
	public static final int TYPE_NEAREST_NEIGHBOR = 1, TYPE_BILINEAR = 2, TYPE_BICUBIC = 3;
	private final AffineTransform transform;

	public AffineTransformOp(AffineTransform transform, int interpolation) {
		this.transform = new AffineTransform(transform);
	}

	public AffineTransformOp(AffineTransform transform, java.awt.RenderingHints hints) {
		this(transform, TYPE_NEAREST_NEIGHBOR);
	}

	@Override
	public BufferedImage filter(BufferedImage src, BufferedImage dst) {
		if (dst == null) {
			double a = transform.getScaleX(), b = transform.getShearY(), c = transform.getShearX(), d = transform.getScaleY(), e = transform.getTranslateX(), f = transform.getTranslateY();
			double maxX = 1, maxY = 1;
			for (int corner = 0; corner < 4; corner++) {
				double x = (corner & 1) * src.getWidth(), y = (corner >> 1) * src.getHeight();
				maxX = Math.max(maxX, a * x + c * y + e);
				maxY = Math.max(maxY, b * x + d * y + f);
			}
			dst = new BufferedImage((int) Math.ceil(maxX - 1e-6), (int) Math.ceil(maxY - 1e-6), BufferedImage.TYPE_INT_ARGB);
		}
		java.awt.Graphics2D g = dst.createGraphics();
		g.setComposite(java.awt.AlphaComposite.Src);
		g.drawImage(src, transform, null);
		return dst;
	}
}
