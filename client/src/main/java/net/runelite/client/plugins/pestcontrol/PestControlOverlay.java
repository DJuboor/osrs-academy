/*
 *  Copyright (c) 2017, Kronos <https://github.com/KronosDesign>
 *  Copyright (c) 2017, Adam <Adam@sigterm.info>
 *  All rights reserved.
 *
 *  Redistribution and use in source and binary forms, with or without
 *  modification, are permitted provided that the following conditions are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice, this
 *     list of conditions and the following disclaimer.
 *  2. Redistributions in binary form must reproduce the above copyright notice,
 *     this list of conditions and the following disclaimer in the documentation
 *     and/or other materials provided with the distribution.
 *
 *  THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 *  ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 *  WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 *  DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 *  ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 *  (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 *  LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 *  ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 *  (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 *  SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.pestcontrol;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Point;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import rt4.AcademyRuneLiteClient;

/**
 * academy: RuneLite's overlay on 530's game overlay (408): a game is on while it shows. "ATK" boxes the hitpoints and
 * picture of a portal whose shield has dropped (the chat line, or the shield gone from the overlay), its text over the
 * picture (530's compass letter sits where RuneLite writes it, under the box).
 */
public class PestControlOverlay extends Overlay
{
	private final PestControlPlugin plugin;
	private final Client client;

	// Pest control game
	@Getter(AccessLevel.PACKAGE)
	private Game game;

	@Inject
	public PestControlOverlay(PestControlPlugin plugin, Client client)
	{
		setPosition(OverlayPosition.DYNAMIC);
		this.plugin = plugin;
		this.client = client;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		// See if we are in a game or not
		if (client.getComponentBounds(Portal.BLUE.getHitpoints()) == null)
		{
			game = null;
			return null;
		}

		if (game == null)
		{
			game = new Game();
		}

		renderSpinners(graphics);
		renderPortalWidgets(graphics);

		return null;
	}

	private void renderSpinners(Graphics2D graphics)
	{
		for (NPC npc : plugin.getSpinners())
		{
			// RuneLite's OverlayUtil.renderActorOverlay
			Polygon poly = npc.getCanvasTilePoly();
			if (poly != null)
			{
				OverlayUtil.renderPolygon(graphics, poly, Color.CYAN);
			}
			Point textLocation = npc.getCanvasTextLocation(graphics, npc.getName(), npc.getLogicalHeight() + 40);
			if (textLocation != null)
			{
				OverlayUtil.renderTextLocation(graphics, textLocation, npc.getName(), Color.CYAN);
			}
		}
	}

	private void renderPortalWidgets(Graphics2D graphics)
	{
		for (PortalContext portal : new PortalContext[]{game.getPurple(), game.getBlue(), game.getYellow(), game.getRed()})
		{
			// Check for dead portals
			if (isZero(AcademyRuneLiteClient.componentText(portal.getPortal().getHitpoints())))
			{
				game.die(portal);
			}
			// academy: the world hides a shield as it drops it, so a game joined (or a plugin turned on) late knows too
			if (client.getComponentBounds(portal.getPortal().getShield()) == null)
			{
				portal.setShielded(false);
			}
			// display "ATK" overlay on recorded portals without shields
			renderAttack(graphics, portal);
		}
	}

	private void renderWidgetOverlay(Graphics2D graphics, Portal portal, String text, Color color)
	{
		Rectangle icon = client.getComponentBounds(portal.getIcon());
		Rectangle hp = client.getComponentBounds(portal.getHitpoints());
		if (icon == null || hp == null)
		{
			return;
		}

		// create one rectangle from two different widget bounds (the shield's is gone once it has dropped)
		Rectangle2D bounds = icon.createUnion(hp);

		graphics.setColor(color);
		graphics.draw(new Rectangle2D.Double(bounds.getX(), bounds.getY() - 2, bounds.getWidth(), bounds.getHeight() - 3));

		FontMetrics fm = graphics.getFontMetrics();
		Rectangle2D textBounds = fm.getStringBounds(text, graphics);
		int x = (int) (icon.getCenterX() - textBounds.getWidth() / 2);
		int y = (int) (icon.getCenterY() + textBounds.getHeight() / 2);

		graphics.setColor(Color.BLACK);
		graphics.drawString(text, x + 1, y + 1);
		graphics.setColor(color);
		graphics.drawString(text, x, y);
	}

	private void renderAttack(Graphics2D graphics, PortalContext portal)
	{
		if (portal.isShielded() || portal.isDead())
		{
			return;
		}

		renderWidgetOverlay(graphics, portal.getPortal(), "ATK", Color.RED);
	}

	static boolean isZero(String text)
	{
		return text != null && text.trim().equals("0");
	}
}
