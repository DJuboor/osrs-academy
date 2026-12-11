package net.runelite.client.ui.overlay;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import javax.swing.SwingUtilities;
import net.runelite.client.config.Keybind;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.util.HotkeyListener;

/**
 * academy: the managing half of RuneLite's OverlayRenderer: hold Alt to see the movable overlays' bounds, drag one
 * to move it (dropped on a snap corner it joins that corner's stack), drag its edge to resize a resizable one, and
 * right-click it to reset it. A moved overlay keeps its place relative to an origin (a side or the centre of the
 * screen, picked from where it is dropped, or a widget chosen in its Shift+right-click "Overlay Origin" menu), so it
 * follows that origin as the window or the widget moves. On the phone, with no Alt, a finger's drag that begins on a
 * movable overlay moves it (rt4.AcademyPhone.movingOverlay). The drawing half is OverlayManager.render.
 */
public class OverlayRenderer extends MouseAdapter
{
	static final int OVERLAY_RESIZE_TOLERANCE = 5;
	static final Color MOVING_OVERLAY_COLOR = new Color(255, 255, 0, 100);
	static final Color MOVING_OVERLAY_ACTIVE_COLOR = new Color(255, 255, 0, 200);
	static final Color MOVING_OVERLAY_RESIZING_COLOR = new Color(255, 0, 255, 200);
	// RuneLite's snap corners (before it made them movable): 80 px boxes, lit under the mouse while dragging
	static final Dimension SNAP_CORNER_SIZE = new Dimension(80, 80);
	static final Color SNAP_CORNER_COLOR = new Color(0, 255, 255, 50);
	static final Color SNAP_CORNER_ACTIVE_COLOR = new Color(0, 255, 0, 100);

	private final OverlayManager overlayManager;
	private final Point overlayOffset = new Point();
	final Point mousePosition = new Point(-1, -1);
	volatile boolean inOverlayManagingMode;
	volatile boolean inOverlayResizingMode;
	volatile boolean inOverlayDraggingMode;
	volatile Overlay currentManagedOverlay;
	private Rectangle currentManagedBounds;
	private boolean startedMovingOverlay;
	private int cursor = Cursor.DEFAULT_CURSOR;
	Overlay curHoveredOverlay; // this frame's, built while drawing
	volatile Overlay lastHoveredOverlay; // last frame's, for the mouse thread

	OverlayRenderer(OverlayManager overlayManager)
	{
		this.overlayManager = overlayManager;
	}

	/** Alt, as RuneLite's default drag hotkey. */
	HotkeyListener hotkey()
	{
		return new HotkeyListener(() -> Keybind.ALT)
		{
			@Override
			public void hotkeyPressed()
			{
				inOverlayManagingMode = true;
			}

			@Override
			public void hotkeyReleased()
			{
				if (inOverlayManagingMode)
				{
					inOverlayManagingMode = false;
					resetOverlayManagementMode();
				}
			}
		};
	}

	/** Alt held, or on the phone a finger's drag that began on an overlay (rt4.AcademyPhone.movingOverlay). */
	private boolean managing()
	{
		return inOverlayManagingMode || rt4.AcademyPhone.movingOverlay;
	}

	/** Once a frame's overlays are drawn: the hovered one for the mouse thread and the menu. */
	void frameDone()
	{
		lastHoveredOverlay = curHoveredOverlay;
		curHoveredOverlay = null;
	}

	/** The overlay's bounds while managing, in RuneLite's colours; and the hovered overlay (the smallest under the mouse). */
	void drawn(Graphics2D g, Overlay overlay, Rectangle bounds, boolean menuOpen)
	{
		if (bounds.isEmpty())
		{
			return;
		}
		if (managing() && overlay.isMovable())
		{
			Color color = MOVING_OVERLAY_COLOR;
			if (inOverlayResizingMode && currentManagedOverlay == overlay)
			{
				color = MOVING_OVERLAY_RESIZING_COLOR;
			}
			else if (inOverlayDraggingMode && currentManagedOverlay == overlay)
			{
				color = MOVING_OVERLAY_ACTIVE_COLOR;
			}
			g.setColor(color);
			g.draw(bounds);
		}
		if (!menuOpen && bounds.contains(mousePosition)
			&& (curHoveredOverlay == null || bounds.width * bounds.height <= curHoveredOverlay.getBounds().width * curHoveredOverlay.getBounds().height))
		{
			curHoveredOverlay = overlay;
			overlay.onMouseOver();
		}
	}

	/** While an overlay is dragged: the snap corners, the one under the mouse lit. */
	void drawSnapCorners(Graphics2D g, Rectangle[] corners)
	{
		if (!inOverlayDraggingMode || currentManagedOverlay == null || !currentManagedOverlay.isSnappable())
		{
			return;
		}
		for (Rectangle corner : corners)
		{
			g.setColor(corner.contains(mousePosition) ? SNAP_CORNER_ACTIVE_COLOR : SNAP_CORNER_COLOR);
			g.fill(corner);
		}
	}

