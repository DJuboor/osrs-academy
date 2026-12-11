/*
 * Copyright (c) 2017, Seth <Sethtroll3@gmail.com>
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.ui.overlay.infobox;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.base.Strings;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import lombok.Getter;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.ComponentConstants;
import net.runelite.client.ui.overlay.components.ComponentOrientation;
import net.runelite.client.ui.overlay.components.InfoBoxComponent;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.components.TooltipComponent;

/**
 * academy: RuneLite's InfoBoxOverlay for the one default layer, with RuneLiteConfig's infobox defaults (size 35,
 * the RuneScape font, outlined text, the standard background). The hovered box's tooltip is drawn here by the mouse,
 * as there is no TooltipManager; no infobox menu (detach, flip) and no dragging.
 */
@Slf4j
public class InfoBoxOverlay extends OverlayPanel
{
	private static final int GAP = 1;
	private static final int DEFAULT_WRAP_COUNT = 4;

	private final Client client;
	private final String name;
	private ComponentOrientation orientation;

	@Getter
	private final List<InfoBox> infoBoxes = new CopyOnWriteArrayList<>();

	InfoBoxOverlay(
		Client client,
		String name,
		@NonNull ComponentOrientation orientation)
	{
		this.client = client;
		this.name = name;
		this.orientation = orientation;
		setPosition(OverlayPosition.TOP_LEFT);
		setClearChildren(false);

		panelComponent.setWrap(true);
		panelComponent.setBackgroundColor(null);
		panelComponent.setBorder(new Rectangle());
		panelComponent.setGap(new Point(GAP, GAP));
	}

	@Override
	public String getName()
	{
		return this.name;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		// academy: RuneLite culls ended timers each client tick (Hooks); here, before each draw
		infoBoxes.removeIf(InfoBox::cull);

		if (infoBoxes.isEmpty())
		{
			return null;
		}

		final int size = InfoBoxManager.INFOBOX_SIZE;
		// Set preferred size to the size of DEFAULT_WRAP_COUNT infoboxes, including the padding - which is applied
		// to the last infobox prior to wrapping too.
		panelComponent.setPreferredSize(new Dimension(DEFAULT_WRAP_COUNT * (size + GAP), DEFAULT_WRAP_COUNT * (size + GAP)));
		panelComponent.setOrientation(orientation);

		final Dimension preferredSize = new Dimension(size, size);
		for (InfoBox box : infoBoxes)
		{
			try
			{
				if (!box.render())
				{
					continue;
				}
			}
			catch (Exception ex)
			{
				log.warn("Error during infobox rendering", ex);
				continue;
			}

			final String text = box.getText();
			final Color color = box.getTextColor();

			final InfoBoxComponent infoBoxComponent = new InfoBoxComponent();
			infoBoxComponent.setText(text);
			infoBoxComponent.setFont(FontManager.getRunescapeSmallFont());
			if (color != null)
			{
				infoBoxComponent.setColor(color);
			}
			infoBoxComponent.setOutline(true);
			infoBoxComponent.setImage(box.getScaledImage());
			infoBoxComponent.setTooltip(box.getTooltip());
			infoBoxComponent.setPreferredSize(preferredSize);
			infoBoxComponent.setBackgroundColor(ComponentConstants.STANDARD_BACKGROUND_COLOR);
			infoBoxComponent.setInfoBox(box);
			panelComponent.getChildren().add(infoBoxComponent);
		}

		final Dimension dimension = super.render(graphics);

		// Handle tooltips
		final Point mouse = new Point(client.getMouseCanvasPosition().getX(), client.getMouseCanvasPosition().getY());

		for (final LayoutableRenderableEntity child : panelComponent.getChildren())
		{
			final InfoBoxComponent component = (InfoBoxComponent) child;

			// Create intersection rectangle
			final Rectangle intersectionRectangle = new Rectangle(component.getBounds());
			intersectionRectangle.translate(getBounds().x, getBounds().y);

			if (intersectionRectangle.contains(mouse))
			{
				final String tooltip = component.getTooltip();
				if (!Strings.isNullOrEmpty(tooltip))
				{
					drawTooltip(graphics, tooltip, mouse.x - getBounds().x, mouse.y - getBounds().y);
				}
				break;
			}
		}

		panelComponent.getChildren().clear();
		return dimension;
	}

	/**
	 * academy: RuneLite's TooltipComponent under the mouse, as its TooltipOverlay draws one: the tooltip's
	 * {@code <col=>}, {@code </col>} and {@code </br>} make coloured lines (the Slayer task's Pts, Streak and Start).
	 */
	@VisibleForTesting
	static Dimension drawTooltip(Graphics2D graphics, String text, int x, int y)
	{
		final TooltipComponent tooltip = new TooltipComponent();
		tooltip.setText(text);
		tooltip.setPosition(new Point(x + 8, y + 16));
		return tooltip.render(graphics);
	}
}
