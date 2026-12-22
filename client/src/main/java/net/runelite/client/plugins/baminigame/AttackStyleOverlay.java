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
import java.awt.Rectangle;
import java.util.Locale;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import rt4.AcademyRuneLiteClient;

/**
 * academy: the called attack style in the Combat tab. 530 has a tab a weapon class (interfaces 75-93 and 474), not one
 * with the weapon's styles in enums: a style's button is found by its tooltip, "(Controlled)&lt;br&gt;(Stab)&lt;br&gt;(Shared XP)",
 * which the cache lays over the button's picture and name, 4 in from its left. A frame around it, as the name's colour is the tab's own.
 */
class AttackStyleOverlay extends Overlay
{
	private static final int[] TABS = {75, 76, 78, 80, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90, 92, 93, 474};
	private static final int INSET = 4;

	private final Client client;
	private final BaMinigamePlugin plugin;
	private final BaMinigameConfig config;

	@Inject
	private AttackStyleOverlay(Client client, BaMinigamePlugin plugin, BaMinigameConfig config)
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
		final String listen = plugin.getLastListen();
		if (!config.highlightAttackStyle() || plugin.getRole() != Role.ATTACKER || listen.isEmpty())
		{
			return null;
		}

		for (int tab : TABS)
		{
			if (client.getComponentBounds(tab << 16) == null)
			{
				continue; // not the weapon in hand, or the tab isn't open
			}
			for (int child = 0; child < AcademyRuneLiteClient.componentCount(tab); child++)
			{
				if (isStyle(AcademyRuneLiteClient.componentText(tab << 16 | child), listen))
				{
					final Rectangle at = client.getComponentBounds(tab << 16 | child);
					if (at != null)
					{
						graphics.setColor(config.highlightAttackStyleColor());
						graphics.drawRect(at.x - INSET, at.y, at.width - 1, at.height - 1);
						graphics.drawRect(at.x - INSET + 1, at.y + 1, at.width - 3, at.height - 3);
					}
				}
			}
		}
		return null;
	}

	/** Whether a style's tooltip is the called one: melee only, as arrows and spells are called by their kind. */
	static boolean isStyle(String tooltip, String listen)
	{
		final int end = listen.indexOf('/');
		return end > 0 && tooltip != null && tooltip.toLowerCase(Locale.ROOT).startsWith("(" + listen.substring(0, end).toLowerCase(Locale.ROOT) + ")")
			&& !tooltip.contains("Ranged") && !tooltip.contains("Magic");
	}
}
