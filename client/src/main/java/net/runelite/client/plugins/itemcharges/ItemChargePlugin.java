/*
 * Copyright (c) 2017, Seth <Sethtroll3@gmail.com>
 * Copyright (c) 2018, Hydrox6 <ikada@protonmail.ch>
 * Copyright (c) 2019, Aleios <https://github.com/aleios>
 * Copyright (c) 2020, Unmoon <https://github.com/unmoon>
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
package net.runelite.client.plugins.itemcharges;

import com.google.common.primitives.Ints;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.Text;

/**
 * academy: RuneLite's Item Charges for this world. Teleport jewellery, waterskins, watering cans, potions and the
 * like carry their charges in their names here (ItemWithCharge). The world keeps three counts to itself and tells
 * them in its own words (the server's SmeltingPulse, RingForgingOperateListener, MiningListener, BraceletOfClayPlugin,
 * RuneCraftPulse, ImpactHandler): the ring of forging (140 iron bars, a bar retrieved while worn uses one), the
 * bracelet of clay (28 clay softened) and the binding necklace (15 combination crafts; the world says nothing per
 * craft, so one is counted when worn and a combination rune arrives with Runecrafting XP). The slayer helmet (ring)
 * (content.slayer.SlayerHelmetRing) holds a ring of slaying's teleports: its Check and a ring added tell the count, a ring
 * set into it brings that ring's charges (read from the Use row's target), and one of its teleports clicked uses one,
 * given back if the world refuses it (Tarn's Lair before Haunted Mine). The ring of recoil breaks
 * after 40 damage reflected, which no message counts, so it only notifies, as RuneLite's. The rest of RuneLite's
 * items (dodgy necklace, amulets of chemistry and bounty, slayer bracelets, explorer's ring alchs, blood essence,
 * the Chronicle) aren't in 530. Worn items are looked at each tick (no ItemContainerChanged here).
 */
@PluginDescriptor(
	name = "Item Charges",
	description = "Show number of item charges remaining",
	tags = {"inventory", "notifications", "overlay"}
)
@Slf4j
public class ItemChargePlugin extends Plugin
{
	private static final String RING_OF_RECOIL_BREAK_MESSAGE = "Your Ring of Recoil has shattered.";
	private static final String BINDING_BREAK_TEXT = "Your binding necklace crumbles into dust.";
	private static final Pattern RING_OF_FORGING_CHECK_PATTERN = Pattern.compile(
		"You can smelt (\\d+) more iron ore before the ring disintegrates\\.");
	private static final String RING_OF_FORGING_USED_TEXT = "You retrieve a bar of iron.";
	private static final String RING_OF_FORGING_BREAK_TEXT = "Your Ring of forging uses up its last charge and disintegrates.";
	private static final String BRACELET_OF_CLAY_USE_TEXT = "Your bracelet of clay softens the clay for you.";
	private static final String BRACELET_OF_CLAY_BREAK_TEXT = "Your bracelet of clay crumbles to dust.";
	private static final Pattern BRACELET_OF_CLAY_CHECK_PATTERN = Pattern.compile("You have (\\d+) uses left\\.");
	private static final Pattern SLAYER_HELMET_RING_PATTERN = Pattern.compile(
		"Your helmet's ring of slaying has (\\d+) teleport charges? left\\.|slayer helmet's ring; it has (\\d+)\\.|slayer helmet's ring already holds (\\d+) charges\\.");
	private static final String SLAYER_HELMET_RING_SET_TEXT = "You set the ring of slaying into your slayer helmet.";
	private static final String TARNS_LAIR_REFUSED_TEXT = "You must complete the Haunted Mine quest to access Tarn's Lair.";
	private static final Pattern RING_OF_SLAYING_TARGET = Pattern.compile("(?i)ring of slaying\\s*\\((\\d)\\)");
	private static final java.util.Set<String> SLAYING_PLACES = java.util.Set.of("Sumona", "Slayer Tower", "Fremennik Dungeon", "Tarn's Lair");
	private static final String SLAYER_HELMET_RING_NAME = "Slayer helmet (ring)";
	private static final Pattern MAX_HOOD_RING_PATTERN = Pattern.compile(
		"hood's ring of slaying has (\\d+) teleport charges? left\\.|hood's ring; it has (\\d+)\\.|hood's ring already holds (\\d+) charges\\."); // any hood by its own name: Max hood, Fire max hood, Attack hood
	/** A helmet fitted into or taken out of a hood: no ring until the world says how many charges it has. */
	private static final Pattern MAX_HOOD_RESET_PATTERN = Pattern.compile(
		"You (?:fit the slayer helmet into|take the slayer helmet out of) your .* hood\\.");

