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

package net.runelite.client.plugins.emoteclueitems;

import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.emoteclueitems.overlay.EmoteClueItemsOverlay;
import net.runelite.client.plugins.emoteclueitems.overlay.WidgetInspector;
import net.runelite.client.plugins.emoteclueitems.progress.ProgressManager;
import net.runelite.client.plugins.emoteclueitems.ui.EmoteClueItemsPalette;
import net.runelite.client.plugins.emoteclueitems.ui.EmoteClueItemsPanel;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;

import javax.inject.Inject;
import javax.swing.SwingUtilities;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Main class of the plugin.
 * <p>
 * Provides the user with an overlay and item collection database to track {@link net.runelite.client.plugins.emoteclueitems.data.EmoteClue} requirement progression.
 * <p>
 * academy: Lars van Soest's Plugin Hub plugin on this world's emote clues. Left out for want of anything to show: STASH units (their tab, map markers,
 * Watson's board and "Filter items in STASH"), beginner, elite and master clues, and the guide prices interface. The panel changes on Swing's thread.
 *
 * @see net.runelite.client.plugins.emoteclueitems.ui.EmoteClueItemsPanel
 * @see net.runelite.client.plugins.emoteclueitems.overlay.EmoteClueItemsOverlay
 */
@PluginDescriptor(name = "Emote Clue Items",
                  description = "Highlight required items for emote clue steps.",
                  tags = {"emote", "clue", "item", "items", "scroll"})
public class EmoteClueItemsPlugin extends Plugin
{
	private static final int INVENTORY = 93, EQUIPMENT = 94, BANK = 95;

	@Inject
	private Client client;
	@Inject
	private ClientThread clientThread;
	@Inject
	private EmoteClueItemsConfig config;
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private ItemManager itemManager;
	@Inject
	private ClientToolbar clientToolbar;

	private EmoteClueItemsOverlay overlay;
	private NavigationButton navigationButton;
	private ProgressManager progressManager;
	private EmoteClueItemsPanel emoteClueItemsPanel;

	private boolean showUnopenedInterfaceNotification;
	private boolean isPlayerLoggedIn;

	/** academy: each container as last seen: this client has no ItemContainerChanged. */
	private final Map<Integer, Item[]> seenContainers = new HashMap<>();

	@Override
	protected void startUp()
	{
		final EmoteClueItemsPalette emoteClueItemsPalette = EmoteClueItemsPalette.RUNELITE;

		final EmoteClueItemsPanel panel = new EmoteClueItemsPanel(emoteClueItemsPalette,
				this.itemManager,
				"Emote Clue Items",
				"v4.3.6",
				"https://github.com/larsvansoest/emote-clue-items",
				"https://www.paypal.com/donate/?hosted_button_id=72AFNGL28LFEN"
		);
		this.emoteClueItemsPanel = panel;

		this.progressManager = new ProgressManager(this.client,
				this.clientThread,
				this.config,
				this.itemManager,
				(item, quantity) -> SwingUtilities.invokeLater(() -> panel.setEmoteClueItemQuantity(item, quantity)),
				(item, status) -> SwingUtilities.invokeLater(() -> panel.setEmoteClueItemCollectionLogStatus(item, status)),
				(item, status) -> SwingUtilities.invokeLater(() -> panel.setEmoteClueItemStatus(item, status))
		);

		this.navigationButton = NavigationButton
				.builder()
				.tooltip("Emote Clue Items")
				.icon(ImageUtil.resizeCanvas(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.ALL, 16, 16))
				.priority(7)
				.panel(this.emoteClueItemsPanel)
				.build();
		this.toggleCollectionLog(this.config.showNavigation());

		this.overlay = new EmoteClueItemsOverlay(this.client, this.itemManager, this.config);
		this.overlayManager.add(this.overlay);

		this.clientThread.invoke(this::reset);
	}

	private void reset()
	{
		this.seenContainers.clear();
		this.progressManager.reset();
		SwingUtilities.invokeLater(this.emoteClueItemsPanel::reset);

		this.setDisclaimer("To start display of progression, please login first.", null);

		this.showUnopenedInterfaceNotification = this.config.notifyUnopenedInterfaces();

		if (this.client.getGameState() == GameState.LOGGED_IN)
		{
			this.onPlayerLoggedIn();
		}
	}

	private void onPlayerLoggedIn()
	{
		this.setupUnopenedInterfaceNotification();
	}

	private void setDisclaimer(final String text, final Runnable onClose)
	{
		final EmoteClueItemsPanel panel = this.emoteClueItemsPanel;
		SwingUtilities.invokeLater(() -> panel.setEmoteClueItemGridDisclaimer(text, onClose));
	}

	private void setupUnopenedInterfaceNotification()
	{
		this.clientThread.invoke(() ->
		{
			if (this.client.getGameState() == GameState.LOGGED_IN)
			{
				SwingUtilities.invokeLater(this.emoteClueItemsPanel::removeEmoteClueItemGridDisclaimer);
				if (this.showUnopenedInterfaceNotification)
				{
					final List<String> unopenedInterfaces = this.progressManager.getUnopenedInterfaces();
					if (this.config.notifyUnopenedInterfaces() && unopenedInterfaces.size() > 0)
					{
						final String notification = String.format("Not all items may be displayed. Please open your %s first.", String.join(", ", unopenedInterfaces));
						this.setDisclaimer(notification, () ->
						{
							this.showUnopenedInterfaceNotification = false;
						});
					}
				}
			}
		});
	}

	private void toggleCollectionLog(final boolean visible)
	{
		if (visible)
		{
			this.clientToolbar.addNavigation(this.navigationButton);
		}
		else
		{
			this.clientToolbar.removeNavigation(this.navigationButton);
		}
	}

	@Subscribe
	protected void onGameStateChanged(final GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			this.reset();
			this.isPlayerLoggedIn = false;
		}
		if (!isPlayerLoggedIn &&
			event.getGameState() == GameState.LOGGED_IN)
		{
			this.onPlayerLoggedIn();
			this.isPlayerLoggedIn = true;
		}
	}

	@Subscribe
	protected void onGameTick(final GameTick event)
	{
		boolean changed = this.readContainer(INVENTORY, INVENTORY);
		changed |= this.readContainer(EQUIPMENT, EQUIPMENT);
		// academy: the bank window sends the group's storage in the bank's own container while it shows it
		changed |= this.readContainer(BANK, WidgetInspector.isGroupStorageShown(this.client) ? ProgressManager.GROUP_STORAGE : BANK);
		if (changed)
		{
			this.setupUnopenedInterfaceNotification();
		}
	}

	/** academy: takes in a container that has changed since it was last seen, as RuneLite's ItemContainerChanged would. */
	private boolean readContainer(final int clientId, final int containerId)
	{
		final ItemContainer container = this.client.getItemContainer(clientId);
		if (container == null || Arrays.equals(container.getItems(), this.seenContainers.get(containerId)))
		{
			return false;
		}
		this.seenContainers.put(containerId, container.getItems());
		this.progressManager.processInventoryChanges(containerId, container.getItems());
		return true;
	}

	@Subscribe
	protected void onConfigChanged(final ConfigChanged event)
	{
		if (!event.getGroup().equals("emote-clue-items"))
		{
			return;
		}

		final String key = event.getKey();
		// Switching to a new config profile sets values to null;
		final boolean isNull = Objects.isNull(event.getNewValue());
		final boolean isTrue = !isNull && event.getNewValue().equals("true");
		// If null, use config default
		final boolean isTrueOrDefaultTrue = isNull || isTrue;
		final boolean isTrueOrDefaultFalse = !isNull && isTrue;

		// academy: tracking changes on the client thread; a container tracked again is taken in at the next tick
		switch (key)
		{
			case "TrackBank":
				this.toggleTracking(BANK, () -> this.progressManager.toggleBankTracking(isTrueOrDefaultTrue));
				break;
			case "TrackInventory":
				this.toggleTracking(INVENTORY, () -> this.progressManager.toggleInventoryTracking(isTrueOrDefaultTrue));
				break;
			case "TrackEquipment":
				this.toggleTracking(EQUIPMENT, () -> this.progressManager.toggleEquipmentTracking(isTrueOrDefaultTrue));
				break;
			case "TrackGroupStorage":
				this.toggleTracking(ProgressManager.GROUP_STORAGE, () -> this.progressManager.toggleGroupStorageTracking(isTrueOrDefaultFalse));
				break;
			case "NotifyUnopenedInterfaces":
				this.showUnopenedInterfaceNotification = isTrueOrDefaultTrue;
				this.setupUnopenedInterfaceNotification();
				break;
			case "ShowNavigation":
				this.toggleCollectionLog(isTrueOrDefaultTrue);
				break;
			default:
				break;
		}
	}

	private void toggleTracking(final int containerId, final Runnable toggle)
	{
		this.clientThread.invoke(() ->
		{
			toggle.run();
			this.seenContainers.remove(containerId);
			this.setupUnopenedInterfaceNotification();
		});
	}

	@Override
	protected void shutDown()
	{
		this.overlayManager.remove(this.overlay);
		this.clientToolbar.removeNavigation(this.navigationButton);
	}
}
