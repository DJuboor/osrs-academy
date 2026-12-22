/*
 * Copyright (c) 2018, Cameron <https://github.com/noremac201>
 * Copyright (c) 2020, BegOsrs <https://github.com/begosrs>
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
package net.runelite.client.plugins.baminigame;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import rt4.AcademyBarbHud;

/**
 * The role's own overlay in a wave: the wave's time, the tick once the role's Penance are dead, the counter and the time
 * to the next call. RuneLite's plugin writes these into the game's widgets; here AcademyBarbHud does, before the
 * interfaces are drawn (this overlay draws under them).
 */
class WaveInfoOverlay extends Overlay
{
	/** 530's round check box, empty and ticked: OSRS's OptionsRadioButtons. */
	private static final int UNCHECKED = 697, CHECKED = 699;

	private final BaMinigamePlugin plugin;
	private final BaMinigameConfig config;

	@Inject
	private WaveInfoOverlay(BaMinigamePlugin plugin, BaMinigameConfig config)
	{
		super(plugin);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		final Wave wave = plugin.getWave();
		final Role role = plugin.getRole();
		if (wave == null || role == null)
		{
			AcademyBarbHud.restore();
			return null;
		}

		final Instant now = Instant.now();
		String text = "Wave " + wave.getNumber();
		if (config.showWaveTimer())
		{
			final TimeUnits units = config.timeUnits();
			text += " / " + String.format(units.getFormatString(), plugin.getTimer().getWaveTime(now, units));
		}

		final List<AcademyBarbHud.Row> rows = new ArrayList<>(2);
		if (role == Role.COLLECTOR && config.showEggCountOverlay())
		{
			rows.add(AcademyBarbHud.Row.item(BaIds.YELLOW_EGG,
				counter(wave, plugin.getEggs(), plugin.getRound().getCollectedEggsCount(0))));
		}
		else if (role == Role.HEALER && config.showHpCountOverlay())
		{
			rows.add(AcademyBarbHud.Row.item(BaIds.FULL_VIAL, counter(wave, plugin.getHpHealed(), plugin.getRound().getHpHealed(0))));
		}
		if (config.showCallChangeTimer())
		{
			rows.add(AcademyBarbHud.Row.sprite(role.getHornSprite(), String.format("00:%02d", plugin.getTimer().getTimeUntilCallChange(now))));
		}

		AcademyBarbHud.show(role.getOverlay(), text,
			config.showWaveCompleted() ? plugin.isRoleComplete() ? CHECKED : UNCHECKED : -1,
			config.hideTeammateRole(), !plugin.isDisplayingHealerTeammatesHealth(), rows);
		return null;
	}

	/** The wave's count and the round's; on the queen's wave, which counts for nothing, the round's. */
	static String counter(Wave wave, int inWave, int before)
	{
		return wave.getNumber() == Round.ENDING_WAVE ? String.valueOf(before) : inWave + " / " + (before + inWave);
	}
}
