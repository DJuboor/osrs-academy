package net.runelite.client.plugins.questhelper;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;

/**
 * academy: Quest Helper's scene highlight. An NPC target (NpcStep) is the NPC of that name nearest the step's tile,
 * wherever it walks: its model outlined (highlightStyleNpcs, OUTLINE by default), the quest icon at half its height and
 * the arrow over its head. An object, item or tile target (ObjectStep / ItemStep / TileStep) has its tile in the
 * target colour and the arrow above it. A step that crosses a grid of stones also outlines the player's own safe tiles.
 */
class QuestHelperWorldOverlay extends Overlay
{
	private static final int NPC_SEARCH = 12; // tiles from the guide's tile an NPC of that name may wander
	private static final int ARROW_HEIGHT = 220; // above the ground, in local units, as an NPC's head
	private static final int ARROW_SHIFT_Y = 15; // QuestStep's: the arrow's tip this far above the NPC's model

	private final Client client;
	private final QuestHelperPlugin plugin;
	private final ModelOutlineRenderer modelOutlineRenderer;
	private final BufferedImage questIcon = ImageUtil.loadImageResource(getClass(), "quest_tab_icon.png"); // OSRS's quest tab icon, as getQuestImage

	@Inject
	private QuestHelperWorldOverlay(Client client, QuestHelperPlugin plugin, ModelOutlineRenderer modelOutlineRenderer)
	{
		this.client = client;
		this.plugin = plugin;
		this.modelOutlineRenderer = modelOutlineRenderer;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		QuestHelperConfig config = plugin.config();
		Color color = config.targetOverlayColor();
		for (WorldPoint tile : plugin.safeTiles())
		{
			LocalPoint local = tile.getPlane() == client.getPlane() ? LocalPoint.fromWorld(client, tile) : null;
			Polygon poly = local == null ? null : Perspective.getCanvasTilePoly(client, local);
			if (poly != null)
			{
				OverlayUtil.renderPolygon(graphics, poly, color, ColorUtil.colorWithAlpha(color, 20), new BasicStroke(2));
			}
		}
		Map<String, Object> target = plugin.target();
		WorldPoint at = QuestHelperPlugin.point(target);
		if (at == null || at.getPlane() != client.getPlane())
		{
			return null;
		}
		NPC npc = "npc".equals(target.get("kind")) ? npc(String.valueOf(target.get("name")), at) : null;
		if (npc != null)
		{
			renderNpc(graphics, npc, config, color);
			return null;
		}
		LocalPoint where = LocalPoint.fromWorld(client, at);
		if (where == null)
		{
			return null;
		}
		Polygon poly = Perspective.getCanvasTileAreaPoly(client, where, 1);
		if (poly != null)
		{
			OverlayUtil.renderPolygon(graphics, poly, color, ColorUtil.colorWithAlpha(color, 20), new BasicStroke(2));
		}
		if (config.showWorldArrow())
		{
			Point head = Perspective.localToCanvas(client, where, client.getPlane(), ARROW_HEIGHT);
			if (head != null)
			{
				DirectionArrow.drawWorldArrow(graphics, color, head.getX(), head.getY());
			}
		}
		return null;
	}

	/** NpcStep.makeWorldOverlayHint and renderArrow: the highlight, the quest icon, the arrow over the model. */
	private void renderNpc(Graphics2D graphics, NPC npc, QuestHelperConfig config, Color color)
	{
		LocalPoint where = npc.getLocalLocation();
		switch (config.highlightStyleNpcs())
		{
			case OUTLINE:
				if (!modelOutlineRenderer.drawOutline(graphics, npc, config.outlineThickness(), color, config.outlineFeathering()))
				{
					tile(graphics, npc, color); // its first frame (or HD): the tile until the outline is there
				}
				break;
			case CONVEX_HULL:
				Shape hull = npc.getConvexHull();
				if (hull != null)
				{
					OverlayUtil.renderHoverableArea(graphics, hull, client.getMouseCanvasPosition(), ColorUtil.colorWithAlpha(color, 20), color.darker(), color);
				}
				break;
			case TILE:
				tile(graphics, npc, color);
				break;
			default:
		}
		if (config.showSymbolOverlay() && questIcon != null && where != null)
		{
			int zOffset = config.highlightStyleNpcs() == QuestHelperConfig.NpcHighlightStyle.TILE ? 0 : npc.getLogicalHeight() / 2;
			Point icon = Perspective.getCanvasImageLocation(client, where, questIcon, zOffset);
			if (icon != null)
			{
				OverlayUtil.renderImageLocation(graphics, icon, questIcon);
			}
		}
		if (config.showWorldArrow())
		{
			Shape hull = npc.getConvexHull();
			if (hull != null)
			{
				Rectangle rect = hull.getBounds();
				DirectionArrow.drawWorldArrow(graphics, color, (int) rect.getCenterX(), (int) rect.getMinY() - ARROW_SHIFT_Y);
			}
			else if (where != null)
			{
				Point head = Perspective.localToCanvas(client, where, client.getPlane(), ARROW_HEIGHT);
				if (head != null)
				{
					DirectionArrow.drawWorldArrow(graphics, color, head.getX(), head.getY());
				}
			}
		}
	}

	private void tile(Graphics2D graphics, NPC npc, Color color)
	{
		Polygon poly = npc.getCanvasTilePoly();
		if (poly != null)
		{
			OverlayUtil.renderPolygon(graphics, poly, color);
		}
	}

	/** The NPC of that name nearest the guide's tile, within NPC_SEARCH of it. */
	private NPC npc(String name, WorldPoint at)
	{
		NPC best = null;
		for (NPC npc : client.getNpcs())
		{
			if (name.equalsIgnoreCase(npc.getName()) && npc.getWorldLocation().distanceTo(at) <= NPC_SEARCH
				&& (best == null || npc.getWorldLocation().distanceTo(at) < best.getWorldLocation().distanceTo(at)))
			{
				best = npc;
			}
		}
		return best;
	}
}
