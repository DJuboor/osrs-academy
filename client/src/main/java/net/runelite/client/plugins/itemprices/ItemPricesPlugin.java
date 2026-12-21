/*
 * Copyright (c) 2018 Charlie Waters
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.itemprices;

import java.awt.Color;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.QuantityFormatter;

/**
 * academy: prices are this world's, from the server's /api/prices (ItemManager): the GE guide, what the bots pay and
 * ask, and high alchemy under the world's payout cap. Besides RuneLite's tooltips, Examine on an item adds its price
 * as RuneLite's Examine plugin does, and the bank's title carries the bank's and the inventory's guide totals as
 * RuneLite's Bank plugin does.
 */
@PluginDescriptor(
	name = "Item Prices",
	description = "Show prices on hover for items in your inventory and bank",
	tags = {"bank", "inventory", "overlay", "high", "alchemy", "grand", "exchange", "tooltips"},
	enabledByDefault = false
)
public class ItemPricesPlugin extends Plugin
{
	// academy: this world's interfaces (149 the inventory, 762 the bank and its item grid, 763 the inventory beside it;
	// the Lumbridge alchemy, seed vault and costume interfaces aren't in 530) and items (995 coins, 561 nature rune)
	private static final int INVENTORY = 149, BANKMAIN = 762, BANKSIDE = 763;
	private static final int INVENTORY_ITEMS = INVENTORY << 16, BANKSIDE_ITEMS = BANKSIDE << 16, BANKMAIN_ITEMS = BANKMAIN << 16 | 73;
	private static final int COINS = 995, NATURE_RUNE = 561;
	private static final int INV = 93, BANK = 95; // the inventory's and the bank's item containers
	private static final String TITLE_VALUE = " (GE: ";

	@Inject
	private Client client;

	@Inject
	private ItemPricesConfig config;

	@Inject
	private TooltipManager tooltipManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private net.runelite.client.callback.ClientThread clientThread;

	// the item an Examine was chosen on, until its examine text comes (RuneLite's ExaminePlugin)
	private int examineId = -1, examineQty, examineTick;

	@Override
	protected void shutDown()
	{
		examineId = -1;
		clientThread.invokeLater(() -> updateBankTitle(false));
	}

	// academy: RuneLite's BeforeRender. ClientTick comes once a frame as the menu is built, and only while it is closed.
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		final MenuEntry[] menuEntries = client.getMenuEntries();
		final int last = menuEntries.length - 1;

		if (last < 0)
		{
			return;
		}

		final MenuEntry menuEntry = menuEntries[last];
		final int widgetId = menuEntry.getParam1();
		final int groupId = widgetId >>> 16;
		final boolean isAlching = menuEntry.getOption().equals("Cast") && menuEntry.getTarget().contains("High Level Alchemy");

