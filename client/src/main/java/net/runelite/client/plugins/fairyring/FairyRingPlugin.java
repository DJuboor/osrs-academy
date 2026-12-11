/*
 * Copyright (c) 2018 Abex
 * Copyright (c) 2017, Tyler <https://github.com/tylerthardy>
 * Copyright (c) 2018, Yoav Ram <https://github.com/yoyo421>
 * Copyright (c) 2018, Infinitay <https://github.com/Infinitay>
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
package net.runelite.client.plugins.fairyring;

import java.awt.Rectangle;
import java.util.List;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.Point;
import net.runelite.api.events.ClientTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.chatbox.ChatboxPanelManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import rt4.AcademyFairyRing;

/**
 * academy: RuneLite's Fairy Rings on 530's fairy ring (734) and its travel log (735, rt4.AcademyFairyRing). The
 * teleport button reads the dialled code's destination in this world. The log gets RuneLite's search from when its
 * plugin had one (530's log has no search of its own): a magnifying glass by the title opens a filter line over the
 * chat (and opens by itself with the ring, as RuneLite's autoOpen), and the log shows only the codes whose code, place
 * or tags hold what is typed. Enter keeps the filter and gives the keyboard back; Escape or the glass's Close clears
 * it. The log lists every code the world gives a place for (it writes them all, visited or not). Cut: the per-code tags you edit
 * (OSRS's log has a "Use code" row to hang them on; 530's has none) and the favourites (OSRS only).
 */
@PluginDescriptor(
	name = "Fairy Rings",
	description = "Show the location of the fairy ring teleport",
	tags = {"teleportation"}
)
public class FairyRingPlugin extends Plugin
{
	private static final String MENU_OPEN = "Open";
	private static final String MENU_CLOSE = "Close";
	private static final String DEFAULT_CONFIRM = "Teleport to this location";
	/** The search button's place: by the log title's left end, in the frame's corner. */
	static final int SEARCH_X = 7, SEARCH_Y = 4, SEARCH_SIZE = 20;

	@Inject
	private Client client;

	@Inject
	private FairyRingConfig config;

	@Inject
	private ChatboxPanelManager chatboxPanelManager;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private FairyRingSearchOverlay overlay;

	@Getter(AccessLevel.PACKAGE)
	private boolean searchOpen;
	private String filter = "";
	private boolean logWasOpen;
	private Object filteredLayout;

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown() throws Exception
	{
		overlayManager.remove(overlay);
		clientThread.invokeLater(() ->
		{
			if (searchOpen)
			{
				chatboxPanelManager.close();
			}
			updateFilter("");
			if (AcademyFairyRing.ringsOpen())
			{
				AcademyFairyRing.setConfirmText(DEFAULT_CONFIRM);
			}
			logWasOpen = false;
		});
	}

	@Subscribe
	public void onClientTick(ClientTick tick)
	{
		if (AcademyFairyRing.ringsOpen())
		{
			AcademyFairyRing.setConfirmText(destination(AcademyFairyRing.dialCode()));
		}

		boolean logOpen = AcademyFairyRing.logOpen();
		if (!logOpen)
		{
			if (logWasOpen)
			{
				logWasOpen = false;
				filter = "";
				if (searchOpen)
				{
					chatboxPanelManager.close();
				}
			}
			return;
		}
		if (!logWasOpen)
		{
			logWasOpen = true;
			filter = "";
			if (config.autoOpen() && !searchOpen)
			{
				openSearch();
			}
		}

		// 530's script lays the log out again on every dial turn (varp 816): the filter goes over each new layout
		Object layout = AcademyFairyRing.layoutKey();
		if (!filter.isEmpty() && layout != null && layout != filteredLayout)
		{
			filteredLayout = layout;
			List<AcademyFairyRing.Row> rows = AcademyFairyRing.rows();
			boolean[] keep = new boolean[rows.size()];
			for (int i = 0; i < keep.length; i++)
			{
				keep[i] = matches(filter, rows.get(i).code, rows.get(i).description);
			}
			AcademyFairyRing.filter(rows, keep);
		}

		Rectangle search = searchBounds();
		Point mouse = client.getMouseCanvasPosition();
		if (search != null && search.contains(mouse.getX(), mouse.getY()))
		{
			client.createMenuEntry(-1)
				.setOption(searchOpen ? MENU_CLOSE : MENU_OPEN)
				.setTarget("Search")
				.setType(MenuAction.RUNELITE)
				.onClick(e ->
				{
					if (searchOpen)
					{
						chatboxPanelManager.close();
					}
					else
					{
						openSearch();
					}
				});
		}
	}

	/** Where the search button is drawn and clicked; null when the log is shut. */
	Rectangle searchBounds()
	{
		Rectangle title = AcademyFairyRing.titleBounds();
		return title == null ? null : new Rectangle(title.x + SEARCH_X, title.y + SEARCH_Y, SEARCH_SIZE, SEARCH_SIZE);
	}

	private void openSearch()
	{
		searchOpen = true;
		chatboxPanelManager.openTextInput("Filter fairy rings")
			.onChanged(this::updateFilter)
			.onDone(this::updateFilter) // the prompt closes first (clearing the filter): Enter keeps what was typed
			.onClose(() ->
			{
				searchOpen = false;
				updateFilter("");
			})
			.build();
	}

	/** On the game thread: a new filter lays the log out afresh (530's script), and the next tick filters that. */
	private void updateFilter(String typed)
	{
		String f = typed.toLowerCase().trim();
		if (f.equals(filter))
		{
			return;
		}
		filter = f;
		filteredLayout = AcademyFairyRing.layoutKey();
		AcademyFairyRing.unfilter();
	}

	static String destination(String code)
	{
		FairyRing ring = FairyRing.forCode(code);
		return ring == null ? "Invalid location" : ring.getDestination();
	}

	/** RuneLite's match: the code, the log's text for it, or the ring's tags hold the filter. */
	static boolean matches(String filter, String code, String description)
	{
		if (filter.isEmpty())
		{
			return true;
		}
		FairyRing ring = FairyRing.forCode(code);
		return code.toLowerCase().contains(filter)
			|| description.toLowerCase().contains(filter)
			|| ring != null && ring.getTags().contains(filter);
	}
}
