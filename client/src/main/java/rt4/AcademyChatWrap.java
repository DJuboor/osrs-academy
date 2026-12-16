package rt4;

/**
 * A chat message wider than the chat box wraps onto the next line, as OSRS's chat box does, instead of running off
 * the box's right edge.
 *
 * 530's chat box (137) is 100 one-line text slots (137:58-157, 484 wide, one 14 px row apart) in a scrolling layer
 * (137:56). Chat script 84 writes the messages into the slots, newest at the bottom, and makes the layer 14 px a
 * message tall. A text one row high never wraps (Font.renderParagraphAlpha wraps only in a box at least two lines
 * high), so a long message would run off the edge. Each frame, before the interfaces are drawn, every shown slot gets as
 * many rows as its text needs at the slot's own width, the slots under it move down, the layer grows to match, and
 * the view keeps its distance from the bottom, so the newest line stays in sight as before. The scroll bar is sized
 * again by the game's own script 72. Script 84 is not changed: it still sizes the layer its way, which the hook in
 * ScriptRunner's set-scroll-size opcode notes, and each frame starts again from there.
 */
public final class AcademyChatWrap {
	static final int CHAT = 137, LINES = 56, BAR = 57, FIRST = 58, SLOTS = 100;
	/** One chat row, and the space script 84 leaves under the last one. */
	static final int ROW = 14, PAD = 2;
	/** The game's scroll bar script (bar, layer, scroll position), and the chat's scroll position and size varcs. */
	static final int SCRIPT_SCROLLBAR = 72, VARC_SCROLL = 7, VARC_SCROLL_SIZE = 8;

	/** The chat box's components the slots' order was read from, and the slots, top row first. */
	private static Component[] seen;
	private static Component[] order;
	/** The rows each slot was given, and the text (as the script set it) and width they were counted for. */
	private static int[] rows = new int[SLOTS];
	private static JagString[] counted = new JagString[SLOTS];
	private static int[] countedWidth = new int[SLOTS];
	/** The layer's height as script 84 last set it (-1: not yet), and whether it set it since the last frame. */
	private static int scriptSize = -1;
	private static boolean scriptRan;
	/** Runs a script (the scroll bar's); tests catch it. */
	static java.util.function.Consumer<HookRequest> run = request -> ScriptRunner.run(2000000, request);

	private AcademyChatWrap() {
	}

	/** ScriptRunner: a script set a layer's scroll size; the chat layer's is script 84's one row a message. */
	public static void scrollSizeSet(Component layer) {
		if (layer != null && layer.id == (CHAT << 16 | LINES) && layer.createdComponentId == -1) {
			scriptSize = layer.scrollMaxV;
			scriptRan = true;
		}
	}

	/** Every frame, before the interfaces are drawn. */
	public static void update() {
		Component[] chat = InterfaceList.components.length > CHAT ? InterfaceList.components[CHAT] : null;
		if (chat == null || chat.length < FIRST + SLOTS || chat[LINES] == null || chat[BAR] == null) {
			return;
		}
		if (chat != seen) {
			if (!readOrder(chat)) {
				return;
			}
			seen = chat;
			scriptRan = scriptSize >= 0;
		}
		if (scriptSize < 0) {
			return;
		}
		int shown = Math.max(0, Math.min(SLOTS, (scriptSize - PAD) / ROW));
		boolean changed = scriptRan;
		for (int i = 0; i < shown; i++) {
			Component slot = order[i];
			if (slot.text != counted[i] || slot.width != countedWidth[i]) {
				Font font = slot.getFont(Sprites.nameIcons);
				if (font == null) {
					return; // its font is still loading: next frame
				}
				JagString text = shownText(slot);
				counted[i] = slot.text;
				countedWidth[i] = slot.width;
				rows[i] = text == null || slot.width <= 0 ? 1 : Math.max(1, font.getParagraphLineCount(text, slot.width));
				changed = true;
			}
		}
		if (!changed) {
			return;
		}
		scriptRan = false;
		Component layer = chat[LINES];
		int[] tops = tops(rows, shown);
		for (int i = 0; i < SLOTS; i++) {
			Component slot = order[i];
			int r = i < shown ? rows[i] : 1;
			int y = tops[Math.min(i, shown)] + (i < shown ? 0 : (i - shown) * ROW);
			if (slot.baseY != y || slot.baseHeight != r * ROW) {
				slot.baseY = y;
				slot.baseHeight = r * ROW;
				slot.vpadding = ROW; // wrapped lines one chat row apart, as the messages are
				InterfaceList.update(slot);
				InterfaceList.redraw(slot);
			}
		}
		int size = tops[shown] + PAD;
		int scroll = keepFromBottom(layer.scrollMaxV, layer.scrollY, size, layer.height);
		layer.scrollMaxV = size;
		layer.scrollY = scroll;
		VarcDomain.varcs[VARC_SCROLL] = scroll;
		VarcDomain.varcs[VARC_SCROLL_SIZE] = size;
		InterfaceList.redraw(layer);
		HookRequest bar = new HookRequest();
		bar.source = chat[BAR];
		bar.arguments = new Object[] {SCRIPT_SCROLLBAR, chat[BAR].id, layer.id, scroll};
		run.accept(bar);
	}

	/** The slots as script 84 fills them: by their own rows in the cache, top first. False when they are not text. */
	private static boolean readOrder(Component[] chat) {
		Component[] slots = new Component[SLOTS];
		for (int i = 0; i < SLOTS; i++) {
			Component c = chat[FIRST + i];
			if (c == null || c.type != 4) {
				return false;
			}
			slots[i] = c;
		}
		java.util.Arrays.sort(slots, (a, b) -> Integer.compare(a.baseY, b.baseY));
		order = slots;
		java.util.Arrays.fill(counted, null);
		return true;
	}

	/** The text a slot draws (Cs1ScriptRunner's type 4), which is what wraps. */
	private static JagString shownText(Component slot) {
		return slot.text == null ? null : AcademyChat.styleLine(slot, slot.text);
	}

	/** Each slot's top for these row counts, and the bottom of the last shown one at [shown]. */
	static int[] tops(int[] rows, int shown) {
		int[] tops = new int[shown + 1];
		for (int i = 0; i < shown; i++) {
			tops[i + 1] = tops[i] + rows[i] * ROW;
		}
		return tops;
	}

	/** The scroll position that keeps the view as far from the bottom in the new size as it was in the old one. */
	static int keepFromBottom(int oldSize, int oldScroll, int newSize, int view) {
		int fromBottom = Math.max(0, oldSize - oldScroll);
		return Math.max(0, Math.min(newSize - view, newSize - fromBottom));
	}
}