	/** academy: the hood a hood message names ("Your Construct. hood's ring...", "...out of your Max hood."): one count serves every
	 *  hood, so it is drawn only on the hood that holds the ring (moving the helmet left its number on the old hood). */
	private static final Pattern HOOD_NAMED = Pattern.compile("[Yy]our (.+? hood)(?:'s ring|\\.$)");

	static String hoodNamed(String message)
	{
		Matcher m = HOOD_NAMED.matcher(message);
		return m.find() ? m.group(1) : null;
	}

	/** Whether the hood named [itemName] is the one the count is of; with no hood named yet (an older count), any. */
	static boolean hoodHolds(String holder, String itemName)
	{
		return holder == null || holder.equalsIgnoreCase(itemName);
	}

	boolean hoodHolds(int itemId)
	{
		return hoodHolds(configManager.getRSProfileConfiguration(ItemChargeConfig.GROUP, ItemChargeConfig.KEY_MAX_HOOD_HOLDER), itemManager.getItemComposition(itemId).getName());
	}

	private void hoodHolder(String message)
	{
		String hood = hoodNamed(message);
		if (hood != null)
		{
			configManager.setRSProfileConfiguration(ItemChargeConfig.GROUP, ItemChargeConfig.KEY_MAX_HOOD_HOLDER, hood);
		}
	}

	static final int MAX_BINDING_CHARGES = 15;
	static final int MAX_RING_OF_FORGING_CHARGES = 140;
	static final int MAX_BRACELET_OF_CLAY_CHARGES = 28;

	private static final int WORN = 94, INVENTORY = 93;
	private static final int BINDING_NECKLACE = 5521, RING_OF_FORGING = 2568, BRACELET_OF_CLAY = 11074;
	// mist, dust, mud, smoke, steam and lava runes: what a binding necklace makes every time
	private static final int[] COMBINATION_RUNES = {4695, 4696, 4698, 4697, 4694, 4699};

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ItemChargeOverlay overlay;

	@Inject
	private ItemManager itemManager;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private Notifier notifier;

	@Inject
	private ItemChargeConfig config;

