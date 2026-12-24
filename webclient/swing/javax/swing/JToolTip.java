package javax.swing;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;

public class JToolTip extends JComponent {
	private final JLabel text = new JLabel();

	public JToolTip() {
		setOpaque(true);
		setLayout(new java.awt.BorderLayout());
		setBorder(new CompoundBorder(new LineBorder(Look.BORDER), new EmptyBorder(2, 6, 2, 6)));
		add(text);
	}

	@Override
	protected Color lookBackground() {
		return Look.MENU;
	}

	public void setTipText(String s) {
		text.setText(s);
	}

	@Override
	public void paint(Graphics g) {
		validate(); // the client also draws tips itself, off any screen
		super.paint(g);
	}
}
