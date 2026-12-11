/*
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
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
package net.runelite.client.plugins.runecraft;

import java.awt.Color;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.npcoverlay.HighlightedNpc;
import net.runelite.client.game.npcoverlay.NpcOverlayService;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: RuneLite's Runecraft for this world. The rifts are ordinary locs here, found among the scene's locs each
 * tick in the abyss (no decorative object spawn events); the Dark mage is NPC 2262; the decay message is the world's
 * (PouchManager), shown as a chat line. The pouches' contents and wear come from the world (EssencePouches).
 */
@PluginDescriptor(
	name = "Runecraft",
	description = "Show minimap icons and clickboxes for abyssal rifts",
	tags = {"abyssal", "minimap", "overlay", "rifts", "rc", "runecrafting", "essence", "pouch"}
)
public class RunecraftPlugin extends Plugin
{
	private static final String POUCH_DECAYED_NOTIFICATION_MESSAGE = "Your rune pouch has decayed.";
	private static final String POUCH_DECAYED_MESSAGE = "Your pouch has decayed through use.";
	static final int ABYSS_REGION = 12107;
	private static final int DARK_MAGE = 2262;
	private static final int INVENTORY = 93;

	@Getter(AccessLevel.PACKAGE)
	private final Set<TileObject> abyssObjects = new HashSet<>();

	private boolean degradedPouchInInventory;

	@Inject
	private Client client;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private AbyssOverlay abyssOverlay;

	@Inject
	private AbyssMinimapOverlay abyssMinimapOverlay;

	@Inject
	private EssencePouchOverlay essencePouchOverlay;

	@Inject
	private RunecraftConfig config;

	@Inject
	private Notifier notifier;

	@Inject
	private NpcOverlayService npcOverlayService;

	private final Function<NPC, HighlightedNpc> highlightDarkMage = this::highlightDarkMage;

	@Override
	protected void startUp() throws Exception
	{
		npcOverlayService.registerHighlighter(highlightDarkMage);
		overlayManager.add(abyssOverlay);
		overlayManager.add(abyssMinimapOverlay);
		overlayManager.add(essencePouchOverlay);
	}

	@Override
	protected void shutDown() throws Exception
	{
		npcOverlayService.unregisterHighlighter(highlightDarkMage);
		overlayManager.remove(abyssOverlay);
		overlayManager.remove(abyssMinimapOverlay);
		overlayManager.remove(essencePouchOverlay);
		abyssObjects.clear();
		degradedPouchInInventory = false;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}

		if (event.getMessage().contains(POUCH_DECAYED_MESSAGE) && config.degradingNotification())
		{
			notifier.notify(POUCH_DECAYED_NOTIFICATION_MESSAGE);
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState gameState = event.getGameState();
		if (gameState == GameState.LOADING)
		{
			abyssObjects.clear();
		}
	}

	/** academy: RuneLite's object spawns and ItemContainerChanged, each tick. */
	@Subscribe
	public void onGameTick(GameTick event)
	{
		abyssObjects.clear();
		Player player = client.getLocalPlayer();
		if (player != null && player.getWorldLocation().getRegionID() == ABYSS_REGION)
		{
			for (TileObject object : client.getTileObjects())
			{
				if (AbyssRifts.getRift(object.getId()) != null)
				{
					abyssObjects.add(object);
				}
			}
		}

		ItemContainer inventory = client.getItemContainer(INVENTORY);
		if (inventory != null)
		{
			degradedPouchInInventory = false;
			for (Item item : inventory.getItems())
			{
				EssencePouches.Pouch pouch = EssencePouches.Pouch.forItem(item.getId());
				if (pouch != null && item.getId() == pouch.getDecayedId())
				{
					degradedPouchInInventory = true;
				}
			}
		}
	}

	private HighlightedNpc highlightDarkMage(NPC npc)
	{
		if (npc.getId() == DARK_MAGE)
		{
			return HighlightedNpc.builder()
				.npc(npc)
				.tile(true)
				.highlightColor(Color.GREEN)
				.render(n -> config.hightlightDarkMage() && degradedPouchInInventory)
				.build();
		}
		return null;
	}
}
