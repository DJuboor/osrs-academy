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
package net.runelite.client.plugins.pestcontrol;

import lombok.Getter;
import static net.runelite.client.plugins.pestcontrol.Portal.BLUE;
import static net.runelite.client.plugins.pestcontrol.Portal.PURPLE;
import static net.runelite.client.plugins.pestcontrol.Portal.RED;
import static net.runelite.client.plugins.pestcontrol.Portal.YELLOW;

/**
 * academy: RuneLite's game state without its rotations. OSRS drops the shields in one of six orders, so RuneLite
 * marks the portals that can be next; this world shuffles all four freely (PestControlSession.startGame), so every
 * shielded portal can be next and "NEXT" would tell nothing. Dropped shields and dead portals are kept as RuneLite's.
 */
class Game
{
	@Getter
	private final PortalContext purple = new PortalContext(PURPLE);
	@Getter
	private final PortalContext blue = new PortalContext(BLUE);
	@Getter
	private final PortalContext yellow = new PortalContext(YELLOW);
	@Getter
	private final PortalContext red = new PortalContext(RED);

	void fall(String color)
	{
		switch (color.toLowerCase())
		{
			case "purple":
				fall(purple);
				break;
			case "red":
				fall(red);
				break;
			case "yellow":
				fall(yellow);
				break;
			case "blue":
				fall(blue);
				break;
		}
	}

	private void fall(PortalContext portal)
	{
		portal.setShielded(false);
	}

	void die(PortalContext portal)
	{
		portal.setDead(true);
	}
}
