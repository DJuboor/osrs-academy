/*
 * Copyright (c) 2016-2018, Jordan Atwood <jordan.atwood423@gmail.com>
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
package net.runelite.client.plugins.itemstats;

import java.awt.Color;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuEntry;
import net.runelite.api.Skill;
import net.runelite.api.events.ClientTick;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemManager.Stats;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.QuantityFormatter;

/**
 * academy: RuneLite's Item Stats, its equipment tooltip (ItemStatOverlay.buildStatBonusString): hovering a wearable
 * item in the inventory or the bank shows each bonus as the change from what is worn in its slot, a two-handed weapon
 * against the weapon and the shield together. The slots, bonuses, speeds and weights are this world's, from the server's
 * /api/item-stats (ItemManager), with 530's Summoning defence after RuneLite's rows. The consumable tooltips aren't
 * ported.
 */
@PluginDescriptor(
	name = "Item Stats",
	description = "Show information about food and potion effects",
	tags = {"food", "potion", "overlay", "equipment", "gear", "bonus", "compare", "inventory", "bank", "tooltips", "weight"}
)
public class ItemStatPlugin extends Plugin
{
	// academy: this world's interfaces (149 the inventory, 762 the bank's item grid, 763 the inventory beside it), the
	// worn items' container and its weapon and shield slots
	private static final int INVENTORY_ITEMS = 149 << 16, BANKSIDE_ITEMS = 763 << 16, BANKMAIN_ITEMS = 762 << 16 | 73;
	private static final int INVENTORY = 93, WORN = 94, WEAPON = 3, SHIELD = 5;
	private static final Color BETTER = new Color(0x33EE33), WORSE = new Color(0xEE3333); // RuneLite's defaults
	private static final Color MENU_TARGET = new Color(0xFF9040); // JagexColors.MENU_TARGET
	static final Stats UNARMED = new Stats(-1, WEAPON, false, 4, 0, new int[0]);

	@Inject
	private Client client;

	@Inject
	private ItemStatConfig config;

	@Inject
	private TooltipManager tooltipManager;

	@Inject
	private ItemManager itemManager;

