/*
 * Copyright (c) 2019, Jos <Malevolentdev@gmail.com>
 * Copyright (c) 2019, Rheon <https://github.com/Rheon-D>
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
package net.runelite.client.plugins.statusbars;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuEntry;
import net.runelite.api.Point;
import net.runelite.api.Skill;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.itemstats.ItemStatChanges;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.ImageUtil;

/**
 * academy: 530's values: run energy and special attack (varp 300) as the world sends them, a prayer on when its
 * varp is 1. The hitpoints bar takes RuneLite's poisoned colour and heart while the world's academy varp 3446 is set
 * (the server's Poison.VARP); no venom, disease or parasite colours (this world has none of them), no stamina (OSRS's
 * potion), no LMS. The hitpoints icon is the HP orb's (sprite 1197); 530 has no run or special orb icons, so those
 * bars take the Agility and Attack skill icons. The restores come from this world's consumables
 * (itemstats.ItemStatChanges), for the inventory item under the mouse.
 */
class StatusBarsOverlay extends Overlay
{
	private static final Color PRAYER_COLOR = new Color(50, 200, 200, 175);
	private static final Color ACTIVE_PRAYER_COLOR = new Color(57, 255, 186, 225);
	private static final Color HEALTH_COLOR = new Color(225, 35, 0, 125);
	private static final Color POISONED_COLOR = new Color(0, 145, 0, 150);
	private static final Color HEAL_COLOR = new Color(255, 112, 6, 150);
	private static final Color PRAYER_HEAL_COLOR = new Color(57, 255, 186, 75);
	private static final Color ENERGY_HEAL_COLOR = new Color (199,  118, 0, 218);
	private static final Color SPECIAL_ATTACK_COLOR = new Color(3, 153, 0, 195);
	private static final Color ENERGY_COLOR = new Color(199, 174, 0, 220);
	private static final int HEIGHT = 252;
	private static final int MAX_SPECIAL_ATTACK_VALUE = 100;
	private static final int MAX_RUN_ENERGY_VALUE = 100;
	// academy: 530's special attack energy (0 to 1000) and the prayers' varps (1 while on), from the world
	private static final int VARP_SPECIAL_ENERGY = 300;
	private static final int[] PRAYER_VARPS = {83, 84, 85, 862, 863, 86, 87, 88, 89, 90, 91, 864, 865, 92, 93, 94, 1168,
		95, 96, 97, 866, 867, 98, 99, 100, 1052, 1053};
	// academy: set while poisoned or envenomed (the server's Poison.VARP, as rt4.AcademyPoison reads it)
	private static final int VARP_POISONED = rt4.AcademyPoison.VARP;
	private static final int HITPOINTS_ORB_ICON = 1197;
	// academy: the inventory's items (149:0) and the inventory container
	private static final int INVENTORY_ITEMS = 149 << 16;
	private static final int INVENTORY = 93;

	private final Client client;
	private final StatusBarsPlugin plugin;
	private final StatusBarsConfig config;
	private final SkillIconManager skillIconManager;

	private BufferedImage heart;
	// academy: RuneLite's poisoned heart (AlternateSprites.POISON_HEART), on the hitpoints bar while poisoned
	static final String POISON_HEART = "1067-POISON.png";
	private final BufferedImage heartPoison = ImageUtil.loadImageResource(StatusBarsOverlay.class, POISON_HEART);
	private final Map<StatusBarsConfig.BarMode, BarRenderer> barRenderers = new EnumMap<>(StatusBarsConfig.BarMode.class);

	@Inject
	private StatusBarsOverlay(Client client, StatusBarsPlugin plugin, StatusBarsConfig config, SkillIconManager skillIconManager)
	{
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.skillIconManager = skillIconManager;

		initRenderers();
	}

	/** academy: the hitpoints bar's colour for the poison varp: RuneLite's poisoned green while it is 1. */
	static Color healthColor(int poisoned)
	{
		return poisoned > 0 ? POISONED_COLOR : HEALTH_COLOR;
	}

