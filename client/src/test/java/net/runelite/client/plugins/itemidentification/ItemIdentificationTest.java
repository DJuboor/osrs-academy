package net.runelite.client.plugins.itemidentification;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ItemIdentificationTest
{
	/** RuneLite's names on 530's ids, and the academy's arrows. */
	@Test
	public void seedsHerbsAndArrowsAreNamedBy530sIds()
	{
		assertEquals("R", ItemIdentification.get(5295).shortName); // ranarr seed
		assertEquals(ItemIdentification.Type.HERB, ItemIdentification.get(207).type); // grimy ranarr
		assertEquals("RUN", ItemIdentification.get(892).shortName); // rune arrow
		assertEquals("its poisoned ones with it", ItemIdentification.RUNE_ARROW, ItemIdentification.get(5627));
	}

	/** "K" for kwuarm, "TOA", "RUN" and "MEL" for watermelon; four letters. */
	@Test
	public void theShortLabelIsFourReadableLetters()
	{
		assertEquals("KWUA", ItemIdentification.get(5299).label()); // kwuarm seed
		assertEquals("TOAD", ItemIdentification.get(5296).label()); // toadflax seed
		assertEquals("RUNE", ItemIdentification.get(892).label()); // rune arrow
		assertEquals("RUNE", ItemIdentification.get(451).label()); // runite ore
		assertEquals("MELN", ItemIdentification.get(5321).label()); // watermelon seed
		assertEquals("POTA", ItemIdentification.get(5318).label()); // potato seed
		assertEquals("RuneLite's own where it has four", "DWEL", ItemIdentification.DWELLBERRY_SEED.label());
		assertEquals("a three-letter name stays whole", "OAK", ItemIdentification.OAK_LOG.label());
		java.util.Map<String, ItemIdentification> seen = new java.util.HashMap<>();
		for (ItemIdentification i : ItemIdentification.values())
		{
			String label = i.label();
			int whole = i.medName.replace(" ", "").length();
			assertTrue(i + " " + label, label.length() <= 5 && label.length() >= Math.min(3, whole));
			// two kinds of one type never share a label (a mix and its potion do: the same name)
			ItemIdentification other = seen.put(i.type + label, i);
			assertTrue(i + " and " + other + " are both " + label, other == null || other.medName.equals(i.medName));
		}
	}

	@Test
	public void bankTabIconsAreNotNamed()
	{
		assertTrue(ItemIdentificationOverlay.bankTabIcon(762 << 16 | 40));
		assertTrue(ItemIdentificationOverlay.bankTabIcon(762 << 16 | 26));
		assertTrue("the bank's items are", !ItemIdentificationOverlay.bankTabIcon(762 << 16 | 73));
		assertTrue(!ItemIdentificationOverlay.bankTabIcon(763 << 16 | 40));
	}

	@Test
	public void noIdIsALabObj()
	{
		// the academy's own objs start at 14659 (the rune pouch): an OSRS-only id there would name another item
		for (ItemIdentification i : ItemIdentification.values())
		{
			for (int id : i.itemIDs)
			{
				assertTrue(i + " " + id, id < 14659);
			}
		}
	}
}
