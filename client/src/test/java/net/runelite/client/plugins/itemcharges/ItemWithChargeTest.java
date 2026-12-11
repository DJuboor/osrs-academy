package net.runelite.client.plugins.itemcharges;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ItemWithChargeTest {
	private static void assertCharges(ItemChargeType type, int charges, String name, boolean drinkable) {
		assertEquals(name, new ItemWithCharge(type, charges), ItemWithCharge.forName(name, drinkable));
	}

	@Test
	public void chargesComeFromThisWorldsNames() {
		assertCharges(ItemChargeType.TELEPORT, 4, "Amulet of glory(4)", false);
		assertCharges(ItemChargeType.TELEPORT, 3, "Amulet of glory(t3)", false);
		assertCharges(ItemChargeType.TELEPORT, 8, "Games necklace(8)", false);
		assertCharges(ItemChargeType.TELEPORT, 5, "Digsite pendant (5)", false);
		assertCharges(ItemChargeType.FUNGICIDE_SPRAY, 7, "Fungicide spray 7", false);
		assertCharges(ItemChargeType.WATERSKIN, 0, "Waterskin(0)", true);
		assertCharges(ItemChargeType.SACK, 10, "Potatoes(10)", false);
		assertCharges(ItemChargeType.GUTHIX_REST, 2, "Guthix rest(2)", true);
		assertCharges(ItemChargeType.POTION, 3, "Prayer potion(3)", true);
	}

	/** The helmet moved from the Construction hood to the Max hood, and the Construction hood kept the count. */
	@Test
	public void theHoodCountIsDrawnOnlyOnTheHoodThatHoldsTheRing() {
		assertEquals("Max hood", ItemChargePlugin.hoodNamed("Your Max hood's ring of slaying has 99 teleport charges left."));
		assertEquals("Construct. hood", ItemChargePlugin.hoodNamed("You take the slayer helmet out of your Construct. hood."));
		assertEquals("Fire max hood", ItemChargePlugin.hoodNamed("You add 4 charges to your Fire max hood's ring; it has 20."));
		assertNull(ItemChargePlugin.hoodNamed("Your helmet's ring of slaying has 3 teleport charges left."));
		org.junit.Assert.assertFalse(ItemChargePlugin.hoodHolds("Max hood", "Construct. hood"));
		org.junit.Assert.assertTrue(ItemChargePlugin.hoodHolds("Max hood", "Max hood"));
		org.junit.Assert.assertTrue(ItemChargePlugin.hoodHolds(null, "Max hood"));
	}

	@Test
	public void unchargedAndUndrinkableItemsHaveNone() {
		assertNull(ItemWithCharge.forName("Amulet of glory", false));
		assertNull(ItemWithCharge.forName("Amulet of glory(t)", false));
		assertNull(ItemWithCharge.forName("Black mask (4)", false)); // not a type RuneLite counts, and not drunk
		assertNull(ItemWithCharge.forName("Bronze arrow(p)", false));
	}
}
