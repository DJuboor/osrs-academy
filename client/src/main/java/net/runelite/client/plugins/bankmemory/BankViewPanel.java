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
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.ui.components.PluginErrorPanel;

/** A bank's items: their worth, the search field, the list and when it was. */
class BankViewPanel extends JPanel
{
	static final int PAD = 8;
	static final String COPY = "Copy item data to clipboard";

	private final JLabel syncTimeLabel = new JLabel();
	private final JPanel northPanel = new JPanel(new BorderLayout(0, PAD / 2));
	private final IconTextField filterField = new IconTextField();
	private final ValueDisplayPanel valueDisplay = new ValueDisplayPanel();
	private final FilterableItemListModel listModel = new FilterableItemListModel();
	private final JList<ItemListEntry> itemsList = new JList<>(listModel);
	private final JScrollPane itemsScrollPane;
	private final PluginErrorPanel errorPanel = new PluginErrorPanel();
	private final ListCellRenderer<ItemListEntry> renderer;
	private boolean showingItems;

	/** The rows are [renderer]'s, which is the label it draws them with. */
	<R extends JLabel & ListCellRenderer<ItemListEntry>> BankViewPanel(R renderer, boolean differences)
	{
		super(false);
		this.renderer = renderer;
		setLayout(new BorderLayout(0, PAD));
		setBorder(BorderFactory.createEmptyBorder(PAD, 0, PAD, 0));

		valueDisplay.setStylisedForDiffs(differences);
		northPanel.add(valueDisplay, BorderLayout.NORTH);
		northPanel.add(filterField, BorderLayout.SOUTH);

		itemsList.setCellRenderer(renderer);
		itemsList.setBackground(ColorScheme.DARK_GRAY_COLOR); // academy: the default is white, under near-white names
		itemsScrollPane = new JScrollPane(itemsList);

		filterField.setIcon(IconTextField.Icon.SEARCH);
		filterField.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 30));
		filterField.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		filterField.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		filterField.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				filter();
			}
		});

		syncTimeLabel.setFont(FontManager.getRunescapeSmallFont());

		errorPanel.setContent(BankMemoryPlugin.NAME,
			"Log in to a character and open a bank window to populate bank data for that character.");
	}

	private void filter()
	{
		listModel.applyFilter(filterField.getText());
		sizeRows();
		itemsScrollPane.getVerticalScrollBar().setValue(0);
	}

	/**
	 * academy: the list measured by its widest row alone, which gives the size it would come to by itself; left to that, it
	 * lays out (and here draws the picture of) every item in the bank.
	 */
	private void sizeRows()
	{
		JComponent label = (JComponent) renderer;
		FontMetrics metrics = label.getFontMetrics(label.getFont());
		ItemListEntry widest = null;
		int width = -1;
		for (int i = 0; i < listModel.getSize(); i++)
		{
			ItemListEntry e = listModel.getElementAt(i);
			int w = metrics.stringWidth(e.getItemName());
			if (w > width)
			{
				width = w;
				widest = e;
			}
		}
		if (widest != null)
		{
			Dimension row = renderer.getListCellRendererComponent(itemsList, widest, 0, false, false).getPreferredSize();
			itemsList.setFixedCellWidth(row.width);
			itemsList.setFixedCellHeight(row.height);
		}
	}

	void displayNoDataMessage()
	{
		reset();
		add(errorPanel, BorderLayout.NORTH);
		revalidate();
		repaint();
	}

	/** Without items, search text or anything shown. */
	void reset()
	{
		listModel.setListContents(List.of());
		filterField.setText("");
		itemsScrollPane.getVerticalScrollBar().setValue(0);
		removeAll();
		showingItems = false;
	}

	void updateTimeDisplay(String timeString)
	{
		syncTimeLabel.setText("Data from: " + timeString);
	}

	void displayItemListings(List<ItemListEntry> items, boolean preserveScrollPos)
	{
		if (!showingItems)
		{
			removeAll();
			add(northPanel, BorderLayout.NORTH);
			add(itemsScrollPane, BorderLayout.CENTER);
			add(syncTimeLabel, BorderLayout.SOUTH);
			showingItems = true;
		}
		int scrolled = preserveScrollPos ? itemsScrollPane.getVerticalScrollBar().getValue() : 0;

		long geValue = 0;
		long haValue = 0;
		for (ItemListEntry item : items)
		{
			geValue += item.getGeValue();
			haValue += item.getHaValue();
		}
		valueDisplay.setValues(geValue, haValue);
		listModel.setListContents(items);
		sizeRows();

		validate();
		itemsScrollPane.getVerticalScrollBar().setValue(scrolled);
		repaint();
	}

	/** The list's right-click menu, which copies the items shown. */
	void setCopyAction(Runnable copy)
	{
		JPopupMenu menu = new JPopupMenu();
		menu.add(menuItem(COPY, m -> copy.run()));
		itemsList.setComponentPopupMenu(menu);
	}

	static JMenuItem menuItem(String text, Consumer<JMenuItem> action)
	{
		JMenuItem item = new JMenuItem(text);
		item.addActionListener(e -> action.accept(item));
		return item;
	}
}
