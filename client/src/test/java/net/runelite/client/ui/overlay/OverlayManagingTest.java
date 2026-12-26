package net.runelite.client.ui.overlay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Cursor;
import java.awt.Point;
import java.awt.Rectangle;
import org.junit.Test;

// Alt-dragging overlays: where a dragged overlay goes, how its edges resize it, and the corners it snaps to
public class OverlayManagingTest {
	private static OverlayManager canvas(int w, int h) {
		rt4.GameShell.canvasWidth = w;
		rt4.GameShell.canvasHeight = h;
		return new OverlayManager();
	}

	@Test
	public void aMovedOverlayKeepsItsPlaceFromTheNearestSideAsTheWindowGrows() {
		OverlayManager m = canvas(1000, 800);
		Overlay o = new Overlay() {
			@Override
			public java.awt.Dimension render(java.awt.Graphics2D g) {
				return null;
			}
		};
		m.computeOverlayOrigins(o, 850, 600, 100, 50); // its middle right of 55% and below 55%
		assertEquals(OverlayOriginX.RIGHT, o.getOriginX());
		assertEquals(OverlayOriginY.BOTTOM, o.getOriginY());
		Point rel = m.computeOriginPosition(new Point(850, 600), OverlayOrigin.AUTO, o.getOriginX(), o.getOriginY());
		assertEquals(new Point(-150, -200), rel);
		canvas(1200, 900);
		Point abs = new Point();
		m.computeAbsolutePosition(OverlayOrigin.AUTO, o.getOriginX(), o.getOriginY(), rel, abs);
		assertEquals("as far from the bottom right", new Point(1050, 700), abs);
	}

	@Test
	public void aWidgetOriginMovesWithItsWidget() {
		OverlayManager m = canvas(1000, 800);
		OverlayOrigin.CHATBOX.coord.setLocation(0, 600);
		Point rel = m.computeOriginPosition(new Point(20, 560), OverlayOrigin.CHATBOX, OverlayOriginX.LEFT, OverlayOriginY.TOP);
		assertEquals(new Point(20, -40), rel);
		OverlayOrigin.CHATBOX.coord.setLocation(0, 700); // the window is taller: the chat box is lower
		Point abs = new Point();
		m.computeAbsolutePosition(OverlayOrigin.CHATBOX, OverlayOriginX.LEFT, OverlayOriginY.TOP, rel, abs);
		assertEquals(new Point(20, 660), abs);
	}

	@Test
	public void anOverlayStaysOnTheCanvas() {
		OverlayManager m = canvas(800, 600);
		Point out = new Point();
		m.clampOverlayLocation(780, -10, 100, 40, null, out);
		assertEquals(new Point(700, 0), out);
	}

	/**
	 * On the phone the strip of the page's buttons (chat, plugins, ...) runs down the left edge, over
	 * the camera housing; the party keys sat under it. An overlay on the phone stays right of it, however dragged.
	 */
	@Test
	public void onThePhoneAnOverlayStaysRightOfTheButtons() {
		boolean was = rt4.AcademyPhone.on;
		int inset = rt4.AcademyPhone.insetLeft;
		try {
			rt4.AcademyPhone.on = true;
			rt4.AcademyPhone.insetLeft = 44;
			OverlayManager m = canvas(1089, 503);
			Point out = new Point();
			m.clampOverlayLocation(3, 10, 100, 40, null, out);
			assertEquals(new Point(44, 10), out);
		} finally {
			rt4.AcademyPhone.on = was;
			rt4.AcademyPhone.insetLeft = inset;
		}
	}

	/** On the phone a finger's drag that starts on a movable overlay moves it, as Alt-drag does with a mouse. */
	@Test
	public void aFingersDragMovesTheOverlayItStartsOn() {
		boolean was = rt4.AcademyPhone.on;
		try {
			rt4.AcademyPhone.on = true;
			OverlayManager m = canvas(1089, 503);
			Overlay keys = new Overlay() {
				@Override
				public java.awt.Dimension render(java.awt.Graphics2D g) {
					return null;
				}
			};
			keys.getBounds().setBounds(60, 40, 158, 80); // as this frame drew it
			m.add(keys);
			assertTrue(m.movableAt(100, 60));
			assertFalse("the scene beside it is the camera's", m.movableAt(300, 60));

			OverlayRenderer r = new OverlayRenderer(m);
			r.lastHoveredOverlay = keys;
			rt4.AcademyPhone.movingOverlay = true; // GameView: the drag began on it
			r.mousePressed(mouse(java.awt.event.MouseEvent.MOUSE_PRESSED, 100, 60));
			r.mouseDragged(mouse(java.awt.event.MouseEvent.MOUSE_DRAGGED, 400, 260));
			Point abs = new Point();
			m.computeAbsolutePosition(keys.getOrigin(), keys.getOriginX(), keys.getOriginY(), keys.getPreferredLocation(), abs);
			assertEquals("it follows the finger", new Point(360, 240), abs);
		} finally {
			rt4.AcademyPhone.on = was;
			rt4.AcademyPhone.movingOverlay = false;
		}
	}

	private static java.awt.event.MouseEvent mouse(int id, int x, int y) {
		return new java.awt.event.MouseEvent(new java.awt.Canvas(), id, 0, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false, java.awt.event.MouseEvent.BUTTON1);
	}

	@Test
	public void edgesResizeAndTheMinimumHolds() {
		Rectangle b = new Rectangle(100, 100, 200, 100);
		assertEquals(Cursor.SE_RESIZE_CURSOR, OverlayRenderer.resizeCursor(b, new Point(298, 198)));
		assertEquals(Cursor.W_RESIZE_CURSOR, OverlayRenderer.resizeCursor(b, new Point(101, 150)));
		assertEquals(Cursor.DEFAULT_CURSOR, OverlayRenderer.resizeCursor(b, new Point(200, 150)));
		assertEquals(new Rectangle(100, 100, 250, 140), OverlayRenderer.resize(b, Cursor.SE_RESIZE_CURSOR, new Point(350, 240), 32));
		assertEquals("west edge dragged right past the minimum", new Rectangle(268, 100, 32, 100), OverlayRenderer.resize(b, Cursor.W_RESIZE_CURSOR, new Point(290, 150), 32));
	}

	@Test
	public void droppedOnASnapCornerItJoinsThatCorner() {
		OverlayManager m = canvas(800, 600);
		m.snapCorners = OverlayManager.snapCorners(800, 600);
		assertEquals(OverlayPosition.BOTTOM_RIGHT, m.snapCornerAt(new Point(790, 590)));
		assertEquals(OverlayPosition.TOP_CENTER, m.snapCornerAt(new Point(400, 20)));
		assertNull(m.snapCornerAt(new Point(400, 300)));
	}
}
