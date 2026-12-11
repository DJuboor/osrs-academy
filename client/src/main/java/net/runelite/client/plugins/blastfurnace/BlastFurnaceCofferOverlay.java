/*
 * Copyright (c) 2018, Seth <Sethtroll3@gmail.com>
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
package net.runelite.client.plugins.blastfurnace;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;

/**
 * academy: RuneLite's coffer panel holds the furnace's state here, as this world has no coffer: the stove, the
 * temperature last read on the gauge (green while bars are made, 51 to 66), the coal still needed for the ore in the
 * furnace, the dispenser and the broken parts.
 */
class BlastFurnaceCofferOverlay extends OverlayPanel
{
	private final Client client;
	private final BlastFurnacePlugin plugin;
	private final BlastFurnaceConfig config;

	@Inject
	private BlastFurnaceCofferOverlay(Client client, BlastFurnacePlugin plugin, BlastFurnaceConfig config)
	{
		super(plugin);
		setPosition(OverlayPosition.TOP_LEFT);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (plugin.getConveyorBelt() == null || !config.showFurnaceState())
		{
			return null;
		}

		if (plugin.getStove() != null)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Stove:")
				.right(plugin.getStove())
				.rightColor("Cold".equals(plugin.getStove()) ? Color.CYAN : "Warm".equals(plugin.getStove()) ? Color.ORANGE : Color.RED)
				.build());
		}

		int temperature = plugin.getTemperature();
		if (temperature >= 0)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Temperature:")
				.right(Integer.toString(temperature))
				.rightColor(temperature >= 51 && temperature <= 66 ? Color.GREEN : Color.RED)
				.build());
		}

		int coal = client.getVarbitValue(BlastFurnacePlugin.COAL_NEEDED);
		panelComponent.getChildren().add(LineComponent.builder()
			.left("Coal needed:")
			.right(Integer.toString(coal))
			.rightColor(coal > 0 ? Color.ORANGE : Color.WHITE)
			.build());

		panelComponent.getChildren().add(LineComponent.builder()
			.left("Dispenser:")
			.right(BlastFurnacePlugin.dispenser(client.getVarbitValue(BlastFurnacePlugin.DISPENSER_STATE)))
			.build());

		for (String part : plugin.getBroken())
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left(part + " broken!")
				.leftColor(Color.RED)
				.build());
		}

		return super.render(graphics);
	}
}
