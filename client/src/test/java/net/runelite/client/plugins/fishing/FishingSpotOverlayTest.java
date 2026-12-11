package net.runelite.client.plugins.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import net.runelite.api.Point;
import org.junit.Test;

public class FishingSpotOverlayTest
{
	@Test
	public void iconSitsAboveTheMoveTimerPie()
	{
		Point pie = new Point(200, 300);
		int iconHeight = 32;
		int pieTop = pie.getY() - FishingSpotOverlay.PIE_DIAMETER / 2;

		// centred on the spot (low logical height, as this world's spots): lifted clear of the pie, x kept
		Point lifted = FishingSpotOverlay.iconAbovePie(new Point(182, 290), iconHeight, pie);
		assertEquals(182, lifted.getX());
		assertEquals(pieTop - FishingSpotOverlay.ICON_GAP, lifted.getY() + iconHeight);

		// already well above (zoomed in): left where it is
		Point high = new Point(182, 200);
		assertEquals(high, FishingSpotOverlay.iconAbovePie(high, iconHeight, pie));
		assertTrue(high.getY() + iconHeight < pieTop);
	}
}
