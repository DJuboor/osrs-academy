package net.runelite.client.plugins.worldhopper;

import java.awt.BorderLayout;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import javax.swing.JLabel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;

/**
 * academy: the World Hopper's sidebar, two tabs: Characters (the account's characters: a click chooses one) and Worlds
 * (the world switcher, as it was), whose "Playing as: <character> (change)" line says who a world chosen there plays
 * (character first, then the world).
 */
class WorldHopperPanel extends PluginPanel
{
	private final WorldSwitcherPanel worlds;
	private final Runnable showCharacters;
	private volatile boolean onCharacters;
	private final MaterialTabGroup tabs;
	private final MaterialTab worldsTab, charactersTab;
	private final JLabel playingAs = new JLabel();

	WorldHopperPanel(WorldSwitcherPanel worlds, CharactersPanel characters, Runnable showCharacters)
	{
		super(false);
		this.worlds = worlds;
		this.showCharacters = showCharacters;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		JPanel display = new JPanel();
		tabs = new MaterialTabGroup(display);
		tabs.setBorder(new EmptyBorder(6, 0, 4, 0));
		// the Worlds tab: "Playing as" over the world list, its "change" back to the characters
		JPanel worldsView = new JPanel(new BorderLayout());
		JPanel bar = new JPanel(new BorderLayout());
		bar.setBorder(new EmptyBorder(4, 8, 4, 8));
		bar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		playingAs.setFont(FontManager.getRunescapeFont());
		playingAs.setForeground(java.awt.Color.WHITE);
		JLabel change = new JLabel("change");
		change.setFont(FontManager.getRunescapeSmallFont());
		change.setForeground(ColorScheme.BRAND_ORANGE);
		change.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		change.addMouseListener(new java.awt.event.MouseAdapter()
		{
			@Override
			public void mousePressed(java.awt.event.MouseEvent e)
			{
				showCharactersTab();
			}
		});
		bar.add(playingAs, BorderLayout.CENTER);
		bar.add(change, BorderLayout.EAST);
		worldsView.add(bar, BorderLayout.NORTH);
		worldsView.add(worlds.getWrappedPanel(), BorderLayout.CENTER);
		worldsTab = new MaterialTab("Worlds", tabs, worldsView);
		charactersTab = new MaterialTab("Characters", tabs, characters.getWrappedPanel());
		for (MaterialTab t : new MaterialTab[]{worldsTab, charactersTab})
		{
			t.setFont(FontManager.getRunescapeFont()); // as the panel's other labels: the default left the tabs blank
		}
		tabs.setOpaque(true);
		tabs.setBackground(ColorScheme.DARK_GRAY_COLOR);
		tabs.addTab(charactersTab);
		tabs.addTab(worldsTab);
		tabs.select(worldsTab);
		worldsTab.setOnSelectEvent(() -> { onCharacters = false; worlds.onActivate(); return true; });
		charactersTab.setOnSelectEvent(() -> { onCharacters = true; worlds.onDeactivate(); showCharacters.run(); return true; });
		add(tabs, BorderLayout.NORTH);
		add(display, BorderLayout.CENTER);
	}

	boolean isOnCharacters()
	{
		return onCharacters;
	}

	/** "Playing as: <character>" (or nobody chosen yet). On the EDT. */
	void playingAs(String character)
	{
		playingAs.setText(character == null || character.isEmpty() ? "Choose a character first" : "Playing as: " + CharactersPanel.shown(character));
	}

	String playingAsText()
	{
		return playingAs.getText();
	}

	/** To the Worlds tab: a character was chosen, the world comes next. On the EDT. */
	void showWorldsTab()
	{
		tabs.select(worldsTab);
	}

	void showCharactersTab()
	{
		tabs.select(charactersTab);
	}

	@Override
	public void onActivate()
	{
		if (onCharacters)
		{
			showCharacters.run();
		}
		else
		{
			worlds.onActivate();
		}
	}

	@Override
	public void onDeactivate()
	{
		worlds.onDeactivate();
	}
}
