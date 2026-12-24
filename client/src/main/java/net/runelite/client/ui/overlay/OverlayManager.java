package net.runelite.client.ui.overlay;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.Comparator;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;
import net.runelite.client.config.ConfigManager;

/**
 * academy: RuneLite's OverlayManager and the drawing part of its OverlayRenderer: overlays by layer, higher priority
 * drawn last (on top). DYNAMIC overlays draw where they say; positioned ones (corners) are stacked in the canvas's
 * corners as RuneLite stacks them, unless moved: Alt-drag (OverlayRenderer) gives one a place of its own relative to
 * its origin, or another corner, and a size; RuneLite's config keys keep them.
 */
@Slf4j
public class OverlayManager
{
	private static final int PADDING = 2, BORDER = 5, MOUSEOVER_TEXT = 16;
	private static final String RUNELITE_GROUP = "runelite";
	private static final String PREFERRED_LOCATION = "_preferredLocation", PREFERRED_POSITION = "_preferredPosition",
		PREFERRED_SIZE = "_preferredSize", ORIGIN = "_origin", ORIGIN_X = "_originX", ORIGIN_Y = "_originY";
	// the corners an overlay snaps to, in RuneLite's order (ABOVE_CHATBOX_RIGHT and CANVAS_TOP_RIGHT stack with TOP_RIGHT here)
	private static final OverlayPosition[] SNAP_POSITIONS = {OverlayPosition.TOP_LEFT, OverlayPosition.TOP_CENTER,
		OverlayPosition.TOP_RIGHT, OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_RIGHT};
	private final CopyOnWriteArrayList<Overlay> overlays = new CopyOnWriteArrayList<>();
	private final OverlayRenderer renderer = new OverlayRenderer(this);
	private boolean listening;
	volatile Rectangle[] snapCorners = new Rectangle[0];

	public boolean add(Overlay overlay)
	{
		if (overlays.contains(overlay))
		{
			return false;
		}
		loadOverlay(overlay);
		if (!overlays.addIfAbsent(overlay))
		{
			return false;
		}
		overlays.sort(Comparator.comparingDouble(Overlay::getPriority));
		return true;
	}

	public boolean remove(Overlay overlay)
	{
		return overlays.remove(overlay);
	}

	public boolean removeIf(Predicate<Overlay> filter)
	{
		return overlays.removeIf(filter);
	}

	public boolean anyMatch(Predicate<Overlay> filter)
	{
		return overlays.stream().anyMatch(filter);
	}

	public boolean has(OverlayLayer layer)
	{
		return layer == OverlayLayer.ABOVE_WIDGETS && renderer.inOverlayDraggingMode || overlays.stream().anyMatch(o -> layer(o) == layer);
	}

	/** RuneLite's rebuildOverlayLayers rule: a moved UNDER_WIDGETS overlay draws over the interfaces. */
	private static OverlayLayer layer(Overlay overlay)
	{
		OverlayLayer layer = overlay.getLayer();
		if (layer == OverlayLayer.UNDER_WIDGETS && overlay.getPreferredLocation() != null && overlay.getPreferredPosition() == null)
		{
			return OverlayLayer.ABOVE_WIDGETS;
		}
		return layer;
	}

