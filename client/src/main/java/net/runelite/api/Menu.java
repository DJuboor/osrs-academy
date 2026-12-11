package net.runelite.api;

/** A submenu (RuneLite's Menu): its rows, made like the menu's own. */
public interface Menu
{
	MenuEntry createMenuEntry(int idx);
}
