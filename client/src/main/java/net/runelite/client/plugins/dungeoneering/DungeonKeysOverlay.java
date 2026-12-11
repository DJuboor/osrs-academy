package net.runelite.client.plugins.dungeoneering;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.ComponentConstants;
import net.runelite.client.ui.overlay.components.ComponentOrientation;
import net.runelite.client.ui.overlay.components.ImageComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * academy: the party's keys as the world's box showed them (rt4.AcademyDungeonKeys reads its slots): "Party keys" in
 * OSRS's orange over an icon for each key held, four to a row, nothing while none is held. At the top left, under the
 * phone's chat and right of its buttons (OverlayManager), and moved as every overlay: Alt-drag, or a finger's drag on
 * the phone.
 */
class DungeonKeysOverlay extends OverlayPanel
{
	static final int PER_ROW = 4, ICON_W = 36, GAP = 2;
	private static final Color TITLE = new Color(0xff981f);

	private final ItemManager itemManager;
	private final PanelComponent icons = new PanelComponent();
	private final Map<Integer, BufferedImage> images = new HashMap<>();

	@Inject
	DungeonKeysOverlay(DungeoneeringPlugin plugin, ItemManager itemManager)
	{
		super(plugin);
		this.itemManager = itemManager;
		setPosition(OverlayPosition.TOP_LEFT);
		setResizable(false); // the grid is four keys wide whatever the box
		int grid = PER_ROW * ICON_W + (PER_ROW - 1) * GAP;
		panelComponent.setPreferredSize(new Dimension(grid + 2 * ComponentConstants.STANDARD_BORDER, 0));
		panelComponent.setGap(new Point(0, GAP));
		icons.setOrientation(ComponentOrientation.HORIZONTAL);
		icons.setWrap(true);
		icons.setBackgroundColor(null);
		icons.setBorder(new java.awt.Rectangle());
		icons.setGap(new Point(GAP, GAP));
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		int[] keys = rt4.AcademyDungeonKeys.open() ? rt4.AcademyDungeonKeys.keys() : new int[0];
		if (keys.length == 0)
		{
			return null;
		}
		icons.getChildren().clear();
		for (int key : keys)
		{
			icons.getChildren().add(new ImageComponent(images.computeIfAbsent(key, k -> itemManager.getImage(k, 1, false))));
		}
		panelComponent.getChildren().add(TitleComponent.builder().text("Party keys").color(TITLE).build());
		panelComponent.getChildren().add(icons);
		return super.render(graphics);
	}
}
