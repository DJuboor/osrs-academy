package net.runelite.client.plugins.fairyring;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FairyRingPluginTest
{
	@Test
	public void dialsShowTheWorldsDestination()
	{
		assertEquals("Asgarnia: Mudskipper Point", FairyRingPlugin.destination("AIQ"));
		assertEquals("Invalid location", FairyRingPlugin.destination("BJR")); // the world sends it nowhere
		assertEquals("Invalid location", FairyRingPlugin.destination("AIP"));
	}

	@Test
	public void searchFindsCodePlaceAndTags()
	{
		assertTrue(FairyRingPlugin.matches("", "AIQ", "Asgarnia: Mudskipper Point"));
		assertTrue(FairyRingPlugin.matches("aiq", "AIQ", "Asgarnia: Mudskipper Point"));
		assertTrue(FairyRingPlugin.matches("mudskipper", "AIQ", "Asgarnia: Mudskipper Point"));
		assertTrue(FairyRingPlugin.matches("falo", "CJR", "Kandarin: Sinclair Mansion"));
		assertTrue(FairyRingPlugin.matches("grand exchange", "DKR", "Misthalin: Edgeville")); // RuneLite's OSRS name
		assertFalse(FairyRingPlugin.matches("canifis", "AIQ", "Asgarnia: Mudskipper Point"));
	}
}
