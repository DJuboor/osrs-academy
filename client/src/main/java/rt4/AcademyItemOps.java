package rt4;

/**
 * academy: right-click options an item has beyond 530's own, read from the item's params (server/tools/cache
 * Edits.kt writes them), so a click goes straight to what the Rub or Operate dialogue would have asked for:
 *  - worn, on the equipment tab (387:28): params 451-458, OSRS's worn options (its OC_ITEM_OP1..8). 530's worn items
 *    offer only Remove and Operate (the component's two invOptions), so these are rows of the client's own;
 *  - in the backpack (149:0): params 9451-9458, the academy's.
 * An option named "group>child" (e.g. "Teleport>Rimmington") goes in the group's sub-menu, as OSRS's do (AcademySubmenu).
 * Every item's menu reads the same way ([order], MiniMenu.addObjEntries): its first option (Remove worn, Wear or its
 * first in the backpack), the options run straight away in param order, the sub-menus (Teleport's first), the rest of
 * 530's options (Use, Drop), Examine.
 * 530's Operate is left out on the equipment tab and the Equipment Stats screen for every item, as OSRS's: an item that
 * does something worn names it in its worn options (the world's ItemOps runs Operate's handler for the one in param 449).
 * Either is sent to the world as an IF button op on that component (op n + 1 for option n), with the slot; the world
 * (content.items.ItemOps) finds the option's name in the same param and runs the item's handler for it. An item may have
 * up to 32 options, for the Max cape's sub-menus: options 8-23 are params 9460-9475 worn and 9476-9491 in the backpack,
 * options 24-31 params 9492-9499 worn and 9500-9507 in the backpack, sent as op (n % 8) + 1 with n / 8 in the slot's high byte, as 530 has only the eight IF button ops.
 *
 * An obj with param 9459 (the toolbelt's materials: leather's Craft, logs' Fletch, uncut gems' Cut) lists its options
 * only while that bit of the toolbelt's varp is set: the tool is on the belt (the server's content.toolbelt.Toolbelt).
 *
 * A slayer helmet's or hood's Remove gem is listed only while an eternal gem is set in it, a helmet's Task master only then
 * or with a ring of slaying in it (the obj that has the ring's places too), and a Max cape's Invigorate
 * and Remove heart only while an imbued heart is: the world sets [GEM_BIT] and [HEART_BIT] of [HELD_VARP]
 * (the server's content.slayer.SuperiorItems.VARP). An obj with param 9508 lists its options only while those bits of that
 * varp are set: the Skilling master's cape while the satchel is in it (the server's content.skilling.Satchel.BIT), a Max or
 * skillcape hood while a hood holds a slayer helmet (SuperiorItems.HOOD_BIT).
 *
 * No item lists Get new task, 530's own option or the academy's, on a world whose tasks come only from the masters: the
 * world sets [IN_PERSON_BIT] of that varp (SuperiorItems.IN_PERSON_BIT).
 */
public final class AcademyItemOps {
	/** A menu action no 530 entry uses, below 1000 so the sort keeps these rows among the item's own. */
	static final short ACTION = 62;
	static final int WORN_PARAM = 451, INVENTORY_PARAM = 9451, OPS = 32, TOOL_PARAM = 9459, TOOLBELT_VARP = 3426;
	/** Where options 8-23, then 24-31, are, worn and in the backpack. */
	static final int WORN_MORE_PARAM = 9460, INVENTORY_MORE_PARAM = 9476, WORN_LAST_PARAM = 9492, INVENTORY_LAST_PARAM = 9500;
	static final int EQUIPMENT = 387 << 16 | 28, EQUIP_STATS = 667 << 16 | 14, BACKPACK = 149 << 16;
	static final int HELD_VARP = 3428, GEM_BIT = 1, HEART_BIT = 2, IN_PERSON_BIT = 16, HELD_PARAM = 9508;
	/** The IF button packets for ops 1..8 (ClientProt.sendComponentClickPacket). */
	private static final int[] OPCODES = {155, 196, 124, 199, 234, 168, 166, 64};

	/** The backpack's item at slot: its extra options, under its first (MiniMenu.addObjEntries). */
	public static void inventory(Component component, ObjType obj, int slot) {
		if (component.id == BACKPACK) {
			add(component, obj, slot, INVENTORY_PARAM);
		}
	}

	/** A worn item: its OSRS worn options, under Remove (MiniMenu.addObjEntries). */
	public static void worn(Component component, ObjType obj, int slot) {
		if (component.id == EQUIPMENT) {
			add(component, obj, slot, WORN_PARAM);
		}
	}

	/** Whether the option is 530's Operate on a worn item, which no item lists. */
	public static boolean hidesOperate(Component component, JagString option) {
		return (component.id == EQUIPMENT || component.id == EQUIP_STATS) && option.toString().equalsIgnoreCase("Operate");
	}

