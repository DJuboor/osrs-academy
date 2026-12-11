package rt4;

/**
 * academy: the bank booth's Grand Exchange collection box (109) with the world's eight offer slots, as OSRS's box: four
 * slots a row in two rows. 530's box has six, each a group of components its scripts reach through enums 1079-1082
 * (the slot's collect inventory, item layer, text layer and members lock) and draws in a loop over slots 0-5 (script
 * 657) when inventories 523-528 change (the trigger script 654 sets). When 109 loads, slots 6 and 7 get groups of
 * their own (decoded again from slot 3's: COPY_FIRST..COPY_FIRST+4), the window widens by a column, and the slots move
 * into rows of four; the enums answer for slots 6 and 7 (inventories 529 and 530, the world's 523 + slot) and the two
 * scripts are patched to loop over and listen for eight. The world handles the new item layers' clicks (60 and 65).
 *
 * While the world says it handles it (VARP_ACADEMY, the server's OsrsExchange's collection box), OSRS's box (its interface 402)
 * is drawn over 530's: a 460 x 247 stone window titled "Collection Box" with the close button, eight slot boxes in two
 * rows (Buy, Sell or Empty over the slot's two collect boxes), and Inventory and Bank under them, which collect every
 * slot. A collect box's left click takes it to the inventory; its menu has Collect to inventory and Collect to bank.
 * Slots past the world's offer count are greyed, as OSRS greys a free player's members slots. The clickable parts take
 * the ids the world knows (INVENTORY, BANK, SQUARE..SQUARE+15); what is drawn comes from 530's own state, the offers
 * (StockMarketManager) and the collect inventories 523+slot.
 */
