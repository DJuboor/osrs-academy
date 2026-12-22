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

import java.awt.Color;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import rt4.AcademyRuneLiteClient;

/**
 * The four roles, in this world's order (the server's BarbAssault.Role), each with its overlay's components
 * (interfaces 485-488) and what it can hear: the server's Channel labels, with the item each stands for.
 */
@Getter(AccessLevel.PACKAGE)
@RequiredArgsConstructor
enum Role
{
	ATTACKER("Attacker", BaMinigamePlugin.RED, 485, new int[]{4, 5}, 7, 768,
		new String[]{"Controlled/Bronze/Wind", "Accurate/Iron/Water", "Aggressive/Steel/Earth", "Defensive/Mithril/Fire"},
		new int[]{BaIds.BRONZE_ARROW, BaIds.IRON_ARROW, BaIds.STEEL_ARROW, BaIds.MITHRIL_ARROW}),
	DEFENDER("Defender", BaMinigamePlugin.LIGHT_BLUE, 487, new int[]{3}, 5, 769,
		new String[]{"Tofu", "Worms", "Crackers"},
		new int[]{BaIds.TOFU, BaIds.WORMS, BaIds.CRACKERS}),
	COLLECTOR("Collector", Color.YELLOW, 486, new int[]{4}, 6, 770,
		new String[]{"Red eggs", "Green eggs", "Blue eggs"},
		new int[]{BaIds.RED_EGG, BaIds.GREEN_EGG, BaIds.BLUE_EGG}),
	HEALER("Healer", BaMinigamePlugin.DARK_GREEN, 488, new int[]{31}, 33, 771,
		new String[]{"Poison tofu", "Poison worms", "Poison meat"},
		new int[]{BaIds.POISON_TOFU, BaIds.POISON_WORMS, BaIds.POISON_MEAT});

	private final String name;
	private final Color color;
	/** The role's overlay in a wave, and in it the called text (the attacker's in two lines) and the text to call. */
	private final int overlay;
	private final int[] listen;
	private final int call;
	/** The role's horn in the overlay's icons. */
	private final int hornSprite;
	private final String[] calls;
	private final int[] items;

	/** What the partner has called, "" before they have. */
	String getListenText()
	{
		StringBuilder text = new StringBuilder();
		for (int child : listen)
		{
			String part = AcademyRuneLiteClient.componentText(overlay << 16 | child);
			if (part != null)
			{
				text.append(part);
			}
		}
		return text.toString();
	}

	/** The item the call stands for (the attacker's: its arrows), -1 for none. */
	int getListenItemId(String listenText)
	{
		for (int i = 0; i < calls.length; i++)
		{
			if (calls[i].equals(listenText))
			{
				return items[i];
			}
		}
		return -1;
	}

	int getCallComponent()
	{
		return overlay << 16 | call;
	}
}
