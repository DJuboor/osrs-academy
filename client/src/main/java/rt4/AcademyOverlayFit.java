package rt4;

/**
 * academy: overlays clear of the minimap cluster in resizable mode (746). 746's overlay slots span the canvas (5, the
 * walkable overlay) or sit under the minimap (17, the area status: the multi-combat swords, 745), and the overlays
 * opened there were made for fixed mode's game view, where the top-right corner is empty: Bounty Hunter's, Fist of
 * Guthix's, Mage Training Arena's, Castle Wars' clock and the like land under the minimap and its orbs, and the
 * multi-combat swords under the academy's wiki banner. As OSRS places them, such an overlay moves left of the cluster:
 * every frame each fixed-size top component of an overlay goes back to its own place, then moves left until what it
 * shows (its visible sprites, texts, models and boxes) clears the minimap layer's parts and the special attack orb.
 * Overlays that stretch with the canvas (fades, darkness) stay.
 *
 * The side panel is the same in the other corner: the cache's scripts stand an overlay (Clan Wars' "On death: items
 * are safe", 789) a fixed way up from the bottom-right corner, just over 530's panel above its one row of tabs, and
 * the academy's panel (AcademySidePanel) stands a row of tabs higher. Such an overlay first moves up until it clears the
 * panel and the tabs, or the chat box in the left corner (Castle Wars' doors, tunnels and catapult, 58 and 59), then
 * left of the cluster if the window is so low that it meets it there.
 *
 * Overlays keep clear of each other the same way: a slot's overlay moves left of what the slots before it show.
 */
public final class AcademyOverlayFit {
	private static final int RESIZABLE = 746, UNDER_MINIMAP = 2, MINIMAP = 7, TAB_BAR = 24, CHAT = 70, SIDE_PANEL = 73;
	/** 746's slots that hold overlays: the walkable overlay (5), the one left of the minimap column (3), the area status (17). */
	private static final int[] SLOTS = {5, 3, 17};
	/** The least width of the cluster's round parts: the map (152) and its ring (164); the orbs and buttons are smaller. */
	private static final int MAP_SIZE = 150;
	/** The space left between an overlay and the cluster. */
	static final int GAP = 4;

	/** Every frame, before the interfaces are drawn. */
	public static void update() {
		if (InterfaceList.topLevelInterface != RESIZABLE) {
			return;
		}
		int[][] cluster = cluster(), panel = boxes(SIDE_PANEL, TAB_BAR), corners = boxes(SIDE_PANEL, TAB_BAR, CHAT);
		// what the slots before this one show: a later slot's overlay keeps clear of them as it does of the cluster
		// (Clan Wars' "On death" box met the war's panel in a small window)
		java.util.List<int[]> others = new java.util.ArrayList<>(java.util.Arrays.asList(cluster));
		boolean moved = false;
		for (int slot : SLOTS) {
			Component holder = InterfaceList.getComponent(RESIZABLE << 16 | slot);
			ComponentPointer ptr = (ComponentPointer) InterfaceList.openInterfaces.get(RESIZABLE << 16 | slot);
			if (holder == null || ptr == null || InterfaceList.components[ptr.interfaceId] == null) {
				continue;
			}
			Component[] group = InterfaceList.components[ptr.interfaceId];
			int[][] obstacles = others.toArray(new int[0][]);
			for (Component root : group) {
				if (root == null || root.overlayer != -1 || root.dynamicWidthValue != 0 || root.dynamicHeightValue != 0) {
					continue;
				}
				int wasX = root.x, wasY = root.y;
				InterfaceList.calculatePosition(root, holder.height, holder.width); // its own place first
				int[] box = shown(group, root, holder.x + root.x, holder.y + root.y, null);
				if (box != null) {
					int up = shiftUp(box, corners);
					root.y -= up;
					box[1] -= up;
					int left = shiftLeft(box, obstacles);
					root.x -= left;
					box[0] -= left;
					others.add(box);
				}
				moved |= root.x != wasX || root.y != wasY;
			}
			// roots that stretch with the canvas (the Duel Tournament lobby's, 635) hold the panels as their children:
			// those of a fixed size move as one, so the panels keep their places to each other
			java.util.List<Component> inner = new java.util.ArrayList<>();
			java.util.List<int[]> was = new java.util.ArrayList<>();
			java.util.List<int[]> boxes = new java.util.ArrayList<>();
			int[] box = null;
			for (Component root : group) {
				if (root == null || root.overlayer != -1 || root.type != 0 || root.hidden || root.dynamicWidthValue == 0 && root.dynamicHeightValue == 0) {
					continue;
				}
				InterfaceList.calculatePosition(root, holder.height, holder.width);
				for (Component c : group) {
					if (c == null || c.overlayer != root.id || c.dynamicWidthValue != 0 || c.dynamicHeightValue != 0) {
						continue;
					}
					was.add(new int[] {c.x, c.y});
					InterfaceList.calculatePosition(c, root.height, root.width); // its own place first
					inner.add(c);
					int[] own = shown(group, c, holder.x + root.x + c.x, holder.y + root.y + c.y, null);
					boxes.add(own);
					if (own != null) {
						box = box == null ? own.clone() : union(box, own[0], own[1], own[2], own[3]);
					}
				}
			}
			if (box != null) {
				int up = shiftUp(box, panel);
				box[1] -= up;
				int left = shiftLeft(box, obstacles);
				box[0] -= left;
				// panels in opposite corners (Fist of Guthix's, 730: the charges top right, the time bottom left) have no
				// room to move as one: each then clears what is in its own corner, the chat box too
				boolean apart = left == 0 && meets(box, obstacles);
				if (!apart) {
					others.add(box);
				}
				for (int i = 0; i < inner.size(); i++) {
					Component c = inner.get(i);
					int[] own = boxes.get(i);
					if (apart && own != null) {
						own[1] -= up = shiftUp(own, corners);
						own[0] -= left = shiftLeft(own, obstacles);
						others.add(own);
					} else if (apart) {
						up = left = 0;
					}
					c.y -= up;
					c.x -= left;
					moved |= c.x != was.get(i)[0] || c.y != was.get(i)[1];
				}
			}
		}
		if (moved) {
			for (int i = 0; i < InterfaceList.rectangleDirty.length; i++) {
				InterfaceList.rectangleDirty[i] = true; // where it was, and where it is
			}
		}
	}

