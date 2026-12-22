/*
 * Copyright (c) 2022, rugg0064
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.bacallhighlight;

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.ClientTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;
import rt4.AcademyRuneLiteClient;

/**
 * academy: rugg0064's BA Call Highlight (the plugin hub's) on this world's Barbarian Assault: the horn's right call in
 * colour, by what the role's own overlay (485-488) says to call. The calls and the horns' options are 530's: the
 * collector's horn numbers its styles, Tell-style1 to Tell-style4, in the order the attacker's calls have them.
 */
@PluginDescriptor(
	name = "BA Call Highlight",
	description = "Highlights the correct call option in barbarian assault",
	tags = {"overlay", "b.a.", "barbarian assault", "minigame", "attacker", "defender", "collector", "healer"}
)
public class BaCallHighlightPlugin extends Plugin
{
	/** The text to call in the attacker's, collector's, defender's and healer's overlays. */
	private static final int[] CALLS = {485 << 16 | 7, 486 << 16 | 6, 487 << 16 | 5, 488 << 16 | 33};

	private static final Map<String, String> CALL_TO_MENU_ENTRY = ImmutableMap.<String, String>builder()
		.put("Red eggs", "Tell-red")
		.put("Green eggs", "Tell-green")
		.put("Blue eggs", "Tell-blue")
		.put("Controlled/Bronze/Wind", "Tell-style1")
		.put("Accurate/Iron/Water", "Tell-style2")
		.put("Aggressive/Steel/Earth", "Tell-style3")
		.put("Defensive/Mithril/Fire", "Tell-style4")
		.put("Tofu", "Tell-tofu")
		.put("Crackers", "Tell-crackers")
		.put("Worms", "Tell-worms")
		.put("Poison tofu", "Tell-tofu")
		.put("Poison worms", "Tell-worms")
		.put("Poison meat", "Tell-meat")
		.build();

	@Inject
	private Client client;

	@Inject
	private BaCallHighlightConfig config; // academy: RuneLite @Provides it; found by its field

	@Subscribe
	public void onClientTick(ClientTick clientTick)
	{
		final String call = getCall();
		if (call == null)
		{
			return;
		}

		for (MenuEntry entry : client.getMenuEntries())
		{
			final String option = Text.removeTags(entry.getOption());
			if (isCall(option, call))
			{
				entry.setOption(ColorUtil.prependColorTag(option, config.highlightCallColor()));
			}
		}
	}

	/** What the overlay on screen says to call, null out of a wave. */
	private String getCall()
	{
		for (int component : CALLS)
		{
			if (client.getComponentBounds(component) != null)
			{
				return AcademyRuneLiteClient.componentText(component);
			}
		}
		return null;
	}

	/** Whether a menu option is the horn's for a call. */
	static boolean isCall(String option, String call)
	{
		return option.equalsIgnoreCase(CALL_TO_MENU_ENTRY.get(call));
	}
}
