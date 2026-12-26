/*
 * BSD 2-Clause License
 *
 * Copyright (c) 2020, Lars van Soest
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

package net.runelite.client.plugins.emoteclueitems.ui;

import net.runelite.client.plugins.emoteclueitems.data.EmoteClue;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueAssociations;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem;
import net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemCollectionPanel;
import net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemGrid;
import net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemPanel;
import net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteCluePanel;
import net.runelite.client.plugins.emoteclueitems.ui.components.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.PluginPanel;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Main {@link net.runelite.client.ui.PluginPanel} of the {@link net.runelite.client.plugins.emoteclueitems.EmoteClueItemsPlugin}.
 * <p>
 * Creates a hierarchy of all {@link net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem} requirements for completing {@link net.runelite.client.plugins.emoteclueitems.data.EmoteClue} in Runescape.
 * <p>
 * Provides functionality to change requirement statuses and toggling UI functionality.
 * <p>
 * Consists of a {@link net.runelite.client.plugins.emoteclueitems.ui.components.TabMenu} with a tab for a {@link net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemGrid}. academy: this world has no STASH units, so no Stashes tab.
 *
 * @author Lars van Soest
 * @since 1.0.4
 */
public class EmoteClueItemsPanel extends PluginPanel
{
	private final Map<EmoteClueItem, EmoteClueItemPanel> itemPanelMap;
	private final Map<EmoteClue, EmoteCluePanel> emoteCluePanelMap;

	private final Map<EmoteClueItem, ArrayList<EmoteClueItemCollectionPanel>> collectionPanelsMap;

	private final Map<EmoteClueItem, ItemSlotPanel> itemSlotPanelMap;

	private final EmoteClueItemGrid clueItemsGrid;

	/**
	 * Creates the panel.
	 *
	 * @param palette                  Colour scheme for the grid.
	 * @param itemManager              RuneLite's itemManager to derive item icons in {@link net.runelite.client.plugins.emoteclueitems.ui.components.ItemCollectionPanel}.
	 * @param pluginName               Plugin name to display in the footer.
	 * @param pluginVersion            Plugin version to display in the footer.
	 * @param gitHubUrl                Hyperlink when clicking the GitHub icon in the footer.
	 */
	public EmoteClueItemsPanel(
			final EmoteClueItemsPalette palette, final ItemManager itemManager, final String pluginName, final String pluginVersion,
			final String gitHubUrl, final String payPalUrl)
	{
		super();
		super.setLayout(new GridBagLayout());
		super.getScrollPane().setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);

		this.collectionPanelsMap = new HashMap<>();

		// Create item panels.
		this.itemPanelMap = EmoteClueAssociations.EmoteClueItemParentToEmoteClues
				.keySet()
				.stream()
				.collect(Collectors.toMap(Function.identity(), emoteClueItem -> new EmoteClueItemPanel(palette, emoteClueItem)));

		// Create an item slot panels for collection logs.
		this.itemSlotPanelMap = EmoteClueAssociations.ItemIdToEmoteClueItem
				.entrySet()
				.stream()
				.collect(Collectors.toMap(Map.Entry::getValue, entry -> new ItemSlotPanel(itemManager, entry.getKey(), entry.getValue().getCollectiveName())));

		// Create emote clue panels.
		this.emoteCluePanelMap = EmoteClue.CLUES.stream().collect(Collectors.toMap(Function.identity(), emoteClue -> new EmoteCluePanel(palette, emoteClue)));

		// Setup item panels.
		this.itemPanelMap.forEach((emoteClueItem, itemPanel) ->
		{
			final EmoteClueItemCollectionPanel collectionPanel = new EmoteClueItemCollectionPanel(palette,
					"Eligible Inventory Items",
					6
			);
			collectionPanel.addRequirement(emoteClueItem);
			this.addEmoteClueItemToCollectionPanel(collectionPanel, emoteClueItem);
			itemPanel.setItemCollectionPanel(collectionPanel);
			Arrays.stream(EmoteClueAssociations.EmoteClueItemParentToEmoteClues.get(emoteClueItem)).map(this.emoteCluePanelMap::get).forEach(itemPanel::addChild);
		});

		this.clueItemsGrid = new EmoteClueItemGrid(palette);
		this.clueItemsGrid.load(this.itemPanelMap.values());

		final TabMenu tabMenu = new TabMenu(palette, this.clueItemsGrid, "Items", "Emote Clue Items");

		final GridBagConstraints c = new GridBagConstraints();
		c.fill = GridBagConstraints.BOTH;
		c.weightx = 1;
		c.weighty = 1;
		c.gridx = 0;
		c.gridy = 0;

		super.add(new HeaderPanel(pluginName, pluginVersion, gitHubUrl, payPalUrl), c);
		c.gridy++;

