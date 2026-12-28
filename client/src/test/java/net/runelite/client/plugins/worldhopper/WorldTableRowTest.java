package net.runelite.client.plugins.worldhopper;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WorldTableRowTest {
	@Test
	public void theActivityKeepsToOneLineWithItsParenthesisRed() {
		assertEquals("<html><nobr>Trial <font color='#ff3030'>(recorded)</font></nobr></html>", WorldTableRow.activityText("Trial (recorded)"));
		assertEquals("<html><nobr>Normal &amp; more</nobr></html>", WorldTableRow.activityText("Normal & more"));
	}
}
