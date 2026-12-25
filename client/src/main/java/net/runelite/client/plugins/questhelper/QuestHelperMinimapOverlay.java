package net.runelite.client.plugins.questhelper;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** academy: Quest Helper's minimap arrow (QuestHelperMinimapOverlay): over the target near by, at the edge towards it far off. */
class QuestHelperMinimapOverlay extends Overlay
{
	private final Client client;
	private final QuestHelperPlugin plugin;

	@Inject
	private QuestHelperMinimapOverlay(Client client, QuestHelperPlugin plugin)
	{
		this.client = client;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!plugin.config().showMiniMapArrow() || !rt4.AcademyWorldMap.open && rt4.WorldMap.academyViewArea() != null) // the full-screen world map covers the minimap
		{
			return null;
		}
		WorldPoint at = QuestHelperPlugin.point(plugin.target());
		if (at != null && at.getPlane() == client.getPlane())
		{
			DirectionArrow.renderMinimapArrow(graphics, client, at, plugin.config().targetOverlayColor());
		}
		return null;
	}
}
