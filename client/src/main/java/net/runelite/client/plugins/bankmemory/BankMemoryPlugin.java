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

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.List;
import java.util.Objects;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.ImageUtil;

/**
 * academy: LazyFaith's Bank Memory from the plugin hub (github.com/Lazyfaith/runelite-bank-memory-plugin). Its looks and
 * its words are the original's. What differs: the world sends the bank at login and whenever it changes, open or not (a
 * deposit box, a quest), so the current bank needs no opening; an account is a character's name; there are no League or
 * Deadman banks to keep apart; and only the rows on screen are drawn (BankItems, BankViewPanel.sizeRows).
 */
@PluginDescriptor(
	name = BankMemoryPlugin.NAME,
	description = "A searchable record of what's in your bank",
	tags = {"banks", "content", "contents", "item", "items"}
)
public class BankMemoryPlugin extends Plugin implements BanksListPanel.Listener
{
	static final String NAME = "Bank Memory";
	private static final int BANK = 95;
	private static final int SETTLE_TICKS = 3; // a run of withdrawals is one save

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ItemManager itemManager;

	@Inject
	private BankMemoryConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private TooltipManager tooltipManager;

	@Inject
	private BankStore store;

	@Inject
	private BankItems items;

	private NavigationButton navButton;
	private BankMemoryPluginPanel panel;
	private BankMemoryItemOverlay itemOverlay;
	private BankMemoryPhone phone;

	// the game's thread's
	private String account; // the character playing, null when none is
	private int world; // and the world it is on
	private Item[] unsaved; // the bank as last sent, until it settles
	private int settling;
	private BankSave shown;
	private int shownPrices;

	@Override
	protected void startUp()
	{
		panel = new BankMemoryPluginPanel(items, this, this::compare);
		panel.getCurrentBankViewPanel().setCopyAction(() -> clientThread.invokeLater(() -> copyItems(shown)));
		navButton = NavigationButton.builder()
			.tooltip(NAME)
			.icon(ImageUtil.loadImageResource(getClass(), "bank_memory_icon.png"))
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		itemOverlay = new BankMemoryItemOverlay(client, config, tooltipManager, items);
		overlayManager.add(itemOverlay);
		phone = new BankMemoryPhone(itemManager);
		rt4.AcademyPhonePlugins.panel(this, phone);
		savesChanged();
		clientThread.invokeLater(() ->
		{
			// switched on while playing: the bank the client holds
			account = null;
			shown = null;
			ItemContainer bank = client.getItemContainer(BANK);
			if (bank != null && rt4.AcademyRuneLiteClient.ownBank())
			{
				unsaved = bank.getItems();
				settling = 1;
			}
		});
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
		overlayManager.remove(itemOverlay);
		clientThread.invokeLater(this::save);
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		// the group's storage comes as the bank's container while the bank's window shows it
		if (event.getContainerId() == BANK && rt4.AcademyRuneLiteClient.ownBank())
		{
			unsaved = event.getItemContainer().getItems();
			settling = SETTLE_TICKS;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		Player me = client.getLocalPlayer();
		String name = me == null ? null : me.getName();
		if (name != null && (!name.equals(account) || world != client.getWorld()))
		{
			account = name;
			world = client.getWorld();
			showCurrent();
		}
		if (unsaved != null && (settling <= 0 || --settling == 0))
		{
			save();
		}
		if (shown != null && shownPrices != itemManager.getPricesRead())
		{
			showCurrent(); // the prices came after the bank, or are newer
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			save(); // in case the player logs out before it settles
		}
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			account = null;
			unsaved = null;
			itemOverlay.setBank(null);
		}
	}

	@Subscribe
	public void onClientShutdown(ClientShutdown event)
	{
		if (unsaved != null && account != null)
		{
			store.saveCurrent(BankSave.fromCurrentBank(account, world, unsaved));
		}
		store.write();
	}

	private void save()
	{
		if (unsaved == null || account == null)
		{
			return;
		}
		store.saveCurrent(BankSave.fromCurrentBank(account, world, unsaved));
		unsaved = null;
		settling = 0;
		showCurrent();
		savesChanged();
	}

	/** The playing character's bank in the panel; on the game's thread. */
	private void showCurrent()
	{
		BankSave bank = account == null ? null : store.current(account, world);
		BankSave was = shown;
		BankViewPanel view = panel.getCurrentBankViewPanel();
		int prices = itemManager.getPricesRead();
		boolean samePrices = prices == shownPrices;
		shown = bank;
		shownPrices = prices;
		itemOverlay.setBank(bank);
		if (bank == null)
		{
			phone.set(null, List.of());
			SwingUtilities.invokeLater(view::displayNoDataMessage);
			return;
		}
		if (store.viewed(bank))
		{
			savesChanged();
		}
		boolean another = was == null || !was.isOf(bank.getAccount(), bank.getWorld());
		List<ItemListEntry> entries = another || !samePrices || !Objects.equals(was.getItemData(), bank.getItemData()) ? items.entries(bank.getItemData()) : null;
		phone.set(bank, entries);
		SwingUtilities.invokeLater(() ->
		{
			if (another)
			{
				view.reset();
			}
			view.updateTimeDisplay(bank.getDateTimeString());
			if (entries != null)
			{
				view.displayItemListings(entries, true);
			}
		});
	}

	private void savesChanged()
	{
		SwingUtilities.invokeLater(() -> panel.getSavedBanksTopPanel().updateBanks(store.currentBanks(), store.snapshots()));
	}

	private void compare(BankSave before, BankSave after, boolean keepListPosition)
	{
		clientThread.invokeLater(() ->
		{
			List<ItemListEntry> entries = items.entries(BankSave.differences(before.getItemData(), after.getItemData()));
			SwingUtilities.invokeLater(() -> panel.getSavedBanksTopPanel().getDiffPanel().displayItems(before, after, entries, keepListPosition));
		});
	}

	@Override
	public void open(BankSave save)
	{
		clientThread.invokeLater(() ->
		{
			List<ItemListEntry> entries = items.entries(save.getItemData());
			SwingUtilities.invokeLater(() -> panel.getSavedBanksTopPanel().displaySavedBank(save, entries, () -> copy(save)));
		});
	}

	@Override
	public void delete(BankSave save)
	{
		store.delete(save.getId());
		savesChanged();
		clientThread.invokeLater(() ->
		{
			if (shown != null && store.withId(shown.getId()) == null)
			{
				showCurrent();
			}
		});
	}

	@Override
	public void saveAs(BankSave save, String name)
	{
		store.saveSnapshot(name, save);
		savesChanged();
	}

	@Override
	public void copy(BankSave save)
	{
		clientThread.invokeLater(() -> copyItems(save));
	}

	private void copyItems(BankSave save)
	{
		if (save != null)
		{
			StringSelection text = new StringSelection(items.table(save.getItemData()));
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(text, text);
		}
	}

	@Override
	public void compare()
	{
		panel.getSavedBanksTopPanel().showBankDiffPanel();
	}
}
