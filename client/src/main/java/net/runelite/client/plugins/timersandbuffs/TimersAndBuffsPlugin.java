/*
 * Copyright (c) 2017, Seth <Sethtroll3@gmail.com>
 * Copyright (c) 2018, Jordan Atwood <jordan.atwood423@gmail.com>
 * Copyright (c) 2019, winterdaze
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
package net.runelite.client.plugins.timersandbuffs;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.collect.ImmutableMap;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GraphicChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ThievingResult;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import static net.runelite.client.plugins.timersandbuffs.GameTimer.*;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.RSTimeUnit;

/**
 * academy: RuneLite's Timers & Buffs for this world. OSRS drives most of its timers from varbits; this world's server
 * keeps them to itself, so they start from the chat messages, animations and spotanims it does send (the server's
 * server source). Kept: antipoison (and super, +, ++, sanfew), antifire, cannon, magic imbue, bind/snare/entangle and
 * the ice spells, vengeance, charge, teleblock, the god wars altar and the stun, and the world's overload. The rest are
 * OSRS content.
 */
@PluginDescriptor(
	name = "Timers & Buffs",
	configName = "TimersPlugin",
	description = "Show various timers and buffs in an infobox",
	tags = {"combat", "items", "magic", "potions", "prayer", "overlay", "timer", "thieving", "pickpocket", "buff"}
)
@Slf4j
public class TimersAndBuffsPlugin extends Plugin
{
	private static final String CANNON_FURNACE_MESSAGE = "You add the furnace.";
	private static final String CANNON_PICKUP_MESSAGE = "You pick up the cannon.";
	private static final String CANNON_DECAY_WARNING_MESSAGE = "Your cannon is about to decay.";
	private static final String CANNON_DECAYED_MESSAGE = "Your cannon has decayed!";
	private static final String CANNON_DESTROYED_MESSAGE = "Your cannon has been destroyed!";
	private static final String FROZEN_MESSAGE = "You have been frozen!";
	private static final String TELEBLOCK_MESSAGE = "You have been teleblocked.";
	private static final String CHARGE_MESSAGE = "You feel charged with magic power.";
	private static final String CHARGE_EXPIRED_MESSAGE = "Your magical charge fades away.";
	private static final String MAGIC_IMBUE_MESSAGE = "You are charged to combine runes!";
	private static final String GOD_WARS_ALTAR_MESSAGE = "You recharge your Prayer points.";
	private static final String ANTIFIRE_WARNING_MESSAGE = "You have 30 seconds remaining on your antifire potion.";
	private static final String ANTIFIRE_EXPIRED_MESSAGE = "Your antifire potion has expired.";
	private static final String ANTIPOISON_EXPIRED_MESSAGE = "Your poison immunity has expired.";
	private static final String DEATH_MESSAGE = "Oh dear, you are dead!";
	private static final Pattern DRINK_MESSAGE = Pattern.compile("^You drink some of your (.+)\\.$");

	/** The potions' poison immunity (Consumables: secondsToTicks / minutesToTicks, so real time), by drink name. */
	private static final Map<String, Duration> ANTIPOISONS = ImmutableMap.of(
		"antipoison", Duration.ofSeconds(90),
		"super antipoison", Duration.ofMinutes(6),
		"antipoison+", Duration.ofMinutes(9),
		"antipoison++", Duration.ofMinutes(12),
		"sanfew serum", Duration.ofSeconds(90));
	private static final String ANTIFIRE_POTION = "antifire potion";
	private static final String OVERLOAD_POTION = "overload potion";
	private static final String OVERLOAD_EXPIRED_MESSAGE = "The effects of overload have worn off.";

	/** Vengeance on yourself (VengeanceSpell, lunar 14): its cast animation; the next cast waits 50 ticks. */
	private static final int VENGEANCE_ANIMATION = 4410;
	/** The prayer varp that is 1 while Protect from Magic is on: a teleblock is then half as long. */
	private static final int PROTECT_FROM_MAGIC_VARP = 95;
	/** The God Wars dungeon (GodwarsMapzone): leaving it ends the altar's wait. */
	private static final int GWD_MIN_X = 2816, GWD_MIN_Y = 5248, GWD_MAX_X = 2943, GWD_MAX_Y = 5375;

	private TimerTimer freezeTimer;
	private int freezeTime = -1; // time frozen, in game ticks

	private WorldPoint lastPoint;

	@Inject
	private ItemManager itemManager;

	@Inject
	private SkillIconManager skillIconManager;

	@Inject
	private ClientThread clientThread;

	@Inject
	private Client client;

	@Inject
	private TimersAndBuffsConfig config;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Override
	protected void shutDown() throws Exception
	{
		infoBoxManager.removeIf(t -> t instanceof TimerTimer);
		lastPoint = null;
		freezeTimer = null;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!event.getGroup().equals(TimersAndBuffsConfig.GROUP))
		{
			return;
		}