	private void initRenderers()
	{
		barRenderers.put(StatusBarsConfig.BarMode.HITPOINTS, new BarRenderer(
			() -> client.getRealSkillLevel(Skill.HITPOINTS),
			() -> client.getBoostedSkillLevel(Skill.HITPOINTS),
			() -> getRestoreValue(ItemStatChanges.Stat.HITPOINTS),
			() -> healthColor(client.getVarpValue(VARP_POISONED)),
			() -> HEAL_COLOR,
			() -> client.getVarpValue(VARP_POISONED) > 0 ? heartPoison : loadHeart()
		));
		barRenderers.put(StatusBarsConfig.BarMode.PRAYER, new BarRenderer(
			() -> client.getRealSkillLevel(Skill.PRAYER),
			() -> client.getBoostedSkillLevel(Skill.PRAYER),
			() -> getRestoreValue(ItemStatChanges.Stat.PRAYER),
			() ->
			{
				Color prayerColor = PRAYER_COLOR;

				for (int varp : PRAYER_VARPS)
				{
					if (client.getVarpValue(varp) == 1)
					{
						prayerColor = ACTIVE_PRAYER_COLOR;
						break;
					}
				}

				return prayerColor;
			},
			() -> PRAYER_HEAL_COLOR,
			() -> skillIconManager.getSkillImage(Skill.PRAYER, true)
		));
		barRenderers.put(StatusBarsConfig.BarMode.RUN_ENERGY, new BarRenderer(
			() -> MAX_RUN_ENERGY_VALUE,
			() -> client.getEnergy() / 100,
			() -> getRestoreValue(ItemStatChanges.Stat.RUN_ENERGY),
			() -> ENERGY_COLOR,
			() -> ENERGY_HEAL_COLOR,
			() -> skillIconManager.getSkillImage(Skill.AGILITY, true)
		));
		barRenderers.put(StatusBarsConfig.BarMode.SPECIAL_ATTACK, new BarRenderer(
			() -> MAX_SPECIAL_ATTACK_VALUE,
			() -> client.getVarpValue(VARP_SPECIAL_ENERGY) / 10,
			() -> 0,
			() -> SPECIAL_ATTACK_COLOR,
			() -> null,
			() -> skillIconManager.getSkillImage(Skill.ATTACK, true)
		));
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		if (!plugin.isBarsDisplayed())
		{
			return null;
		}

		Viewport curViewport = null;
		Rectangle curWidget = null;

		for (Viewport viewport : Viewport.values())
		{
			final Rectangle viewportWidget = client.getComponentBounds(viewport.getViewport());
			if (viewportWidget != null)
			{
				curViewport = viewport;
				curWidget = viewportWidget;
				break;
			}
		}

		if (curViewport == null)
		{
			return null;
		}

		final Point offsetLeft = curViewport.getOffsetLeft();
		final Point offsetRight = curViewport.getOffsetRight();
		final Point location = new Point(curWidget.x, curWidget.y);
		final int width, height, offsetLeftBarX, offsetLeftBarY, offsetRightBarX, offsetRightBarY;

		width = BarRenderer.DEFAULT_WIDTH;
		height = HEIGHT;
		offsetLeftBarX = (location.getX() - offsetLeft.getX());
		offsetLeftBarY = (location.getY() - offsetLeft.getY());
		offsetRightBarX = location.getX() - offsetRight.getX(); // academy: both bars left of the side panel, side by side
		offsetRightBarY = (location.getY() - offsetRight.getY());

		BarRenderer left = barRenderers.get(config.leftBarMode());
		BarRenderer right = barRenderers.get(config.rightBarMode());

		if (left != null)
		{
			left.renderBar(config, g, offsetLeftBarX, offsetLeftBarY, width, height);
		}

		if (right != null)
		{
			right.renderBar(config, g, offsetRightBarX, offsetRightBarY, width, height);
		}

		return null;
	}

	private int getRestoreValue(ItemStatChanges.Stat stat)
	{
		final MenuEntry[] menu = client.getMenuEntries();
		final int menuSize = menu.length;
		if (menuSize == 0)
		{
			return 0;
		}

		// academy: an inventory row holds its slot and component (RuneLite's entry.getWidget().getItemId())
		final MenuEntry entry = menu[menuSize - 1];
		if (entry.getParam1() != INVENTORY_ITEMS)
		{
			return 0;
		}

		final WidgetItem item = client.getWidgetItem(INVENTORY_ITEMS, entry.getParam0());
		if (item == null)
		{
			return 0;
		}

		final ItemStatChanges.Levels levels = new ItemStatChanges.Levels();
		levels.maxHitpoints = client.getRealSkillLevel(Skill.HITPOINTS);
		levels.maxPrayer = client.getRealSkillLevel(Skill.PRAYER);
		levels.defence = client.getBoostedSkillLevel(Skill.DEFENCE);
		levels.holyWrench = carries(ItemStatChanges.HOLY_WRENCH);
		return ItemStatChanges.restores(item.getId(), stat, levels);
	}

	private boolean carries(int itemId)
	{
		final ItemContainer inventory = client.getItemContainer(INVENTORY);
		if (inventory != null)
		{
			for (Item i : inventory.getItems())
			{
				if (i.getId() == itemId)
				{
					return true;
				}
			}
		}
		return false;
	}

	/** academy: the HP orb's heart, decoded once (the overlays draw on the game thread, as sprites decode). */
	private Image loadHeart()
	{
		if (heart == null)
		{
			heart = rt4.AcademyRuneLiteClient.sprite(HITPOINTS_ORB_ICON);
		}
		return heart;
	}
}
