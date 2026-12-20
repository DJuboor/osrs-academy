package net.runelite.api;

/** academy: the RuneLite constants the ported plugins use, for 530's scene (104 tiles, as OSRS's). */
public final class Constants
{
	public static final int SCENE_SIZE = 104;
	public static final int CHUNK_SIZE = 8;
	public static final int REGION_SIZE = 64;
	public static final int MAX_Z = 4;
	public static final int TILE_FLAG_BRIDGE = 2;
	/** A game tick in ms: this world's (config.json tick_ms; prod 400, dev 100), not OSRS's 600. */
	public static final int GAME_TICK_LENGTH = rt4.GlobalJsonConfig.tickMs();

	private Constants()
	{
	}

	/** A client tick in ms: the 50 Hz logic loop, as OSRS's. */
	public static final int CLIENT_TICK_LENGTH = 20;

	/** An inventory item's picture, as RuneLite's (ItemManager.getImage draws them this size). */
	public static final int ITEM_SPRITE_WIDTH = 36;
	public static final int ITEM_SPRITE_HEIGHT = 32;
}
