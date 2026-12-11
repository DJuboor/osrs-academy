package java.awt;

public interface Shape {
	Rectangle getBounds();

	boolean contains(double x, double y);

	/** academy: the outline as straight runs, each {closed (1 or 0), x0, y0, x1, y1, ...}: what IntGraphics draws and fills. */
	float[][] outline();
}
