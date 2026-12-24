package java.awt;

public class GridBagConstraints implements Cloneable, java.io.Serializable {
	public static final int RELATIVE = -1, REMAINDER = 0, NONE = 0, BOTH = 1, HORIZONTAL = 2, VERTICAL = 3;
	public static final int CENTER = 10, NORTH = 11, NORTHEAST = 12, EAST = 13, SOUTHEAST = 14, SOUTH = 15, SOUTHWEST = 16, WEST = 17, NORTHWEST = 18;
	public static final int PAGE_START = 19, PAGE_END = 20, LINE_START = 21, LINE_END = 22, FIRST_LINE_START = 23, FIRST_LINE_END = 24, LAST_LINE_START = 25, LAST_LINE_END = 26;
	public int gridx = RELATIVE, gridy = RELATIVE, gridwidth = 1, gridheight = 1, anchor = CENTER, fill = NONE, ipadx, ipady;
	public double weightx, weighty;
	public Insets insets = new Insets(0, 0, 0, 0);

	@Override
	public Object clone() {
		GridBagConstraints c = new GridBagConstraints();
		c.gridx = gridx;
		c.gridy = gridy;
		c.gridwidth = gridwidth;
		c.gridheight = gridheight;
		c.anchor = anchor;
		c.fill = fill;
		c.ipadx = ipadx;
		c.ipady = ipady;
		c.weightx = weightx;
		c.weighty = weighty;
		c.insets = new Insets(insets.top, insets.left, insets.bottom, insets.right);
		return c;
	}
}
