package net.runelite.client.plugins.bugreport;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.function.BiConsumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.shadowlabel.JShadowedLabel;

/**
 * The bug report panel, in RuneLite's look: what went wrong, typed into a box of up to [max] characters, and Submit.
 * Below it, how the last one went: sent (the box empties) or why not (the text stays, to send again).
 */
class BugReportPanel extends PluginPanel
{
	private static final Color SENT = new Color(0x4C, 0xC1, 0x5C);
	private static final Color FAILED = new Color(0xE6, 0x4B, 0x4B);

	final JTextArea text = new JTextArea(12, 0);
	final JButton submit = new JButton("Submit");
	final JLabel status = new JLabel(" ");
	private final JLabel count = new JLabel();
	private final int max;
	private final Runnable opened;
	private boolean sending;

	/**
	 * [send] takes the text and a callback for how it went (from any thread); [opened] runs each time the panel is shown.
	 */
	BugReportPanel(int max, BiConsumer<String, BiConsumer<Boolean, String>> send, Runnable opened)
	{
		this("Report a bug", BUG_HINT, max, send, opened);
	}

	/** What a report carries, said plainly (the website's privacy page lists the same). */
	static final String CARRIES = "Sent with it: a screenshot, your character's state and recent actions, your recent public chat, the client's log, its settings with passwords removed, your system's details and your IP address.";
	static final String BUG_HINT = "Say what went wrong and what you expected. " + CARRIES;

	/** The same panel under another [heading] and [hint]: a feature request's. */
	BugReportPanel(String heading, String hint, int max, BiConsumer<String, BiConsumer<Boolean, String>> send, Runnable opened)
	{
		this.max = max;
		this.opened = opened;
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout(0, 8));
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JLabel title = new JShadowedLabel(heading);
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		JLabel help = new JLabel("<html>" + hint + "</html>");
		help.setFont(FontManager.getRunescapeSmallFont());
		help.setForeground(Color.GRAY);
		JPanel header = new JPanel(new BorderLayout(0, 4));
		header.setBackground(ColorScheme.DARK_GRAY_COLOR);
		header.add(title, BorderLayout.NORTH);
		header.add(help, BorderLayout.CENTER);

		text.setLineWrap(true);
		text.setWrapStyleWord(true);
		text.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		text.setForeground(ColorScheme.TEXT_COLOR);
		text.setCaretColor(Color.WHITE);
		text.setBorder(new EmptyBorder(6, 6, 6, 6));
		((AbstractDocument) text.getDocument()).setDocumentFilter(new Cap());
		text.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				changed();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				changed();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				changed();
			}
		});
		JScrollPane box = new JScrollPane(text);
		box.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 220));
		box.setBorder(BorderFactory.createLineBorder(ColorScheme.BORDER_COLOR));

		count.setFont(FontManager.getRunescapeSmallFont());
		count.setForeground(Color.GRAY);
		submit.setFocusable(false);
		submit.addActionListener(e ->
		{
			sending = true;
			submit.setEnabled(false);
			show(ColorScheme.TEXT_COLOR, "Sending...");
			send.accept(text.getText(), (ok, said) -> SwingUtilities.invokeLater(() -> sent(ok, said)));
		});
		JPanel row = new JPanel(new BorderLayout());
		row.setBackground(ColorScheme.DARK_GRAY_COLOR);
		row.add(count, BorderLayout.WEST);
		row.add(submit, BorderLayout.EAST);
		status.setFont(FontManager.getRunescapeSmallFont());
		JPanel footer = new JPanel(new GridLayout(0, 1, 0, 6));
		footer.setBackground(ColorScheme.DARK_GRAY_COLOR);
		footer.add(row);
		footer.add(status);

		add(header, BorderLayout.NORTH);
		add(box, BorderLayout.CENTER);
		add(footer, BorderLayout.SOUTH);
		changed();
	}

	@Override
	public void onActivate()
	{
		opened.run();
		SwingUtilities.invokeLater(text::requestFocusInWindow);
	}

	/** How a submit went (on the EDT): sent empties the box; a failure keeps the text to send again. */
	void sent(boolean ok, String said)
	{
		sending = false;
		if (ok)
		{
			text.setText("");
		}
		show(ok ? SENT : FAILED, said);
		changed();
	}

	private void show(Color color, String said)
	{
		status.setForeground(color);
		status.setText("<html>" + said.replace("&", "&amp;").replace("<", "&lt;") + "</html>");
	}

	private void changed()
	{
		int n = text.getDocument().getLength();
		count.setText(n + " / " + max);
		submit.setEnabled(!sending && !text.getText().trim().isEmpty());
	}

	/** The box holds at most [max] characters: what is typed or pasted past that is cut. */
	private final class Cap extends DocumentFilter
	{
		@Override
		public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr) throws BadLocationException
		{
			replace(fb, offset, 0, string, attr);
		}

		@Override
		public void replace(FilterBypass fb, int offset, int length, String string, AttributeSet attrs) throws BadLocationException
		{
			int room = max - (fb.getDocument().getLength() - length);
			String s = string == null ? "" : string;
			super.replace(fb, offset, length, s.length() > room ? s.substring(0, Math.max(0, room)) : s, attrs);
		}
	}
}