		super.add(tabMenu, c);
		c.gridy++;
		super.add(this.clueItemsGrid, c);
	}

	/**
	 * Sets all requirement progression for emoteClueItems back to incomplete.
	 */
	public void reset()
	{
		for (final EmoteClueItem emoteClueItem : EmoteClueItem.values())
		{
			this.setEmoteClueItemQuantity(emoteClueItem, 0);
			this.setEmoteClueItemStatus(emoteClueItem, StatusPanel.Status.InComplete);
			this.setEmoteClueItemCollectionLogStatus(emoteClueItem, StatusPanel.Status.InComplete);
		}
		this.clueItemsGrid.reset();
	}

	private void addEmoteClueItemToCollectionPanel(final EmoteClueItemCollectionPanel collectionPanel, final EmoteClueItem emoteClueItem)
	{
		final ArrayList<EmoteClueItemCollectionPanel> collectionPanels = this.collectionPanelsMap.getOrDefault(emoteClueItem, new ArrayList<>());
		collectionPanels.add(collectionPanel);
		this.collectionPanelsMap.put(emoteClueItem, collectionPanels);

		final ItemSlotPanel slotPanel = this.itemSlotPanelMap.get(emoteClueItem);
		if (slotPanel != null)
		{
			collectionPanel.addItem(slotPanel);
			return;
		}
		final List<EmoteClueItem> successors = emoteClueItem.getChildren();
		if (successors != null)
		{
			for (final EmoteClueItem successor : successors)
			{
				this.addEmoteClueItemToCollectionPanel(collectionPanel, successor);
			}
		}
	}

	/**
	 * Changes an item sprite to represent given quantity, if a mapping to {@link ItemSlotPanel} exists.
	 *
	 * @param emoteClueItem the {@link net.runelite.client.plugins.cluescrolls.clues.item.SingleItemRequirement} {@link EmoteClueItem} requirement containing the item sprite.
	 * @param quantity      the item quantity the item sprite should show.
	 */
	public void setEmoteClueItemQuantity(final EmoteClueItem emoteClueItem, final int quantity)
	{
		final ItemSlotPanel slotPanel = this.itemSlotPanelMap.get(emoteClueItem);
		if (slotPanel != null)
		{
			slotPanel.setQuantity(quantity);
		}
	}

	/**
	 * Changes an {@link net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem} requirement status for all {@link ItemCollectionPanel} that contain it and are used by the {@link net.runelite.client.plugins.emoteclueitems.ui.EmoteClueItemsPanel}.
	 *
	 * @param emoteClueItem the EmoteClueItem requirement to change the status of in all corresponding {@link ItemCollectionPanel}.
	 * @param status        the new status of the EmoteClueItem requirement.
	 */
	public void setEmoteClueItemCollectionLogStatus(final EmoteClueItem emoteClueItem, final StatusPanel.Status status)
	{
		for (final EmoteClueItemCollectionPanel collectionPanel : this.collectionPanelsMap.get(emoteClueItem))
		{
			collectionPanel.setStatus(emoteClueItem, status);
		}
	}

	/**
	 * Changes an {@link net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem} {@link net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemPanel} status panel to represent given status, if a mapping to {@link net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemPanel} exists.
	 *
	 * @param emoteClueItem the emote to change the status of in the corresponding {@link net.runelite.client.plugins.emoteclueitems.ui.stashes.StashUnitPanel}.
	 * @param status        the desired {@link StatusPanel.Status} status to display.
	 */
	public void setEmoteClueItemStatus(final EmoteClueItem emoteClueItem, final StatusPanel.Status status)
	{
		final EmoteClueItemPanel itemPanel = this.itemPanelMap.get(emoteClueItem);
		if (itemPanel != null)
		{
			itemPanel.setStatus(status);
		}
	}

	/**
	 * Underneath the {@link net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemGrid}'s searchbar, add a notification with given text.
	 * <p>
	 * Overwrites existing notification.
	 * <p>
	 * Notification can be removed by {@link #removeEmoteClueItemGridDisclaimer()}.
	 *
	 * @param text text to display in the notification.
	 */
	public void setEmoteClueItemGridDisclaimer(final String text)
	{
		this.clueItemsGrid.setDisclaimer(text, null);
	}

	/**
	 * Underneath the {@link net.runelite.client.plugins.emoteclueitems.ui.clues.EmoteClueItemGrid}'s searchbar, add a notification with given text.
	 * <p>
	 * Overwrites existing notification.
	 * <p>
	 * Notification can be removed by {@link #removeEmoteClueItemGridDisclaimer()}.
	 *
	 * @param text    text to display in the notification.
	 * @param onClose runnable to execute when user clicks the notification close button.
	 */
	public void setEmoteClueItemGridDisclaimer(final String text, final Runnable onClose)
	{
		this.clueItemsGrid.setDisclaimer(text, onClose);
	}

	/**
	 * Removes any notification added by {@link #setEmoteClueItemGridDisclaimer(String)}.
	 */
	public void removeEmoteClueItemGridDisclaimer()
	{
		this.clueItemsGrid.removeDisclaimer();
	}
}