	// academy: RuneLite's overlay render. ClientTick comes once a frame as the menu is built, and only while it is closed.
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		final MenuEntry[] menu = client.getMenuEntries();
		if (menu.length == 0)
		{
			return;
		}
		final MenuEntry entry = menu[menu.length - 1];
		final int componentId = entry.getParam1();
		if (componentId != INVENTORY_ITEMS && !(config.showStatsInBank() && (componentId == BANKMAIN_ITEMS || componentId == BANKSIDE_ITEMS)))
		{
			return;
		}
		final WidgetItem w = client.getWidgetItem(componentId, entry.getParam0());
		if (w == null)
		{
			return;
		}
		if (config.consumableStats())
		{
			consumable(w.getId());
		}
		final Stats stats = itemManager.getItemStats(w.getId());
		if (stats == null)
		{
			return;
		}
		final ItemContainer worn = client.getItemContainer(WORN);
		final String tooltip = buildStatBonusString(stats, worn(worn, stats.getSlot()), worn(worn, WEAPON), worn(worn, SHIELD),
			config.showWeight(), config.alwaysShowBaseStats());
		if (!tooltip.isEmpty())
		{
			tooltipManager.add(new Tooltip(tooltip));
		}
	}

	/** RuneLite's consumable tooltips: what eating or drinking it does to each stat, then how long its immunities last. */
	private void consumable(int itemId)
	{
		if (!config.relative() && !config.absolute() && !config.theoretical())
		{
			return;
		}
		boolean carried = false;
		final ItemContainer pack = client.getItemContainer(INVENTORY);
		for (Item i : pack == null ? new Item[0] : pack.getItems())
		{
			carried |= i != null && i.getId() == ItemStatChanges.HOLY_WRENCH;
		}
		final boolean wrench = carried;
		final StringBuilder b = new StringBuilder();
		for (ConsumableStats.StatChange c : ConsumableStats.changes(itemId, new ConsumableStats.Levels()
		{
			@Override
			public int real(Skill skill)
			{
				return client.getRealSkillLevel(skill);
			}

			@Override
			public int boosted(Skill skill)
			{
				return client.getBoostedSkillLevel(skill);
			}

			@Override
			public int energy()
			{
				return client.getEnergy() / 100;
			}

			@Override
			public boolean holyWrench()
			{
				return wrench;
			}
		}))
		{
			b.append(buildStatChangeString(c));
		}
		if (b.length() > 0)
		{
			tooltipManager.add(new Tooltip(b.toString()));
		}
		final String duration = ConsumableStats.durationTooltip(itemId, rt4.GlobalJsonConfig.tickMs());
		if (duration != null)
		{
			tooltipManager.add(new Tooltip(duration));
		}
	}

	// RuneLite's ItemStatOverlay.buildStatChangeString: the line in its positivity's colour
	private String buildStatChangeString(ConsumableStats.StatChange c)
	{
		final StringBuilder b = new StringBuilder();
		b.append(ColorUtil.colorTag(color(c.positivity)));
		if (config.relative())
		{
			b.append(String.format("%+d", c.relative));
		}
		if (config.theoretical())
		{
			if (config.relative())
			{
				b.append('/');
			}
			b.append(String.format("%+d", c.theoretical));
		}
		if (config.absolute() && (config.relative() || config.theoretical()))
		{
			b.append(" (");
		}
		if (config.absolute())
		{
			b.append(c.absolute);
		}
		if (config.absolute() && (config.relative() || config.theoretical()))
		{
			b.append(')');
		}
		b.append(' ').append(c.stat);
		b.append("</br>");
		return b.toString();
	}

	private Color color(ConsumableStats.Positivity positivity)
	{
		switch (positivity)
		{
			case BETTER_UNCAPPED:
				return config.colorBetterUncapped();
			case BETTER_SOMECAPPED:
				return config.colorBetterSomeCapped();
			case BETTER_CAPPED:
				return config.colorBetterCapped();
			case NO_CHANGE:
				return config.colorNoChange();
			default:
				return config.colorWorse();
		}
	}

	private Stats worn(ItemContainer container, int slot)
	{
		if (container == null || slot < 0 || slot >= container.getItems().length)
		{
			return null;
		}
		final Item item = container.getItems()[slot];
		return item == null || item.getId() < 0 ? null : itemManager.getItemStats(item.getId());
	}

	/**
	 * RuneLite's tooltip for [s] against [other] (what its slot wears), given the worn weapon and shield: a shield hovered
	 * with a two-handed weapon worn loses that weapon (less unarmed), a weapon hovered with none worn compares to
	 * unarmed, and a two-handed weapon also loses the worn shield.
	 */
	static String buildStatBonusString(Stats s, Stats other, Stats weapon, Stats shield, boolean showWeight, boolean showBase)
	{
		Stats offHand = null;
		final int slot = s.getSlot();
		if (other == null && slot == SHIELD && weapon != null)
		{
			other = weapon.isTwoHanded() ? subtract(weapon, UNARMED) : null;
		}
		if (slot == WEAPON)
		{
			if (other == null)
			{
				other = UNARMED;
			}
			if (s.isTwoHanded())
			{
				offHand = shield;
			}
		}
		final Stats e = subtract(subtract(s, other), offHand);

		final StringBuilder b = new StringBuilder();
		if (showWeight)
		{
			b.append(row("Weight", s.getWeight(), showBase ? e.getWeight() : s.getWeight(), true, false, showBase));
		}
		b.append(row("Prayer", s.bonus(12), e.bonus(12), false, false, showBase));
		b.append(row("Speed", s.getSpeed(), e.getSpeed(), true, false, showBase));
		b.append(row("Melee Str", s.bonus(11), e.bonus(11), false, false, showBase));
		b.append(row("Range Str", s.bonus(14), e.bonus(14), false, false, showBase));
		b.append(row("Magic Dmg", s.bonus(13), e.bonus(13), false, true, showBase));

		final String[] styles = {"Stab", "Slash", "Crush", "Magic", "Range", "Summoning"};
		final StringBuilder abb = new StringBuilder();
		for (int i = 0; i < 5; i++)
		{
			abb.append(row(styles[i], s.bonus(i), e.bonus(i), false, false, showBase));
		}
		if (abb.length() > 0)
		{
			b.append(ColorUtil.wrapWithColorTag("Attack Bonus</br>", MENU_TARGET)).append(abb);
		}
		final StringBuilder dbb = new StringBuilder();
		for (int i = 0; i < 6; i++) // academy: 530's Summoning defence with the five
		{
			dbb.append(row(styles[i], s.bonus(5 + i), e.bonus(5 + i), false, false, showBase));
		}
		if (dbb.length() > 0)
		{
			b.append(ColorUtil.wrapWithColorTag("Defence Bonus</br>", MENU_TARGET)).append(dbb);
		}
		return b.toString();
	}

	private static String change(double value, boolean inverse, boolean percent)
	{
		if (value == 0)
		{
			return "";
		}
		final Color color = (value > 0) != inverse ? BETTER : WORSE;
		return ColorUtil.wrapWithColorTag((value > 0 ? "+" : "") + QuantityFormatter.formatNumber(value) + (percent ? "%" : ""), color);
	}

	private static String row(String label, double value, double diff, boolean inverse, boolean percent, boolean showBase)
	{
		if (value == 0 && diff == 0)
		{
			return "";
		}
		final String changeStr = change(diff, inverse, percent);
		if (showBase)
		{
			return label + ": " + QuantityFormatter.formatNumber(value) + (!changeStr.isEmpty() ? " (" + changeStr + ") " : "") + "</br>";
		}
		return changeStr.isEmpty() ? "" : label + ": " + changeStr + "</br>";
	}

	private static Stats subtract(Stats one, Stats two)
	{
		if (two == null)
		{
			return one;
		}
		final int[] bonuses = new int[15];
		for (int i = 0; i < bonuses.length; i++)
		{
			bonuses[i] = one.bonus(i) - two.bonus(i);
		}
		return new Stats(one.getId(), one.getSlot(), one.isTwoHanded(), one.getSpeed() - two.getSpeed(), one.getWeight() - two.getWeight(), bonuses);
	}
}
