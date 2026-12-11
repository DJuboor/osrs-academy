package net.runelite.client.ui.overlay.infobox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.Test;

public class InfoBoxOverlayTest
{
	@Test
	public void tooltipTagsMakeColouredLines()
	{
		// the Slayer task's tooltip, as SlayerPlugin writes it
		String tooltip = "<col=ff7700>Abyssal demons</col></br><col=ffff00>Pts:</col> 705</br><col=ffff00>Streak:</col> 14";
		BufferedImage image = new BufferedImage(400, 200, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		int lineHeight = graphics.getFontMetrics().getHeight();
		int rawWidth = graphics.getFontMetrics().stringWidth("<col=ff7700>Abyssal demons</col>");
		Dimension size = InfoBoxOverlay.drawTooltip(graphics, tooltip, 0, 0);
		graphics.dispose();

		assertEquals("three lines", 3 * lineHeight + 8, size.height);
		assertTrue("no tag is drawn as text", size.width < rawWidth);
		boolean orange = false;
		for (int x = 0; x < image.getWidth() && !orange; x++)
		{
			for (int y = 0; y < image.getHeight() && !orange; y++)
			{
				orange = (image.getRGB(x, y) & 0xffffff) == 0xff7700;
			}
		}
		assertTrue("the task's name in its colour", orange);
	}
}
