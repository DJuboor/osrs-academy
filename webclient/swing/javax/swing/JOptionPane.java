package javax.swing;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import javax.swing.border.EmptyBorder;

public class JOptionPane {
	public static final int DEFAULT_OPTION = -1, YES_NO_OPTION = 0, YES_OPTION = 0, NO_OPTION = 1, CLOSED_OPTION = -1;
	public static final int ERROR_MESSAGE = 0, INFORMATION_MESSAGE = 1, WARNING_MESSAGE = 2, QUESTION_MESSAGE = 3, PLAIN_MESSAGE = -1;

	/** Asks, and waits: YES_OPTION, NO_OPTION or CLOSED_OPTION. */
	public static int showConfirmDialog(Component by, Object message, String title, int kind) {
		return showOptionDialog(by, message, title, kind, QUESTION_MESSAGE, null, new Object[] {"Yes", "No"}, null);
	}

	/** Asks for a line of text, and waits: what was typed, or null. */
	public static String showInputDialog(Component by, Object message, String title, int type) {
		String[] typed = {null};
		JDialog d = new JDialog(null, title, Dialog.ModalityType.APPLICATION_MODAL);
		JTextField field = new JTextField();
		Runnable done = () -> {
			typed[0] = field.getText();
			d.dispose();
		};
		field.addActionListener(e -> done.run());
		JButton ok = new JButton("OK"), cancel = new JButton("Cancel");
		ok.addActionListener(e -> done.run());
		cancel.addActionListener(e -> d.dispose());
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		buttons.add(ok);
		buttons.add(cancel);
		JPanel all = new JPanel(new BorderLayout(0, 8));
		all.setBorder(new EmptyBorder(14, 14, 12, 8));
		all.add(new JLabel(String.valueOf(message)), BorderLayout.NORTH);
		all.add(field, BorderLayout.CENTER);
		all.add(buttons, BorderLayout.SOUTH);
		d.setContentPane(all);
		d.pack();
		d.setLocationRelativeTo(null);
		d.setVisible(true);
		field.requestFocusInWindow();
		EventQueue.during(d);
		return typed[0];
	}

	/** Asks, and waits: which of [options] was pressed, or CLOSED_OPTION. */
	public static int showOptionDialog(Component by, Object message, String title, int kind, int type, Icon icon, Object[] options, Object first) {
		int[] answer = {CLOSED_OPTION};
		JDialog d = new JDialog(null, title, Dialog.ModalityType.APPLICATION_MODAL);
		String text = String.valueOf(message);
		if (!Words.html(text)) {
			text = text.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>");
			text = "<html><body style='width:" + Math.min(320, d.getFontMetrics(Look.font()).stringWidth(text) + 4) + "px'>" + text + "</body></html>";
		}
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		for (int i = 0; i < options.length; i++) {
			int mine = i;
			JButton b = new JButton(String.valueOf(options[i]));
			b.addActionListener(e -> {
				answer[0] = mine;
				d.dispose();
			});
			buttons.add(b);
		}
		JPanel all = new JPanel(new BorderLayout(0, 14));
		all.setBorder(new EmptyBorder(14, 14, 12, 8));
		all.add(new JLabel(text), BorderLayout.CENTER);
		all.add(buttons, BorderLayout.SOUTH);
		d.setContentPane(all);
		d.pack();
		d.setLocationRelativeTo(null);
		d.setVisible(true);
		EventQueue.during(d);
		return answer[0];
	}

	private JOptionPane() {
	}
}