	@Override
	public MouseEvent mousePressed(MouseEvent mouseEvent)
	{
		final Point mousePoint = mouseEvent.getPoint();
		mousePosition.setLocation(mousePoint);

		if (!managing())
		{
			return mouseEvent;
		}

		// See if we've clicked on an overlay
		currentManagedOverlay = lastHoveredOverlay;
		if (currentManagedOverlay == null || !currentManagedOverlay.isMovable())
		{
			return mouseEvent;
		}

		if (SwingUtilities.isRightMouseButton(mouseEvent))
		{
			if (currentManagedOverlay.isResettable())
			{
				overlayManager.resetOverlay(currentManagedOverlay);
			}
		}
		else if (SwingUtilities.isLeftMouseButton(mouseEvent))
		{
			final Point offset = new Point(mousePoint.x, mousePoint.y);
			offset.translate(-currentManagedOverlay.getBounds().x, -currentManagedOverlay.getBounds().y);
			overlayOffset.setLocation(offset);

			inOverlayResizingMode = currentManagedOverlay.isResizable() && cursor != Cursor.DEFAULT_CURSOR;
			inOverlayDraggingMode = !inOverlayResizingMode;
			startedMovingOverlay = true;
			currentManagedBounds = new Rectangle(currentManagedOverlay.getBounds());
		}
		else
		{
			return mouseEvent;
		}

		mouseEvent.consume();
		return mouseEvent;
	}

	@Override
	public MouseEvent mouseMoved(MouseEvent mouseEvent)
	{
		final Point mousePoint = mouseEvent.getPoint();
		mousePosition.setLocation(mousePoint);

		if (!inOverlayManagingMode)
		{
			return mouseEvent;
		}

		if (!inOverlayResizingMode && !inOverlayDraggingMode)
		{
			currentManagedOverlay = lastHoveredOverlay;
		}

		if (currentManagedOverlay == null || !currentManagedOverlay.isResizable())
		{
			setCursor(Cursor.DEFAULT_CURSOR);
			return mouseEvent;
		}

		setCursor(resizeCursor(currentManagedOverlay.getBounds(), mousePoint));
		return mouseEvent;
	}

	/** The resize cursor for a point on the bounds' edge band (OVERLAY_RESIZE_TOLERANCE wide), else the default. */
	static int resizeCursor(Rectangle bounds, Point p)
	{
		final Rectangle toleranceRect = new Rectangle(bounds);
		toleranceRect.grow(-OVERLAY_RESIZE_TOLERANCE, -OVERLAY_RESIZE_TOLERANCE);
		switch (toleranceRect.outcode(p))
		{
			case Rectangle.OUT_TOP:
				return Cursor.N_RESIZE_CURSOR;
			case Rectangle.OUT_TOP | Rectangle.OUT_LEFT:
				return Cursor.NW_RESIZE_CURSOR;
			case Rectangle.OUT_LEFT:
				return Cursor.W_RESIZE_CURSOR;
			case Rectangle.OUT_LEFT | Rectangle.OUT_BOTTOM:
				return Cursor.SW_RESIZE_CURSOR;
			case Rectangle.OUT_BOTTOM:
				return Cursor.S_RESIZE_CURSOR;
			case Rectangle.OUT_BOTTOM | Rectangle.OUT_RIGHT:
				return Cursor.SE_RESIZE_CURSOR;
			case Rectangle.OUT_RIGHT:
				return Cursor.E_RESIZE_CURSOR;
			case Rectangle.OUT_RIGHT | Rectangle.OUT_TOP:
				return Cursor.NE_RESIZE_CURSOR;
			default:
				return Cursor.DEFAULT_CURSOR;
		}
	}

	@Override
	public MouseEvent mouseDragged(MouseEvent mouseEvent)
	{
		final Point p = mouseEvent.getPoint();
		mousePosition.setLocation(p);

		if (!managing() || currentManagedOverlay == null)
		{
			return mouseEvent;
		}

		final Rectangle canvasRect = new Rectangle(overlayManager.canvasSize());
		if (!canvasRect.contains(p))
		{
			return mouseEvent;
		}

		if (inOverlayResizingMode)
		{
			final Rectangle resized = resize(currentManagedBounds, cursor, p, currentManagedOverlay.getMinimumSize());
			final int originalX = currentManagedBounds.x, originalY = currentManagedBounds.y;
			currentManagedBounds.setBounds(resized);
			currentManagedOverlay.setPreferredSize(new Dimension(resized.width, resized.height));
			Point l = currentManagedOverlay.getPreferredLocation();
			if (l != null)
			{
				l.translate(resized.x - originalX, resized.y - originalY);
			}
		}
		else if (inOverlayDraggingMode)
		{
			Point overlayPosition = new Point(p);
			overlayPosition.translate(-overlayOffset.x, -overlayOffset.y); // adjust by mouse offset to get overlay position

			final Rectangle overlayBounds = currentManagedOverlay.getBounds();
			overlayManager.clampOverlayLocation(overlayPosition.x, overlayPosition.y, overlayBounds.width, overlayBounds.height, currentManagedOverlay.getParentBounds(), overlayPosition);

			if (currentManagedOverlay.getOrigin() == OverlayOrigin.AUTO)
			{
				overlayManager.computeOverlayOrigins(currentManagedOverlay, overlayPosition.x, overlayPosition.y, overlayBounds.width, overlayBounds.height);
			}
			overlayPosition = overlayManager.computeOriginPosition(overlayPosition, currentManagedOverlay.getOrigin(), currentManagedOverlay.getOriginX(), currentManagedOverlay.getOriginY());

			currentManagedOverlay.setPreferredPosition(null);
			currentManagedOverlay.setPreferredLocation(overlayPosition);
			currentManagedOverlay.onDrag();
		}
		else
		{
			return mouseEvent;
		}

		startedMovingOverlay = false;
		return mouseEvent;
	}

