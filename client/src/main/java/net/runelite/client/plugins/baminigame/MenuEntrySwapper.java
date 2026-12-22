/*
 * Copyright (c) 2019, 7ate9 <https://github.com/se7enAte9>
 * Copyright (c) 2020, BegOsrs <https://github.com/BegOsrs>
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

import java.util.Arrays;
import java.util.Locale;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.client.util.Text;
import rt4.AcademyMenu;

/**
 * The left-click swaps, and Attack taken off the Penance for the roles that don't fight them. academy: only the left
 * click changes (AcademyMenu.promote, as this client's own swaps do); a swap the player has chosen in the menu comes after and wins.
 */
class MenuEntrySwapper
{
	private final Client client;
	private final BaMinigameConfig config;
	private final BaMinigamePlugin plugin;

	@Inject
	private MenuEntrySwapper(Client client, BaMinigameConfig config, BaMinigamePlugin plugin)
	{
		this.client = client;
		this.config = config;
		this.plugin = plugin;
	}

	void performSwaps()
	{
		MenuEntry[] entries = client.getMenuEntries();
		if (shouldHideAttack(plugin.getRole(), config))
		{
			final MenuEntry[] filtered = Arrays.stream(entries)
				.filter(e -> !isPenanceAttack(e.getOption(), Text.removeTags(e.getTarget()))).toArray(MenuEntry[]::new);
			if (filtered.length != entries.length)
			{
				client.setMenuEntries(filtered);
				entries = client.getMenuEntries();
			}
		}

		if (entries.length < 2)
		{
			return;
		}
		final MenuEntry top = entries[entries.length - 1];
		final String option = getSwap(Text.removeTags(top.getOption()), Text.removeTags(top.getTarget()), config);
		if (option == null)
		{
			return;
		}
		for (int i = entries.length - 2; i >= 0; i--)
		{
			if (Text.removeTags(entries[i].getOption()).equalsIgnoreCase(option) && entries[i].getTarget().equals(top.getTarget()))
			{
				AcademyMenu.promote(i);
				return;
			}
		}
	}

	/** The option to left-click in this one's place, or null to leave it. */
	static String getSwap(String option, String target, BaMinigameConfig config)
	{
		switch (option.toLowerCase(Locale.ROOT))
		{
			case "talk-to":
				return config.swapGetRewards() ? "Get-rewards" : null; // only Commander Connad has it
			case "look-in":
				return config.swapCollectionBag() && target.equalsIgnoreCase("Collection bag") ? "Empty" : null;
			case "drink-from":
				return config.swapHealerSpring() ? "Take-from" : null;
			case "use":
				if (config.swapDestroyEggs() && (target.equalsIgnoreCase("Red egg") || target.equalsIgnoreCase("Green egg") || target.equalsIgnoreCase("Blue egg")))
				{
					return "Destroy";
				}
				// fall through
			case "tell-style1": // the horn's first call is its left click here, not Use
				return config.swapCollectorHorn() && target.equalsIgnoreCase("Collector horn") ? "Tell-style4" : null;
			default:
				return null;
		}
	}

	static boolean shouldHideAttack(Role role, BaMinigameConfig config)
	{
		return role == Role.COLLECTOR && config.hideAttackOptionsCollector()
			|| role == Role.DEFENDER && config.hideAttackOptionsDefender()
			|| role == Role.HEALER && config.hideAttackOptionsHealer();
	}

	static boolean isPenanceAttack(String option, String target)
	{
		final String name = target.toLowerCase(Locale.ROOT);
		return option.equalsIgnoreCase("Attack") && (name.contains("penance") || name.contains("queen spawn"));
	}
}
