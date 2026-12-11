package net.runelite.client.game;

import javax.inject.Singleton;
import net.runelite.api.NPC;

/** academy: RuneLite's NpcUtil.isDying for 530: an NPC whose health bar has run out (its OSRS exceptions aside). */
@Singleton
public class NpcUtil
{
	public boolean isDying(final NPC npc)
	{
		return npc.getHealthRatio() == 0;
	}
}
