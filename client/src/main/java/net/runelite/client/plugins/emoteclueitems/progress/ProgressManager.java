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

package net.runelite.client.plugins.emoteclueitems.progress;

import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.cluescrolls.clues.item.AnyRequirementCollection;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;
import net.runelite.client.plugins.emoteclueitems.EmoteClueItemsConfig;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueAssociations;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem;
import net.runelite.client.plugins.emoteclueitems.overlay.WidgetInspector;
import net.runelite.client.plugins.emoteclueitems.ui.components.StatusPanel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Keeps track of item requirement progression. Contains inventory change functionality.
 *
 * @author Lars van Soest
 * @since 2.0.0
 */
public class ProgressManager
{
	/** academy: the container id the group's storage is taken in under (OSRS's). */
	public static final int GROUP_STORAGE = InventoryMonitor.GROUP_STORAGE;

	private final Client client;
	private final ClientThread clientThread;
	private final EmoteClueItemsConfig config;
	private final InventoryMonitor inventoryMonitor;
	private final HashMap<EmoteClueItem, StatusPanel.Status> inventoryStatusMap;
	private final BiConsumer<EmoteClueItem, Integer> onEmoteClueItemQuantityChanged;
	private final BiConsumer<EmoteClueItem, StatusPanel.Status> onEmoteClueItemInventoryStatusChanged;
	private final BiConsumer<EmoteClueItem, StatusPanel.Status> onEmoteClueItemStatusChanged;

	public ProgressManager(
			final Client client, final ClientThread clientThread, final EmoteClueItemsConfig config, final ItemManager itemManager,
			final BiConsumer<EmoteClueItem, Integer> onEmoteClueItemQuantityChanged, final BiConsumer<EmoteClueItem, StatusPanel.Status> onEmoteClueItemInventoryStatusChanged,
			final BiConsumer<EmoteClueItem, StatusPanel.Status> onEmoteClueItemStatusChanged)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.config = config;
		this.inventoryMonitor = new InventoryMonitor(config, itemId -> EmoteClueAssociations.canonicalize(itemManager, itemId));
		this.inventoryStatusMap = new HashMap<>(EmoteClueItem.values().length);
		this.onEmoteClueItemQuantityChanged = onEmoteClueItemQuantityChanged;
		this.onEmoteClueItemInventoryStatusChanged = onEmoteClueItemInventoryStatusChanged;
		this.onEmoteClueItemStatusChanged = onEmoteClueItemStatusChanged;

