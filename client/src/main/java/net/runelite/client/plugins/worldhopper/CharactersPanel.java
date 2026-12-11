package net.runelite.client.plugins.worldhopper;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import rt4.AcademyCharacters;

/**
 * academy: the World Hopper's Characters tab (choose the character, then the world select tab): the account's characters (rt4.AcademyCharacters), one row each as the Worlds tab draws
 * a world (name, combat, total of its most progressed world). A click chooses the character and the view goes to the
 * Worlds tab, where choosing a world plays it there. Manage, below: a new character (its name: it uses this account's
 * password) and adding one you already have (its own password, once).
 */
class CharactersPanel extends PluginPanel
{
	private static final Color CHOSEN = new Color(66, 227, 17);
	private static final Color ODD_ROW = new Color(44, 44, 44);
	static final int NAME_WIDTH = 120, CB_WIDTH = 44;

	private final Consumer<AcademyCharacters.Char> choose;
	private final Consumer<String> create;
	private final BiConsumer<String, String> add;
	/** "Account: <name>", the login that owns the list, and how its characters log in. */
	private final JLabel account = new JLabel();
	static final String EXPLAINER = "Log in with this account's name and password to play any of these characters.";
	static final String NO_NEW_PASSWORD = "Uses this account's password; no new password needed.";
	private final JLabel state = new JLabel();
	private final JPanel list = new JPanel(new GridLayout(0, 1));
	private final List<JPanel> rows = new ArrayList<>();
	private final JTextField name = new JTextField();
	private final JTextField addName = new JTextField();
	private final javax.swing.JPasswordField addPassword = new javax.swing.JPasswordField();

	CharactersPanel(Consumer<AcademyCharacters.Char> choose, Consumer<String> create, BiConsumer<String, String> add)
	{
		this.choose = choose;
		this.create = create;
		this.add = add;
		account.setForeground(Color.WHITE);
		account.setFont(FontManager.getRunescapeBoldFont());
		add(account);
		add(small("<html>" + EXPLAINER + "</html>"));
		state.setFont(FontManager.getRunescapeSmallFont());
		state.setForeground(Color.LIGHT_GRAY);
		add(state);
		add(list);

		// Manage: compact, below the list
		JPanel manage = new JPanel(new DynamicGridLayout(0, 1, 0, 3));
		manage.setBorder(new EmptyBorder(10, 0, 0, 0));
		JLabel title = new JLabel("Manage");
		title.setForeground(Color.WHITE);
		manage.add(title);
		manage.add(small("<html>New character: its name. " + NO_NEW_PASSWORD + "</html>"));
		manage.add(row(name, "Create", e -> createChosen()));
		manage.add(small("<html>Add a character you already have: its name and its own password, once.</html>"));
		addName.setToolTipText("its name");
		manage.add(addName);
		addPassword.setToolTipText("its own password");
		manage.add(row(addPassword, "Add", e -> addChosen()));
		add(manage);
	}

	private static JPanel row(JTextField field, String button, java.awt.event.ActionListener go)
	{
		JPanel p = new JPanel(new BorderLayout(4, 0));
		p.add(field, BorderLayout.CENTER);
		JButton b = new JButton(button);
		b.addActionListener(go);
		field.addActionListener(go);
		p.add(b, BorderLayout.EAST);
		return p;
	}

	private static JLabel small(String text)
	{
		JLabel l = new JLabel(text);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(Color.LIGHT_GRAY);
		return l;
	}

	/** The account the list is for, by the name it logs in with. */
	void account(String name)
	{
		account.setText(name == null || name.isEmpty() ? "Account: -" : "Account: " + shown(name));
	}

	String accountText()
	{
		return account.getText();
	}

	/** The add form's name and password to the world; the password field is cleared at once. */
	void addChosen()
	{
		String n = addName.getText().trim();
		String p = new String(addPassword.getPassword());
		addPassword.setText("");
		if (!n.matches("[A-Za-z0-9 _]{1,12}") || p.isEmpty())
		{
			state.setText("<html>Enter the character's name and its own password.</html>");
			return;
		}
		add.accept(n, p);
		addName.setText("");
	}

	/** For a test: types into the add form. */
	void typeAdd(String n, String p)
	{
		addName.setText(n);
		addPassword.setText(p);
	}

