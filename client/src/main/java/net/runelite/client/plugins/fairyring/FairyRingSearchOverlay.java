package net.runelite.client.plugins.fairyring;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * academy: the travel log's search button, which RuneLite's plugin made as a widget with OSRS's GE_SEARCH sprite
 * (1113, in sprites/osrs). Here it is drawn over the log; the plugin gives it its Open/Close Search menu row.
 */
class FairyRingSearchOverlay extends Overlay
{
	private static final String GE_SEARCH = "sprites/osrs/1113.png";

	private final FairyRingPlugin plugin;
	private BufferedImage icon;
	private boolean iconRead;

	@Inject
	private FairyRingSearchOverlay(FairyRingPlugin plugin)
	{
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		Rectangle bounds = plugin.searchBounds();
		if (bounds == null)
		{
			return null;
		}
		if (!iconRead)
		{
			iconRead = true;
			try
			{
				icon = rt4.AcademyBundled.image(GE_SEARCH);
			}
			catch (Exception e)
			{
				icon = null; // no sprites beside the jar: the button is drawn as a box
			}
		}
		if (icon != null)
		{
			graphics.drawImage(icon, bounds.x + (bounds.width - icon.getWidth()) / 2, bounds.y + (bounds.height - icon.getHeight()) / 2, null);
		}
		else
		{
			graphics.setColor(Color.ORANGE);
			graphics.drawRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1);
		}
		if (plugin.isSearchOpen())
		{
			graphics.setColor(new Color(255, 255, 255, 60));
			graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
		}
		return null;
	}
}
