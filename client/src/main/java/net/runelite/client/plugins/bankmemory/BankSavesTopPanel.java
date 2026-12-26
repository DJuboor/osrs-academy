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
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.SwingUtil;

/** The Saved banks tab: the list of saves, and in its place one of them or the comparison. */
class BankSavesTopPanel extends JPanel
{
	private static final Icon BACK_ICON;
	private static final Icon BACK_ICON_HOVER;

	static
	{
		BufferedImage backIcon = ImageUtil.loadImageResource(BankSavesTopPanel.class, "back_icon.png");
		BACK_ICON = new ImageIcon(backIcon);
		BACK_ICON_HOVER = new ImageIcon(ImageUtil.alphaOffset(backIcon, -100));
	}

	private final BanksListPanel banksListPanel;
	private final BankViewPanel bankViewPanel;
	private final BankDiffPanel bankDiffPanel;
	private final JPanel backButtonAndTitle = new JPanel();
	private final JLabel subUiTitle = new JLabel();

	BankSavesTopPanel(BankItems items, BanksListPanel.Listener listener, BankDiffPanel.Listener compared)
	{
		banksListPanel = new BanksListPanel(items, listener);
		bankViewPanel = new BankViewPanel(new ItemListRenderer(items), false);
		bankDiffPanel = new BankDiffPanel(items, compared);
		setLayout(new BorderLayout());

		backButtonAndTitle.setLayout(new BoxLayout(backButtonAndTitle, BoxLayout.LINE_AXIS));
		JButton backButton = new JButton(BACK_ICON);
		SwingUtil.removeButtonDecorations(backButton);
		backButton.setRolloverIcon(BACK_ICON_HOVER);
		backButton.addActionListener(e -> displayBanksListPanel());
		backButtonAndTitle.add(backButton);
		backButtonAndTitle.add(subUiTitle);
		displayBanksListPanel();
	}

	private void displayBanksListPanel()
	{
		bankViewPanel.reset();
		bankDiffPanel.reset();
		removeAll();
		add(banksListPanel, BorderLayout.CENTER);
		revalidate();
		repaint();
	}

	private void display(String title, JPanel panel)
	{
		removeAll();
		subUiTitle.setText(title);
		add(backButtonAndTitle, BorderLayout.NORTH);
		add(panel, BorderLayout.CENTER);
		revalidate();
		repaint();
	}

	void updateBanks(List<BankSave> currentBanks, List<BankSave> snapshots)
	{
		banksListPanel.updateBanksList(currentBanks, snapshots);
		bankDiffPanel.displayBankOptions(currentBanks, snapshots);
	}

	void displaySavedBank(BankSave save, List<ItemListEntry> items, Runnable copy)
	{
		display(BanksListPanel.title(save), bankViewPanel);
		bankViewPanel.setCopyAction(copy);
		bankViewPanel.updateTimeDisplay(save.getDateTimeString());
		bankViewPanel.displayItemListings(items, false);
	}

	void showBankDiffPanel()
	{
		display("Bank comparison", bankDiffPanel);
	}

	BankDiffPanel getDiffPanel()
	{
		return bankDiffPanel;
	}
}
