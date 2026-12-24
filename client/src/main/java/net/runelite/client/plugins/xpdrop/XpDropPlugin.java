/*
 * Copyright (c) 2018, Cameron <https://github.com/noremac201>, SoyChai <https://github.com/SoyChai>
 * Copyright (c) 2023, Adam <Adam@sigterm.info>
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
package net.runelite.client.plugins.xpdrop;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.StatChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: RuneLite's XP Drop for a client with no XP drops: 530 has the total XP counter but no drops, so the drops
 * are drawn here, OSRS's way (a drop a tick holding every skill that gained, its icons to the left of the amount,
 * rising up the right of the game view), and RuneLite's options apply to them: the colour while a melee, ranged or
 * magic prayer of the drop's style is on, the standard colour, hiding the icons and the fake drop every few ticks.
 * The prayers are the world's prayer varps (the server's PrayerType's config ids); 530 has no Rigour, Augury or curses.
 */
@PluginDescriptor(
	name = "XP Drop",
	description = "Enable customization of the way XP drops are displayed",
	tags = {"experience", "levels", "tick", "prayer", "xpdrop"}
)
public class XpDropPlugin extends Plugin
{
	enum PrayerType
	{
		MELEE,
		RANGE,
		MAGIC;
	}

	// the world's prayer varps, in RuneLite's order (the first one on decides)
	private static final Multimap<Integer, PrayerType> PRAYER_TYPE = new ImmutableMultimap.Builder<Integer, PrayerType>()
		.put(84, PrayerType.MELEE) // Burst of Strength
		.put(85, PrayerType.MELEE) // Clarity of Thought
		.put(862, PrayerType.RANGE) // Sharp Eye
		.put(863, PrayerType.MAGIC) // Mystic Will
		.put(87, PrayerType.MELEE) // Superhuman Strength
		.put(88, PrayerType.MELEE) // Improved Reflexes
		.put(864, PrayerType.RANGE) // Hawk Eye
		.put(865, PrayerType.MAGIC) // Mystic Lore
		.put(93, PrayerType.MELEE) // Ultimate Strength
		.put(94, PrayerType.MELEE) // Incredible Reflexes
		.put(866, PrayerType.RANGE) // Eagle Eye
		.put(867, PrayerType.MAGIC) // Mystic Might
		.put(1052, PrayerType.MELEE) // Chivalry
		.put(1053, PrayerType.MELEE) // Piety
		.build();

	/** One drop: the skills that gained this tick, the XP and its colour. */
	static final class Drop
	{
		final Set<Skill> skills = EnumSet.noneOf(Skill.class);
		final int tick;
		final long start = System.currentTimeMillis();
		int amount;
		Color color;

		Drop(int tick)
		{
			this.tick = tick;
		}
	}

	@Inject
	private Client client;

	@Inject
	private XpDropConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private XpDropOverlay overlay;

	@Getter
	private final List<Drop> drops = Collections.synchronizedList(new ArrayList<>());

	private int tickCounter = 0;
	private int previousExpGained;
	private boolean hasDropped = false;
	private Skill lastSkill = null;
	private final Map<Skill, Integer> previousSkillExpTable = new EnumMap<>(Skill.class);

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			// turned on while playing: the XP as it stands, so each skill's next gain is a drop
			for (Skill skill : Skill.values())
			{
				previousSkillExpTable.put(skill, client.getSkillExperience(skill));
			}
		}
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		rt4.AcademyXpOrb.counter = null;
		drops.clear();
		previousSkillExpTable.clear();
		lastSkill = null;
	}

	/** RuneLite's processXpDrop: the drop's colour from its skills and the prayer on. */
	Color dropColor(Collection<Skill> skills)
	{
		Collection<PrayerType> prayers = getActivePrayerType();
		Color color = null;
		// Check MELEE last to avoid defensive casting being categorized as melee
		if (skills.contains(Skill.RANGED))
		{
			if (prayers.contains(PrayerType.RANGE))
			{
				color = config.getRangePrayerColor();
			}
		}
		else if (skills.contains(Skill.MAGIC))
		{
			if (prayers.contains(PrayerType.MAGIC))
			{
				color = config.getMagePrayerColor();
			}
		}
		else if (skills.contains(Skill.ATTACK) || skills.contains(Skill.STRENGTH) || skills.contains(Skill.DEFENCE))
		{
			if (prayers.contains(PrayerType.MELEE))
			{
				color = config.getMeleePrayerColor();
			}
		}
		if (color == null)
		{
			color = config.standardColor() != null ? config.standardColor() : Color.WHITE; // the game's own: white
		}
		return color;
	}

	private Collection<PrayerType> getActivePrayerType()
	{
		for (int varp : PRAYER_TYPE.keySet())
		{
			if (client.getVarpValue(varp) == 1)
			{
				return PRAYER_TYPE.get(varp);
			}
		}
		return Collections.emptyList();
	}

	/** An XP gain: into this tick's drop, or a new one. */
	private void drop(Skill skill, int xp)
	{
		int tick = client.getTickCount();
		synchronized (drops)
		{
			Drop last = drops.isEmpty() ? null : drops.get(drops.size() - 1);
			if (last == null || last.tick != tick)
			{
				last = new Drop(tick);
				drops.add(last);
			}
			last.skills.add(skill);
			last.amount += xp;
			last.color = dropColor(last.skills);
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		final int fakeTickDelay = config.fakeXpDropDelay();

		if (fakeTickDelay == 0 || lastSkill == null)
		{
			return;
		}

		// If an xp drop was created this tick, reset the counter
		if (hasDropped)
		{
			hasDropped = false;
			tickCounter = 0;
			return;
		}

		if (++tickCounter % fakeTickDelay != 0)
		{
			return;
		}

		drop(lastSkill, previousExpGained);
	}

	@Subscribe
	public void onStatChanged(StatChanged statChanged)
	{
		final Skill skill = statChanged.getSkill();
		final int xp = statChanged.getXp();

		Integer previous = previousSkillExpTable.put(skill, xp);
		if (previous != null && xp > previous)
		{
			lastSkill = skill;
			previousExpGained = xp - previous;
			hasDropped = true;
			drop(skill, previousExpGained);
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			// the stats sent at the next login aren't gains
			previousSkillExpTable.clear();
			lastSkill = null;
		}
	}
}
