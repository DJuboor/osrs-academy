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
package net.runelite.client.plugins.boosts;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import lombok.Getter;
import lombok.Setter;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.BackgroundComponent;
import net.runelite.client.ui.overlay.components.ComponentConstants;
import net.runelite.client.ui.overlay.components.TextComponent;

/**
 * academy: RuneLite's InfoBoxOverlay and InfoBoxComponent for the boosts' infoboxes alone (this client has no
 * InfoBoxManager yet): 35 square, four to a row, at the top left.
 */
class BoostsInfoBoxOverlay extends Overlay
{
	private static final int SIZE = 35;
	private static final int GAP = 1;
	private static final int WRAP_COUNT = 4;
	private static final int SEPARATOR = 3;

	/** RuneLite's InfoBox, as much as the boosts use. */
	@Getter
	abstract static class InfoBox
	{
		static final int PRIORITY_MED = 1;
		static final int PRIORITY_HIGH = 2;

		private final BufferedImage image;
		@Setter
		private String tooltip;
		@Setter
		private int priority;

		InfoBox(BufferedImage image)
		{
			this.image = image;
		}

		abstract String getText();

		abstract Color getTextColor();

		abstract boolean render();
	}

	private final BoostsPlugin plugin;

	@Inject
	private BoostsInfoBoxOverlay(BoostsPlugin plugin)
	{
		super(plugin);
		this.plugin = plugin;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		final FontMetrics metrics = graphics.getFontMetrics();
		int count = 0, width = 0, height = 0;
		for (InfoBox box : plugin.getInfoBoxes())
		{
			if (!box.render() || box.getImage() == null)
			{
				continue;
			}

			final int x = (count % WRAP_COUNT) * (SIZE + GAP);
			final int y = (count / WRAP_COUNT) * (SIZE + GAP);
			count++;

			final BackgroundComponent backgroundComponent = new BackgroundComponent();
			backgroundComponent.setBackgroundColor(ComponentConstants.STANDARD_BACKGROUND_COLOR);
			backgroundComponent.setRectangle(new Rectangle(x, y, SIZE, SIZE));
			backgroundComponent.render(graphics);

			final BufferedImage image = box.getImage();
			graphics.drawImage(image, x + (SIZE - image.getWidth()) / 2, y + (SIZE - image.getHeight()) / 2, null);

			final String text = box.getText();
			if (text != null && !text.isEmpty())
			{
				final TextComponent textComponent = new TextComponent();
				textComponent.setColor(box.getTextColor());
				textComponent.setText(text);
				textComponent.setPosition(x + (SIZE - metrics.stringWidth(text)) / 2, y + SIZE - SEPARATOR);
				textComponent.render(graphics);
			}

			width = Math.max(width, x + SIZE);
			height = Math.max(height, y + SIZE);
		}
		return new Dimension(width, height);
	}
}
