package java.awt;

public class GridLayout implements LayoutManager {
	private int rows, columns, hgap, vgap;

	public GridLayout() {
		this(1, 0, 0, 0);
	}

	public GridLayout(int rows, int columns) {
		this(rows, columns, 0, 0);
	}

	public GridLayout(int rows, int columns, int hgap, int vgap) {
		this.rows = rows;
		this.columns = columns;
		this.hgap = hgap;
		this.vgap = vgap;
	}

	public int getRows() {
		return rows;
	}

	public void setRows(int rows) {
		this.rows = rows;
	}

	public int getColumns() {
		return columns;
	}

	public void setColumns(int columns) {
		this.columns = columns;
	}

	public int getHgap() {
		return hgap;
	}

	public int getVgap() {
		return vgap;
	}

	@Override
	public void addLayoutComponent(String name, Component c) {
	}

	@Override
	public void removeLayoutComponent(Component c) {
	}

	private int rowsOf(int n) {
		return rows > 0 ? rows : (n + columns - 1) / columns;
	}

	private int columnsOf(int n) {
		return rows > 0 ? (n + rows - 1) / rows : columns;
	}

	private Dimension size(Container p, boolean least) {
		Insets in = p.getInsets();
		int n = p.getComponentCount(), w = 0, h = 0, r = rowsOf(n), c = columnsOf(n);
		for (Component k : p.getComponents()) {
			Dimension d = least ? k.getMinimumSize() : k.getPreferredSize();
			w = Math.max(w, d.width);
			h = Math.max(h, d.height);
		}
		return new Dimension(in.left + in.right + c * w + Math.max(0, c - 1) * hgap, in.top + in.bottom + r * h + Math.max(0, r - 1) * vgap);
	}

	@Override
	public Dimension preferredLayoutSize(Container p) {
		return size(p, false);
	}

	@Override
	public Dimension minimumLayoutSize(Container p) {
		return size(p, true);
	}

	@Override
	public void layoutContainer(Container p) {
		int n = p.getComponentCount();
		if (n == 0) {
			return;
		}
		Insets in = p.getInsets();
		int r = rowsOf(n), c = columnsOf(n), wide = p.getWidth() - in.left - in.right, high = p.getHeight() - in.top - in.bottom;
		int w = (wide - (c - 1) * hgap) / c, h = (high - (r - 1) * vgap) / r;
		int left = in.left + (wide - w * c - (c - 1) * hgap) / 2, top = in.top + (high - h * r - (r - 1) * vgap) / 2;
		for (int i = 0; i < n; i++) {
			p.getComponent(i).setBounds(left + i % c * (w + hgap), top + i / c * (h + vgap), w, h);
		}
	}
}
