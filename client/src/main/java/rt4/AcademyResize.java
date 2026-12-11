package rt4;

/**
 * academy: a window resized by dragging its bottom-right corner, as OSRS's resizable windows are. The window keeps the size
 * (w, h) and lays itself out from it; this only follows the mouse. The size never goes under the one it was made with.
 */
final class AcademyResize {
	static final int GRIP = 14; // the corner's square, in px
	final int minW, minH;
	int w, h;
	private boolean resizing;
	private int startX, startY, startW, startH;

	AcademyResize(int w, int h) {
		this.minW = this.w = w;
		this.minH = this.h = h;
	}

	/**
	 * Each frame the window is up, with its bottom-right corner on screen at right, bottom: a new press (press) on the
	 * corner starts a resize, and while the button is held the corner follows the mouse. The size stays within the
	 * minimum and maxW, maxH. True while it resizes.
	 */
	boolean drag(boolean press, int right, int bottom, int maxW, int maxH) {
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		if (press) {
			resizing = mx >= right - GRIP && mx < right && my >= bottom - GRIP && my < bottom;
			startX = mx;
			startY = my;
			startW = w;
			startH = h;
		}
		if (Mouse.pressedButton != 1) {
			resizing = false;
		} else if (resizing) {
			w = startW + mx - startX;
			h = startH + my - startY;
		}
		w = Math.max(minW, Math.min(maxW, w));
		h = Math.max(minH, Math.min(maxH, h));
		return resizing;
	}
}
