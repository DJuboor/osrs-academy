package java.awt;

public class PointerInfo {
	private final Point at = new Point(Screens.mouseX, Screens.mouseY);

	public Point getLocation() {
		return at;
	}
}
