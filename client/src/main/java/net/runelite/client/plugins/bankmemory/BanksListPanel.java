/*
 * Copyright (c) 2020, Samuel Holloway
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.bankmemory;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import static net.runelite.client.plugins.bankmemory.BankViewPanel.PAD;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.components.PluginErrorPanel;

/** Every bank save: the accounts' current banks, then the snapshots. */
class BanksListPanel extends JPanel
{
	/** What the player does with a save. */
	interface Listener
	{
		void open(BankSave save);

		void delete(BankSave save);

		void saveAs(BankSave save, String name);

		void copy(BankSave save);

		void compare();
	}

	private static final int CASKET = 405, NOTED_CASKET = 406;

	private final Listener listener;
	private final ImageIcon casketIcon, notedCasketIcon;
	private final PluginErrorPanel noDataMessage = new PluginErrorPanel();
	private final JPanel listPanel = new JPanel(new GridBagLayout());
	private final JPopupMenu bankEntryContextMenu = new JPopupMenu();
	private final ListEntryMouseListener mouseListener = new ListEntryMouseListener();

	BanksListPanel(BankItems items, Listener listener)
	{
		this.listener = listener;
		casketIcon = items.picture(CASKET, 1, false, this::repaint);
		notedCasketIcon = items.picture(NOTED_CASKET, 1, false, this::repaint);

		menuItem("Save snapshot...", this::askName);
		menuItem(BankViewPanel.COPY, listener::copy);
		menuItem("Delete save...", this::askDelete);

		setLayout(new BorderLayout());
		setBorder(BorderFactory.createEmptyBorder(PAD, 0, PAD, 0));

		noDataMessage.setContent("No bank saves", "You currently do not have any bank saves.");
		add(noDataMessage, BorderLayout.NORTH);

		JPanel listWrapper = new JPanel(new BorderLayout());
		listWrapper.add(listPanel, BorderLayout.NORTH);
		add(new JScrollPane(listWrapper), BorderLayout.CENTER);

		JButton compareBanks = new JButton("Compare bank saves");
		compareBanks.setBackground(ColorScheme.DARKER_GRAY_COLOR); // academy: as BankViewPanel's list
		compareBanks.addActionListener(a -> listener.compare());
		add(compareBanks, BorderLayout.SOUTH);
	}

	private void menuItem(String text, Consumer<BankSave> action)
	{
		bankEntryContextMenu.add(BankViewPanel.menuItem(text, i -> action.accept(((EntryPanel) bankEntryContextMenu.getInvoker()).save)));
	}

	private void askName(BankSave save)
	{
		String name;
		do
		{
			name = JOptionPane.showInputDialog(this, "Enter name for new bank snapshot:", "Save Snapshot As", JOptionPane.PLAIN_MESSAGE);
			if (name == null)
			{
				return;
			}
			name = name.trim();
		}
		while (name.isEmpty());
		listener.saveAs(save, name);
	}

	private void askDelete(BankSave save)
	{
		if (JOptionPane.showConfirmDialog(this, "Are you sure you want to delete this save?", BankMemoryPlugin.NAME, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
		{
			listener.delete(save);
		}
	}

	void updateBanksList(List<BankSave> currentBanks, List<BankSave> snapshots)
	{
		listPanel.removeAll();
		noDataMessage.setVisible(currentBanks.isEmpty() && snapshots.isEmpty());

		GridBagConstraints c = new GridBagConstraints();
		c.fill = GridBagConstraints.HORIZONTAL;
		c.weightx = 1;
		c.gridx = 0;
		c.gridy = 0;
		for (BankSave save : currentBanks)
		{
			add(save, casketIcon, c);
		}
		for (BankSave save : snapshots)
		{
			add(save, notedCasketIcon, c);
		}
		revalidate();
		repaint();
	}

	private void add(BankSave save, ImageIcon icon, GridBagConstraints c)
	{
		JPanel entriesGapPad = new JPanel(new BorderLayout());
		entriesGapPad.setBorder(BorderFactory.createEmptyBorder(PAD / 2, 0, PAD / 2, 0));
		entriesGapPad.add(new EntryPanel(save, icon), BorderLayout.NORTH);
		listPanel.add(entriesGapPad, c);
		c.gridy++;
	}

	private class EntryPanel extends JPanel
	{
		private final BankSave save;

		EntryPanel(BankSave save, ImageIcon icon)
		{
			this.save = save;
			setLayout(new GridBagLayout());
			setBorder(BorderFactory.createEmptyBorder(PAD, PAD, PAD, PAD));
			setBackground(ColorScheme.DARKER_GRAY_COLOR);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setToolTipText(save.getDateTimeString());
			setComponentPopupMenu(bankEntryContextMenu);

			GridBagConstraints c = new GridBagConstraints();
			c.gridx = 0;
			c.gridy = 0;
			c.weightx = 0;
			c.gridheight = 2;
			add(new JLabel(icon), c);

			c.fill = GridBagConstraints.HORIZONTAL;
			c.gridx = 1;
			c.weightx = 1;
			c.gridheight = 1;
			add(new JLabel(title(save)), c);

			c.gridy = 1;
			JLabel subLabel = new JLabel(save.getAccount());
			subLabel.setFont(FontManager.getRunescapeSmallFont());
			add(subLabel, c);

			addMouseListener(mouseListener);
		}
	}

	static String title(BankSave save)
	{
		return save.getSaveName() == null ? "Current bank" : save.getSaveName();
	}

	private class ListEntryMouseListener extends MouseAdapter
	{
		private final Color normalBgColour = ColorScheme.DARKER_GRAY_COLOR;
		private final Color hoverBgColour = ColorScheme.DARKER_GRAY_HOVER_COLOR;

		@Override
		public void mouseEntered(MouseEvent e)
		{
			e.getComponent().setBackground(hoverBgColour);
		}

		@Override
		public void mouseExited(MouseEvent e)
		{
			e.getComponent().setBackground(normalBgColour);
		}

		@Override
		public void mouseClicked(MouseEvent e)
		{
			if (SwingUtilities.isLeftMouseButton(e))
			{
				listener.open(((EntryPanel) e.getComponent()).save);
				mouseExited(e); // it won't come once the list has made way for the bank
			}
		}
	}
}
