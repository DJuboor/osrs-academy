package rt4;

import static org.junit.Assert.assertEquals;

import java.awt.Canvas;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.client.RuneLite;
import net.runelite.client.config.Keybind;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseWheelListener;
import net.runelite.client.util.HotkeyListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The mouse wheel and a typed letter reach a plugin's listeners before the game, as in RuneLite: what one consumes, the game does not get. */
public class AcademyInputTest {
	private final Canvas canvas = new Canvas();

	@Before
	public void run() throws Exception {
		Constructor<KeyManager> made = KeyManager.class.getDeclaredConstructor(Client.class, EventBus.class);
		made.setAccessible(true);
		instances().put(KeyManager.class, made.newInstance(null, new EventBus()));
		running(true);
	}

	@After
	public void end() throws Exception {
		running(false);
		instances().remove(KeyManager.class);
	}

	@Test
	public void aWheelTurnAListenerTakesIsNotTheGames() {
		int[] turned = {0};
		boolean[] takes = {true};
		MouseWheelListener l = e -> {
			turned[0] += e.getWheelRotation();
			if (takes[0]) {
				e.consume();
			}
			return e;
		};
		RuneLite.mouseManager().registerMouseWheelListener(0, l);
		JavaMouseWheel wheel = new JavaMouseWheel();
		wheel.mouseWheelMoved(turn(2));
		assertEquals(2, turned[0]);
		assertEquals(0, wheel.getRotation());
		takes[0] = false;
		wheel.mouseWheelMoved(turn(1));
		assertEquals(3, turned[0]);
		assertEquals(1, wheel.getRotation());
		RuneLite.mouseManager().unregisterMouseWheelListener(l);
	}

	@Test
	public void aHotkeysLetterIsNotTyped() {
		HotkeyListener l = new HotkeyListener(() -> new Keybind(KeyEvent.VK_J, 0)) {
		};
		RuneLite.keyManager().registerKeyListener(l);
		assertEquals(0, typed(KeyEvent.VK_J, 'j'));
		assertEquals(1, typed(KeyEvent.VK_K, 'k'));
	}

	/** How many characters the game gets of a key pressed, typed and let go. */
	private int typed(int code, char c) {
		int from = Keyboard.typedQueueWriterIndex, chars = 0;
		Keyboard.instance.keyPressed(new KeyEvent(canvas, KeyEvent.KEY_PRESSED, 0, 0, code, c));
		Keyboard.instance.keyTyped(new KeyEvent(canvas, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, c));
		Keyboard.instance.keyReleased(new KeyEvent(canvas, KeyEvent.KEY_RELEASED, 0, 0, code, c));
		for (int i = from; i != Keyboard.typedQueueWriterIndex; i = i + 1 & 0x7F) {
			chars += Keyboard.typedCharQueue[i] == c ? 1 : 0;
		}
		return chars;
	}

	private MouseWheelEvent turn(int by) {
		return new MouseWheelEvent(canvas, MouseEvent.MOUSE_WHEEL, 0, 0, 10, 10, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, by);
	}

	@SuppressWarnings("unchecked")
	private static Map<Class<?>, Object> instances() throws Exception {
		return (Map<Class<?>, Object>) field("instances").get(null);
	}

	private static void running(boolean is) throws Exception {
		field("running").set(null, is);
	}

	private static Field field(String name) throws Exception {
		Field f = RuneLite.class.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}
}
