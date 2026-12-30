/*
 * Copyright (c) 2018, Seth <http://github.com/sethtroll>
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
package net.runelite.client.plugins.barrows;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.text.DecimalFormat;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;

/**
 * academy: 530's barrows overlay (interface 24) has the kill count and the drain heads but no brothers; this panel
 * shows the brothers and the kill count (varp 453 from bit 17), and 530's kill count is hidden while it does
 * (rt4.AcademyBarrowsOverlay), as RuneLite hides OSRS's widget (530's sat under the Status Bars). OSRS's reward potential, a sum of the levels killed, is the server's to use
 * or not (its world.osrs_barrows_chest); without it the server's RewardChest rolls once per brother killed plus one, each roll a
 * brother's item at 1 in 450 - 58 per brother boosted by the world's drop dials (Drops.roll), so "Potential" here is the
 * chance of at least one barrows item. The world sends the dials in academy varp 3456 (BarrowsActivityPlugin).
 */
class BarrowsBrotherSlainOverlay extends OverlayPanel
{
	private static final DecimalFormat REWARD_POTENTIAL_FORMATTER = new DecimalFormat("##0.00%");

	/** the server's drop dials: the multiplier in hundredths in the low 16 bits, the cap (1 in N, 0 none) above. */
	static final int DROP_DIALS_VARP = 3456;

	/** the server's BarrowsActivityPlugin.POTENTIAL_VARP: OSRS's reward potential and one more, 0 where the chest doesn't use it. */
	static final int POTENTIAL_VARP = 3590;
	private static final double POTENTIAL_MAX = 1012;

	private final Client client;

	@Inject
	private BarrowsBrotherSlainOverlay(BarrowsPlugin plugin, Client client)
	{
		super(plugin);
		setPosition(OverlayPosition.TOP_LEFT);
		setPriority(PRIORITY_LOW);
		this.client = client;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		// Only render the brothers slain overlay if the vanilla interface is open (its kill count is hidden)
		if (!rt4.AcademyBarrowsOverlay.open())
		{
			return null;
		}

		final int varp = client.getVarpValue(BarrowsBrothers.VARP);
		for (BarrowsBrothers brother : BarrowsBrothers.values())
		{
			final boolean brotherSlain = brother.isKilled(varp);
			String slain = brotherSlain ? "✓" : "✗";
			panelComponent.getChildren().add(LineComponent.builder()
				.left(brother.getName())
				.right(slain)
				.rightFont(FontManager.getDefaultFont())
				.rightColor(brotherSlain ? Color.GREEN : Color.RED)
				.build());
		}

		final int brothers = BarrowsBrothers.killed(varp);
		panelComponent.getChildren().add(LineComponent.builder()
			.left("Kill Count")
			.right(Integer.toString(killCount(varp)))
			.build());
		// where the chest goes by OSRS's reward potential, RuneLite's own line for it, and the chance of an item under its name
		final int potential = client.getVarpValue(POTENTIAL_VARP);
		if (potential > 0)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Potential")
				.right(REWARD_POTENTIAL_FORMATTER.format(osrsPotential(potential)))
				.rightColor(osrsPotential(potential) >= 1 ? Color.GREEN : potential == 1 ? Color.WHITE : Color.YELLOW)
				.build());
		}
		panelComponent.getChildren().add(LineComponent.builder()
			.left(potential > 0 ? "Item chance" : "Potential")
			.right(REWARD_POTENTIAL_FORMATTER.format(rewardPotential(brothers, client.getVarpValue(DROP_DIALS_VARP))))
			.rightColor(brothers == BarrowsBrothers.values().length ? Color.GREEN : brothers == 0 ? Color.WHITE : Color.YELLOW)
			.build());

		return super.render(graphics);
	}

	/** The share of OSRS's full reward potential, 0 to 1, from {@link #POTENTIAL_VARP}'s value. */
	static double osrsPotential(int varp)
	{
		return Math.max(0, varp - 1) / POTENTIAL_MAX;
	}

	/** 530's kill count: varp 453 from bit 17 (the server's BarrowsActivityPlugin.sendConfiguration). */
	static int killCount(int varp)
	{
		return varp >>> 17;
	}

	/**
	 * The chance the chest gives at least one brother's item, as the server's RewardChest: brothers + 1 rolls, each
	 * 1 in (450 - 58 * brothers) while the killed brothers' items last (4 each, so they always do), boosted as
	 * Drops.chance: times the multiplier but never past 1 in cap, and never below the unboosted chance. Before the
	 * world sends the dials (0) the chance is unboosted.
	 */
	static double rewardPotential(int brothers, int dials)
	{
		if (brothers == 0)
		{
			return 0;
		}
		double p = 1.0 / (450 - 58 * brothers);
		double multiplier = (dials & 0xFFFF) / 100.0;
		int cap = dials >>> 16;
		if (multiplier > 1)
		{
			p = Math.max(p, Math.min(p * multiplier, cap > 0 ? 1.0 / cap : 1));
		}
		return 1 - Math.pow(1 - p, brothers + 1);
	}
}
