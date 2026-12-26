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
import java.awt.Component;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.components.TitleCaseListCellRenderer;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.SwingUtil;

/** What changed between two bank saves. */
class BankDiffPanel extends JPanel
{
	/** Asks for the differences between the two saves chosen; the list stays where it is for the same two again. */
	interface Listener
	{
		void compare(BankSave before, BankSave after, boolean keepListPosition);
	}

	private static final Icon REVERSE_ICON;
	private static final Icon REVERSE_ICON_HOVER;
	private static final String CURRENT_BANKS = "- Current banks -";
	private static final String SNAPSHOT_BANKS = "- Snapshots -";

	static
	{
		BufferedImage reverseIcon = ImageUtil.loadImageResource(BankDiffPanel.class, "reverse_icon.png");
		REVERSE_ICON = new ImageIcon(reverseIcon);
		REVERSE_ICON_HOVER = new ImageIcon(ImageUtil.alphaOffset(reverseIcon, -100));
	}

	private final BankViewPanel itemsList;
	private final Choice before = new Choice(), after = new Choice();
	private final Listener listener;
	private boolean disableSelectionListener;

	BankDiffPanel(BankItems items, Listener listener)
	{
		this.listener = listener;
		itemsList = new BankViewPanel(new DiffItemListRenderer(items), true);
		setLayout(new BorderLayout());
		add(itemsList, BorderLayout.CENTER);

		JPanel topPanel = new JPanel(new GridBagLayout());
		GridBagConstraints c = new GridBagConstraints();

		c.anchor = GridBagConstraints.WEST;
		c.weightx = 0;
		c.gridx = 0;
		c.gridy = 0;
		topPanel.add(new JLabel("Before"), c);
		c.gridy = 1;
		topPanel.add(new JLabel("After"), c);

		c.fill = GridBagConstraints.HORIZONTAL;
		c.weightx = 1;
		c.gridx = 1;
		c.gridy = 0;
		topPanel.add(before, c);
		c.gridy = 1;
		topPanel.add(after, c);

		c.fill = GridBagConstraints.NONE;
		c.weightx = 0;
		c.gridx = 2;
		c.gridy = 0;
		c.gridheight = 2;
		JButton reverseButton = new JButton(REVERSE_ICON);
		reverseButton.setRolloverIcon(REVERSE_ICON_HOVER);
		SwingUtil.removeButtonDecorations(reverseButton);
		reverseButton.addActionListener(a -> setSelections(after.save(), before.save(), false));
		topPanel.add(reverseButton, c);

		add(topPanel, BorderLayout.NORTH);

		before.addActionListener(a -> selectionChanged(false));
		after.addActionListener(a -> selectionChanged(false));
	}

	private void selectionChanged(boolean keepListPosition)
	{
		if (!disableSelectionListener && before.save() != null && after.save() != null)
		{
			listener.compare(before.save(), after.save(), keepListPosition);
		}
	}

	private void setSelections(BankSave newBefore, BankSave newAfter, boolean keepListPosition)
	{
		disableSelectionListener = true;
		before.setSelectedItem(newBefore);
		after.setSelectedItem(newAfter);
		disableSelectionListener = false;
		selectionChanged(keepListPosition);
	}

	/** The saves there are now; the two compared stay chosen while both are there, a current bank as it is now. */
	void displayBankOptions(List<BankSave> currentBanks, List<BankSave> snapshots)
	{
		BankSave wasBefore = before.save(), wasAfter = after.save();
		disableSelectionListener = true;
		before.fill(currentBanks, snapshots);
		after.fill(currentBanks, snapshots);
		disableSelectionListener = false;

		BankSave nowBefore = equivalent(wasBefore, currentBanks, snapshots), nowAfter = equivalent(wasAfter, currentBanks, snapshots);
		setSelections(nowBefore, nowAfter, true);
		if (wasBefore != null && wasAfter != null && (nowBefore == null || nowAfter == null))
		{
			itemsList.reset(); // one of them is gone
			revalidate();
			repaint();
		}
	}

	static BankSave equivalent(BankSave was, List<BankSave> currentBanks, List<BankSave> snapshots)
	{
		if (was == null)
		{
			return null;
		}
		return was.getSaveName() == null
			? currentBanks.stream().filter(s -> s.isOf(was.getAccount(), was.getWorld())).findFirst().orElse(null)
			: snapshots.stream().filter(s -> s.getId() == was.getId()).findFirst().orElse(null);
	}

	/** The differences between these two, unless others have been chosen since. */
	void displayItems(BankSave ofBefore, BankSave ofAfter, List<ItemListEntry> items, boolean keepListPosition)
	{
		if (before.save() == ofBefore && after.save() == ofAfter)
		{
			itemsList.displayItemListings(items, keepListPosition);
		}
	}

	void reset()
	{
		disableSelectionListener = true;
		before.setSelectedItem(null);
		after.setSelectedItem(null);
		disableSelectionListener = false;
		itemsList.reset();
	}

	/** A drop-down of the saves under their headings, which can't be chosen. */
	private static class Choice extends JComboBox<Object>
	{
		Choice()
		{
			setRenderer(new OptionsListRenderer());
			setBackground(ColorScheme.DARKER_GRAY_COLOR); // academy: as BankViewPanel's list
		}

		void fill(List<BankSave> currentBanks, List<BankSave> snapshots)
		{
			removeAllItems();
			if (!currentBanks.isEmpty())
			{
				addItem(CURRENT_BANKS);
				currentBanks.forEach(this::addItem);
			}
			if (!snapshots.isEmpty())
			{
				addItem(SNAPSHOT_BANKS);
				snapshots.forEach(this::addItem);
			}
			setSelectedItem(null); // a drop-down chooses its first by itself
		}

		@Override
		public void setSelectedItem(Object item)
		{
			if (item == null || item instanceof BankSave)
			{
				super.setSelectedItem(item);
			}
		}

		BankSave save()
		{
			Object selected = getSelectedItem();
			return selected instanceof BankSave ? (BankSave) selected : null;
		}
	}

	private static class OptionsListRenderer implements ListCellRenderer<Object>
	{
		private final TitleCaseListCellRenderer wrapped = new TitleCaseListCellRenderer();

		@Override
		public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus)
		{
			Object text = value == null ? "" : value;
			if (value instanceof BankSave)
			{
				BankSave save = (BankSave) value;
				text = save.getSaveName() == null ? save.owner() : save.getSaveName();
			}
			Component comp = wrapped.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
			Font font = FontManager.getRunescapeFont();
			Color colour = comp.getForeground();
			if (value instanceof String)
			{
				font = FontManager.getRunescapeBoldFont();
				colour = ColorScheme.BRAND_ORANGE;
			}
			comp.setFont(font);
			comp.setForeground(colour);
			return comp;
		}
	}
}
