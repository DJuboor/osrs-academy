package net.runelite.client.plugins.barrows;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.OverlayLayer;
import org.junit.Test;

public class BarrowsTest {
	@Test
	public void brothersAreTheVarpsLowBits() {
		int varp = 3 << 17 | 1 << 16 | 0b100101; // 3 kills, chest opened, Ahrim, Guthan and Verac
		assertTrue(BarrowsBrothers.AHRIM.isKilled(varp));
		assertFalse(BarrowsBrothers.DHAROK.isKilled(varp));
		assertTrue(BarrowsBrothers.VERAC.isKilled(varp));
		assertEquals(3, BarrowsBrothers.killed(varp));
	}

	@Test
	public void killCountIsTheVarpFromBit17() {
		assertEquals(3, BarrowsBrotherSlainOverlay.killCount(3 << 17 | 1 << 16 | 0b100101));
		assertEquals(0, BarrowsBrotherSlainOverlay.killCount(0b111111));
	}

	@Test
	public void potentialIsTheChestsChanceOfABrothersItem() {
		assertEquals(0, BarrowsBrotherSlainOverlay.rewardPotential(0, 0), 0);
		assertEquals(2.0 / 392 - 1.0 / (392 * 392), BarrowsBrotherSlainOverlay.rewardPotential(1, 0), 1e-12);
		assertEquals(1 - Math.pow(101.0 / 102, 7), BarrowsBrotherSlainOverlay.rewardPotential(6, 100 | 0 << 16), 1e-12);
	}

	@Test
	public void potentialTakesTheWorldsDropDials() {
		// Express: x10, never past 1 in 4; six brothers roll 7 times at 10 in 102
		assertEquals(1 - Math.pow(92.0 / 102, 7), BarrowsBrotherSlainOverlay.rewardPotential(6, 1000 | 4 << 16), 1e-12);
		// x500 is held to the cap of 1 in 4
		assertEquals(1 - Math.pow(0.75, 7), BarrowsBrotherSlainOverlay.rewardPotential(6, 50000 | 4 << 16), 1e-12);
	}

	@Test
	public void osrsPotentialIsTheVarpLessOneOverTheMost() {
		assertEquals(0, BarrowsBrotherSlainOverlay.osrsPotential(0), 0);
		assertEquals(0, BarrowsBrotherSlainOverlay.osrsPotential(1), 0);
		assertEquals(668.0 / 1012, BarrowsBrotherSlainOverlay.osrsPotential(669), 1e-12);
		assertEquals(1, BarrowsBrotherSlainOverlay.osrsPotential(1013), 0);
	}

	@Test
	public void doorsAreVarp452sBits10To25() {
		assertEquals(10, BarrowsPlugin.doorBit(6716));
		assertEquals(25, BarrowsPlugin.doorBit(6731));
		assertEquals(10, BarrowsPlugin.doorBit(6735));
		assertEquals(25, BarrowsPlugin.doorBit(6750));
		assertEquals(-1, BarrowsPlugin.doorBit(6714)); // the open door a multiloc shows, not a tunnel door's own id
		assertEquals(-1, BarrowsPlugin.doorBit(6732));
		int varp = 1 << 7 | 1 << 12; // ladder bit 7, door 2 locked
		assertTrue(BarrowsPlugin.isDoorLocked(6718, varp));
		assertTrue(BarrowsPlugin.isDoorLocked(6737, varp));
		assertFalse(BarrowsPlugin.isDoorLocked(6716, varp));
	}

	@Test
	public void doorsDrawAboveTheSceneUnderTheInterfaces() throws Exception {
		// ABOVE_SCENE is clipped to the viewport and drawn before the interfaces (AcademyRuneLite.drawScene)
		Constructor<BarrowsDoorOverlay> c = BarrowsDoorOverlay.class.getDeclaredConstructor(Client.class, BarrowsPlugin.class, BarrowsConfig.class);
		c.setAccessible(true);
		assertEquals(OverlayLayer.ABOVE_SCENE, c.newInstance(null, null, null).getLayer());
	}
}