	/**
	 * How far left a box (x, y, w, h) moves to clear every obstacle by GAP; 0 when it is clear, or when clearing them
	 * would take it off the canvas's left edge.
	 */
	static int shiftLeft(int[] box, int[][] obstacles) {
		int x = box[0];
		for (boolean hit = true; hit; ) {
			hit = false;
			for (int[] o : obstacles) {
				if (x < o[0] + o[2] + GAP && o[0] < x + box[2] + GAP && box[1] < o[1] + o[3] + GAP && o[1] < box[1] + box[3] + GAP) {
					x = o[0] - GAP - box[2];
					hit = true;
				}
			}
		}
		return x < 0 ? 0 : box[0] - x;
	}

	/**
	 * How far up a box (x, y, w, h) moves to clear every obstacle by GAP; 0 when it is clear, or when clearing them
	 * would take it off the canvas's top edge.
	 */
	static int shiftUp(int[] box, int[][] obstacles) {
		int y = box[1];
		for (boolean hit = true; hit; ) {
			hit = false;
			for (int[] o : obstacles) {
				if (box[0] < o[0] + o[2] + GAP && o[0] < box[0] + box[2] + GAP && y < o[1] + o[3] + GAP && o[1] < y + box[3] + GAP) {
					y = o[1] - GAP - box[3];
					hit = true;
				}
			}
		}
		return y < 0 ? 0 : box[1] - y;
	}

	/** Whether a box is within GAP of an obstacle. */
	private static boolean meets(int[] box, int[][] obstacles) {
		for (int[] o : obstacles) {
			if (box[0] < o[0] + o[2] + GAP && o[0] < box[0] + box[2] + GAP && box[1] < o[1] + o[3] + GAP && o[1] < box[1] + box[3] + GAP) {
				return true;
			}
		}
		return false;
	}

	/** Where 746's slots stand on the canvas: the side panel and the tabs under it (AcademySidePanel places both), the chat box. The panel's place counts with no tab open too, so an overlay does not jump as tabs open and close. */
	private static int[][] boxes(int... slots) {
		java.util.List<int[]> parts = new java.util.ArrayList<>();
		for (int id : slots) {
			Component c = InterfaceList.getComponent(RESIZABLE << 16 | id);
			if (c != null && c.width > 0 && c.height > 0 && !(id == CHAT && c.hidden)) {
				parts.add(new int[] {c.x, c.y, c.width, c.height});
			}
		}
		return parts.toArray(new int[0][]);
	}

