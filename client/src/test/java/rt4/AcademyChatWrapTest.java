package rt4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * A chat message wider than the chat box wraps onto the next line. The chat box here is 530's own shape (100 text
 * slots 484 wide, 14 px apart, in a scrolling layer 113 high), filled as script 84 fills it; the font is 6 px a letter.
 */
public class AcademyChatWrapTest {
	private static final int CHAT = 137, LINES = 56, BAR = 57, FIRST = 58, SLOTS = 100, VIEW = 113, FONT = 495;
	private final Component[][] components = InterfaceList.components;
	private final java.util.function.Consumer<HookRequest> run = AcademyChatWrap.run;
	private final int scroll = VarcDomain.varcs[7], size = VarcDomain.varcs[8];
	private final List<Object[]> scripts = new ArrayList<>();
	private Component[] chat;

	@Before
	public void chatBox() {
		byte[] metrics = new byte[257];
		Arrays.fill(metrics, (byte) 6);
		metrics[256] = 12;
		Component.fonts.put(new SoftwareFont(metrics), FONT);
		chat = new Component[FIRST + SLOTS];
		for (int i = 0; i < chat.length; i++) {
			chat[i] = new Component();
			chat[i].id = CHAT << 16 | i;
		}
		Component layer = chat[LINES];
		layer.type = 0;
		layer.baseWidth = layer.width = 488;
		layer.baseHeight = layer.height = VIEW;
		for (int i = 0; i < SLOTS; i++) {
			Component slot = chat[FIRST + i];
			slot.type = 4;
			slot.font = FONT;
			slot.overlayer = layer.id;
			slot.baseX = slot.x = 3;
			slot.baseY = slot.y = i * 14;
			slot.baseWidth = slot.width = 484;
			slot.baseHeight = slot.height = 14;
			slot.text = JagString.EMPTY;
		}
		InterfaceList.components = new Component[CHAT + 1][];
		InterfaceList.components[CHAT] = chat;
		AcademyChatWrap.run = request -> scripts.add(request.arguments);
	}

	@After
	public void back() {
		InterfaceList.components = components;
		AcademyChatWrap.run = run;
		VarcDomain.varcs[7] = scroll;
		VarcDomain.varcs[8] = size;
	}

	/** Script 84's run: these messages, newest last, in the bottom slots it uses, the layer 14 px a message, at the bottom. */
	private void script84(String... messages) {
		int n = messages.length;
		for (int i = 0; i < n; i++) {
			chat[FIRST + i].text = JagString.of(messages[i]);
		}
		chat[FIRST + n].text = JagString.EMPTY;
		Component layer = chat[LINES];
		layer.scrollMaxV = n * 14 + 2;
		AcademyChatWrap.scrollSizeSet(layer);
		layer.scrollY = Math.max(0, layer.scrollMaxV - VIEW);
	}

	private static String letters(int n) {
		char[] c = new char[n];
		Arrays.fill(c, 'a');
		for (int i = 9; i < n; i += 10) {
			c[i] = ' '; // a word every ten letters, where a line may break
		}
		return new String(c);
	}

	@Test
	public void shortLinesStayAsTheGameLaysThemOut() {
		script84("You swing your pickaxe at the rock.", "You manage to mine some tin.", "Hero: hello");
		AcademyChatWrap.update();
		for (int i = 0; i < SLOTS; i++) {
			assertEquals(i * 14, chat[FIRST + i].baseY);
			assertEquals(14, chat[FIRST + i].baseHeight);
		}
		assertEquals(3 * 14 + 2, chat[LINES].scrollMaxV);
		assertEquals(0, chat[LINES].scrollY);
	}

	@Test
	public void aLongLineTakesTheRowsItNeedsAndTheNewestStaysInSight() {
		String[] lines = new String[12];
		for (int i = 0; i < lines.length; i++) {
			lines[i] = "line " + i;
		}
		lines[9] = letters(100); // 600 px wide in a 484 px slot: two rows
		script84(lines);
		AcademyChatWrap.update();
		assertEquals(9 * 14, chat[FIRST + 9].baseY);
		assertEquals(28, chat[FIRST + 9].baseHeight);
		assertEquals(14, chat[FIRST + 9].vpadding);
		assertEquals(10 * 14 + 14, chat[FIRST + 10].baseY);
		assertEquals(11 * 14 + 14, chat[FIRST + 11].baseY);
		int content = 13 * 14 + 2;
		assertEquals(content, chat[LINES].scrollMaxV);
		assertEquals(content - VIEW, chat[LINES].scrollY);
		assertEquals(content - VIEW, VarcDomain.varcs[7]);
		assertEquals(content, VarcDomain.varcs[8]);
		assertEquals(1, scripts.size());
		assertEquals(Arrays.asList(72, CHAT << 16 | BAR, CHAT << 16 | LINES, content - VIEW), Arrays.asList(scripts.get(0)));
		// nothing new: nothing moves, the scroll bar script does not run again
		AcademyChatWrap.update();
		assertEquals(1, scripts.size());
		// a third row when the slot narrows (a narrower chat): the slots under it move down again
		chat[FIRST + 9].width = chat[FIRST + 9].baseWidth = 240;
		AcademyChatWrap.update();
		assertEquals(14 * 3, chat[FIRST + 9].baseHeight);
		assertEquals(10 * 14 + 28, chat[FIRST + 10].baseY);
	}

	@Test
	public void aPlayerReadingOlderLinesKeepsTheirPlaceAsMessagesCome() {
		String[] lines = new String[21];
		for (int i = 0; i < lines.length; i++) {
			lines[i] = i == 5 ? letters(100) : "line " + i;
		}
		script84(Arrays.copyOf(lines, 20));
		AcademyChatWrap.update();
		// a new message: script 84 lays out 21 messages its way, one row each, and puts the view where it likes
		script84(lines);
		Component layer = chat[LINES];
		layer.scrollY = 30;
		int fromBottom = layer.scrollMaxV - layer.scrollY;
		AcademyChatWrap.update();
		assertEquals(22 * 14 + 2, layer.scrollMaxV);
		assertEquals(fromBottom, layer.scrollMaxV - layer.scrollY);
		assertEquals(5 * 14, chat[FIRST + 5].baseY);
		assertEquals(28, chat[FIRST + 5].baseHeight);
		assertEquals(20 * 14 + 14, chat[FIRST + 20].baseY);
	}

	@Test
	public void scrollPositionsStayInTheLayer() {
		assertEquals(0, AcademyChatWrap.keepFromBottom(44, 0, 72, VIEW)); // all of it fits
		assertEquals(300 - VIEW, AcademyChatWrap.keepFromBottom(286, 286 - VIEW, 300, VIEW)); // at the bottom: stays there
		assertEquals(14, AcademyChatWrap.keepFromBottom(286, 0, 300, VIEW)); // at the top: as far from the bottom as before
		assertEquals(200 - VIEW, AcademyChatWrap.keepFromBottom(44, 0, 200, VIEW)); // grew past the view: the bottom
	}
}
