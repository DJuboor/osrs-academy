package rt4;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class AcademySummoningOrbTest {
	private static final int TAB = 662, PANEL = 1, LAYER = 2, BUTTON = 3, SHOW = 0x7ffff1;

	@Test
	public void theSpecialIsReadFromATabNotLookedAtYet() {
		Component[][] saved = InterfaceList.components;
		boolean[] savedLoaded = InterfaceList.interfaceLoaded;
		try {
			ClientScript show = new ClientScript(); // the tab's own script: unhide the panel and the special's layer
			show.opcodes = new int[] {0, 0, 2003, 0, 0, 2003, 21};
			show.intOperands = new int[] {0, TAB << 16 | PANEL, 0, 0, TAB << 16 | LAYER, 0, 0};
			ClientScriptList.scripts.put(show, SHOW);
			ClientScript name = new ClientScript(); // the special's script (774), which names the button: nothing here
			name.opcodes = new int[] {21};
			name.intOperands = new int[] {0};
			ClientScriptList.scripts.put(name, 774);
			Component[] tab = new Component[BUTTON + 1];
			for (int i = PANEL; i <= BUTTON; i++) {
				tab[i] = new Component();
				tab[i].id = TAB << 16 | i;
			}
			tab[PANEL].hidden = true; // as after a login: the tab's hooks have not run, nothing of it is shown
			tab[LAYER].hidden = true;
			tab[LAYER].overlayer = TAB << 16 | PANEL;
			tab[BUTTON].overlayer = TAB << 16 | LAYER;
			tab[BUTTON].onLoad = new Object[] {774};
			tab[BUTTON].onVarpTransmit = new Object[] {SHOW};
			InterfaceList.components = new Component[TAB + 1][];
			InterfaceList.interfaceLoaded = new boolean[TAB + 1];
			InterfaceList.interfaceLoaded[TAB] = true;
			InterfaceList.components[TAB] = tab;

			assertNull(AcademySummoningOrb.special());
			AcademySummoningOrb.runTabScripts();
			assertSame(tab[BUTTON], AcademySummoningOrb.special());
		} finally {
			ClientScriptList.scripts.clear();
			InterfaceList.components = saved;
			InterfaceList.interfaceLoaded = savedLoaded;
		}
	}
}
