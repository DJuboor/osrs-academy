/*
 * Copyright (c) 2018, Lotto <https://github.com/devLotto>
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
package net.runelite.client.plugins.cluescrolls;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.emote.Emote;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * academy: RuneLite's over 530's emote tab: the emotes are fixed buttons (464:2 to 464:46) in a scroll layer (464:1)
 * rather than OSRS's dynamic children found by sprite, so each is found by its button and drawn where the layer shows
 * it.
 */
class ClueScrollEmoteOverlay extends Overlay
{
	private static final int SCROLLBAR = Emote.INTERFACE << 16;
	private static final int SCROLL_LAYER = Emote.INTERFACE << 16 | 1;

	private final ClueScrollPlugin plugin;
	private final Client client;

	private boolean hasScrolled;

	@Inject
	private ClueScrollEmoteOverlay(ClueScrollPlugin plugin, Client client)
	{
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		this.plugin = plugin;
		this.client = client;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		ClueScroll clue = plugin.getClue();

		if (!(clue instanceof EmoteClue))
		{
			hasScrolled = false;
			return null;
		}

		EmoteClue emoteClue = (EmoteClue) clue;

		Rectangle emoteWindow = client.getComponentBounds(SCROLL_LAYER);

		if (emoteWindow == null)
		{
			return null;
		}

		Rectangle first = client.getComponentBounds(emoteClue.getFirstEmote().getComponentId());
		if (first != null)
		{
			plugin.highlightWidget(graphics, first, emoteWindow, emoteClue.getSecondEmote() != null ? "1st" : null);
		}

		if (emoteClue.getSecondEmote() != null)
		{
			Rectangle second = client.getComponentBounds(emoteClue.getSecondEmote().getComponentId());
			if (second != null)
			{
				plugin.highlightWidget(graphics, second, emoteWindow, "2nd");
			}
		}

		if (!hasScrolled)
		{
			hasScrolled = true;
			if (emoteClue.getSecondEmote() == null)
			{
				client.scrollTo(SCROLLBAR, SCROLL_LAYER, emoteClue.getFirstEmote().getComponentId());
			}
			else
			{
				client.scrollTo(SCROLLBAR, SCROLL_LAYER, emoteClue.getFirstEmote().getComponentId(), emoteClue.getSecondEmote().getComponentId());
			}
		}

		return null;
	}
}
