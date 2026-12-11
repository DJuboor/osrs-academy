/*
 * Copyright (c) 2020, Zoinkwiz
 * All rights reserved. BSD 2-Clause License (quest-helper, https://github.com/Zoinkwiz/quest-helper).
 */
package net.runelite.client.plugins.questhelper;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** academy: Quest Helper's arrows (steps/overlay/DirectionArrow), on this client's minimap and scene. */
final class DirectionArrow
{
	/** Beyond this, the minimap arrow points from the player towards the target instead of standing over it. */
	private static final int MAX_MINIMAP_DISTANCE = 16;

	static void renderMinimapArrow(Graphics2D graphics, Client client, WorldPoint target, Color color)
	{
		Player player = client.getLocalPlayer();
		if (player == null || target == null)
		{
			return;
		}
		LocalPoint me = player.getLocalLocation();
		int lx = (target.getX() - client.getBaseX()) * Perspective.LOCAL_TILE_SIZE + Perspective.LOCAL_HALF_TILE_SIZE;
		int ly = (target.getY() - client.getBaseY()) * Perspective.LOCAL_TILE_SIZE + Perspective.LOCAL_HALF_TILE_SIZE;
		Point goal = Perspective.localToMinimapUnclamped(client, lx, ly);
		Point mine = Perspective.localToMinimap(client, me);
		if (goal == null || mine == null)
		{
			return;
		}
		if (target.distanceTo(player.getWorldLocation()) >= MAX_MINIMAP_DISTANCE)
		{
			drawMinimapArrow(graphics, getLine(mine, goal), color);
			return;
		}
		drawMinimapArrow(graphics, new Line2D.Double(goal.getX(), goal.getY() - 18, goal.getX(), goal.getY() - 8), color);
	}

	private static Line2D.Double getLine(Point playerPosOnMinimap, Point destinationPosOnMinimap)
	{
		double xDiff = playerPosOnMinimap.getX() - destinationPosOnMinimap.getX();
		double yDiff = destinationPosOnMinimap.getY() - playerPosOnMinimap.getY();
		double angle = Math.atan2(yDiff, xDiff);

		int startX = (int) (playerPosOnMinimap.getX() - (Math.cos(angle) * 55));
		int startY = (int) (playerPosOnMinimap.getY() + (Math.sin(angle) * 55));

		int endX = (int) (playerPosOnMinimap.getX() - (Math.cos(angle) * 65));
		int endY = (int) (playerPosOnMinimap.getY() + (Math.sin(angle) * 65));

		return new Line2D.Double(startX, startY, endX, endY);
	}

	static void drawWorldArrow(Graphics2D graphics, Color color, int startX, int startY)
	{
		Line2D.Double line = new Line2D.Double(startX, startY - 13, startX, startY);

		int headWidth = 5;
		int headHeight = 4;
		int lineWidth = 9;

		drawArrow(graphics, line, color, lineWidth, headHeight, headWidth);
	}

	static void drawMinimapArrow(Graphics2D graphics, Line2D.Double line, Color color)
	{
		drawArrow(graphics, line, color, 6, 2, 2);
	}

	private static void drawArrow(Graphics2D graphics, Line2D.Double line, Color color, int width, int tipHeight, int tipWidth)
	{
		graphics.setColor(Color.BLACK);
		graphics.setStroke(new BasicStroke(width));
		graphics.draw(line);
		drawWorldArrowHead(graphics, line, tipHeight, tipWidth);

		graphics.setColor(color);
		graphics.setStroke(new BasicStroke(width - 3));
		graphics.draw(line);
		drawWorldArrowHead(graphics, line, tipHeight - 2, tipWidth - 2);
		graphics.setStroke(new BasicStroke(1));
	}

	private static void drawWorldArrowHead(Graphics2D g2d, Line2D.Double line, int extraSizeHeight, int extraSizeWidth)
	{
		AffineTransform tx = new AffineTransform(g2d.getTransform());

		Polygon arrowHead = new Polygon();
		arrowHead.addPoint(0, 6 + extraSizeHeight);
		arrowHead.addPoint(-6 - extraSizeWidth, -1 - extraSizeHeight);
		arrowHead.addPoint(6 + extraSizeWidth, -1 - extraSizeHeight);

		double angle = Math.atan2(line.y2 - line.y1, line.x2 - line.x1);
		tx.translate(line.x2, line.y2);
		tx.rotate((angle - Math.PI / 2d));

		Graphics2D g = (Graphics2D) g2d.create();
		g.setTransform(tx);
		g.fill(arrowHead);
		g.dispose();
	}

	private DirectionArrow()
	{
	}
}