	/** Draws one layer's overlays into the frame. */
	public void render(Graphics2D g, OverlayLayer layer)
	{
		listen();
		if (layer == OverlayLayer.ABOVE_SCENE) // a frame's first layer (always drawn): last frame's hovered overlay is the one
		{
			renderer.frameDone();
			refreshOrigins();
		}
		Rectangle clip = g.getClipBounds();
		int canvasW = rt4.GameShell.canvasWidth, canvasH = rt4.GameShell.canvasHeight;
		// the top left starts under the game's mouse-over text ("Walk here"), as RuneLite's does
		int topLeft = BORDER + MOUSEOVER_TEXT, topCenter = BORDER, topRight = BORDER, bottomRight = canvasH - BORDER;
		int bottomLeft = chatTop(canvasH) - BORDER; // over the chat box, as RuneLite's does
		// academy: the corners' edges. The desktop's are the canvas's; the phone's keep clear of what its layout puts
		// in the corners (AcademyPhone: the camera housing and the chat at the top left, the minimap and the side tabs right)
		int leftTop = BORDER, leftBottom = BORDER, rightTop = canvasW - BORDER, rightBottom = canvasW - BORDER;
		int centerLeft = leftTop; // the top centre is the middle of this and rightTop
		if (rt4.AcademyPhone.on)
		{
			// the top left is the chat's: its overlays stack under it, at the screen's left (no mouse-over text on a
			// phone); the top centre and right start under the XP counter, between the chat and the orbs
			topLeft = BORDER + rt4.AcademyPhone.overlayUnderChat();
			topCenter = topRight = BORDER + rt4.AcademyPhone.XP_COUNTER_H;
			leftTop = rt4.AcademyPhone.insetLeft + BORDER;
			centerLeft = rt4.AcademyPhone.overlayTopLeft() + BORDER;
			leftBottom = rt4.AcademyPhone.insetLeft + BORDER;
			rightTop = rt4.AcademyPhone.overlayTopRight(canvasW) - BORDER;
			rightBottom = rt4.AcademyPhone.overlayBottomRight(canvasW) - BORDER;
		}
		final boolean menuOpen = rt4.Cs1ScriptRunner.isMenuOpen;
		final Point location = new Point();
		for (Overlay overlay : overlays)
		{
			if (layer(overlay) != layer)
			{
				continue;
			}
			OverlayPosition position = overlay.getPreferredPosition() != null ? overlay.getPreferredPosition() : overlay.getPosition();
			Graphics2D og = (Graphics2D) g.create();
			try
			{
				OverlayUtil.setGraphicProperties(og);
				final Rectangle bounds = overlay.getBounds();
				if (overlay.getPreferredSize() != null)
				{
					bounds.setSize(overlay.getPreferredSize());
				}
				if (overlay.getPreferredLocation() != null)
				{
					computeAbsolutePosition(overlay.getOrigin(), overlay.getOriginX(), overlay.getOriginY(), overlay.getPreferredLocation(), location);
					clampOverlayLocation(location.x, location.y, bounds.width, bounds.height, overlay.getParentBounds(), location);
				}
				else if (position == OverlayPosition.DYNAMIC || position == OverlayPosition.TOOLTIP || position == OverlayPosition.DETACHED)
				{
					Dimension d = overlay.render(og);
					bounds.setSize(d == null ? new Dimension() : d);
					continue;
				}
				else
				{
					// corners: measure, then place (RuneLite's snap corners, stacked)
					Dimension size = bounds.getSize();
					switch (position)
					{
						case TOP_RIGHT:
						case ABOVE_CHATBOX_RIGHT:
						case CANVAS_TOP_RIGHT:
							location.setLocation(rightTop - size.width, topRight);
							topRight += size.height + PADDING;
							break;
						case TOP_CENTER:
							location.setLocation((centerLeft - BORDER + rightTop + BORDER - size.width) / 2, topCenter);
							topCenter += size.height + PADDING;
							break;
						case BOTTOM_LEFT:
							location.setLocation(leftBottom, bottomLeft - size.height);
							bottomLeft -= size.height + PADDING;
							break;
						case BOTTOM_RIGHT:
							location.setLocation(rightBottom - size.width, bottomRight - size.height);
							bottomRight -= size.height + PADDING;
							break;
						default:
							location.setLocation(leftTop, topLeft);
							topLeft += size.height + PADDING;
					}
				}
				og.translate(location.x, location.y);
				Dimension d = overlay.render(og);
				bounds.setBounds(location.x, location.y, d == null ? 0 : d.width, d == null ? 0 : d.height);
				Graphics2D bg = (Graphics2D) g.create();
				renderer.drawn(bg, overlay, bounds, menuOpen);
				bg.dispose();
			}
			catch (RuntimeException e)
			{
				log.warn("overlay {} failed", overlay.getName(), e);
			}
			finally
			{
				og.dispose();
			}
		}
		if (layer == OverlayLayer.ABOVE_WIDGETS)
		{
			snapCorners = snapCorners(canvasW, canvasH);
			Graphics2D sg = (Graphics2D) g.create();
			sg.setClip(null);
			renderer.drawSnapCorners(sg, snapCorners);
			sg.dispose();
		}
		if (clip != null)
		{
			g.setClip(clip);
		}
	}

	// the chat box's bounds as of this frame (the CHATBOX_ origins read it)
	private volatile Rectangle chat = new Rectangle();

	/** The chat box's top, or the canvas's bottom where none is at its foot (the phone's is at the top). */
	private int chatTop(int canvasH)
	{
		return rt4.AcademyPhone.on || chat.isEmpty() ? canvasH : Math.min(canvasH, chat.y);
	}

	/**
	 * The widget origins' places, read once a frame on the game thread (the interfaces are the game's): the mouse thread
	 * works from these.
	 */
	private void refreshOrigins()
	{
		for (OverlayOrigin origin : OverlayOrigin.values())
		{
			Rectangle b = origin.bounds();
			if (b != null)
			{
				origin.coord.setLocation(b.x, b.y);
				if (origin == OverlayOrigin.CHATBOX)
				{
					chat = b;
				}
			}
		}
	}

