package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.ModifierlessKeybind;
import org.junit.Test;

public class AcademyPhonePluginsTest {
	/** A key setting on the phone is typed by the name the desktop's key field shows: keys, modifiers, none. */
	@Test
	public void aKeyIsTypedByItsName() {
		assertEquals(new Keybind(KeyEvent.VK_F5, 0), AcademyPhonePlugins.keybind("F5", false));
		assertEquals(new Keybind(KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK), AcademyPhonePlugins.keybind("ctrl + Shift+w", false));
		assertEquals(new Keybind(KeyEvent.VK_ESCAPE, 0), AcademyPhonePlugins.keybind("Esc", false));
		assertEquals(Keybind.SHIFT, AcademyPhonePlugins.keybind("Shift", false));
		assertEquals(Keybind.NOT_SET, AcademyPhonePlugins.keybind("  ", false));
		assertEquals(new ModifierlessKeybind(KeyEvent.VK_SPACE, 0), AcademyPhonePlugins.keybind("Alt+Space", true));
		assertNull(AcademyPhonePlugins.keybind("Banana", false));
		// what the sheet shows for a key types it back
		Keybind k = new Keybind(KeyEvent.VK_PAGE_UP, InputEvent.ALT_DOWN_MASK);
		assertEquals(k, AcademyPhonePlugins.keybind(k.toString(), false));
	}
}
