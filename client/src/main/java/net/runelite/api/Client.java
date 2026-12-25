package net.runelite.api;

import java.util.EnumSet;

/**
 * academy: RuneLite's Client for 530: the part of its API the ported plugins call, implemented over the client's
 * own state by net.runelite.client.rs.ClientAdapter. Methods arrive with the plugins that need them.
 */
public interface Client
{
	GameState getGameState();

	Player getLocalPlayer();

	int getSkillExperience(Skill skill);

	long getOverallExperience();

	int getRealSkillLevel(Skill skill);

	int getBoostedSkillLevel(Skill skill);

	int getVarpValue(int varpId);

	EnumSet<WorldType> getWorldType();

	/** A hash of the logged in account (its name, as 530 has no account ids), -1 logged out. */
	long getAccountHash();

	boolean isKeyPressed(int keycode);

	/** A menu entry of the plugin's own, added at the menu's top (index -1) or under it (more negative). */
	MenuEntry createMenuEntry(int idx);

	MenuEntry[] getMenuEntries();

	ObjectComposition getObjectDefinition(int id);

	/** academy: the locs on a scene tile of this plane (RuneLite reads them from Scene.getTiles()). */
	java.util.List<TileObject> getTileObjects(int sceneX, int sceneY);

	/** academy: every loc on this plane, as RuneLite's object spawn events would have given them. */
	java.util.List<TileObject> getTileObjects();

	/** Whether the scene is an instance (530's dynamic map region). */
	boolean isInInstancedRegion();

	/** Copies of a reference tile in the current scene. A template chunk may be repeated or rotated. */
	default java.util.List<net.runelite.api.coords.WorldPoint> sceneCopies(net.runelite.api.coords.WorldPoint tile)
	{
		return isInInstancedRegion() ? java.util.List.of() : java.util.List.of(tile);
	}

	/** The map tile a scene tile is a copy of, the other way round from sceneCopies; outside an instance, the tile itself. */
	default net.runelite.api.coords.WorldPoint sceneSource(net.runelite.api.coords.WorldPoint tile)
	{
		return tile;
	}

	/** WildernessZone.show opens the level overlay, except in safe halls inside the same map region. */
	default boolean isInWilderness()
	{
		return getComponentBounds(381 << 16 | 1) != null;
	}

	/** Game ticks since the client started. */
	int getTickCount();

	/** The NPCs in the scene now. */
	java.util.List<NPC> getNpcs();

	/** academy: the players in the scene now, the local player among them (RuneLite's getPlayers). */
	java.util.List<Player> getPlayers();

	/** academy: the local player's follower (familiar or pet), or null (RuneLite's getFollower). */
	NPC getFollower();

	/** The menu as these rows of getMenuEntries (some dropped or repeated). */
	void setMenuEntries(MenuEntry[] entries);

	Point getMouseCanvasPosition();

	int getPlane();

	int getBaseX();

	int getBaseY();

	/** The ids of the 64x64 regions the loaded scene covers. */
	int[] getMapRegions();

	/** The ground's height at a local point (interpolated between corners, on a bridge its deck), as the scene draws it. */
	int getTileHeight(int plane, int localX, int localY);

	int getCanvasWidth();

	int getCanvasHeight();

	int getCameraYaw();

	/** The minimap's turn (the camera's target yaw), in RuneLite's units (2048 a turn). */
	int getCameraYawTarget();

	/** Run energy, 0 to 10000 as RuneLite's (530 has whole percents). */
	int getEnergy();

	/**
	 * academy: where an interface component (group &lt;&lt; 16 | child) is on the canvas, as RuneLite's
	 * getWidget(id).getBounds(); null when it or a parent is hidden or its interface is not open.
	 */
	java.awt.Rectangle getComponentBounds(int componentId);

	/** academy: scrolls a layer with its scrollbar (RuneLite's ScriptID.UPDATE_SCROLLBAR, script 72 here as there): one child to the middle, or the middle of two. */
	void scrollTo(int scrollbarId, int layerId, int... childIds);

	/** academy: where an inventory component's slot is on the canvas, empty or not; null if it isn't shown. */
	java.awt.Rectangle getSlotBounds(int componentId, int slot);
	/** An item container by its id (93 the inventory, 94 worn), null before the world sent it. */
	ItemContainer getItemContainer(int id);

	/**
	 * academy: the item in a component's slot (a menu row's param1 and param0), RuneLite's menu entry widget's item;
	 * null if the slot is empty or isn't an item's.
	 */
	net.runelite.api.widgets.WidgetItem getWidgetItem(int componentId, int index);

	/**
	 * academy: the items an interface drew this frame, with their places (RuneLite's WidgetItemOverlay's; software
	 * mode). Its slots are drawn again next frame, so what an overlay draws over them doesn't pile up.
	 */
	java.util.List<net.runelite.api.widgets.WidgetItem> getWidgetItems(int interfaceId);
	/** The client's frame count (50 a second), as RuneLite's game cycle. */
	int getGameCycle();

	/** Whether the right-click menu is open. */
	boolean isMenuOpen();

	int getMenuX();

	int getMenuY();

	int getMenuWidth();

	int getMenuHeight();

	/** Where the local player is walking to (the minimap flag), or null. */
	net.runelite.api.coords.LocalPoint getLocalDestinationLocation();
	/** Client ticks (20 ms) since the last key press. */
	int getKeyboardIdleTicks();

	/** Client ticks since the mouse last moved or clicked. */
	int getMouseIdleTicks();

	/** When the mouse was last pressed, in System.currentTimeMillis terms. */
	long getMouseLastPressedMillis();

	/** Client ticks of mouse and keyboard idleness after which the client logs out (530's: 15000, 5 minutes). */
	int getIdleTimeout();

	/** academy: the special attack orb's circle (the client's own orb; 530 has none), or null when it isn't shown. */
	java.awt.Rectangle getSpecialOrbBounds();

	/** academy: the projectiles in flight or about to start (RuneLite's getProjectiles, from SceneGraph.projectiles). */
	java.util.List<Projectile> getProjectiles();

	/** academy: the model an interface component shows (RuneLite's Widget.getModelId), -1 if it isn't loaded. */
	int getComponentModelId(int componentId);

	/** academy: a varbit's value, from the varps the world sent (RuneLite's getVarbitValue). */
	int getVarbitValue(int varbitId);

	/** academy: the scene tile under the mouse (RuneLite's getSelectedSceneTile's local location), or null off the ground. */
	net.runelite.api.coords.LocalPoint getSelectedSceneTileLocation();

	/** academy: the game view on the canvas (RuneLite's viewport offset and size), as the scene was last drawn. */
	java.awt.Rectangle getViewportBounds();

	/** academy: the world logged in to (RuneLite's getWorld). */
	int getWorld();

	/**
	 * academy: RuneLite's setHintArrow: the game's own hint arrow (530's location marker, over the tile and on the
	 * minimap) in a marker slot the world leaves free; a marker the world puts in that slot wins.
	 */
	void setHintArrow(net.runelite.api.coords.WorldPoint point);

	/** RuneLite's: the hint arrow over an NPC, following it. */
	void setHintArrow(NPC npc);

	/** The NPC the arrow setHintArrow put up is over, or null. */
	NPC getHintArrowNpc();

	/** academy: takes away the hint arrow setHintArrow put up (never the world's). */
	void clearHintArrow();
}