	/** Alt and the mouse go to the managing half once the plugins' input is up; its mouse listener goes first. */
	private void listen()
	{
		if (listening)
		{
			return;
		}
		listening = true;
		RuneLite.keyManager().registerKeyListener(renderer.hotkey());
		RuneLite.mouseManager().registerMouseListener(0, renderer);
		RuneLite.eventBus().register(new OverlayOriginMenu(this, renderer));
		rt4.AcademyPhone.overlayAt = this::movableAt;
	}

	/** Whether a movable overlay was drawn at x, y (the phone's view: a finger's drag there moves it). */
	boolean movableAt(int x, int y)
	{
		for (Overlay overlay : overlays)
		{
			if (overlay.isMovable() && overlay.getBounds().contains(x, y))
			{
				return true;
			}
		}
		return false;
	}

	/** RuneLite's snap corners: an 80 px box where each corner's stack starts. */
	static Rectangle[] snapCorners(int canvasW, int canvasH)
	{
		Dimension s = OverlayRenderer.SNAP_CORNER_SIZE;
		return new Rectangle[]{
			new Rectangle(new Point(BORDER, BORDER + MOUSEOVER_TEXT), s),
			new Rectangle(new Point((canvasW - s.width) / 2, BORDER), s),
			new Rectangle(new Point(canvasW - BORDER - s.width, BORDER), s),
			new Rectangle(new Point(BORDER, canvasH - BORDER - s.height), s),
			new Rectangle(new Point(canvasW - BORDER - s.width, canvasH - BORDER - s.height), s),
		};
	}

	/** The corner whose snap box holds the point, or null. */
	OverlayPosition snapCornerAt(Point p)
	{
		Rectangle[] corners = snapCorners;
		for (int i = 0; i < corners.length; i++)
		{
			if (corners[i].contains(p))
			{
				return SNAP_POSITIONS[i];
			}
		}
		return null;
	}

	Dimension canvasSize()
	{
		return new Dimension(rt4.GameShell.canvasWidth, rt4.GameShell.canvasHeight);
	}

	/** Keeps an overlay on the canvas (or in its parent's bounds). */
	void clampOverlayLocation(int overlayX, int overlayY, int overlayWidth, int overlayHeight, Rectangle parentBounds, Point out)
	{
		int px, py, pw, ph;
		if (parentBounds == null || parentBounds.isEmpty())
		{
			Dimension dim = canvasSize();
			// academy: on the phone, right of the strip of the app's buttons over the camera housing
			px = rt4.AcademyPhone.on ? rt4.AcademyPhone.insetLeft : 0;
			py = 0;
			pw = dim.width - px;
			ph = dim.height;
		}
		else
		{
			px = parentBounds.x;
			py = parentBounds.y;
			pw = parentBounds.width;
			ph = parentBounds.height;
		}
		out.setLocation(Math.max(px, Math.min(overlayX, Math.max(px, px + pw - overlayWidth))),
			Math.max(py, Math.min(overlayY, Math.max(py, py + ph - overlayHeight))));
	}

	/** RuneLite's rough heuristic: the origin is the side (or the centre) of the screen the overlay's middle is nearest. */
	void computeOverlayOrigins(Overlay overlay, int x, int y, int w, int h)
	{
		Dimension canvas = canvasSize();
		OverlayOriginX originX = OverlayOriginX.LEFT;
		if (x + w / 2 > canvas.width * .55f)
		{
			originX = OverlayOriginX.RIGHT;
		}
		else if (x + w / 2 >= canvas.width * .45f)
		{
			originX = OverlayOriginX.CENTER;
		}
		OverlayOriginY originY = OverlayOriginY.TOP;
		if (y + h / 2 > canvas.height * .55f)
		{
			originY = OverlayOriginY.BOTTOM;
		}
		else if (y + h / 2 > canvas.height * .45f)
		{
			originY = OverlayOriginY.CENTER;
		}
		overlay.setOriginX(originX);
		overlay.setOriginY(originY);
	}