public final class AcademyCollectBox {
	static final int BOX = 109;
	private static final int OLD = 58; // 530's components
	static final int SLOTS = 8;
	/** Slot 3's group: background, border, item layer, text layer and the text layer's child. */
	private static final int COPY_FIRST = 34, GROUP = 5;
	/** Each slot's top-left component in 530's layout, and the components its group spans. */
	private static final int[] GROUP_FIRST = {16, 21, 26, 34, 42, 50}, GROUP_END = {21, 26, 34, 42, 50, 58};
	/** The item and text layers of slots 6 and 7, as the enums give them. */
	static final int[] ITEM_LAYER = {OLD + 2, OLD + GROUP + 2}, TEXT_LAYER = {OLD + 4, OLD + GROUP + 4};
	private static final int ENUM_INV = 1079, ENUM_ITEM = 1080, ENUM_TEXT = 1081, FIRST_INV = 523;
	private static final int SCRIPT_TRIGGERS = 654, SCRIPT_LOOP = 657;
	/** A column of slots: 116 pixels; the window grows by one and stays centred. */
	private static final int COLUMN = 116, ROW = 90, LEFT = 88 - COLUMN / 2, TOP = 95;
	/** The frame's parts that stretch with the window, that sit on its left and on its right. */
	private static final int[] STRETCH = {0, 1, 5, 6, 10, 15}, LEFT_PARTS = {2, 3, 7, 11, 14}, RIGHT_PARTS = {4, 8, 9, 12, 13};

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != BOX) {
			return;
		}
		Component[] old = InterfaceList.components[BOX];
		if (old == null || old.length != OLD) {
			return; // not the 109 this was laid out against
		}
		Component[] all = java.util.Arrays.copyOf(old, OLD + 2 * GROUP);
		for (int s = 0; s < 2; s++) {
			int first = OLD + s * GROUP;
			for (int i = 0; i < GROUP; i++) {
				byte[] data = InterfaceList.interfaceProvider.fetchFile(BOX, COPY_FIRST + i);
				if (data == null || data[0] != -1) {
					return;
				}
				Component c = new Component();
				c.id = BOX << 16 | first + i;
				c.decodeIf3(new Buffer(data));
				if (c.overlayer != -1) {
					c.overlayer = BOX << 16 | first + (c.overlayer & 0xFFFF) - COPY_FIRST;
				}
				all[first + i] = c;
			}
		}
		for (int i : STRETCH) {
			widen(all[i]);
		}
		for (int i : LEFT_PARTS) {
			move(all[i], -COLUMN / 2, 0);
		}
		for (int i : RIGHT_PARTS) {
			move(all[i], COLUMN / 2, 0);
		}
		for (int slot = 0; slot < SLOTS; slot++) {
			int first = slot < 6 ? GROUP_FIRST[slot] : OLD + (slot - 6) * GROUP;
			int end = slot < 6 ? GROUP_END[slot] : first + GROUP;
			int dx = x(slot) - all[first].baseX + (all[first].type == 3 ? 5 : 0); // the background sits 5 in from the border
			int dy = y(slot) - all[first].baseY + (all[first].type == 3 ? 5 : 0);
			for (int i = first; i < end; i++) {
				if (all[i] != null && all[i].overlayer == -1) {
					move(all[i], dx, dy);
				}
			}
		}
		InterfaceList.components[BOX] = all;
		build(all);
	}

	// ---- OSRS's box over 530's ----

	private static final int VARP_ACADEMY = 3425, HANDLED = 1; // the server's OsrsExchange.VARP
	static final int INVENTORY = OLD + 2 * GROUP, BANK = INVENTORY + 1, SQUARE = BANK + 1, CLOSE_HIT = SQUARE + 2 * SLOTS; // 68, 69, 70..85 (slot * 2 + box), 86
	/** The world's offer slots: OSRS's eight (the server's OsrsExchange.SLOTS); slots past it are greyed. */
	static final int OFFER_SLOTS = 8;
	private static final int W = 460, H = 247, SLOT_W = 100, SLOT_H = 74, BUTTON_W = 85, BUTTON_H = 22;
	private static final int FACE = 31010, FACE_SLOT = 31011; // composed from OSRS's pieces
	private static final int CLOSE = 535, ITEM_BOX = 1120, BUTTON = 812, BUTTON_OVER = 813;
	private static AcademyOsrsUi ui;
	private static Component root, close;
	private static final Component[] title = new Component[SLOTS], grey = new Component[SLOTS], buttons = new Component[2];
	private static final Component[][] items = new Component[SLOTS][2];

	private static void build(Component[] all) {
		ui = new AcademyOsrsUi(BOX, all, CLOSE_HIT + 1, 120);
		root = ui.layer(null, 0, 0, 512, 334);
		Component window = ui.layer(root, (512 - W) / 2, (334 - H) / 2, W, H); // centred, as OSRS's
		ui.anchor(ui.sprite(window, FACE, 0, 0, W, H));
		ui.text(window, 0, 7, W, 20, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of("Collection Box");
		close = ui.sprite(window, AcademyOsrsUi.osrs(CLOSE), W - 33, 6, 26, 23);
		ui.hit(CLOSE_HIT, window, W - 33, 6, 26, 23, "Close");
		for (int slot = 0; slot < SLOTS; slot++) {
			// OSRS's places: 15 and 125 in from either side, rows at 44 and 128
			int col = slot % 4, x = col < 2 ? 15 + col * 110 : W - 15 - SLOT_W - (3 - col) * 110;
			Component s = ui.layer(window, x, slot < 4 ? 44 : 128, SLOT_W, SLOT_H);
			ui.sprite(s, FACE_SLOT, 0, 0, SLOT_W, SLOT_H);
			title[slot] = ui.text(s, 0, 3, SLOT_W, 16, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1);
			for (int b = 0; b < 2; b++) {
				int bx = b == 0 ? 8 : SLOT_W - 48;
				ui.sprite(s, AcademyOsrsUi.osrs(ITEM_BOX), bx, 30, 40, 36);
				items[slot][b] = ui.item(s, bx + 2, 32);
				ui.hit(SQUARE + slot * 2 + b, s, bx, 30, 40, 36, "Collect to inventory", "Collect to bank");
			}
			grey[slot] = ui.rect(s, 0, 0, SLOT_W, SLOT_H, 0);
			grey[slot].alpha = 0x80;
		}
		String[] labels = {"Inventory", "Bank"}, ops = {"Collect to inventory", "Collect to bank"};
		for (int b = 0; b < 2; b++) {
			int x = b == 0 ? 140 : W - 140 - BUTTON_W;
			buttons[b] = ui.sprite(window, AcademyOsrsUi.osrs(BUTTON), x, 211, BUTTON_W, BUTTON_H);
			ui.text(window, x, 211, BUTTON_W, BUTTON_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of(labels[b]);
			ui.hit(b == 0 ? INVENTORY : BANK, window, x, 211, BUTTON_W, BUTTON_H, ops[b]);
		}
		ui.finish();
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** Every frame the box is up: OSRS's box or 530's, the slots, the hovered faces. */
	public static void update() {
		if (ui == null || InterfaceList.components[BOX] != ui.all) {
			return;
		}
		boolean on = (VarpDomain.varp[VARP_ACADEMY] & HANDLED) != 0;
		ui.show(root, on); // a world without OSRS's box keeps 530's
		if (!on) {
			return;
		}
		AcademyOsrsUi.face(FACE, W, H, AcademyOsrsUi::window);
		AcademyOsrsUi.face(FACE_SLOT, SLOT_W, SLOT_H, AcademyCollectBox::slotFace);
		for (int slot = 0; slot < SLOTS; slot++) {
			StockMarketOffer o = StockMarketManager.offers[slot];
			boolean none = o == null || o.getStatus() == 0, usable = usable(slot, OFFER_SLOTS);
			title[slot].text = JagString.of(none ? "Empty" : o.getType() == 1 ? "Sell" : "Buy");
			grey[slot].hidden = usable;
			for (int b = 0; b < 2; b++) {
				int id = usable ? Inv.getItemType(523 + slot, b) : -1;
				Component item = items[slot][b], hit = ui.all[SQUARE + slot * 2 + b];
				item.hidden = hit.hidden = id < 0;
				if (id >= 0) {
					item.objId = id;
					item.objCount = Inv.getItemCount(523 + slot, b);
					hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(id));
				}
			}
		}
		for (int b = 0; b < 2; b++) {
			buttons[b].spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[b == 0 ? INVENTORY : BANK]) ? BUTTON_OVER : BUTTON);
		}
		close.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE_HIT]) ? CLOSE + 1 : CLOSE);
	}

	/** Whether a slot is one of the world's (count of them); the rest are greyed. */
	static boolean usable(int slot, int count) {
		return slot < count;
	}

	/** A slot's box: OSRS's 1040 backing, its 3 px border and the rule under its title. */
	private static void slotFace(SoftwareSprite s) {
		AcademyOsrsUi.box(s);
		int rule = 22;
		AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(995), 7, s.width - 8, rule - 17);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(996), 0, rule - 15);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(997), s.width - 32, rule - 15);
	}

	/** A slot's border's top left: four a row, as OSRS's box. */
	static int x(int slot) {
		return LEFT + COLUMN * (slot % 4);
	}

	static int y(int slot) {
		return TOP + ROW * (slot / 4);
	}

	private static void widen(Component c) {
		c.baseX = c.x = c.baseX - COLUMN / 2;
		c.baseWidth = c.width = c.baseWidth + COLUMN;
	}

	private static void move(Component c, int dx, int dy) {
		c.baseX = c.x = c.baseX + dx;
		c.baseY = c.y = c.baseY + dy;
	}

	/** Called when an enum is decoded: the slot enums answer for slots 6 and 7. */
	public static void enumLoaded(int id, EnumType type) {
		if (type.table == null || id < ENUM_INV || id > ENUM_TEXT) {
			return;
		}
		for (int s = 6; s < SLOTS; s++) {
			IntNode node = new IntNode();
			node.value = id == ENUM_INV ? FIRST_INV + s : BOX << 16 | (id == ENUM_ITEM ? ITEM_LAYER : TEXT_LAYER)[s - 6];
			type.table.put(node, s);
		}
	}

	/** Called when a client script is decoded: the box's loop runs over eight slots and listens to eight inventories. */
	public static void scriptLoaded(int id, ClientScript script) {
		if (id == SCRIPT_LOOP && script.opcodes.length > 4 && script.opcodes[3] == 0 && script.intOperands[3] == 6) {
			script.intOperands[3] = SLOTS; // for (slot = 0; slot < 6; slot++) -> < 8
		} else if (id == SCRIPT_TRIGGERS && script.opcodes.length > 8 && script.intOperands[6] == FIRST_INV + 5 && script.intOperands[7] == 6) {
			// push 523 .. push 528, push 6 (the trigger count): push 529 and 530 after 528, and the count 8
			script.opcodes = insert(script.opcodes, 7, 0, 0);
			script.intOperands = insert(script.intOperands, 7, FIRST_INV + 6, FIRST_INV + 7);
			script.intOperands[9] = SLOTS;
			JagString[] strings = new JagString[script.stringOperands.length + 2];
			System.arraycopy(script.stringOperands, 0, strings, 0, 7);
			System.arraycopy(script.stringOperands, 7, strings, 9, script.stringOperands.length - 7);
			script.stringOperands = strings;
		}
	}

	private static int[] insert(int[] a, int at, int... values) {
		int[] out = new int[a.length + values.length];
		System.arraycopy(a, 0, out, 0, at);
		System.arraycopy(values, 0, out, at, values.length);
		System.arraycopy(a, at, out, at + values.length, a.length - at);
		return out;
	}
}