		if (!config.showAntiFire())
		{
			removeGameTimer(ANTIFIRE);
		}

		if (!config.showOverload())
		{
			removeGameTimer(OVERLOAD);
		}

		if (!config.showCannon())
		{
			removeGameTimer(CANNON);
		}

		if (!config.showMagicImbue())
		{
			removeGameTimer(MAGICIMBUE);
		}

		if (!config.showCharge())
		{
			removeGameTimer(CHARGE);
		}

		if (!config.showVengeance())
		{
			removeGameTimer(VENGEANCE);
		}

		if (!config.showTeleblock())
		{
			removeGameTimer(TELEBLOCK);
		}

		if (!config.showFreezes())
		{
			removeGameTimer(BIND);
			removeGameTimer(SNARE);
			removeGameTimer(ENTANGLE);
			removeGameTimer(ICERUSH);
			removeGameTimer(ICEBURST);
			removeGameTimer(ICEBLITZ);
			removeGameTimer(ICEBARRAGE);
		}

		if (!config.showAntiPoison())
		{
			removeGameTimer(ANTIPOISON);
		}

		if (!config.showGodWarsAltar())
		{
			removeGameTimer(GOD_WARS_ALTAR);
		}

		if (!config.showPickpocketStun())
		{
			removeGameTimer(PICKPOCKET_STUN);
		}
	}

	@Subscribe
	public void onThievingResult(ThievingResult result)
	{
		if (result.getStunTicks() > 0 && config.showPickpocketStun())
		{
			createGameTimer(PICKPOCKET_STUN, Duration.ofMillis((long) result.getStunTicks() * rt4.GlobalJsonConfig.tickMs()));
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		final String message = event.getMessage();
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}

		if (message.equals(CANNON_FURNACE_MESSAGE) && config.showCannon())
		{
			createGameTimer(CANNON);
		}
		else if (message.contains(CANNON_DECAY_WARNING_MESSAGE))
		{
			updateGameTimer(CANNON, Duration.of(500, RSTimeUnit.GAME_TICKS)); // CannonTimer warns with 500 ticks left
		}
		else if (message.equals(CANNON_PICKUP_MESSAGE) || message.equals(CANNON_DECAYED_MESSAGE) || message.equals(CANNON_DESTROYED_MESSAGE))
		{
			removeGameTimer(CANNON);
		}

		final Matcher drink = DRINK_MESSAGE.matcher(message);
		if (drink.matches())
		{
			final String potion = drink.group(1);
			if (ANTIPOISONS.containsKey(potion) && config.showAntiPoison())
			{
				createGameTimer(ANTIPOISON, ANTIPOISONS.get(potion));
			}
			if (potion.equals(ANTIFIRE_POTION) && config.showAntiFire())
			{
				createGameTimer(ANTIFIRE);
			}
			if (potion.equals(OVERLOAD_POTION) && config.showOverload())
			{
				createGameTimer(OVERLOAD);
			}
		}

		if (message.contains(ANTIPOISON_EXPIRED_MESSAGE))
		{
			removeGameTimer(ANTIPOISON);
		}

		if (message.contains(ANTIFIRE_WARNING_MESSAGE))
		{
			updateGameTimer(ANTIFIRE, Duration.ofSeconds(30));
		}

		if (message.contains(ANTIFIRE_EXPIRED_MESSAGE))
		{
			removeGameTimer(ANTIFIRE);
		}

		if (message.contains(OVERLOAD_EXPIRED_MESSAGE))
		{
			removeGameTimer(OVERLOAD);
		}

		if (message.equals(TELEBLOCK_MESSAGE) && config.showTeleblock())
		{
			// TeleblockSpell: 500 ticks, half with Protect from Magic up
			final boolean protectMagic = client.getVarpValue(PROTECT_FROM_MAGIC_VARP) == 1;
			createGameTimer(TELEBLOCK, Duration.of(protectMagic ? 250 : 500, RSTimeUnit.GAME_TICKS));
		}

		if (message.equals(CHARGE_MESSAGE) && config.showCharge())
		{
			createGameTimer(CHARGE);
		}

		if (message.equals(CHARGE_EXPIRED_MESSAGE))
		{
			removeGameTimer(CHARGE);
		}

		if (message.equals(MAGIC_IMBUE_MESSAGE) && config.showMagicImbue())
		{
			createGameTimer(MAGICIMBUE);
		}

		if (message.equals(GOD_WARS_ALTAR_MESSAGE) && config.showGodWarsAltar())
		{
			createGameTimer(GOD_WARS_ALTAR);
		}

		if (message.equals(FROZEN_MESSAGE) && config.showFreezes())
		{
			freezeTimer = createGameTimer(ICEBARRAGE);
			freezeTime = client.getTickCount();
		}

		// academy: RuneLite's ActorDeath for the local player
		if (message.equals(DEATH_MESSAGE))
		{
			infoBoxManager.removeIf(t -> t instanceof TimerTimer && ((TimerTimer) t).getTimer().isRemovedOnDeath());
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}

		WorldPoint currentWorldPoint = player.getWorldLocation();

		if (freezeTimer != null)
		{
			// assume movement means unfrozen
			if (freezeTime != client.getTickCount()
				&& !currentWorldPoint.equals(lastPoint))
			{
				removeGameTimer(freezeTimer.getTimer());
				freezeTimer = null;
			}
		}

		// academy: GodwarsMapzone forgets the altar's wait when you leave the dungeon
		if (currentWorldPoint.getX() < GWD_MIN_X || currentWorldPoint.getX() > GWD_MAX_X
			|| currentWorldPoint.getY() < GWD_MIN_Y || currentWorldPoint.getY() > GWD_MAX_Y)
		{
			removeGameTimer(GOD_WARS_ALTAR);
		}

		lastPoint = currentWorldPoint;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged gameStateChanged)
	{
		if (gameStateChanged.getGameState() == GameState.LOGIN_SCREEN)
		{
			removeGameTimer(TELEBLOCK);
		}
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		// academy: posted for the local player only
		if (event.getActor().getAnimation() == VENGEANCE_ANIMATION && config.showVengeance())
		{
			createGameTimer(VENGEANCE);
		}
	}

	@Subscribe
	public void onGraphicChanged(GraphicChanged event)
	{
		// academy: posted for the local player only
		final int graphic = event.getActor().getGraphic();

		if (graphic == BIND.getGraphicId() && config.showFreezes())
		{
			freezeTimer = createGameTimer(BIND);
			freezeTime = client.getTickCount();
		}

		if (graphic == SNARE.getGraphicId() && config.showFreezes())
		{
			freezeTimer = createGameTimer(SNARE);
			freezeTime = client.getTickCount();
		}

		if (graphic == ENTANGLE.getGraphicId() && config.showFreezes())
		{
			freezeTimer = createGameTimer(ENTANGLE);
			freezeTime = client.getTickCount();
		}

		// downgrade freeze based on graphic, if at the same tick as the freeze message
		if (freezeTime == client.getTickCount() && config.showFreezes())
		{
			if (graphic == ICERUSH.getGraphicId())
			{
				removeGameTimer(ICEBARRAGE);
				freezeTimer = createGameTimer(ICERUSH);
			}

			if (graphic == ICEBURST.getGraphicId())
			{
				removeGameTimer(ICEBARRAGE);
				freezeTimer = createGameTimer(ICEBURST);
			}

			if (graphic == ICEBLITZ.getGraphicId())
			{
				removeGameTimer(ICEBARRAGE);
				freezeTimer = createGameTimer(ICEBLITZ);
			}
		}
	}

	private TimerTimer createGameTimer(final GameTimer timer)
	{
		if (timer.getDuration() == null)
		{
			throw new IllegalArgumentException("Timer with no duration");
		}
		return createGameTimer(timer, timer.getDuration());
	}

	private TimerTimer createGameTimer(final GameTimer timer, Duration duration)
	{
		removeGameTimer(timer);

		TimerTimer t = new TimerTimer(timer, duration, this);
		switch (timer.getImageType())
		{
			case SPRITE:
				// academy: RuneLite's SpriteManager.getSpriteAsync; the box shows its time on a blank until it loads
				t.setImage(new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB));
				clientThread.invokeLater(() ->
				{
					BufferedImage sprite = rt4.AcademyRuneLiteClient.componentSprite(timer.getImageId());
					if (sprite != null)
					{
						t.setImage(sprite);
						infoBoxManager.updateInfoBoxImage(t);
					}
				});
				break;
			case ITEM:
				t.setImage(itemManager.getImage(timer.getImageId(), 1, false));
				break;
			case SKILL:
				t.setImage(skillIconManager.getSkillImage(Skill.values()[timer.getImageId()]));
				break;
		}
		t.setTooltip(timer.getDescription());
		infoBoxManager.addInfoBox(t);
		return t;
	}

	@VisibleForTesting
	void removeGameTimer(GameTimer timer)
	{
		infoBoxManager.removeIf(t -> t instanceof TimerTimer && ((TimerTimer) t).getTimer() == timer);
	}

	/** academy: a running timer's time left, from a server warning (RuneLite has the varbit's exact value). */
	private void updateGameTimer(GameTimer timer, Duration left)
	{
		infoBoxManager.getInfoBoxes().stream()
			.filter(t -> t instanceof TimerTimer && ((TimerTimer) t).getTimer() == timer)
			.forEach(t -> ((TimerTimer) t).updateDuration(left));
	}
}
