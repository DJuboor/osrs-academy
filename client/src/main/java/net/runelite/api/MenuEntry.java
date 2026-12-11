package net.runelite.api;

import java.util.function.Consumer;

/**
 * academy: one row of the right-click menu, as RuneLite's MenuEntry: option, target, type, the two params and an
 * onClick a plugin's own entries run instead of an action.
 */
public interface MenuEntry
{
	String getOption();

	MenuEntry setOption(String option);

	String getTarget();

	MenuEntry setTarget(String target);

	int getIdentifier();

	MenuEntry setIdentifier(int identifier);

	MenuAction getType();

	MenuEntry setType(MenuAction type);

	int getParam0();

	MenuEntry setParam0(int param0);

	int getParam1();

	MenuEntry setParam1(int param1);

	/** A deprioritized row never takes the left click. */
	MenuEntry setDeprioritized(boolean deprioritized);

	/** The NPC of an NPC row (its options and Examine), else null. */
	NPC getNpc();

	/** A submenu under this row: choosing the row opens it. */
	Menu createSubMenu();

	MenuEntry onClick(Consumer<MenuEntry> callback);

	Consumer<MenuEntry> onClick();

	/** The player of a player row (its ops, an item or a spell on it), or null. */
	Player getPlayer();
}