	private final Map<Integer, ItemChargeInfobox> infoboxes = new HashMap<>(); // by worn slot
	private final Map<Integer, Optional<ItemWithCharge>> byId = new HashMap<>();
	private int[] lastWorn = new int[0];
	private int lastCombinationRunes = -1;
	private int lastRunecraftXp = -1;
	/** The charges of the ring last used on a slayer helmet, and whether the last teleport clicked was the helmet's. */
	private int ringBeingSet = -1;
	private boolean helmetTeleported;
	private boolean hoodTeleported;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		infoBoxManager.removeIf(ItemChargeInfobox.class::isInstance);
		infoboxes.clear();
		lastWorn = new int[0];
		lastCombinationRunes = lastRunecraftXp = -1;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!event.getGroup().equals(ItemChargeConfig.GROUP))
		{
			return;
		}

		clientThread.invokeLater(this::updateInfoboxes);
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}
		String message = Text.removeTags(event.getMessage());
		Matcher ringOfForgingCheckMatcher = RING_OF_FORGING_CHECK_PATTERN.matcher(message);
		Matcher braceletOfClayCheckMatcher = BRACELET_OF_CLAY_CHECK_PATTERN.matcher(message);
		Matcher slayerHelmetRingMatcher = SLAYER_HELMET_RING_PATTERN.matcher(message);
		Matcher maxHoodRingMatcher = MAX_HOOD_RING_PATTERN.matcher(message);

		if (message.contains(RING_OF_RECOIL_BREAK_MESSAGE))
		{
			if (config.recoilNotification())
			{
				notifier.notify("Your Ring of Recoil has shattered");
			}
		}
		else if (message.contains(BINDING_BREAK_TEXT))
		{
			if (config.bindingNotification())
			{
				notifier.notify("Your binding necklace has crumbled to dust."); // not the world's own line: the notification is a chat line too, and would match itself
			}
			updateItemCharges(ItemChargeConfig.KEY_BINDING_NECKLACE, MAX_BINDING_CHARGES);
		}
		else if (ringOfForgingCheckMatcher.find())
		{
			updateItemCharges(ItemChargeConfig.KEY_RING_OF_FORGING, Integer.parseInt(ringOfForgingCheckMatcher.group(1)));
		}
		else if (message.equals(RING_OF_FORGING_USED_TEXT))
		{
			if (isWorn(RING_OF_FORGING))
			{
				updateItemCharges(ItemChargeConfig.KEY_RING_OF_FORGING, used(ItemChargeConfig.KEY_RING_OF_FORGING, MAX_RING_OF_FORGING_CHARGES));
			}
		}
		else if (message.equals(RING_OF_FORGING_BREAK_TEXT))
		{
			if (config.ringOfForgingNotification())
			{
				notifier.notify("Your ring of forging has melted.");
			}
			updateItemCharges(ItemChargeConfig.KEY_RING_OF_FORGING, MAX_RING_OF_FORGING_CHARGES);
		}
		else if (braceletOfClayCheckMatcher.find())
		{
			if (isWorn(BRACELET_OF_CLAY)) // the bracelet's Operate; the line is the world's for it alone
			{
				updateItemCharges(ItemChargeConfig.KEY_BRACELET_OF_CLAY, Integer.parseInt(braceletOfClayCheckMatcher.group(1)));
			}
		}
		else if (message.equals(BRACELET_OF_CLAY_USE_TEXT))
		{
			updateItemCharges(ItemChargeConfig.KEY_BRACELET_OF_CLAY, used(ItemChargeConfig.KEY_BRACELET_OF_CLAY, MAX_BRACELET_OF_CLAY_CHARGES));
		}
		else if (slayerHelmetRingMatcher.find())
		{
			String n = slayerHelmetRingMatcher.group(1) != null ? slayerHelmetRingMatcher.group(1)
				: slayerHelmetRingMatcher.group(2) != null ? slayerHelmetRingMatcher.group(2) : slayerHelmetRingMatcher.group(3);
			updateItemCharges(ItemChargeConfig.KEY_SLAYER_HELMET_RING, Integer.parseInt(n));
		}
		else if (maxHoodRingMatcher.find())
		{
			String n = maxHoodRingMatcher.group(1) != null ? maxHoodRingMatcher.group(1)
				: maxHoodRingMatcher.group(2) != null ? maxHoodRingMatcher.group(2) : maxHoodRingMatcher.group(3);
			hoodHolder(message);
			updateItemCharges(ItemChargeConfig.KEY_MAX_HOOD_RING, Integer.parseInt(n));
		}
		else if (MAX_HOOD_RESET_PATTERN.matcher(message).matches())
		{
			hoodHolder(message);
			updateItemCharges(ItemChargeConfig.KEY_MAX_HOOD_RING, 0);
		}
		else if (message.equals(SLAYER_HELMET_RING_SET_TEXT))
		{
			updateItemCharges(ItemChargeConfig.KEY_SLAYER_HELMET_RING, ringBeingSet);
		}
		else if (message.equals(TARNS_LAIR_REFUSED_TEXT))
		{
			String key = hoodTeleported ? ItemChargeConfig.KEY_MAX_HOOD_RING : ItemChargeConfig.KEY_SLAYER_HELMET_RING;
			int charges = getItemCharges(key);
			if ((helmetTeleported || hoodTeleported) && charges >= 0)
			{
				updateItemCharges(key, charges + 1);
			}
		}
		else if (message.equals(BRACELET_OF_CLAY_BREAK_TEXT))
		{
			if (config.braceletOfClayNotification())
			{
				notifier.notify("Your bracelet of clay has crumbled to dust");
			}
			updateItemCharges(ItemChargeConfig.KEY_BRACELET_OF_CLAY, MAX_BRACELET_OF_CLAY_CHARGES);
		}
	}

	/** academy: a ring of slaying used on the slayer helmet, or one of the helmet's teleports. */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		String target = Text.removeTags(event.getMenuTarget());
		if ("Use".equals(event.getMenuOption()) && target.toLowerCase().contains("slayer helmet"))
		{
			Matcher m = RING_OF_SLAYING_TARGET.matcher(target);
			ringBeingSet = m.find() ? Integer.parseInt(m.group(1)) : -1;
		}
		else if (SLAYING_PLACES.contains(event.getMenuOption().substring(event.getMenuOption().indexOf('>') + 1))) // "Teleport>Sumona", the academy's sub-menu
		{
			helmetTeleported = target.contains(SLAYER_HELMET_RING_NAME);
			hoodTeleported = target.toLowerCase().endsWith(" hood"); // the Max hoods and the skillcapes' hoods
			String key = hoodTeleported ? ItemChargeConfig.KEY_MAX_HOOD_RING : ItemChargeConfig.KEY_SLAYER_HELMET_RING;
			int charges = getItemCharges(key);
			if ((helmetTeleported || hoodTeleported) && charges > 0)
			{
				updateItemCharges(key, charges - 1);
			}
		}
	}

	/** One charge less than known; from a full item when none is known yet. */
	private int used(String key, int max)
	{
		int charges = getItemCharges(key);
		return Ints.constrainToRange((charges < 0 ? max : charges) - 1, 0, max);
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		ItemContainer worn = client.getItemContainer(WORN);
		int[] ids = worn == null ? new int[0] : java.util.Arrays.stream(worn.getItems()).mapToInt(Item::getId).toArray();
		if (!java.util.Arrays.equals(ids, lastWorn))
		{
			lastWorn = ids;
			updateInfoboxes();
		}

		// a combination craft with a binding necklace on: Runecrafting XP and more combination runes in one tick
		int runes = combinationRunes();
		int xp = client.getSkillExperience(Skill.RUNECRAFT);
		if (lastCombinationRunes >= 0 && runes > lastCombinationRunes && xp > lastRunecraftXp && isWorn(BINDING_NECKLACE))
		{
			updateItemCharges(ItemChargeConfig.KEY_BINDING_NECKLACE, used(ItemChargeConfig.KEY_BINDING_NECKLACE, MAX_BINDING_CHARGES));
		}
		lastCombinationRunes = runes;
		lastRunecraftXp = xp;
	}

	private int combinationRunes()
	{
		ItemContainer inventory = client.getItemContainer(INVENTORY);
		int n = 0;
		if (inventory != null)
		{
			for (Item item : inventory.getItems())
			{
				for (int rune : COMBINATION_RUNES)
				{
					if (item.getId() == rune)
					{
						n += item.getQuantity();
					}
				}
			}
		}
		return n;
	}

	private boolean isWorn(int itemId)
	{
		ItemContainer worn = client.getItemContainer(WORN);
		if (worn != null)
		{
			for (Item item : worn.getItems())
			{
				if (item.getId() == itemId)
				{
					return true;
				}
			}
		}
		return false;
	}

	/** An item's charges from its name (noted items have none), cached by id; on the client thread. */
	ItemWithCharge findItem(int itemId)
	{
		return byId.computeIfAbsent(itemId, id ->
		{
			ItemComposition item = itemManager.getItemComposition(id);
			if (item.getNote() != -1)
			{
				return Optional.empty();
			}
			return Optional.ofNullable(ItemWithCharge.forName(item.getName(), rt4.AcademyRuneLiteClient.itemHasInventoryOp(id, "Drink")));
		}).orElse(null);
	}

	private void updateItemCharges(String key, int value)
	{
		setItemCharges(key, value);
		updateInfoboxes();
	}

	private void updateInfoboxes()
	{
		final ItemContainer itemContainer = client.getItemContainer(WORN);

		if (itemContainer == null)
		{
			return;
		}

		final Item[] items = itemContainer.getItems();
		boolean showInfoboxes = config.showInfoboxes();
		for (int slot = 0; slot < items.length; slot++)
		{
			int id = items[slot].getId();
			ItemChargeType type = null;
			int charges = -1;

			final ItemWithCharge itemWithCharge = id < 0 ? null : findItem(id);
			if (itemWithCharge != null)
			{
				type = itemWithCharge.getType();
				charges = itemWithCharge.getCharges();
			}
			else
			{
				final ItemWithConfig itemWithConfig = ItemWithConfig.findItem(id);
				if (itemWithConfig != null)
				{
					type = itemWithConfig.getType();
					charges = getItemCharges(itemWithConfig.getConfigKey());
				}
			}

			boolean enabled = type != null && type.getEnabled().test(config);

			if (showInfoboxes && enabled && charges > 0)
			{
				ItemChargeInfobox infobox = infoboxes.get(slot);
				if (infobox != null)
				{
					if (infobox.getItem() == id)
					{
						infobox.setCount(charges);
						continue;
					}

					infoBoxManager.removeInfoBox(infobox);
					infoboxes.remove(slot);
				}

				final String name = itemManager.getItemComposition(id).getName();
				final BufferedImage image = itemManager.getImage(id, 1, false);
				infobox = new ItemChargeInfobox(this, image, name, charges, id);
				infoBoxManager.addInfoBox(infobox);
				infoboxes.put(slot, infobox);
			}
			else
			{
				ItemChargeInfobox infobox = infoboxes.remove(slot);
				if (infobox != null)
				{
					infoBoxManager.removeInfoBox(infobox);
				}
			}
		}
	}

	int getItemCharges(String key)
	{
		Integer i = configManager.getRSProfileConfiguration(ItemChargeConfig.GROUP, key, Integer.class);
		return i == null ? -1 : i;
	}

	private void setItemCharges(String key, int value)
	{
		configManager.setRSProfileConfiguration(ItemChargeConfig.GROUP, key, value);
	}

	Color getColor(int charges)
	{
		Color color = Color.WHITE;
		if (charges <= config.veryLowWarning())
		{
			color = config.veryLowWarningColor();
		}
		else if (charges <= config.lowWarning())
		{
			color = config.lowWarningolor();
		}
		return color;
	}
}
