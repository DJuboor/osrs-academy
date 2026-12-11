package net.runelite.api;

/** academy: an NPC's definition (530's NpcType), as much of RuneLite's as the ported plugins read. */
public interface NPCComposition
{
	int getId();

	String getName();

	int getCombatLevel();

	/** Tiles across. */
	int getSize();

	default boolean isInteractible()
	{
		return true;
	}

	default boolean isFollower()
	{
		return false;
	}

	default boolean isMinimapVisible()
	{
		return true;
	}

	/** Its right-click options (null where it has none at that place). */
	String[] getActions();
}
