package java.awt;

import java.awt.geom.AffineTransform;
import java.awt.image.ImageObserver;

public abstract class Graphics2D extends Graphics {
	public abstract void draw(Shape s);

	public abstract void fill(Shape s);

	public abstract void setRenderingHint(RenderingHints.Key key, Object value);

	public abstract Object getRenderingHint(RenderingHints.Key key);

	public abstract Composite getComposite();

	public abstract void setComposite(Composite composite);

	public abstract Stroke getStroke();

	public abstract void setStroke(Stroke stroke);

	public abstract Paint getPaint();

	public abstract void setPaint(Paint paint);

	public abstract Color getBackground();

	public abstract void setBackground(Color color);

	public abstract AffineTransform getTransform();

	public abstract void setTransform(AffineTransform transform);

	public abstract void transform(AffineTransform transform);

	public abstract void translate(double x, double y);

	public abstract void rotate(double theta);

	public abstract void rotate(double theta, double x, double y);

	public abstract void scale(double sx, double sy);

	public abstract void clip(Shape s);

	public abstract void drawString(String str, float x, float y);

	public abstract boolean drawImage(Image img, AffineTransform transform, ImageObserver observer);
}
