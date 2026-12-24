package javax.swing;

import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.LayoutManager;

public class JPanel extends JComponent {
	public JPanel() {
		this(new FlowLayout());
	}

	public JPanel(boolean doubleBuffered) {
		this();
	}

	public JPanel(LayoutManager layout) {
		setLayout(layout);
		setOpaque(true);
	}

	@Override
	protected Color lookBackground() {
		return Look.BACKGROUND;
	}
}