		// academy: 530's rows aren't typed as RuneLite's (ITEM_*, CC_OP, WIDGET_TARGET_ON_WIDGET). Any row on an item
		// counts (makeValueTooltip finds the item); a spell or an item used on an item ("X -> item") needs
		// showWhileAlching and High Level Alchemy, as RuneLite's WIDGET_TARGET_ON_WIDGET does.
		if (menuEntry.getTarget().contains(" -> ") && (!config.showWhileAlching() || !isAlching))
		{
			return;
		}
		addTooltip(menuEntry, isAlching, groupId);
	}

	// academy: RuneLite's ExaminePlugin, its price line. Examine on an item names it (a ground item by its id, one in
	// the inventory or bank by its slot); the next game message is its examine text, and the price follows it.
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		final MenuEntry entry = event.getMenuEntry();
		if (!config.showExaminePrice() || !"Examine".equals(entry.getOption()))
		{
			return;
		}
		examineId = -1;
		if (entry.getType() == MenuAction.EXAMINE_ITEM_GROUND)
		{
			examineId = entry.getIdentifier();
			examineQty = 1;
		}
		else
		{
			final int groupId = entry.getParam1() >>> 16;
			if (groupId == INVENTORY || groupId == BANKMAIN || groupId == BANKSIDE)
			{
				WidgetItem w = client.getWidgetItem(entry.getParam1(), entry.getParam0());
				if (w != null)
				{
					examineId = w.getId();
					examineQty = w.getQuantity();
				}
			}
		}
		examineTick = client.getTickCount();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (examineId < 0 || event.getType() != ChatMessageType.GAMEMESSAGE || debugLine(event.getMessage()))
		{
			return;
		}
		final int id = examineId;
		examineId = -1; // before the line goes in: it is a game message too
		if (client.getTickCount() - examineTick > 5)
		{
			return;
		}
		final ItemComposition def = canonical(id);
		if (rt4.AcademyDungeonKeys.onFloor())
		{
			final String pays = smugglerText(def.getName(), examineQty, itemManager.getSmugglerPrice(def.getId()));
			if (pays != null)
			{
				rt4.AcademyRuneLite.gameMessage(pays);
			}
			return;
		}
		final ItemManager.Price price = itemManager.getPrice(def.getId());
		final long guide = def.getId() == COINS ? 1 : price == null ? 0 : price.getGuide();
		final int ha = price != null && price.getHighAlch() > 0 ? price.getHighAlch() : def.getHaPrice(); // 0 from an older world's bare guide map
		final String text = examineText(def.getName(), examineQty, guide, ha);
		if (text != null)
		{
			rt4.AcademyRuneLite.gameMessage(text);
		}
	}

	// academy: RuneLite's Bank plugin, its value in the title: the bank's and the inventory's guide totals.
	@Subscribe
	public void onGameTick(GameTick event)
	{
		updateBankTitle(config.showBankValue());
	}

	private void updateBankTitle(boolean show)
	{
		if (!rt4.AcademyBank.open())
		{
			return;
		}
		rt4.Component[] components = rt4.InterfaceList.components[BANKMAIN];
		if (components == null)
		{
			return;
		}
		for (rt4.Component c : components)
		{
			String text = c == null || c.text == null ? "" : c.text.toString();
			if (!text.contains("Bank of"))
			{
				continue;
			}
			int had = text.indexOf(TITLE_VALUE);
			String plain = had < 0 ? text : text.substring(0, had);
			String title = show ? bankTitle(plain, total(BANK), total(INV)) : plain;
			if (!title.equals(text))
			{
				c.text = rt4.JagString.of(title);
				rt4.InterfaceList.redraw(c);
			}
			return;
		}
	}

	private long total(int containerId)
	{
		ItemContainer container = client.getItemContainer(containerId);
		long sum = 0;
		if (container == null)
		{
			return 0;
		}
		// academy: a potion kind's linked slot is the potion storage's count, which the bank's value leaves out
		java.util.Set<Integer> linked = containerId == BANK ? rt4.AcademyPotionStore.linked() : java.util.Collections.emptySet();
		for (Item item : container.getItems())
		{
			if (item.getId() >= 0 && item.getQuantity() > 0 && !linked.contains(item.getId()))
			{
				sum += (long) itemManager.getItemPrice(canonical(item.getId()).getId()) * item.getQuantity();
			}
		}
		return sum;
	}

	// academy: RuneLite's ItemManager.canonicalize, a note as its item (530 has no placeholders of its own)
	private ItemComposition canonical(int id)
	{
		ItemComposition itemDef = itemManager.getItemComposition(id);
		return itemDef.getNote() != -1 ? itemManager.getItemComposition(itemDef.getLinkedNoteId()) : itemDef;
	}

	private void addTooltip(MenuEntry menuEntry, boolean isAlching, int groupId)
	{
		// Item tooltip values
		switch (groupId)
		{
			case INVENTORY:
				if (config.hideInventory() && (!config.showWhileAlching() || !isAlching))
				{
					return;
				}
				// FALLTHROUGH
			case BANKMAIN:
			case BANKSIDE:
				// Make tooltip
				final String text = makeValueTooltip(menuEntry);
				if (text != null)
				{
					tooltipManager.add(new Tooltip(ColorUtil.prependColorTag(text, new Color(238, 238, 238))));
				}
		}
	}

	private String makeValueTooltip(MenuEntry menuEntry)
	{
		// Disabling all disables all value tooltips
		if (!config.showGEPrice() && !config.showHAValue() && !config.showBotPrice())
		{
			return null;
		}

		final int componentId = menuEntry.getParam1();

		// Inventory item
		if (componentId == INVENTORY_ITEMS ||
			componentId == BANKSIDE_ITEMS ||
			// Bank item
			componentId == BANKMAIN_ITEMS
		)
		{
			WidgetItem w = client.getWidgetItem(componentId, menuEntry.getParam0());
			if (w == null)
			{
				return null;
			}

			return getItemStackValueText(w.getId(), w.getQuantity());
		}

		return null;
	}

	private String getItemStackValueText(int id, int qty)
	{
		final ItemComposition itemDef = canonical(id);
		id = itemDef.getId();

		// Special case for coins (this world has no platinum tokens)
		if (id == COINS)
		{
			return QuantityFormatter.formatNumber(qty) + " gp";
		}

		// on a Daemonheim floor an item's one price is what the Smuggler pays
		if (rt4.AcademyDungeonKeys.onFloor())
		{
			return smugglerValueText(qty, itemManager.getSmugglerPrice(id), config.showEA());
		}

		// Only check prices for things with store prices
		if (itemDef.getPrice() <= 0)
		{
			return null;
		}

		// academy: the world's numbers; high alchemy is the world's (its payout cap) once the prices are read
		final ItemManager.Price price = itemManager.getPrice(id);
		long gePrice = 0;
		Integer botPays = null, botSells = null;
		int haPrice = 0;
		long haProfit = 0;
		final int itemHaPrice = price != null && price.getHighAlch() > 0 ? price.getHighAlch() : itemDef.getHaPrice();

		if (config.showGEPrice() && price != null)
		{
			gePrice = price.getGuide();
		}
		if (config.showBotPrice() && price != null)
		{
			botPays = price.getBotBuy();
			botSells = price.getBotSell();
		}
		if (config.showHAValue())
		{
			haPrice = itemHaPrice;
		}
		if (gePrice > 0 && itemHaPrice > 0 && config.showAlchProfit())
		{
			haProfit = calculateHAProfit(itemHaPrice, gePrice);
		}

		if (gePrice > 0 || haPrice > 0 || botPays != null || botSells != null)
		{
			return stackValueText(qty, gePrice, botPays, botSells, haPrice, haProfit, config.showEA());
		}

		return null;
	}

	/** The tooltip: the GE guide, what the bots pay and sell for, high alchemy and its profit, for the stack (and each). */
	static String stackValueText(int qty, long gePrice, Integer botPays, Integer botSells, int haValue, long haProfit, boolean showEA)
	{
		final StringBuilder itemStringBuilder = new StringBuilder();
		final boolean ea = showEA && qty > 1;
		if (gePrice > 0)
		{
			itemStringBuilder.append("GE: ")
				.append(QuantityFormatter.quantityToStackSize(gePrice * qty))
				.append(" gp");
			if (ea)
			{
				itemStringBuilder.append(" (")
					.append(QuantityFormatter.quantityToStackSize(gePrice))
					.append(" ea)");
			}
		}
		if (botPays != null || botSells != null)
		{
			if (itemStringBuilder.length() > 0)
			{
				itemStringBuilder.append("</br>");
			}
			itemStringBuilder.append("Bots: ");
			if (botPays != null)
			{
				itemStringBuilder.append("pay ").append(QuantityFormatter.quantityToStackSize((long) botPays * qty));
			}
			if (botSells != null)
			{
				itemStringBuilder.append(botPays != null ? " / " : "").append("sell ").append(QuantityFormatter.quantityToStackSize((long) botSells * qty));
			}
			itemStringBuilder.append(" gp");
			if (ea)
			{
				itemStringBuilder.append(" (")
					.append(botPays != null ? QuantityFormatter.quantityToStackSize(botPays) : "")
					.append(botPays != null && botSells != null ? " / " : "")
					.append(botSells != null ? QuantityFormatter.quantityToStackSize(botSells) : "")
					.append(" ea)");
			}
		}
		if (haValue > 0)
		{
			if (itemStringBuilder.length() > 0)
			{
				itemStringBuilder.append("</br>");
			}

			itemStringBuilder.append("HA: ")
				.append(QuantityFormatter.quantityToStackSize((long) haValue * qty))
				.append(" gp");
			if (ea)
			{
				itemStringBuilder.append(" (")
					.append(QuantityFormatter.quantityToStackSize(haValue))
					.append(" ea)");
			}
		}

		if (haProfit != 0)
		{
			Color haColor = haProfitColor(haProfit);

			itemStringBuilder.append("</br>");
			itemStringBuilder.append("HA Profit: ")
				.append(ColorUtil.wrapWithColorTag(String.valueOf(haProfit * qty), haColor))
				.append(" gp");
			if (ea)
			{
				itemStringBuilder.append(" (")
					.append(ColorUtil.wrapWithColorTag(String.valueOf(haProfit), haColor))
					.append(" ea)");
			}
		}

		return itemStringBuilder.toString();
	}

	/** The tooltip on a Daemonheim floor: what the Smuggler pays for the stack (and each); null for what he does not buy. */
	static String smugglerValueText(int qty, int pays, boolean showEA)
	{
		if (pays <= 0)
		{
			return null;
		}
		final long all = (long) pays * qty;
		return "Smuggler: " + QuantityFormatter.quantityToStackSize(all) + (all == 1 ? " coin" : " coins")
			+ (showEA && qty > 1 ? " (" + QuantityFormatter.quantityToStackSize(pays) + " ea)" : "");
	}

	/** RuneLite's examine highlight on the opaque chat box (ChatColorConfig.opaqueExamineHighlight); the rest is the chat's own colour. */
	private static final String HIGHLIGHT = "<col=0000ff>", NORMAL = "</col>";

	/**
	 * RuneLite's examine price line, its name and numbers highlighted as its ChatMessageBuilder does:
	 * "Price of 2 x Lobster: GE guide 400 gp (200 ea), HA value 144 gp (72 ea)"; null with neither.
	 */
	static String examineText(String name, int qty, long guide, int ha)
	{
		if (guide <= 0 && ha <= 0)
		{
			return null;
		}
		final StringBuilder sb = new StringBuilder("Price of ").append(HIGHLIGHT);
		if (qty > 1)
		{
			sb.append(QuantityFormatter.formatNumber(qty)).append(" x ");
		}
		sb.append(name).append(NORMAL).append(":");
		if (guide > 0)
		{
			sb.append(" GE guide ").append(HIGHLIGHT).append(QuantityFormatter.formatNumber(guide * qty)).append(NORMAL).append(" gp");
			if (qty > 1)
			{
				sb.append(" (").append(HIGHLIGHT).append(QuantityFormatter.formatNumber(guide)).append(NORMAL).append(" ea)");
			}
		}
		if (ha > 0)
		{
			sb.append(guide > 0 ? "," : "").append(" HA value ").append(HIGHLIGHT).append(QuantityFormatter.formatNumber((long) ha * qty)).append(NORMAL).append(" gp");
			if (qty > 1)
			{
				sb.append(" (").append(HIGHLIGHT).append(QuantityFormatter.formatNumber(ha)).append(NORMAL).append(" ea)");
			}
		}
		return sb.toString();
	}

	/** The examine price line on a Daemonheim floor: "Price of 2 x Salve nettles: the Smuggler pays 6 coins (3 ea)"; null for what he does not buy. */
	static String smugglerText(String name, int qty, int pays)
	{
		if (pays <= 0)
		{
			return null;
		}
		final long all = (long) pays * qty;
		return "Price of " + HIGHLIGHT + (qty > 1 ? QuantityFormatter.formatNumber(qty) + " x " : "") + name + NORMAL + ": the Smuggler pays "
			+ HIGHLIGHT + QuantityFormatter.formatNumber(all) + NORMAL + (all == 1 ? " coin" : " coins")
			+ (qty > 1 ? " (" + HIGHLIGHT + QuantityFormatter.formatNumber(pays) + NORMAL + " ea)" : "");
	}

	/** A dev world's debug lines ("[ITEM] ID: ...", "[IF ACTION]---", "-----") come before the examine text: not it. */
	static boolean debugLine(String message)
	{
		return message.startsWith("[") || message.startsWith("--");
	}

	/** The bank's title with the guide totals: "The Bank of 2009Scape (GE: 1.23M bank, 30K inventory)". */
	static String bankTitle(String base, long bank, long inventory)
	{
		return base + TITLE_VALUE + QuantityFormatter.quantityToStackSize(bank) + " bank, "
			+ QuantityFormatter.quantityToStackSize(inventory) + " inventory)";
	}

	private long calculateHAProfit(int haPrice, long gePrice)
	{
		long natureRunePrice = itemManager.getItemPrice(NATURE_RUNE);
		return haPrice - gePrice - natureRunePrice;
	}

	private static Color haProfitColor(long haProfit)
	{
		return haProfit >= 0 ? Color.GREEN : Color.RED;
	}
}
