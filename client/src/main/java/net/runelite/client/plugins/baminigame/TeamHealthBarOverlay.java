/*
 * Copyright (c) 2019, whartd <github.com/whartd>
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

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import rt4.AcademyRuneLiteClient;

/** The healer's teammates' hitpoints as bars, in 530's healer overlay's own boxes. */
class TeamHealthBarOverlay extends Overlay
{
	private static final Pattern HEALTH = Pattern.compile("HP (\\d+)/(\\d+)");
	/** A teammate's "HP 50/78", and the box around it. */
	private static final int[] TEXTS = {4, 10, 15, 20}, BOXES = {6, 11, 16, 21};

	private final Client client;
	private final BaMinigamePlugin plugin;
	private final BaMinigameConfig config;

	@Inject
	private TeamHealthBarOverlay(Client client, BaMinigamePlugin plugin, BaMinigameConfig config)
	{
		super(plugin);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showTeammateHealthBars() || plugin.getRole() != Role.HEALER)
		{
			return null;
		}

		for (int i = 0; i < TEXTS.length; i++)
		{
			final double ratio = getRatio(AcademyRuneLiteClient.componentText(Role.HEALER.getOverlay() << 16 | TEXTS[i]));
			final Rectangle box = client.getComponentBounds(Role.HEALER.getOverlay() << 16 | BOXES[i]);
			if (ratio >= 0 && box != null) // no box while the health is hidden
			{
				graphics.setColor(getBarColor(ratio, config.teammateHealthBarTransparency()));
				graphics.fillRect(box.x + 1, box.y + 1, (int) Math.round(ratio * (box.width - 2)), box.height - 2);
			}
		}

		return null;
	}

	/** How full "HP 50/78" is, 1 at most; -1 for an empty row. */
	static double getRatio(String text)
	{
		final Matcher matcher = HEALTH.matcher(text == null ? "" : text);
		if (!matcher.matches() || matcher.group(2).equals("0"))
		{
			return -1;
		}
		return Math.min(1, Double.parseDouble(matcher.group(1)) / Double.parseDouble(matcher.group(2)));
	}

	static Color getBarColor(double ratio, int transparency)
	{
		final int alpha = 255 - Math.max(0, Math.min(255, transparency));
		return ratio <= 0.33 ? new Color(225, 35, 0, alpha)
			: ratio <= 0.66 ? new Color(146, 146, 0, alpha) : new Color(10, 146, 5, alpha);
	}
}
