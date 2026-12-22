/*
 * Copyright (c) 2020, BegOsrs <https://github.com/begosrs>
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
package net.runelite.client.plugins.baminigame;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.TextComponent;

/** The eggs loaded in the launchers (both share one stock), over their hoppers. */
class HoppersOverlay extends Overlay
{
	// The 15 pixel gap between each drawn egg.
	private static final int STRING_GAP = 15;
	private static final int Z_OFFSET = 100;
	private static final int MAXIMUM_DISTANCE = 20;

	private final Client client;
	private final BaMinigamePlugin plugin;
	private final BaMinigameConfig config;
	private final TextComponent textComponent = new TextComponent();

	@Inject
	private HoppersOverlay(Client client, BaMinigamePlugin plugin, BaMinigameConfig config)
	{
		super(plugin);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		final Player player = client.getLocalPlayer();
		if (!config.showEggsOnHopper() || plugin.getWave() == null || player == null)
		{
			return null;
		}

		for (TileObject hopper : plugin.getHoppers())
		{
			if (hopper.getWorldLocation().distanceTo(player.getWorldLocation()) >= MAXIMUM_DISTANCE)
			{
				continue;
			}

			final LocalPoint localPoint = LocalPoint.fromWorld(client, hopper.getWorldLocation());
			if (localPoint == null)
			{
				continue;
			}

			int offset = 0;
			for (CollectorEgg egg : CollectorEgg.values())
			{
				final int count = plugin.getLauncherEggs(egg);
				if (count < 1 || egg != CollectorEgg.OMEGA && config.onlyShowOmegaHopper())
				{
					continue;
				}

				final String message = count + " " + egg.getName();
				final Point textPoint = Perspective.getCanvasTextLocation(client, graphics, localPoint, message, Z_OFFSET);
				if (textPoint == null)
				{
					continue;
				}

				textComponent.setText(message);
				textComponent.setColor(egg.getColor());
				textComponent.setPosition(new java.awt.Point(textPoint.getX(), textPoint.getY() - STRING_GAP * offset++));
				textComponent.render(graphics);
			}
		}

		return null;
	}
}