	private void createChosen()
	{
		String n = name.getText().trim();
		if (!n.matches("[A-Za-z0-9 _]{1,12}"))
		{
			state.setText("<html>Names are 1-12 letters, numbers and spaces.</html>");
			return;
		}
		create.accept(n);
		name.setText("");
	}

	/** Shows the account's [chars] one row each, the one [chosen] names green, and [why] when there is nothing. On the EDT. */
	void show(List<AcademyCharacters.Char> chars, String why, String chosen)
	{
		state.setText("<html>" + (why == null || why.isEmpty() ? (chars.isEmpty() ? "No characters yet: make one below." : "Choose a character, then a world.") : why) + "</html>");
		list.removeAll();
		rows.clear();
		list.add(header());
		int i = 0;
		for (AcademyCharacters.Group g : AcademyCharacters.groups(chars))
		{
			JPanel row = row(g, i++ % 2 == 1, g.name.equals(chosen));
			rows.add(row);
			list.add(row);
		}
		revalidate();
		repaint();
	}

	/** The Worlds tab's header, over this list's columns. */
	private static JPanel header()
	{
		JPanel h = new JPanel(new BorderLayout());
		WorldTableHeader name = new WorldTableHeader("Character", false, true, () -> { });
		name.setPreferredSize(new Dimension(NAME_WIDTH, 20));
		WorldTableHeader cb = new WorldTableHeader("Cb", false, true, () -> { });
		cb.setPreferredSize(new Dimension(CB_WIDTH, 20));
		JPanel left = new JPanel(new BorderLayout());
		left.add(name, BorderLayout.WEST);
		left.add(cb, BorderLayout.CENTER);
		h.add(left, BorderLayout.WEST);
		h.add(new WorldTableHeader("Total", false, true, () -> { }), BorderLayout.CENTER);
		return h;
	}

	/** A character's row, as WorldTableRow draws a world's: its name, combat and total; the chosen one green. A click chooses it. */
	private JPanel row(AcademyCharacters.Group g, boolean stripe, boolean chosen)
	{
		JPanel row = new JPanel(new BorderLayout());
		row.setBorder(new EmptyBorder(2, 0, 2, 0));
		Color bg = stripe ? ODD_ROW : ColorScheme.DARK_GRAY_COLOR;
		row.setBackground(bg);
		AcademyCharacters.Char main = g.main();
		Color fg = chosen ? CHOSEN : Color.WHITE;
		JLabel who = new JLabel(shown(g.name));
		who.setForeground(fg);
		who.setBorder(new EmptyBorder(0, 5, 0, 0));
		who.setPreferredSize(new Dimension(NAME_WIDTH, who.getPreferredSize().height));
		JLabel cb = new JLabel(String.valueOf(main.combat));
		cb.setFont(FontManager.getRunescapeSmallFont());
		cb.setForeground(fg);
		cb.setBorder(new EmptyBorder(0, 5, 0, 0));
		cb.setPreferredSize(new Dimension(CB_WIDTH, cb.getPreferredSize().height));
		JLabel total = new JLabel(main.total > 0 ? String.valueOf(main.total) : "-");
		total.setFont(FontManager.getRunescapeSmallFont());
		total.setForeground(fg);
		total.setBorder(new EmptyBorder(0, 5, 0, 0));
		JPanel left = new JPanel(new BorderLayout());
		left.setOpaque(false);
		left.add(who, BorderLayout.WEST);
		left.add(cb, BorderLayout.CENTER);
		row.add(left, BorderLayout.WEST);
		row.add(total, BorderLayout.CENTER);
		row.setToolTipText("Choose " + shown(g.name) + ", then a world");
		row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		row.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				choose.accept(main);
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				row.setBackground(bg.brighter());
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				row.setBackground(bg);
			}
		});
		return row;
	}

	/** The rows as shown, for a test. */
	List<JPanel> rows()
	{
		return rows;
	}

	/** A name as the game shows it ("walk_alt" is "Walk Alt"). */
	static String shown(String name)
	{
		StringBuilder b = new StringBuilder();
		for (String w : name.replace('_', ' ').split(" "))
		{
			if (!w.isEmpty())
			{
				b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
			}
		}
		return b.toString();
	}
}
