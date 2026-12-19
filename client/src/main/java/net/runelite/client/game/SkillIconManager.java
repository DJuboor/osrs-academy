/*
 * Copyright (c) 2018, Adam <Adam@sigterm.info>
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
package net.runelite.client.game;

import java.awt.image.BufferedImage;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Skill;
import net.runelite.client.util.ImageUtil;

@Singleton
@Slf4j
public class SkillIconManager
{
	// * 2 to account for the small version of each icon
	private final BufferedImage[] imgCache = new BufferedImage[Skill.values().length * 2];

	public BufferedImage getSkillImage(Skill skill, boolean small)
	{
		int skillIdx = skill.ordinal() + (small ? Skill.values().length : 0);

		if (imgCache[skillIdx] != null)
		{
			return imgCache[skillIdx];
		}

		String skillIconPath = (small ? "/skill_icons_small/" : "/skill_icons/")
			+ skill.getName().toLowerCase() + ".png";
		log.debug("Loading skill icon from {}", skillIconPath);
		BufferedImage skillImage = getClass().getResource(skillIconPath) != null
			? ImageUtil.loadImageResource(getClass(), skillIconPath)
			: gameIcon(skill, small);
		imgCache[skillIdx] = skillImage;

		return skillImage;
	}

	/**
	 * academy: a skill RuneLite has no icon for (530's Summoning, the world's Dungeoneering): the game's own, at
	 * the size of the set (25 or 16 high), or the overall icon if the game's was not loaded.
	 */
	private BufferedImage gameIcon(Skill skill, boolean small)
	{
		BufferedImage icon = skill == Skill.SUMMONING ? rt4.AcademyRuneLiteClient.summoningIcon
			: skill == Skill.DUNGEONEERING ? rt4.AcademyRuneLiteClient.dungeoneeringIcon : null;
		if (icon == null)
		{
			return ImageUtil.loadImageResource(getClass(), (small ? "/skill_icons_small/" : "/skill_icons/") + "overall.png");
		}
		int height = small ? 16 : 25;
		return ImageUtil.resizeImage(icon, icon.getWidth() * height / icon.getHeight(), height);
	}

	public BufferedImage getSkillImage(Skill skill)
	{
		return getSkillImage(skill, false);
	}

}
