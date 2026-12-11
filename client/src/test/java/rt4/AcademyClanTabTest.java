package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyClanTabTest {
	/** The tab's Clan Setup button is the Group Finder, and Clan Setup a gear above LootShare. */
	@Test
	public void clanSetupBecomesTheGroupFinderAndAGearOpensClanSetup() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[AcademyClanTab.IFACE + 1][];
			Component[] tab = new Component[AcademyClanTab.LOOTSHARE + 1];
			for (int i = 0; i < tab.length; i++) {
				tab[i] = new Component();
				tab[i].id = (AcademyClanTab.IFACE << 16) | i;
				tab[i].overlayer = -1;
			}
			tab[AcademyClanTab.SETUP].text = JagString.of("Clan Setup");
			tab[AcademyClanTab.SETUP].ops = new JagString[] {JagString.of("Clan Setup")};
			tab[AcademyClanTab.LOOTSHARE].baseX = 148;
			tab[AcademyClanTab.LOOTSHARE].baseWidth = 26;
			InterfaceList.components[AcademyClanTab.IFACE] = tab;
			AcademyClanTab.loaded(AcademyClanTab.IFACE);
			Component[] now = InterfaceList.components[AcademyClanTab.IFACE];
			assertEquals("Group Finder", now[AcademyClanTab.SETUP].text.toString());
			assertEquals("Group Finder", now[AcademyClanTab.SETUP].ops[0].toString());
			assertEquals("Clan Setup", now[AcademyClanTab.BUTTON].ops[0].toString());
			boolean gear = false;
			for (Component c : now) {
				gear |= c != null && c.spriteId == AcademyClanTab.GEAR;
			}
			assertTrue("the gear drawn over LootShare's button", gear);
		} finally {
			InterfaceList.components = saved;
		}
	}
}
