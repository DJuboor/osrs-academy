/*
 * Copyright (c) 2018, Woox <https://github.com/wooxsolo>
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
package net.runelite.client.plugins.npcunaggroarea;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.geom.GeneralPath;
import java.time.Instant;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * academy: the region's square, drawn a tile edge at a time within 20 tiles of the player (RuneLite clips its path to
 * the same distance), each edge at the ground's height.
 */
class NpcAggroAreaOverlay extends Overlay
{
	private static final int MAX_DRAW_TILES = 20;

	private final Client client;
	private final NpcAggroAreaConfig config;
	private final NpcAggroAreaPlugin plugin;

	@Inject
	private NpcAggroAreaOverlay(Client client, NpcAggroAreaConfig config, NpcAggroAreaPlugin plugin)
	{
		this.client = client;
		this.config = config;
		this.plugin = plugin;

		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(PRIORITY_LOW);
		setPosition(OverlayPosition.DYNAMIC);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		final Player localPlayer = client.getLocalPlayer();
		if (!plugin.isActive() || !config.showAreaLines() || plugin.getRegion() < 0 || localPlayer == null)
		{
			return null;
		}

		if (localPlayer.getHealthScale() == -1 && config.hideIfOutOfCombat())
		{
			return null;
		}

		Color outlineColor = config.unaggroAreaColor();
		if (outlineColor == null || (plugin.getEndTime() != null && Instant.now().isBefore(plugin.getEndTime())))
		{
			outlineColor = config.aggroAreaColor();
		}

		WorldPoint me = localPlayer.getWorldLocation();
		WorldPoint base = plugin.regionBase(client.getPlane());
		int size = NpcAggroAreaPlugin.REGION_SIZE;
		GeneralPath path = new GeneralPath();
		for (int i = 0; i < size; i++)
		{
			edge(path, me, base.getX() + i, base.getY(), base.getX() + i + 1, base.getY());
			edge(path, me, base.getX() + i, base.getY() + size, base.getX() + i + 1, base.getY() + size);
			edge(path, me, base.getX(), base.getY() + i, base.getX(), base.getY() + i + 1);
			edge(path, me, base.getX() + size, base.getY() + i, base.getX() + size, base.getY() + i + 1);
		}

		graphics.setColor(outlineColor);
		graphics.setStroke(new BasicStroke(1));
		graphics.draw(path);
		return null;
	}

	/** One tile edge between two tile corners (world tiles), if near the player and on the screen. */
	private void edge(GeneralPath path, WorldPoint me, int x1, int y1, int x2, int y2)
	{
		if (Math.abs(x1 - me.getX()) > MAX_DRAW_TILES || Math.abs(y1 - me.getY()) > MAX_DRAW_TILES)
		{
			return;
		}
		Point a = corner(x1, y1);
		Point b = corner(x2, y2);
		if (a != null && b != null)
		{
			path.moveTo(a.getX(), a.getY());
			path.lineTo(b.getX(), b.getY());
		}
	}

	/** A tile's south-west corner on the canvas (null off the scene or behind the camera). */
	private Point corner(int x, int y)
	{
		LocalPoint lp = LocalPoint.fromWorld(client, x, y);
		if (lp == null)
		{
			return null;
		}
		int lx = lp.getX() - Perspective.LOCAL_TILE_SIZE / 2;
		int ly = lp.getY() - Perspective.LOCAL_TILE_SIZE / 2;
		return Perspective.localToCanvas(client, lx, ly, client.getTileHeight(client.getPlane(), lx, ly));
	}
}