	/**
	 * Whether a layer that takes the clicks over it takes one at ([mx], [my]), with the layer drawn at ([x], [y]). The
	 * minimap's two (746:2 and 746:7) are rectangles around a round map: only the map's ring and the cluster's other
	 * parts take a click, and between them it goes to the world.
	 */
	static boolean takesClick(Component layer, int x, int y, int mx, int my) {
		if (!layer.noClickThrough) {
			return false;
		}
		if (layer.id != (RESIZABLE << 16 | MINIMAP) && layer.id != (RESIZABLE << 16 | UNDER_MINIMAP)) {
			return true;
		}
		Component cluster = InterfaceList.getComponent(RESIZABLE << 16 | MINIMAP);
		Component[] top = InterfaceList.components[RESIZABLE];
		if (cluster == null || top == null) {
			return true;
		}
		if (cluster.hidden) {
			return false;
		}
		for (Component c : top) {
			if (c == null || c.overlayer != cluster.id || c.hidden || c.width <= 0 || c.height <= 0) {
				continue;
			}
			// a point in the part, from -1 to 1 each way
			double dx = (2.0 * (mx - x - (cluster.x - layer.x) - c.x) + 1) / c.width - 1, dy = (2.0 * (my - y - (cluster.y - layer.y) - c.y) + 1) / c.height - 1;
			if (c.width >= MAP_SIZE ? dx * dx + dy * dy <= 1 : Math.abs(dx) < 1 && Math.abs(dy) < 1) {
				return true;
			}
		}
		return false;
	}

	/** The cluster's parts on the canvas: the minimap layer's shown children (map, compass, orbs, wiki, XP), the spec orb and the XP counter. */
	private static int[][] cluster() {
		Component layer = InterfaceList.getComponent(RESIZABLE << 16 | MINIMAP);
		Component[] top = InterfaceList.components[RESIZABLE];
		if (layer == null || layer.hidden || top == null) {
			return new int[0][];
		}
		java.util.List<int[]> parts = new java.util.ArrayList<>();
		for (Component c : top) {
			if (c != null && c.overlayer == layer.id && !c.hidden) {
				parts.add(new int[] {layer.x + c.x, layer.y + c.y, c.width, c.height});
			}
		}
		Component circle = AcademySpecOrb.circle();
		Component spec = circle == null ? null : InterfaceList.getComponent(circle.overlayer);
		if (spec != null) {
			parts.add(new int[] {spec.x, spec.y, spec.width, spec.height});
		}
		int[] counter = AcademyPhone.on ? null : AcademyXpOrb.counter; // the phone keeps its own room for it
		if (counter != null) {
			parts.add(counter);
		}
		return parts.toArray(new int[0][]);
	}

	/** The box around what a component and its shown children draw, at (x, y) on the canvas; null if nothing. */
	private static int[] shown(Component[] group, Component c, int x, int y, int[] box) {
		if (c.hidden) {
			return box;
		}
		boolean draws = c.type == 3 || c.type == 6 || c.type == 5 && c.spriteId != -1 || c.type == 4 && c.text != null && c.text.trim().length() > 0;
		if (draws && c.width > 0 && c.height > 0) {
			box = box == null ? new int[] {x, y, c.width, c.height} : union(box, x, y, c.width, c.height);
		}
		if (c.type == 0) {
			for (Component child : group) {
				if (child != null && child.overlayer == c.id) {
					box = shown(group, child, x + child.x, y + child.y, box);
				}
			}
			if (c.createdComponents != null) {
				for (Component child : c.createdComponents) {
					if (child != null) {
						box = shown(group, child, x + child.x, y + child.y, box);
					}
				}
			}
		}
		return box;
	}

	private static int[] union(int[] box, int x, int y, int w, int h) {
		int left = Math.min(box[0], x), top = Math.min(box[1], y);
		int right = Math.max(box[0] + box[2], x + w), bottom = Math.max(box[1] + box[3], y + h);
		return new int[] {left, top, right - left, bottom - top};
	}

	private AcademyOverlayFit() {
	}
}