	/** Rows are added bottom first, so the menu reads them in [order]. */
	private static void add(Component component, ObjType obj, int slot, int base) {
		int tool = obj.getParam(-1, TOOL_PARAM);
		if (tool >= 0 && (VarpDomain.varp[TOOLBELT_VARP] & 1 << tool) == 0) {
			return; // the tool isn't on the toolbelt
		}
		int held = obj.getParam(0, HELD_PARAM);
		if ((VarpDomain.varp[HELD_VARP] & held) != held) {
			return; // what the options need isn't set in it
		}
		JagString[] ops = ops(obj, base);
		JagString name = JagString.concatenate(new JagString[]{MiniMenu.COLOR_ITEM_ORANGE, obj.name});
		int[] order = order(ops);
		for (int k = order.length - 1; k >= 0; k--) {
			int i = order[k];
			if (shown(ops[i], ops)) {
				MiniMenu.add(-1, (long) i << 32 | obj.id, name, slot, ACTION, ops[i], component.id);
			}
		}
	}

	/**
	 * The options' indexes top first: the ones run straight away in param order, then each sub-menu's children together,
	 * Teleport's first and the others' in the order their group first appears, each group's in param order.
	 */
	static int[] order(JagString[] ops) {
		java.util.List<Integer> direct = new java.util.ArrayList<>();
		java.util.Map<String, java.util.List<Integer>> groups = new java.util.LinkedHashMap<>();
		groups.put("Teleport", new java.util.ArrayList<>());
		for (int i = 0; i < ops.length; i++) {
			if (ops[i] == null) {
				continue;
			}
			String op = ops[i].toString();
			int sep = AcademySubmenu.separator(op);
			if (sep < 0) {
				direct.add(i);
			} else {
				groups.computeIfAbsent(op.substring(0, sep), k -> new java.util.ArrayList<>()).add(i);
			}
		}
		for (java.util.List<Integer> children : groups.values()) {
			direct.addAll(children);
		}
		int[] order = new int[direct.size()];
		for (int k = 0; k < order.length; k++) {
			order[k] = direct.get(k);
		}
		return order;
	}

	/**
	 * Whether an option of the item's [ops] belongs on the menu: Remove gem only with the eternal gem set, Task master only with
	 * it or beside a ring's places, Invigorate and Remove heart only with the heart.
	 */
	static boolean shown(JagString op, JagString[] ops) {
		if (op == null || hidesNewTask(op)) {
			return false;
		}
		String s = op.toString();
		boolean gem = s.equalsIgnoreCase("Remove gem") || isPlace(s, "Task master") && !hasPlace(ops, "Slayer Tower");
		int bit = gem ? GEM_BIT : s.equalsIgnoreCase("Invigorate") || s.equalsIgnoreCase("Remove heart") ? HEART_BIT : 0;
		return (VarpDomain.varp[HELD_VARP] & bit) == bit;
	}

	/** Whether the option is Get new task on a world where only the masters give one. */
	static boolean hidesNewTask(JagString op) {
		return (VarpDomain.varp[HELD_VARP] & IN_PERSON_BIT) != 0 && op.toString().equalsIgnoreCase("Get new task");
	}

	/** An obj's own options [ops] without the ones this world hides ([hidesNewTask]); the same array when it hides none. */
	static JagString[] listed(JagString[] ops) {
		JagString[] listed = ops;
		for (int i = 0; ops != null && i < ops.length; i++) {
			if (ops[i] != null && hidesNewTask(ops[i])) {
				listed = listed == ops ? ops.clone() : listed;
				listed[i] = null;
			}
		}
		return listed;
	}

	/** Whether the option is the teleport to place, worn or in the backpack's sub-menu. */
	private static boolean isPlace(String op, String place) {
		return op.equalsIgnoreCase(place) || op.equalsIgnoreCase("Teleport>" + place);
	}

	private static boolean hasPlace(JagString[] ops, String place) {
		for (JagString op : ops) {
			if (op != null && isPlace(op.toString(), place)) {
				return true;
			}
		}
		return false;
	}

	/** The item's options in params base..base+7 then the 16 more; null where it has none. */
	static JagString[] ops(ObjType obj, int base) {
		JagString[] ops = new JagString[OPS];
		for (int i = 0; i < OPS; i++) {
			ops[i] = obj.getParam((JagString) null, param(base, i));
		}
		return ops;
	}

	/** Option n's param. */
	static int param(int base, int n) {
		if (n >= 24) {
			return (base == WORN_PARAM ? WORN_LAST_PARAM : INVENTORY_LAST_PARAM) + n - 24;
		}
		return n < 8 ? base + n : (base == WORN_PARAM ? WORN_MORE_PARAM : INVENTORY_MORE_PARAM) + n - 8;
	}

	/** A row of ours was chosen: the op goes to the world. True if it was ours. */
	public static boolean doAction(int i) {
		int action = MiniMenu.actions[i] >= 2000 ? MiniMenu.actions[i] - 2000 : MiniMenu.actions[i];
		if (action != ACTION) {
			return false;
		}
		int op = (int) (MiniMenu.keys[i] >>> 32);
		Protocol.outboundBuffer.p1isaac(OPCODES[op % 8]);
		Protocol.outboundBuffer.p4(MiniMenu.intArgs2[i]);
		Protocol.outboundBuffer.p2(op / 8 << 8 | MiniMenu.intArgs1[i]);
		return true;
	}

	private AcademyItemOps() {
	}
}
