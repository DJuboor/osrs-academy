package rt4;

/**
 * academy: Diango's item return (530's 468) as the whole holiday list (the server's content.item.DiangoReclaimInterface, mockup
 * g): the items the account has earned and doesn't hold bright with a free Take, every other one dimmed with Examine
 * only, as OSRS draws a bank placeholder, and his line under the grid. The world sends the list as one text (LIST:
 * "id:1,id:0,...", 1 bright); while it holds one, 530's own grid (468:2) is hidden and this grid stands in its place,
 * its cells 58 x 32 from 26, 60 as 530's, each cell's ops sent on CELL + its slot. An empty text leaves 530's window as it was.
 */
public final class AcademyDiango {
	public static final int IFACE = 468;
	static final int GRID = 2, LIST = 100, CELL = 101, CELLS = 64;
	private static final int X0 = 26, Y0 = 60, DX = 58, DY = 32, PER_ROW = 8, DIM = 170;
	private static AcademyOsrsUi ui;
	private static final Component[] items = new Component[CELLS];
	private static Component line1, line2;
	private static String laid = "";

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != IFACE || old == null || old.length > LIST || old.length <= GRID) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, old, LIST, CELLS * 2 + 8);
		laid = ""; // a new decode has none of the last layout
		Component parent = old[GRID].overlayer == -1 ? null : old[(old[GRID].overlayer & 0xFFFF)];
		Component list = ui.make(LIST, parent, 4, 0, 0, 0, 0);
		list.hidden = true;
		list.text = JagString.of("");
		for (int i = 0; i < CELLS; i++) {
			ui.hit(CELL + i, parent, X0 + i % PER_ROW * DX, Y0 + i / PER_ROW * DY, 36, 32, "Take", "Examine").hidden = true;
		}
		for (int i = 0; i < CELLS; i++) {
			items[i] = ui.item(parent, X0 + i % PER_ROW * DX, Y0 + i / PER_ROW * DY);
			items[i].hidden = true;
		}
		line1 = ui.text(parent, 0, 0, 512, 16, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
		line2 = ui.text(parent, 0, 0, 512, 16, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
		line1.hidden = line2.hidden = true;
		ui.finish();
	}

	/** The list's cells: each item and whether it is bright (yours to take). */
	static int[][] parse(String text) {
		if (text.isEmpty()) {
			return new int[0][];
		}
		String[] cells = text.split(",");
		int[][] out = new int[Math.min(cells.length, CELLS)][];
		for (int i = 0; i < out.length; i++) {
			String[] f = cells[i].split(":");
			out[i] = new int[] {AcademyQuesting.number(f[0], -1), f.length > 1 && f[1].equals("1") ? 1 : 0};
		}
		return out;
	}

	/** Every frame the window is up: 530's grid or this one, from the world's list. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		String text = String.valueOf(ui.all[LIST].text);
		ui.all[GRID].hidden = !text.isEmpty();
		if (text.equals(laid)) {
			return;
		}
		laid = text;
		int[][] cells = parse(text);
		for (int i = 0; i < CELLS; i++) {
			Component item = items[i], hit = ui.all[CELL + i];
			boolean shown = i < cells.length;
			item.hidden = hit.hidden = !shown;
			if (!shown) {
				continue;
			}
			boolean bright = cells[i][1] == 1;
			item.objId = cells[i][0];
			item.objCount = 1;
			item.objDrawText = false;
			item.alpha = bright ? 0 : DIM;
			AcademyOsrsUi.setOps(hit, bright ? "Take" : null, "Examine");
			hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(cells[i][0]));
		}
		int rows = (cells.length + PER_ROW - 1) / PER_ROW;
		line1.hidden = line2.hidden = cells.length == 0;
		line1.text = JagString.of("The bright ones are yours, partner: take 'em back free.");
		line2.text = JagString.of("The rest are earned in Questing.");
		int base = Y0 + rows * DY + 22;
		line1.y = line1.baseY = base - (Fonts.p12Full == null ? 11 : Fonts.p12Full.topPadding());
		line2.y = line2.baseY = line1.y + 16;
	}

	private AcademyDiango() {
	}
}
