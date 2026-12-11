package net.runelite.client.plugins.playerindicators;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlayerIndicatorsOverlayTest {
	/** 530 draws a skull at anchor - 30 .. anchor - 5 and a prayer icon 25 px above it: the name clears the top one. */
	@Test
	public void nameSitsAboveTheSkullAndThePrayerIcon() {
		assertEquals(200 - 30 - 2, PlayerIndicatorsOverlay.aboveHeadIcons(200, 1));
		assertEquals(200 - 55 - 2, PlayerIndicatorsOverlay.aboveHeadIcons(200, 2));
	}
}