		this.reset();
	}

	/**
	 * Clears all cached progression data.
	 */
	public void reset()
	{
		this.inventoryMonitor.reset();
		for (final EmoteClueItem emoteClueItem : EmoteClueItem.values())
		{
			this.inventoryStatusMap.put(emoteClueItem, StatusPanel.Status.InComplete);
		}
	}

	/**
	 * Writes item container changes to progression data.
	 *
	 * @param containerId The modified item container
	 * @param items       The items in the container
	 */
	public void processInventoryChanges(final int containerId, final Item[] items)
	{
		this.clientThread.invoke(() -> {
			this.handleItemChanges(this.inventoryMonitor.fetchEmoteClueItemChanges(containerId, items));
		});
	}

	/**
	 * Toggles including items from the bank in the collection log.
	 * <p>
	 * Must be called on the clientThread.
	 *
	 * @param track True if the bank should be tracked, false otherwise.
	 * @see net.runelite.client.callback.ClientThread
	 */
	public void toggleBankTracking(final boolean track)
	{
		this.handleItemChanges(this.inventoryMonitor.toggleBankTracking(track));
	}

	/**
	 * Toggles including items from the inventory in the collection log.
	 * <p>
	 * Must be called on the clientThread.
	 *
	 * @param track True if the inventory should be tracked, false otherwise.
	 * @see net.runelite.client.callback.ClientThread
	 */
	public void toggleInventoryTracking(final boolean track)
	{
		this.handleItemChanges(this.inventoryMonitor.toggleInventoryTracking(track));
	}

	/**
	 * Toggles including equipped items in the collection log.
	 * <p>
	 * Must be called on the clientThread.
	 *
	 * @param track True if equipment should be tracked, false otherwise.
	 * @see net.runelite.client.callback.ClientThread
	 */
	public void toggleEquipmentTracking(final boolean track)
	{
		this.handleItemChanges(this.inventoryMonitor.toggleEquipmentTracking(track));
	}

	/**
	 * Toggles including items from the group storage in the collection log.
	 * <p>
	 * Must be called on the clientThread.
	 *
	 * @param track True if the group storage should be tracked, false otherwise.
	 * @see net.runelite.client.callback.ClientThread
	 */
	public void toggleGroupStorageTracking(final boolean track)
	{
		this.handleItemChanges(this.inventoryMonitor.toggleGroupStorageTracking(track));
	}

	/**
	 * Returns a list of unopened interfaces.
	 * <p>
	 * Only shows interfaces that are tracked and have not yet been seen once after reset.
	 *
	 * @return The list of unopened interfaces.
	 */
	public List<String> getUnopenedInterfaces()
	{
		final List<String> unopenedContainers = new ArrayList<>(4);
		if (this.config.trackBank() && !this.inventoryMonitor.getHasSeenBank())
		{
			unopenedContainers.add("bank");
		}
		if (this.config.trackInventory() && !this.inventoryMonitor.getHasSeenInventory())
		{
			unopenedContainers.add("inventory");
		}
		if (this.config.trackEquipment() && !this.inventoryMonitor.getHasSeenEquipment())
		{
			unopenedContainers.add("equipment");
		}

		if (WidgetInspector.hasGroupStorage(this.client) && this.config.trackGroupStorage() && !this.inventoryMonitor.getHasSeenGroupStorage())
		{
			unopenedContainers.add("group storage");
		}
		return unopenedContainers;
	}

	private void handleItemChanges(final List<Item> emoteClueItemChanges)
	{
		if (emoteClueItemChanges != null)
		{
			// Set single item (sub-)requirement status
			for (final Item item : emoteClueItemChanges)
			{
				final int quantity = item.getQuantity();
				final EmoteClueItem emoteClueItem = EmoteClueAssociations.ItemIdToEmoteClueItem.get(item.getId());

				this.onEmoteClueItemQuantityChanged.accept(emoteClueItem, quantity);

				final StatusPanel.Status status = quantity > 0 ? StatusPanel.Status.Complete : StatusPanel.Status.InComplete;
				this.inventoryStatusMap.put(emoteClueItem, status);

				this.setEmoteClueItemStatus(emoteClueItem, this.getEmoteClueItemStatus(emoteClueItem));
			}
		}
	}

	private StatusPanel.Status getEmoteClueItemStatus(final EmoteClueItem emoteClueItem)
	{
		// Check inventory data.
		final StatusPanel.Status intermediateStatus = this.inventoryStatusMap.get(emoteClueItem);
		this.onEmoteClueItemInventoryStatusChanged.accept(emoteClueItem, intermediateStatus);
		if (intermediateStatus == StatusPanel.Status.Complete)
		{
			return StatusPanel.Status.Complete;
		}

		// Check item requirement relations.
		final ItemRequirement itemRequirement = emoteClueItem.getItemRequirement();
		if (itemRequirement instanceof AnyRequirementCollection)
		{
			for (final EmoteClueItem child : emoteClueItem.getChildren())
			{
				if (this.getEmoteClueItemStatus(child) == StatusPanel.Status.Complete)
				{
					return StatusPanel.Status.Complete;
				}
			}
		}
		return intermediateStatus;
	}

	private void setEmoteClueItemStatus(final EmoteClueItem emoteClueItem, final StatusPanel.Status status)
	{
		this.onEmoteClueItemStatusChanged.accept(emoteClueItem, status);
		for (final EmoteClueItem parent : emoteClueItem.getParents())
		{
			this.setEmoteClueItemStatus(parent, this.getEmoteClueItemStatus(parent));
		}
	}
}
