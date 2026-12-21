package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The Portal Nexus window laid out from the world's text (the server's PortalNexus.data). */
public class AcademyPortalNexusTest {
	private Component[][] saved;

	@Before
	public void loaded() {
		saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		InterfaceList.components[AcademyPortalNexus.IFACE] = new Component[0];
		AcademyPortalNexus.loaded(AcademyPortalNexus.IFACE);
	}

	@After
	public void restore() {
		InterfaceList.components = saved;
	}

	@Test
	public void theTeleportMenuKeysEachSlotWithItsSpellIcon() {
		AcademyPortalNexus.layout("T|45721|8|Lumbridge|0|||1256~Mind Altar|27~Varrock,30~Lumbridge|23");
		assertFalse(AcademyPortalNexus.teleport.hidden);
		assertTrue(AcademyPortalNexus.config.hidden);
		assertEquals(45721, AcademyPortalNexus.model.modelId);
		assertEquals("<col=ffffff>1:</col> Varrock", AcademyPortalNexus.tele.texts[0].text.toString());
		assertEquals("<col=ffffff>2:</col> Lumbridge", AcademyPortalNexus.tele.texts[1].text.toString());
		assertEquals(SpriteLoader.OSRS_BASE + 30, AcademyPortalNexus.tele.icons[1].spriteId);
		assertTrue(AcademyPortalNexus.tele.texts[2].hidden);
		assertTrue(AcademyPortalNexus.overlay.hidden);
	}

	@Test
	public void lastDestinationRequiresATeleportAndStaysOutOfScryMode() {
		String data = "T|45721|8|Lumbridge|0|||1256~Mind Altar|27~Varrock,30~Lumbridge|23";
		Component hit = AcademyPortalNexus.ui.all[AcademyPortalNexus.LAST];
		AcademyPortalNexus.layout(data);
		assertTrue(hit.hidden);
		AcademyPortalNexus.layout(data + "|Varrock");
		assertFalse(hit.hidden);
		assertEquals("Teleport to Varrock", hit.ops[0].toString());
		AcademyPortalNexus.layout(data.replace("|0|", "|1|") + "|Varrock");
		assertTrue(hit.hidden);
	}

	@Test
	public void addingAsksForTheRunesAsItems() {
		AcademyPortalNexus.layout("C|45720|4||0|a0|add:563*1000,554*1000,556*3000|27~Varrock|30~Lumbridge|23");
		assertFalse(AcademyPortalNexus.config.hidden);
		assertEquals("Available 1/23", AcademyPortalNexus.availHeader.text.toString());
		assertEquals("Slots 1/4", AcademyPortalNexus.slotsHeader.text.toString());
		assertEquals("None set", AcademyPortalNexus.leftName.text.toString());
		assertFalse(AcademyPortalNexus.overlay.hidden);
		assertEquals(563, AcademyPortalNexus.costs[0].objId);
		assertEquals(3000, AcademyPortalNexus.costs[2].objCount);
		assertTrue(AcademyPortalNexus.costs[3].hidden);
	}
}
