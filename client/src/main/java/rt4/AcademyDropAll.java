package rt4;

import java.util.stream.IntStream;

/**
 * academy: "Drop all" in the Shift + right-click menu of a backpack item drops every one of that item at once: the
 * item's own Drop, sent for every slot as clicking each would. Swap left-click offers it too, as the item's left click
 * (AcademyMenu). Only an item whose fifth option is Drop (a Destroy asks first, one item at a time), and only in the
 * backpack.
 */
public final class AcademyDropAll {
	static final int BACKPACK = 149, DROP_PACKET = 135;
	/** The world takes a backpack's drops from a player in a tick (GameReadEvent), so all of them go together. */
	static final int PER_TICK = 28;

	/** A drop-all under way: the item (its id + 1, as objTypes holds it), its Drop entry's key and component, when the
	 *  last batch went, and until when it may go on. */
	private static int item, key, component;
	private static long sentAt, until;

	private AcademyDropAll() {
	}

	static final String DROP_ALL = "Drop all";

	/**
	 * With Shift held (AcademyMenu.apply, before the Swap entries): a "Drop all" entry for the backpack item whose Drop the
	 * menu holds: an entry in the swapper's Shift + right-click menu, not a click of its own, which would take that
	 * click from the left-click swapper.
	 */
	static void addEntry() {
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			if (MiniMenu.actions[i] == MiniMenu.OBJ_ACTION_5 && MiniMenu.intArgs2[i] >> 16 == BACKPACK
					&& MiniMenu.ops[i] != null && MiniMenu.ops[i].equalsIgnoreCase(LocalizedText.DROP)) {
				JagString base = MiniMenu.opBases[i];
				int slot = MiniMenu.intArgs1[i], comp = MiniMenu.intArgs2[i];
				long k = MiniMenu.keys[i];
				AcademyMenu.insertAtBottom(DROP_ALL, base);
				MiniMenu.intArgs1[0] = slot; // the entry's own: the Drop it repeats
				MiniMenu.intArgs2[0] = comp;
				MiniMenu.keys[0] = k;
				return;
			}
		}
	}

	/** Whether the menu's entry [i] is Drop all: as an item's left click it lets the item be dragged, as the item's own clicks do. */
	static boolean isEntry(int i) {
		return MiniMenu.actions[i] == AcademyMenu.ACTION && DROP_ALL.equals(String.valueOf(MiniMenu.ops[i]));
	}

	/** Drop all was chosen (AcademyMenu.run): every one of the item in [slot] of [comp], from now. */
	static void start(int slot, int comp, long k) {
		Component backpack = InterfaceList.getComponent(comp);
		if (backpack == null || backpack.objTypes == null || slot < 0 || slot >= backpack.objTypes.length || backpack.objTypes[slot] <= 0) {
			return;
		}
		item = backpack.objTypes[slot];
		key = (int) k;
		component = comp;
		sentAt = 0;
		until = System.currentTimeMillis() + 30_000;
		pump();
	}

	/** Each frame (Protocol): the drops of a drop-all, and again once a tick has passed for any the world has not taken,
	 *  read from the backpack as it is now (what has gone is gone; what moved is found where it is), until none is left. */
	public static void pump() {
		if (item <= 0) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now > until) {
			item = 0;
			return;
		}
		if (now - sentAt < GlobalJsonConfig.tickMs() + 50L) {
			return;
		}
		Component backpack = InterfaceList.getComponent(component);
		int[] left = backpack == null ? new int[0] : slotsOf(backpack.objTypes, item);
		if (left.length == 0) {
			item = 0;
			return;
		}
		for (int k = 0; k < batch(left.length); k++) {
			Protocol.outboundBuffer.p1isaac(DROP_PACKET);
			Protocol.outboundBuffer.p2add(key);
			Protocol.outboundBuffer.p2add(left[k]);
			Protocol.outboundBuffer.mp4(component);
		}
		sentAt = now;
	}

	/** The slots of [objTypes] holding [type] (an item id + 1), in order. */
	static int[] slotsOf(int[] objTypes, int type) {
		return objTypes == null || type <= 0 ? new int[0] : IntStream.range(0, objTypes.length).filter(i -> objTypes[i] == type).toArray();
	}

	/** How many of [total] left go this tick: at most [PER_TICK]. */
	static int batch(int total) {
		return Math.min(PER_TICK, total);
	}
}