	/** RuneLite's resize: the edge or corner the cursor names follows the mouse, never under the minimum size. */
	static Rectangle resize(Rectangle from, int cursorType, Point p, int minOverlaySize)
	{
		final int left = p.x - from.x; // Distance (in pixels) from the left edge of the bounds
		final int top = p.y - from.y;  // Distance (in pixels) from the top edge of the bounds
		final int originalX = from.x;
		final int originalY = from.y;
		int x = originalX;
		int y = originalY;
		int width = from.width;
		int height = from.height;

		switch (cursorType)
		{
			case Cursor.N_RESIZE_CURSOR:
				y += top;
				height -= top;
				break;
			case Cursor.NW_RESIZE_CURSOR:
				x += left;
				y += top;
				width -= left;
				height -= top;
				break;
			case Cursor.W_RESIZE_CURSOR:
				x += left;
				width -= left;
				break;
			case Cursor.SW_RESIZE_CURSOR:
				x += left;
				width -= left;
				height = top;
				break;
			case Cursor.S_RESIZE_CURSOR:
				height = top;
				break;
			case Cursor.SE_RESIZE_CURSOR:
				width = left;
				height = top;
				break;
			case Cursor.E_RESIZE_CURSOR:
				width = left;
				break;
			case Cursor.NE_RESIZE_CURSOR:
				y += top;
				width = left;
				height -= top;
				break;
			default:
				// center
		}

		final int widthOverflow = Math.max(0, minOverlaySize - width);
		final int heightOverflow = Math.max(0, minOverlaySize - height);
		if (widthOverflow > 0)
		{
			width = minOverlaySize;
			if (x > originalX)
			{
				x -= widthOverflow;
			}
		}
		if (heightOverflow > 0)
		{
			height = minOverlaySize;
			if (y > originalY)
			{
				y -= heightOverflow;
			}
		}
		return new Rectangle(x, y, width, height);
	}

	@Override
	public MouseEvent mouseReleased(MouseEvent mouseEvent)
	{
		final Point mousePoint = mouseEvent.getPoint();
		mousePosition.setLocation(mousePoint);

		final Overlay overlay = currentManagedOverlay;
		if (!managing() || overlay == null || (!inOverlayDraggingMode && !inOverlayResizingMode))
		{
			return mouseEvent;
		}

		// Check if the overlay is over a snapcorner and snap it if so
		if (overlay.isSnappable() && inOverlayDraggingMode)
		{
			final OverlayPosition position = overlayManager.snapCornerAt(mousePoint);
			if (position != null)
			{
				overlay.setPreferredPosition(position == overlay.getPosition() ? null : position);
				overlay.setPreferredLocation(null); // from dragging
				overlay.setOrigin(OverlayOrigin.AUTO);
				overlay.setOriginX(OverlayOriginX.LEFT);
				overlay.setOriginY(OverlayOriginY.TOP);
				overlay.revalidate();
			}
		}

		overlayManager.saveOverlay(overlay);
		resetOverlayManagementMode();
		mouseEvent.consume();
		return mouseEvent;
	}

	private void resetOverlayManagementMode()
	{
		inOverlayResizingMode = false;
		inOverlayDraggingMode = false;
		currentManagedOverlay = null;
		currentManagedBounds = null;
		setCursor(Cursor.DEFAULT_CURSOR);
	}

	// the canvas's own cursor (the game's, which may be a custom one) while a resize cursor shows
	private Cursor gameCursor;

	private void setCursor(int type)
	{
		if (cursor == type)
		{
			return;
		}
		java.awt.Canvas canvas = rt4.GameShell.canvas;
		if (canvas != null)
		{
			if (cursor == Cursor.DEFAULT_CURSOR)
			{
				gameCursor = canvas.getCursor();
			}
			canvas.setCursor(type == Cursor.DEFAULT_CURSOR ? gameCursor : Cursor.getPredefinedCursor(type));
		}
		cursor = type;
	}
}
