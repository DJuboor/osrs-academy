package net.runelite.client.plugins.bugreport;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.shadowlabel.JShadowedLabel;
import rt4.AcademyTestSteps;

/**
 * Beta's Test notes, a sibling of Report a bug in the same sidebar (no separate notes window). A row
 * of step chips, each with its number and result; under them the chosen step's text, its three results (tick, nit,
 * cross) and a multi-line note. The corner test box (rt4.AcademyTests) opens this panel at a step on a nit or a cross, or
 * only switches the chip when it is already open. Submit sends one comment with every step's result and note, the
 * screenshot and the recording.
 */
class TestNotesPanel extends PluginPanel
{
	private static final Color PASS = new Color(0x4C, 0xC1, 0x5C);
	private static final Color FAIL = new Color(0xE6, 0x4B, 0x4B);
	private static final Color NIT = new Color(0xFF, 0xD2, 0x4A);
	/** The panel's fonts have no tick or cross: they are drawn (a green tick, a red cross, an empty box). */
	static final Icon[] MARKS = {mark(AcademyTestSteps.NONE), mark(AcademyTestSteps.PASS), null, mark(AcademyTestSteps.FAIL)};

	final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 3));
	final List<JToggleButton> chipButtons = new ArrayList<>();
	final JLabel issue = new JLabel(" ");
	final JLabel step = new JLabel(" ");
	final JToggleButton[] results = {null, new JToggleButton(MARKS[1]), new JToggleButton("nit"), new JToggleButton(MARKS[3])};
	final JTextArea note = new JTextArea(10, 0);
	final JButton submit = new JButton("Submit");
	final JLabel status = new JLabel(" ");
	private final Supplier<AcademyTestSteps> steps;
	private final BiConsumer<Integer, Integer> mark;
	private final Runnable opened, closed;
	private boolean filling; // the note is being set from the model: not the player typing
	private AcademyTestSteps shown;

	/** [steps] the test set up (or null), [mark] a step's result, [send] Submit; [opened] and [closed] as the panel shows. */
	TestNotesPanel(Supplier<AcademyTestSteps> steps, BiConsumer<Integer, Integer> mark, Runnable send, Runnable opened, Runnable closed)
	{
		this.steps = steps;
		this.mark = mark;
		this.opened = opened;
		this.closed = closed;
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new BorderLayout(0, 8));
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JLabel title = new JShadowedLabel("Test notes");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		issue.setFont(FontManager.getRunescapeSmallFont());
		issue.setForeground(Color.GRAY);
		chips.setBackground(ColorScheme.DARK_GRAY_COLOR);
		step.setFont(FontManager.getRunescapeSmallFont());
		step.setForeground(ColorScheme.TEXT_COLOR);
		JPanel resultRow = new JPanel(new GridLayout(1, 3, 4, 0));
		resultRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		for (int r = 1; r <= 3; r++)
		{
			int result = r;
			results[r].setFocusable(false);
			results[r].addActionListener(e ->
			{
				AcademyTestSteps s = steps.get();
				if (s != null)
				{
					mark.accept(s.chosen(), result);
				}
			});
			resultRow.add(results[r]);
		}
		JPanel header = new JPanel(new GridLayout(0, 1, 0, 4));
		header.setBackground(ColorScheme.DARK_GRAY_COLOR);
		header.add(title);
		header.add(issue);
		JPanel top = new JPanel(new BorderLayout(0, 6));
		top.setBackground(ColorScheme.DARK_GRAY_COLOR);
		top.add(header, BorderLayout.NORTH);
		top.add(chips, BorderLayout.CENTER);
		JPanel stepBox = new JPanel(new BorderLayout(0, 6));
		stepBox.setBackground(ColorScheme.DARK_GRAY_COLOR);
		stepBox.add(step, BorderLayout.NORTH);
		stepBox.add(resultRow, BorderLayout.SOUTH);
		top.add(stepBox, BorderLayout.SOUTH);

		note.setLineWrap(true);
		note.setWrapStyleWord(true);
		note.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		note.setForeground(ColorScheme.TEXT_COLOR);
		note.setCaretColor(Color.WHITE);
		note.setBorder(new EmptyBorder(6, 6, 6, 6));
		note.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				typed();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				typed();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				typed();
			}
		});
		JScrollPane box = new JScrollPane(note);
		box.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 200));
		box.setBorder(BorderFactory.createLineBorder(ColorScheme.BORDER_COLOR));

		submit.setFocusable(false);
		submit.addActionListener(e -> send.run());
		status.setFont(FontManager.getRunescapeSmallFont());
		status.setForeground(Color.GRAY);
		JPanel footer = new JPanel(new GridLayout(0, 1, 0, 6));
		footer.setBackground(ColorScheme.DARK_GRAY_COLOR);
		footer.add(submit);
		footer.add(status);

		add(top, BorderLayout.NORTH);
		add(box, BorderLayout.CENTER);
		add(footer, BorderLayout.SOUTH);
		refresh();
	}

	@Override
	public void onActivate()
	{
		opened.run();
		refresh();
	}

	@Override
	public void onDeactivate()
	{
		closed.run();
	}

	private void typed()
	{
		AcademyTestSteps s = shown;
		if (!filling && s != null)
		{
			s.setNote(s.chosen(), note.getText());
		}
	}

	/** On the EDT: the chips, the chosen step, its results and its note, as the test stands. */
	void refresh()
	{
		AcademyTestSteps s = steps.get();
		boolean newTest = s != shown;
		shown = s;
		if (newTest || s == null || chipButtons.size() != s.size())
		{
			chips.removeAll();
			chipButtons.clear();
			if (s != null)
			{
				for (int i = 0; i < s.size(); i++)
				{
					int n = i;
					JToggleButton chip = new JToggleButton();
					chip.setFocusable(false);
					chip.setFont(FontManager.getRunescapeSmallFont());
					chip.addActionListener(e ->
					{
						s.choose(n);
						refresh();
					});
					chipButtons.add(chip);
					chips.add(chip);
				}
			}
			chips.revalidate();
			chips.repaint();
		}
		if (s == null)
		{
			issue.setText("<html>No test is set up. On Beta, open the Tests window (::tests) and Set up one.</html>");
			step.setText(" ");
			fill("");
			note.setEnabled(false);
			submit.setEnabled(false);
			for (int r = 1; r <= 3; r++)
			{
				results[r].setSelected(false);
				results[r].setEnabled(false);
			}
			return;
		}
		issue.setText("<html>#" + s.issue + " " + esc(s.title) + "</html>");
		for (int i = 0; i < chipButtons.size(); i++)
		{
			JToggleButton chip = chipButtons.get(i);
			int r = s.result(i);
			chip.setText((i + 1) + (r == AcademyTestSteps.NIT ? " nit" : ""));
			chip.setIcon(MARKS[r]);
			chip.setForeground(r == AcademyTestSteps.PASS ? PASS : r == AcademyTestSteps.NIT ? NIT : r == AcademyTestSteps.FAIL ? FAIL : ColorScheme.TEXT_COLOR);
			chip.setSelected(i == s.chosen());
		}
		int c = s.chosen();
		step.setText("<html>" + (c + 1) + ". " + esc(s.steps.get(c)) + "</html>");
		for (int r = 1; r <= 3; r++)
		{
			results[r].setEnabled(true);
			results[r].setSelected(s.result(c) == r);
		}
		note.setEnabled(true);
		if (!note.getText().equals(s.note(c)))
		{
			fill(s.note(c));
		}
		submit.setEnabled(s.complete());
		String o = s.outcome();
		status.setText(o == null ? "Give every step a result to submit." : "Submit sends: " + ("fail".equals(o) ? "Failed" : "nit".equals(o) ? "Passed with nits" : "Passed") + ".");
	}

	private void fill(String text)
	{
		filling = true;
		note.setText(text);
		filling = false;
	}

	static Icon mark(int result)
	{
		BufferedImage img = new BufferedImage(12, 12, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setStroke(new BasicStroke(2f));
		if (result == AcademyTestSteps.PASS)
		{
			g.setColor(PASS);
			g.drawPolyline(new int[] {1, 4, 10}, new int[] {6, 9, 2}, 3);
		}
		else if (result == AcademyTestSteps.FAIL)
		{
			g.setColor(FAIL);
			g.drawLine(2, 2, 9, 9);
			g.drawLine(9, 2, 2, 9);
		}
		else
		{
			g.setStroke(new BasicStroke(1f));
			g.setColor(Color.GRAY);
			g.drawRect(1, 1, 9, 9);
		}
		g.dispose();
		return new ImageIcon(img);
	}

	private static String esc(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;");
	}
}
