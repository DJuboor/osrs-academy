package net.runelite.client.plugins.questhelper;

import java.awt.image.BufferedImage;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.worldmap.ArrowMapPoint;
import net.runelite.client.util.ImageUtil;

/**
 * academy: Quest Helper's world map point: the clue arrow marker with the quest icon in it, its tip on the step's tile;
 * while the tile is off the map's view, Quest Helper's arrow at the edge pointing towards it.
 */
class QuestHelperWorldMapPoint extends ArrowMapPoint
{
	private static final BufferedImage ICON = ImageUtil.loadImageResource(QuestHelperWorldMapPoint.class, "quest_tab_icon.png");
	private static final BufferedImage[] ARROWS = new BufferedImage[8]; // by 45 degrees, clockwise from east

	static
	{
		for (int i = 0; i < 8; i++)
		{
			ARROWS[i] = ImageUtil.loadImageResource(QuestHelperWorldMapPoint.class, i == 0 ? "quest_step_arrow.png" : "quest_step_arrow_" + i * 45 + ".png");
		}
	}

	QuestHelperWorldMapPoint(WorldPoint at, String quest)
	{
		super(at, quest, ICON, ARROWS);
	}
}
