package net.runelite.client.ui.overlay;

import java.awt.Point;
import net.runelite.api.Client;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.events.ClientTick;
import net.runelite.client.RuneLite;
import net.runelite.client.eventbus.Subscribe;

/**
 * academy: RuneLite's "Overlay Origin" menu (OverlayManager.addOriginMenu): Shift+right-click on an overlay picks
 * what it keeps its place relative to, a corner or the centre of the screen or one of the widgets (side panel, chat
 * box, minimap), so it moves with that as the window or the widget moves.
 */
final class OverlayOriginMenu
{
	private static final String[] SCREEN = {"Top left", "Top center", "Top right", "Bottom left", "Bottom center", "Bottom right"};
	private static final OverlayOriginX[] SCREEN_X = {OverlayOriginX.LEFT, OverlayOriginX.CENTER, OverlayOriginX.RIGHT,
		OverlayOriginX.LEFT, OverlayOriginX.CENTER, OverlayOriginX.RIGHT};
	private static final OverlayOriginY[] SCREEN_Y = {OverlayOriginY.TOP, OverlayOriginY.TOP, OverlayOriginY.TOP,
		OverlayOriginY.BOTTOM, OverlayOriginY.BOTTOM, OverlayOriginY.BOTTOM};
	private static final String[] WIDGETS = {"Sidepanel", "Chatbox", "Minimap"};
	private static final OverlayOrigin[] WIDGET_ORIGINS = {OverlayOrigin.SIDEPANEL, OverlayOrigin.CHATBOX, OverlayOrigin.MINIMAP};

	private final OverlayManager overlayManager;
	private final OverlayRenderer renderer;

	OverlayOriginMenu(OverlayManager overlayManager, OverlayRenderer renderer)
	{
		this.overlayManager = overlayManager;
		this.renderer = renderer;
	}

	// after the frame's rows, while the menu is closed: Shift over a movable overlay adds the row above Cancel
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		final Client client = RuneLite.getInstance(Client.class);
		final Overlay overlay = renderer.lastHoveredOverlay;
		if (client == null || overlay == null || !client.isKeyPressed(KeyCode.KC_SHIFT))
		{
			return;
		}
		// RuneLite's OverlayRenderer: the overlay's own rows (its addMenuEntry)
		for (OverlayMenuEntry entry : overlay.getMenuEntries())
		{
			client.createMenuEntry(1)
				.setType(entry.getMenuAction())
				.setOption(entry.getOption())
				.setTarget("<col=ff9040>" + entry.getTarget())
				.onClick(e ->
				{
					if (entry.callback != null)
					{
						entry.callback.accept(e);
					}
				});
		}
		if (!overlay.isMovable())
		{
			return;
		}
		Menu sub = client.createMenuEntry(1)
			.setType(MenuAction.RUNELITE_OVERLAY)
			.setOption("Overlay Origin")
			.createSubMenu();
		for (int i = 0; i < SCREEN.length; i++)
		{
			final OverlayOriginX ox = SCREEN_X[i];
			final OverlayOriginY oy = SCREEN_Y[i];
			sub.createMenuEntry(-1)
				.setType(MenuAction.RUNELITE_OVERLAY)
				.setOption(SCREEN[i])
				.onClick(e ->
				{
					set(overlay, OverlayOrigin.MANUAL, ox, oy);
					rt4.AcademyRuneLite.gameMessage("This overlay will now be automatically repositioned relative to the "
						+ oy.name().toLowerCase() + " " + ox.name().toLowerCase() + " of the screen when the client is resized.");
				});
		}
		for (int i = 0; i < WIDGETS.length; i++)
		{
			final OverlayOrigin origin = WIDGET_ORIGINS[i];
			sub.createMenuEntry(-1)
				.setType(MenuAction.RUNELITE_OVERLAY)
				.setOption(WIDGETS[i])
				.onClick(e ->
				{
					set(overlay, origin, OverlayOriginX.LEFT, OverlayOriginY.TOP);
					rt4.AcademyRuneLite.gameMessage("This overlay will now be automatically repositioned relative to the "
						+ origin.name().toLowerCase() + ".");
				});
		}
	}

	/** The overlay stays where it is, now as an offset from the new origin. */
	private void set(Overlay overlay, OverlayOrigin origin, OverlayOriginX ox, OverlayOriginY oy)
	{
		Point p = overlayManager.computeOriginPosition(overlay.getBounds().getLocation(), origin, ox, oy);
		overlay.setPreferredLocation(p);
		overlay.setPreferredPosition(null);
		overlay.setOrigin(origin);
		overlay.setOriginX(ox);
		overlay.setOriginY(oy);
		overlayManager.saveOverlay(overlay);
	}
}
