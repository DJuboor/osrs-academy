package net.runelite.client.plugins.statusbars;

import static org.junit.Assert.assertEquals;

import java.awt.Color;
import java.awt.image.BufferedImage;
import net.runelite.client.util.ImageUtil;
import org.junit.Test;

public class StatusBarsOverlayTest
{
	@Test
	public void hitpointsBarIsGreenWhilePoisoned()
	{
		assertEquals(new Color(0, 145, 0, 150), StatusBarsOverlay.healthColor(1));
		assertEquals("a poison's severity", new Color(0, 145, 0, 150), StatusBarsOverlay.healthColor(20));
		assertEquals(new Color(225, 35, 0, 125), StatusBarsOverlay.healthColor(0));
	}

	@Test
	public void poisonedHeartShips()
	{
		BufferedImage heart = ImageUtil.loadImageResource(StatusBarsOverlay.class, StatusBarsOverlay.POISON_HEART);
		assertEquals(15, heart.getWidth());
		assertEquals(14, heart.getHeight());
	}
}