	/** Where an overlay at op from its origin is on the canvas; a widget origin hidden keeps its last place. */
	void computeAbsolutePosition(OverlayOrigin origin, OverlayOriginX originX, OverlayOriginY originY, Point op, Point out)
	{
		if (origin != OverlayOrigin.AUTO && origin != OverlayOrigin.MANUAL)
		{
			out.setLocation(origin.coord.x + op.x, origin.coord.y + op.y);
			return;
		}
		Dimension d = canvasSize();
		Rectangle chat = this.chat;
		int ax;
		switch (originX)
		{
			case RIGHT:
			case HUD_CONTAINER_RIGHT:
				ax = d.width + op.x;
				break;
			case CENTER:
			case HUD_CONTAINER_CENTER:
				ax = d.width / 2 + op.x;
				break;
			case CHATBOX_LEFT:
				ax = chat.x + op.x;
				break;
			case CHATBOX_RIGHT:
				ax = chat.x + chat.width + op.x;
				break;
			default:
				ax = op.x;
		}
		int ay;
		switch (originY)
		{
			case BOTTOM:
			case HUD_CONTAINER_BOTTOM:
				ay = d.height + op.y;
				break;
			case CENTER:
				ay = d.height / 2 + op.y;
				break;
			case CHATBOX_TOP:
				ay = chat.y + op.y;
				break;
			default:
				ay = op.y;
		}
		out.setLocation(ax, ay);
	}

	/** The inverse: a canvas position as its offset from the origin. */
	Point computeOriginPosition(Point abs, OverlayOrigin origin, OverlayOriginX originX, OverlayOriginY originY)
	{
		if (origin != OverlayOrigin.AUTO && origin != OverlayOrigin.MANUAL)
		{
			return new Point(abs.x - origin.coord.x, abs.y - origin.coord.y);
		}
		Point zero = new Point();
		computeAbsolutePosition(origin, originX, originY, new Point(), zero);
		return new Point(abs.x - zero.x, abs.y - zero.y);
	}

	/** Saves the overlay's place, corner and size (RuneLite's keys). */
	public void saveOverlay(Overlay overlay)
	{
		ConfigManager config = RuneLite.configManager();
		String name = overlay.getName();
		if (overlay.getPreferredLocation() != null)
		{
			config.setConfiguration(RUNELITE_GROUP, name + PREFERRED_LOCATION, overlay.getPreferredLocation());
			config.setConfiguration(RUNELITE_GROUP, name + ORIGIN, overlay.getOrigin());
			config.setConfiguration(RUNELITE_GROUP, name + ORIGIN_X, overlay.getOriginX());
			config.setConfiguration(RUNELITE_GROUP, name + ORIGIN_Y, overlay.getOriginY());
		}
		else
		{
			config.unsetConfiguration(RUNELITE_GROUP, name + PREFERRED_LOCATION);
			config.unsetConfiguration(RUNELITE_GROUP, name + ORIGIN);
			config.unsetConfiguration(RUNELITE_GROUP, name + ORIGIN_X);
			config.unsetConfiguration(RUNELITE_GROUP, name + ORIGIN_Y);
		}
		if (overlay.getPreferredSize() != null)
		{
			config.setConfiguration(RUNELITE_GROUP, name + PREFERRED_SIZE, overlay.getPreferredSize());
		}
		else
		{
			config.unsetConfiguration(RUNELITE_GROUP, name + PREFERRED_SIZE);
		}
		if (overlay.getPreferredPosition() != null)
		{
			config.setConfiguration(RUNELITE_GROUP, name + PREFERRED_POSITION, overlay.getPreferredPosition());
		}
		else
		{
			config.unsetConfiguration(RUNELITE_GROUP, name + PREFERRED_POSITION);
		}
	}

	/** Back where its plugin put it, as it was before any moving. */
	public void resetOverlay(Overlay overlay)
	{
		overlay.reset();
		saveOverlay(overlay);
		overlays.forEach(Overlay::revalidate);
	}

	private void loadOverlay(Overlay overlay)
	{
		ConfigManager config = RuneLite.configManager();
		if (config == null)
		{
			return;
		}
		String name = overlay.getName();
		Point location = config.getConfiguration(RUNELITE_GROUP, name + PREFERRED_LOCATION, Point.class);
		if (overlay.isMovable() && location != null)
		{
			OverlayOrigin origin = config.getConfiguration(RUNELITE_GROUP, name + ORIGIN, OverlayOrigin.class);
			OverlayOriginX originX = config.getConfiguration(RUNELITE_GROUP, name + ORIGIN_X, OverlayOriginX.class);
			OverlayOriginY originY = config.getConfiguration(RUNELITE_GROUP, name + ORIGIN_Y, OverlayOriginY.class);
			if (origin != null && originX != null && originY != null)
			{
				overlay.setOrigin(origin);
				overlay.setOriginX(originX);
				overlay.setOriginY(originY);
			}
			overlay.setPreferredLocation(location);
		}
		overlay.setPreferredSize(config.getConfiguration(RUNELITE_GROUP, name + PREFERRED_SIZE, Dimension.class));
		if (overlay.isSnappable())
		{
			overlay.setPreferredPosition(config.getConfiguration(RUNELITE_GROUP, name + PREFERRED_POSITION, OverlayPosition.class));
		}
	}
}
