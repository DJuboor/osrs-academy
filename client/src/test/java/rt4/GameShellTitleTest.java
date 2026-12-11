package rt4;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GameShellTitleTest {

	/** The window says OSRS Academy and the world, as RuneLite's "RuneLite - name"; only a home build names its host. */
	@Test
	public void titleNamesTheGameAndWorld() {
		assertEquals("OSRS Academy", GameShell.windowTitle(null, null, null));
		assertEquals("OSRS Academy - Express", GameShell.windowTitle("Express", null, ""));
		assertEquals("OSRS Academy - Express - Zander", GameShell.windowTitle("Express", null, "Zander"));
		assertEquals("OSRS Academy - Testing (192.0.2.7) - Zander", GameShell.windowTitle("Testing", "192.0.2.7", "Zander"));
	}
}
