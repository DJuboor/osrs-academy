package rt4;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemLayer;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: RuneLite's Client over this client's own state, for the RuneLite plugins (net.runelite). Reads happen on the
 * game thread (events) or the drawing of a frame (overlays); the panels read what the events left them.
 */
public final class AcademyRuneLiteClient implements Client, Perspective.Projector {
	/** A plugin's own menu entry: added at the top of the menu, run by its onClick (MiniMenu action ACTION). */
	public static final short ACTION = 1503;

	private final List<Entry> pending = new ArrayList<>();
	private final List<Consumer<MenuEntry>> callbacks = new ArrayList<>();
	private final List<Entry> callbackEntries = new ArrayList<>(); // the plugin's own entry for each, as made

	// the camera as the scene was drawn this frame (it is restored after), for Perspective
	private int camX, camY, camZ, pitch, yaw, viewLeft, viewTop, halfWidth, halfHeight, zoomH, zoomV;
	private boolean projected, gl;
	// the minimap as it was drawn
	private int mapX = -1, mapY, mapWidth, mapHeight;

	@Override
	public GameState getGameState() {
		switch (client.gameState) {
			case 0:
				return GameState.STARTING;
			case 10:
				return GameState.LOGIN_SCREEN;
			case 20:
				return GameState.LOGGING_IN;
			case 25:
				return GameState.LOADING;
			case 30:
				return GameState.LOGGED_IN;
			case 40:
				return GameState.CONNECTION_LOST;
			default:
				return GameState.UNKNOWN;
		}
	}

	@Override
	public Player getLocalPlayer() {
		final rt4.Player self = PlayerList.self;
		if (self == null || client.gameState != 30) {
			return null;
		}
		return player(PlayerList.SELF);
	}

	@Override
	public int getSkillExperience(Skill skill) {
		return PlayerSkillXpTable.experience[skill.ordinal()];
	}

	@Override
	public long getOverallExperience() {
		long total = 0;
		for (Skill skill : Skill.values()) {
			total += getSkillExperience(skill);
		}
		return total;
	}

	@Override
	public int getRealSkillLevel(Skill skill) {
		return PlayerSkillXpTable.baseLevels[skill.ordinal()];
	}

	@Override
	public int getBoostedSkillLevel(Skill skill) {
		return PlayerSkillXpTable.boostedLevels[skill.ordinal()];
	}

	@Override
	public int getVarpValue(int varpId) {
		return varpId >= 0 && varpId < VarpDomain.activeVarps.length ? VarpDomain.activeVarps[varpId] : 0;
	}

	/** A varp as the world last sent it (RuneLite's getServerVarpValue): getVarpValue follows it a client cycle later, after VarbitChanged. */
	public static int serverVarp(int varpId) {
		return varpId >= 0 && varpId < VarpDomain.varp.length ? VarpDomain.varp[varpId] : 0;
	}

	@Override
	public EnumSet<WorldType> getWorldType() {
		return EnumSet.noneOf(WorldType.class);
	}

	@Override
	public long getAccountHash() {
		String name = rt4.Player.usernameInput == null ? "" : rt4.Player.usernameInput.toString().toLowerCase();
		return name.isEmpty() || client.gameState != 30 ? -1 : name.hashCode() & 0xFFFFFFFFL;
	}

	@Override
	public boolean isKeyPressed(int keycode) {
		if (keycode == 81 && AcademyPhone.holding) {
			return true; // academy: a phone has no Shift: a finger held down is the plugins' Shift (Mark tile, Tag, ... on its menu)
		}
		return keycode >= 0 && keycode < Keyboard.pressedKeys.length && Keyboard.pressedKeys[keycode];
	}

	@Override
	public MenuEntry createMenuEntry(int idx) {
		Entry e = new Entry(-1);
		e.at = idx;
		pending.add(e);
		return e;
	}

	@Override
	public MenuEntry[] getMenuEntries() {
		MenuEntry[] out = new MenuEntry[MiniMenu.size];
		for (int i = 0; i < MiniMenu.size; i++) {
			out[i] = new Entry(i);
		}
		return out;
	}

	@Override
	public void setMenuEntries(MenuEntry[] entries) {
		JagString[] ops = new JagString[entries.length], bases = new JagString[entries.length];
		short[] actions = new short[entries.length];
		int[] cursors = new int[entries.length], args1 = new int[entries.length], args2 = new int[entries.length];
		long[] keys = new long[entries.length];
		for (int i = 0; i < entries.length; i++) {
			int from = ((Entry) entries[i]).index;
			ops[i] = MiniMenu.ops[from];
			bases[i] = MiniMenu.opBases[from];
			actions[i] = MiniMenu.actions[from];
			cursors[i] = MiniMenu.cursors[from];
			args1[i] = MiniMenu.intArgs1[from];
			args2[i] = MiniMenu.intArgs2[from];
			keys[i] = MiniMenu.keys[from];
		}
		for (int i = 0; i < entries.length; i++) {
			MiniMenu.ops[i] = ops[i];
			MiniMenu.opBases[i] = bases[i];
			MiniMenu.actions[i] = actions[i];
			MiniMenu.cursors[i] = cursors[i];
			MiniMenu.intArgs1[i] = args1[i];
			MiniMenu.intArgs2[i] = args2[i];
			MiniMenu.keys[i] = keys[i];
		}
		MiniMenu.size = entries.length;
	}

	@Override
	public Point getMouseCanvasPosition() {
		return new Point(Mouse.currentMouseX, Mouse.currentMouseY);
	}

	/** An item's definition over its ObjType (on the game thread, as the cache's types are). */
	public static ItemComposition itemComposition(int id) {
		final ObjType type = ObjTypeList.get(id);
		return new ItemComposition() {
			@Override
			public String getName() {
				return type.name == null ? "null" : type.name.toString();
			}

			@Override
			public int getId() {
				return id;
			}

			@Override
			public int getNote() {
				return type.certtemplate;
			}

			@Override
			public int getLinkedNoteId() {
				return type.certlink;
			}

			@Override
			public int getPrice() {
				return type.cost;
			}

			@Override
			public int getHaPrice() {
				return (int) (type.cost * 0.6f);
			}

			@Override
			public boolean isGeTradeable() {
				return type.stockMarket;
			}

			@Override
			public boolean isStackable() {
				return type.stackable == 1;
			}
		};
	}

	// the ground items as last seen: "x,y,plane" -> item id -> quantity, in world tiles
	private final java.util.Map<WorldPoint, java.util.Map<Integer, Integer>> groundItems = new java.util.HashMap<>();

	/**
	 * RuneLite's ItemSpawned, ItemQuantityChanged and ItemDespawned from the scene's stacks: what differs from the last
	 * look (a tile's stacks of one item count as one; a tile that left the scene has despawned).
	 */
	void diffGroundItems(net.runelite.client.eventbus.EventBus bus) {
		java.util.Map<WorldPoint, java.util.Map<Integer, Integer>> now = new java.util.HashMap<>();
		if (SceneGraph.objStacks != null && client.gameState == 30) {
			for (int level = 0; level < SceneGraph.objStacks.length; level++) {
				for (int x = 0; x < 104; x++) {
					for (int y = 0; y < 104; y++) {
						LinkedList stacks = SceneGraph.objStacks[level][x][y];
						if (stacks == null) {
							continue;
						}
						java.util.Map<Integer, Integer> tile = new java.util.HashMap<>();
						for (ObjStackNode node = (ObjStackNode) stacks.head(); node != null; node = (ObjStackNode) stacks.next()) {
							tile.merge(node.value.type, node.value.amount, Integer::sum);
						}
						if (!tile.isEmpty()) {
							now.put(new WorldPoint(x + Camera.originX, y + Camera.originY, level), tile);
						}
					}
				}
			}
		}
		for (java.util.Map.Entry<WorldPoint, java.util.Map<Integer, Integer>> tile : now.entrySet()) {
			java.util.Map<Integer, Integer> before = groundItems.getOrDefault(tile.getKey(), java.util.Collections.emptyMap());
			for (java.util.Map.Entry<Integer, Integer> item : tile.getValue().entrySet()) {
				Integer old = before.get(item.getKey());
				if (old == null) {
					bus.post(new net.runelite.api.events.ItemSpawned(tile(tile.getKey()), tileItem(item.getKey(), item.getValue())));
				} else if (!old.equals(item.getValue())) {
					bus.post(new net.runelite.api.events.ItemQuantityChanged(tileItem(item.getKey(), item.getValue()), tile(tile.getKey()), old, item.getValue()));
				}
			}
		}
		for (java.util.Map.Entry<WorldPoint, java.util.Map<Integer, Integer>> tile : groundItems.entrySet()) {
			java.util.Map<Integer, Integer> after = now.getOrDefault(tile.getKey(), java.util.Collections.emptyMap());
			for (java.util.Map.Entry<Integer, Integer> item : tile.getValue().entrySet()) {
				if (!after.containsKey(item.getKey())) {
					bus.post(new net.runelite.api.events.ItemDespawned(tile(tile.getKey()), tileItem(item.getKey(), item.getValue())));
				}
			}
		}
		groundItems.clear();
		groundItems.putAll(now);
	}

	private static TileItem tileItem(int id, int quantity) {
		return new TileItem() {
			@Override
			public int getId() {
				return id;
			}

			@Override
			public int getQuantity() {
				return quantity;
			}
		};
	}

	private static Tile tile(WorldPoint point) {
		ItemLayer layer = new ItemLayer() {
			@Override
			public WorldPoint getWorldLocation() {
				return point;
			}

			@Override
			public int getHeight() {
				int x = point.getX() - Camera.originX, y = point.getY() - Camera.originY;
				if (x < 0 || y < 0 || x >= 104 || y >= 104 || SceneGraph.tiles == null) {
					return 0;
				}
				rt4.Tile tile = SceneGraph.tiles[point.getPlane()][x][y];
				return tile == null || tile.objStack == null ? 0 : tile.objStack.heightOffset;
			}
		};
		return new Tile() {
			@Override
			public WorldPoint getWorldLocation() {
				return point;
			}

			@Override
			public ItemLayer getItemLayer() {
				return layer;
			}
		};
	}

	@Override
	public int getPlane() {
		return rt4.Player.plane;
	}

	@Override
	public int getBaseX() {
		return Camera.originX;
	}

	@Override
	public int getBaseY() {
		return Camera.originY;
	}

	@Override
	public List<WorldPoint> sceneCopies(WorldPoint tile) {
		if (!isInInstancedRegion()) return List.of(tile);
		return sceneCopies(tile, Protocol.buildAreaChunks, getBaseX(), getBaseY());
	}

	static List<WorldPoint> sceneCopies(WorldPoint tile, int[][][] chunks, int baseX, int baseY) {
		List<WorldPoint> copies = new java.util.ArrayList<>();
		int x = tile.getX(), y = tile.getY();
		for (int z = 0; z < chunks.length; z++) {
			for (int cx = 0; cx < chunks[z].length; cx++) {
				for (int cy = 0; cy < chunks[z][cx].length; cy++) {
					int chunk = chunks[z][cx][cy];
					if (chunk == -1 || (chunk >> 24 & 3) != tile.getPlane()
							|| (chunk >> 14 & 1023) != (x >> 3) || (chunk >> 3 & 2047) != (y >> 3)) continue;
					// Nothing built there yet (an unopened Dungeoneering room): the world sends the place as a copy of itself
					if (z == tile.getPlane() && (baseX >> 3) + cx == x >> 3 && (baseY >> 3) + cy == y >> 3) continue;
					int rotation = chunk >> 1 & 3;
					int tx = SceneGraph.rotateX(rotation, y & 7, x & 7);
					int ty = SceneGraph.rotateY(rotation, x & 7, y & 7);
					copies.add(new WorldPoint(baseX + cx * 8 + tx, baseY + cy * 8 + ty, z));
				}
			}
		}
		return copies;
	}

	@Override
	public WorldPoint sceneSource(WorldPoint tile) {
		if (!isInInstancedRegion()) return tile;
		return sceneSource(tile, Protocol.buildAreaChunks, getBaseX(), getBaseY());
	}

	static WorldPoint sceneSource(WorldPoint tile, int[][][] chunks, int baseX, int baseY) {
		int sx = tile.getX() - baseX, sy = tile.getY() - baseY;
		if (sx < 0 || sy < 0 || sx >> 3 >= chunks[tile.getPlane()].length || sy >> 3 >= chunks[tile.getPlane()][sx >> 3].length) return tile;
		int chunk = chunks[tile.getPlane()][sx >> 3][sy >> 3];
		if (chunk == -1) return tile;
		int back = 4 - (chunk >> 1 & 3); // the rest of the full turn
		return new WorldPoint(
			(chunk >> 14 & 1023) << 3 | SceneGraph.rotateX(back, sy & 7, sx & 7),
			(chunk >> 3 & 2047) << 3 | SceneGraph.rotateY(back, sx & 7, sy & 7),
			chunk >> 24 & 3);
	}

	@Override
	public int[] getMapRegions() {
		return LoginManager.regionBitPacked;
	}

	@Override
	public int getTileHeight(int plane, int localX, int localY) {
		return SceneGraph.getTileHeight(plane, localX, localY);
	}

	@Override
	public int getCanvasWidth() {
		return GameShell.canvasWidth;
	}

	@Override
	public int getCanvasHeight() {
		return GameShell.canvasHeight;
	}

	@Override
	public int getCameraYaw() {
		return Camera.cameraYaw;
	}

	@Override
	public int getCameraYawTarget() {
		return (int) Camera.yawTarget & 0x7FF;
	}

	/** The game's Summoning icon (sprite 222): RuneLite has no icon for 530's 24th skill. Decoded on the game thread. */
	public static volatile java.awt.image.BufferedImage summoningIcon;
	public static volatile java.awt.image.BufferedImage dungeoneeringIcon;

	/** A cache sprite as an image (its black see-through), decoded as SpriteLoader does for software sprites. */
	static java.awt.image.BufferedImage spriteImage(int id) {
		if (client.js5Archive8 == null || !client.js5Archive8.isFileReady(id)) {
			return null;
		}
		SoftwareSprite s = SpriteLoader.loadSoftwareSprite(0, client.js5Archive8, id);
		return s == null ? null : image(s);
	}

	/** A prayer's icon as it stands over a head (530's headicons_prayer: 0 melee, 1 missiles, 2 magic) as a new image, or null; on the game thread. */
	public static java.awt.image.BufferedImage overhead(int prayer) {
		if (client.js5Archive8 == null || !client.js5Archive8.isFileReady(Sprites.headiconsPrayerId)) {
			return null;
		}
		SoftwareSprite[] all = SpriteLoader.loadSoftwareSprites(Sprites.headiconsPrayerId, client.js5Archive8);
		return all == null || prayer < 0 || prayer >= all.length || all[prayer] == null ? null : image(all[prayer]);
	}

	/** A hitsplat's sprite (530's hitmarks: 2 is poison's green) as a new image, or null; on the game thread. */
	public static java.awt.image.BufferedImage hitmark(int type) {
		if (client.js5Archive8 == null || !client.js5Archive8.isFileReady(Sprites.hitmarksId)) {
			return null;
		}
		SoftwareSprite[] all = SpriteLoader.loadSoftwareSprites(Sprites.hitmarksId, client.js5Archive8);
		return all == null || type < 0 || type >= all.length || all[type] == null ? null : image(all[type]);
	}

	/** The minimap's hint arrow, pointing down (530's hint_mapmarkers), as a new image, or null; on the game thread. */
	public static java.awt.image.BufferedImage hintMarker() {
		if (client.js5Archive8 == null || !client.js5Archive8.isFileReady(Sprites.hintMapMarkId)) {
			return null;
		}
		SoftwareSprite[] all = SpriteLoader.loadSoftwareSprites(Sprites.hintMapMarkId, client.js5Archive8);
		return all == null || all.length == 0 || all[0] == null ? null : image(all[0]);
	}

	private static java.awt.image.BufferedImage image(SoftwareSprite s) {
		// SoftwareSprite's innerWidth/innerHeight are the whole sprite, width/height its pixels' block at the offsets
		java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(s.innerWidth, s.innerHeight, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < s.height; y++) {
			for (int x = 0; x < s.width; x++) {
				int rgb = s.pixels[y * s.width + x] & 0xFFFFFF;
				image.setRGB(x + s.xOffset, y + s.yOffset, rgb == 0 ? 0 : 0xFF000000 | rgb);
			}
		}
		return image;
	}

	/** A cache sprite as an image; on the game thread (the decoder's state is shared). */
	public static java.awt.image.BufferedImage sprite(int id) {
		return spriteImage(id);
	}

	/**
	 * Whether items can be drawn: the main load is done (items, textures and the colour palette are read at load states
	 * 70-90, but RuneLite's plugins start at 10, so a panel built at start asked before; the draw then failed or came out
	 * blank, and the picture stayed empty).
	 */
	static boolean itemsReady() {
		return client.mainLoadState >= 160;
	}

	/** An item's inventory picture into an image, as the bank draws it; false while its model loads. On the game thread; software sprites only. */
	public static boolean drawItem(java.awt.image.BufferedImage image, int id, int quantity, boolean stackable) {
		if (!itemsReady()) {
			return false; // plugins start while the cache still loads (a panel built then asks at once): wait for the title screen
		}
		// Overlay and sidebar images need pixels even when the inventory itself uses GL textures.
		Sprite sprite = GlRenderer.enabled
			? Inv.renderObjectSprite(3153952, true, id, stackable, 1, quantity, false)
			: Inv.getObjectSprite(1, id, stackable, quantity, 3153952);
		if (sprite == null) {
			return false; // its model isn't loaded yet (a panel built at the title screen)
		}
		if (!(sprite instanceof SoftwareSprite)) {
			return true;
		}
		SoftwareSprite s = (SoftwareSprite) sprite;
		for (int y = 0; y < Math.min(s.height, image.getHeight()); y++) {
			for (int x = 0; x < Math.min(s.width, image.getWidth()); x++) {
				int rgb = s.pixels[y * s.width + x] & 0xFFFFFF;
				image.setRGB(x, y, rgb == 0 ? 0 : 0xFF000000 | rgb);
			}
		}
		return true;
	}

	// the scene's NPCs at the last tick, by list index: one wrapper for each while it stays
	java.util.Map<Integer, AcademyNpc> sceneNpcs = new java.util.HashMap<>();
	private int ticks;

	/** RuneLite's NpcSpawned, NpcChanged (another type) and NpcDespawned: the NPC list against the last tick's. */
	void diffNpcs(net.runelite.client.eventbus.EventBus bus) {
		ticks++;
		if (client.gameState == 25) {
			// a region load keeps the scene's wrappers: forgetting them would spawn a second one for each NPC that stays,
			// and the first would never be despawned (the Fishing plugin drew a moved spot at its old tile)
			return;
		}
		java.util.Map<Integer, AcademyNpc> now = new java.util.HashMap<>();
		java.util.List<Object> events = new java.util.ArrayList<>();
		if (client.gameState == 30) {
			for (int i = 0; i < NpcList.size; i++) {
				int index = NpcList.ids[i];
				rt4.Npc npc = NpcList.npcs[index];
				if (npc == null || npc.type == null) {
					continue;
				}
				AcademyNpc was = sceneNpcs.get(index);
				if (was != null && was.npc == npc) {
					now.put(index, was);
					if (was.getId() != typeIds.getOrDefault(index, was.getId())) {
						events.add(new net.runelite.api.events.NpcChanged(was));
					}
				} else {
					AcademyNpc made = new AcademyNpc(npc, index);
					now.put(index, made);
					events.add(new net.runelite.api.events.NpcSpawned(made));
				}
			}
			// a logout is not everyone leaving (a region load returns above)
			for (java.util.Map.Entry<Integer, AcademyNpc> e : sceneNpcs.entrySet()) {
				AcademyNpc stays = now.get(e.getKey());
				if (stays == null || stays != e.getValue()) {
					events.add(0, new NpcDespawned(e.getValue()));
				}
			}
		}
		sceneNpcs = now;
		typeIds.clear();
		for (AcademyNpc n : now.values()) {
			typeIds.put(n.getIndex(), n.getId());
		}
		for (Object e : events) {
			bus.post(e);
		}
	}

	private final java.util.Map<Integer, Integer> typeIds = new java.util.HashMap<>();

	@Override
	public net.runelite.api.ObjectComposition getObjectDefinition(int id) {
		return AcademyTileObject.composition(LocTypeList.get(id));
	}

	@Override
	public java.util.List<net.runelite.api.TileObject> getTileObjects(int sceneX, int sceneY) {
		java.util.List<net.runelite.api.TileObject> on = new java.util.ArrayList<>();
		if (sceneX < 0 || sceneY < 0 || sceneX >= 104 || sceneY >= 104) {
			return on;
		}
		return AcademyTileObject.on(rt4.Player.plane, sceneX, sceneY, on);
	}

	@Override
	public java.util.List<net.runelite.api.TileObject> getTileObjects() {
		java.util.List<net.runelite.api.TileObject> all = new java.util.ArrayList<>();
		for (int x = 0; x < 104; x++) {
			for (int y = 0; y < 104; y++) {
				AcademyTileObject.on(rt4.Player.plane, x, y, all);
			}
		}
		return all;
	}

	@Override
	public boolean isInInstancedRegion() {
		return SceneGraph.dynamicMapRegion;
	}

	@Override
	public int getTickCount() {
		return ticks;
	}

	/** The scene's camera, as ScriptRunner draws it (called where the overheads are placed). */
	void sceneDrawn(int left, int top, int width, int height, int zoomH, int zoomV) {
		camX = Camera.renderX;
		camY = Camera.renderY;
		camZ = Camera.renderZ;
		pitch = Camera.cameraPitch;
		yaw = Camera.cameraYaw;
		viewLeft = left;
		viewTop = top;
		halfWidth = width >> 1;
		halfHeight = height >> 1;
		this.zoomH = zoomH;
		this.zoomV = zoomV;
		gl = GlRenderer.enabled;
		projected = true;
	}

	/** Where the scene's raster starts on the canvas (the projected vertices are the viewport's). */
	int viewOffsetX() {
		return viewLeft;
	}

	int viewOffsetY() {
		return viewTop;
	}

	/** The minimap's place on screen, as MiniMap.render draws it. */
	void minimapDrawn(int x, int y, int width, int height) {
		mapX = x;
		mapY = y;
		mapWidth = width;
		mapHeight = height;
	}

	/** ScriptRunner.projectToScreen, with the frame's camera. */
	@Override
	public Point project(int x, int y, int z) {
		if (!projected) {
			return null;
		}
		int dy = y - camY, dz = z - camZ, dx = x - camX;
		int sinPitch = MathUtils.sin[pitch], cosPitch = MathUtils.cos[pitch];
		int sinYaw = MathUtils.sin[yaw], cosYaw = MathUtils.cos[yaw];
		int rotatedX = dx * cosYaw + sinYaw * dy >> 16;
		int rotatedZ = dy * cosYaw - sinYaw * dx >> 16;
		int screenDy = cosPitch * dz - rotatedZ * sinPitch >> 16;
		int depth = rotatedZ * cosPitch + dz * sinPitch >> 16;
		if (depth < 50) {
			return null;
		}
		int sx, sy;
		if (gl) {
			sx = (zoomH * 512 >> 8) * rotatedX / depth + halfWidth;
			sy = (zoomV * 512 >> 8) * screenDy / depth + halfHeight;
		} else {
			sx = (rotatedX << 9) / depth + halfWidth;
			sy = (screenDy << 9) / depth + halfHeight;
		}
		return new Point(viewLeft + sx, viewTop + sy);
	}

	@Override
	public Point toMinimapUnclamped(int x, int y) {
		return minimap(x, y, false);
	}

	@Override
	public java.util.List<NPC> getNpcs() {
		return new java.util.ArrayList<>(sceneNpcs.values());
	}

	@Override
	public java.util.List<Player> getPlayers() {
		java.util.List<Player> list = new java.util.ArrayList<>();
		Player self = getLocalPlayer();
		if (self == null) {
			return list;
		}
		list.add(self);
		for (int i = 0; i < PlayerList.size; i++) {
			AcademyPlayer p = player(PlayerList.ids[i]);
			if (p != null) {
				list.add(p);
			}
		}
		return list;
	}

	/** 530's familiar varp: the follower's NPC id (the server's Familiar sets it for familiars and pets), -1 for none. */
	private static final int FOLLOWER_VARP = 1174;

	/** The follower: an NPC of the follower varp's id, nearest the local player (530 sends no follower index). */
	@Override
	public NPC getFollower() {
		int id = getVarpValue(FOLLOWER_VARP);
		rt4.Player self = PlayerList.self;
		if (id <= 0 || self == null) {
			return null;
		}
		NPC nearest = null;
		int best = Integer.MAX_VALUE;
		for (NPC npc : sceneNpcs.values()) {
			if (npc.getId() == id) {
				int dx = npc.getLocalLocation().getX() - self.xFine, dy = npc.getLocalLocation().getY() - self.yFine;
				if (dx * dx + dy * dy < best) {
					best = dx * dx + dy * dy;
					nearest = npc;
				}
			}
		}
		return nearest;
	}

	/** The NPC at this list index now (its wrapper), or null. */
	NPC npc(int index) {
		return sceneNpcs.get(index);
	}

	@Override
	public Point toMinimap(int x, int y) {
		return minimap(x, y, true);
	}

	/** MiniMap.renderMapIcon's placement of a local point, around the player (clamped: null off the minimap). */
	private Point minimap(int x, int y, boolean clamp) {
		rt4.Player self = PlayerList.self;
		if (mapX < 0 || self == null) {
			return null;
		}
		int dx = x / 32 - self.xFine / 32, dy = y / 32 - self.yFine / 32;
		int radius = Math.max(mapWidth / 2, mapHeight / 2) + 10;
		if (clamp && dx * dx + dy * dy > radius * radius) {
			return null;
		}
		int angle = MiniMap.compassAngleOffset + (int) Camera.yawTarget & 0x7FF;
		int zoom = MiniMap.zoomOffset + 256 + AcademyZoom.minimap;
		int scaledSin = MathUtils.sin[angle] * 256 / zoom;
		int scaledCos = MathUtils.cos[angle] * 256 / zoom;
		int screenX = scaledSin * dy + dx * scaledCos >> 16;
		int screenY = scaledCos * dy - dx * scaledSin >> 16;
		Point p = new Point(mapX + mapWidth / 2 + screenX, mapY + mapHeight / 2 - screenY);
		return clamp && AcademyWorldMap.at(p.getX(), p.getY()) ? null : p; // under the floating world map
	}

	/**
	 * The plugins' own entries go on the menu after it is built. The menu's top (its left click) is its last row, and
	 * RuneLite's -1 is the top, -2 the row under it: appended most negative first.
	 */
	void flushMenu() {
		pending.sort(java.util.Comparator.comparingInt(e -> e.at));
		for (Entry e : pending) {
			if (MiniMenu.size >= MiniMenu.ops.length) {
				break;
			}
			int i = e.at >= 0 ? Math.min(e.at, MiniMenu.size) : MiniMenu.size; // 0 and up: that row, from the menu's bottom
			for (int j = MiniMenu.size; j > i; j--) {
				MiniMenu.ops[j] = MiniMenu.ops[j - 1];
				MiniMenu.opBases[j] = MiniMenu.opBases[j - 1];
				MiniMenu.actions[j] = MiniMenu.actions[j - 1];
				MiniMenu.cursors[j] = MiniMenu.cursors[j - 1];
				MiniMenu.keys[j] = MiniMenu.keys[j - 1];
				MiniMenu.intArgs1[j] = MiniMenu.intArgs1[j - 1];
				MiniMenu.intArgs2[j] = MiniMenu.intArgs2[j - 1];
			}
			MiniMenu.size++;
			MiniMenu.ops[i] = JagString.of(e.option == null ? "" : e.option);
			MiniMenu.opBases[i] = JagString.of(e.target == null ? "" : e.target);
			MiniMenu.actions[i] = ACTION;
			MiniMenu.cursors[i] = MiniMenu.defaultCursorId;
			MiniMenu.keys[i] = callbacks.size();
			MiniMenu.intArgs1[i] = e.param0;
			MiniMenu.intArgs2[i] = e.param1;
			final java.util.List<Entry> sub = e.submenu;
			callbacks.add(sub == null ? e.callback : chosen -> openSubmenu(sub));
			callbackEntries.add(e);
		}
		pending.clear();
	}

	/** RuneLite's type of a menu action (what the ported plugins look for; the rest are UNKNOWN). */
	private static MenuAction menuAction(int action) {
		switch (action) {
			case MiniMenu.WALK_HERE:
				return MenuAction.WALK;
			case ACTION:
				return MenuAction.RUNELITE;
			case 21:
				return MenuAction.GROUND_ITEM_FIRST_OPTION;
			case 34:
				return MenuAction.GROUND_ITEM_SECOND_OPTION;
			case 18:
				return MenuAction.GROUND_ITEM_THIRD_OPTION;
			case 20:
				return MenuAction.GROUND_ITEM_FOURTH_OPTION;
			case 24:
				return MenuAction.GROUND_ITEM_FIFTH_OPTION;
			case 39:
				return MenuAction.WIDGET_TARGET_ON_GROUND_ITEM;
			case 1002:
				return MenuAction.EXAMINE_ITEM_GROUND;
			case MiniMenu.NPC_ACTION_1:
				return MenuAction.NPC_FIRST_OPTION;
			case MiniMenu.NPC_ACTION_2:
				return MenuAction.NPC_SECOND_OPTION;
			case MiniMenu.NPC_ACTION_3:
				return MenuAction.NPC_THIRD_OPTION;
			case MiniMenu.NPC_ACTION_4:
				return MenuAction.NPC_FOURTH_OPTION;
			case MiniMenu.NPC_ACTION_5:
				return MenuAction.NPC_FIFTH_OPTION;
			case MiniMenu.NPC_EXAMINE:
				return MenuAction.EXAMINE_NPC;
			case MiniMenu.LOC_ACTION_EXAMINE:
				return MenuAction.EXAMINE_OBJECT;
			case MiniMenu.LOC_ACTION_1:
				return MenuAction.GAME_OBJECT_FIRST_OPTION;
			case MiniMenu.LOC_ACTION_2:
				return MenuAction.GAME_OBJECT_SECOND_OPTION;
			case MiniMenu.LOC_ACTION_3:
				return MenuAction.GAME_OBJECT_THIRD_OPTION;
			case MiniMenu.LOC_ACTION_4:
				return MenuAction.GAME_OBJECT_FOURTH_OPTION;
			case MiniMenu.LOC_ACTION_5:
				return MenuAction.GAME_OBJECT_FIFTH_OPTION;
			case MiniMenu.COMPONENT_LOC_ACTION:
				return MenuAction.WIDGET_TARGET_ON_GAME_OBJECT;
			case MiniMenu.OBJ_LOC_ACTION:
				return MenuAction.ITEM_USE_ON_GAME_OBJECT;
			case MiniMenu.COMPONENT_NPC_ACTION:
				return MenuAction.WIDGET_TARGET_ON_NPC;
			case MiniMenu.OBJ_NPC_ACTION:
				return MenuAction.ITEM_USE_ON_NPC;
			case MiniMenu.COMPONENT_PLAYER_ACTION:
				return MenuAction.WIDGET_TARGET_ON_PLAYER;
			case MiniMenu.OBJ_PLAYER_ACTION:
				return MenuAction.ITEM_USE_ON_PLAYER;
			case 30: // MiniMenu.PLAYER_OPTION_ACTION_CODES, by op slot
				return MenuAction.PLAYER_FIRST_OPTION;
			case 6:
				return MenuAction.PLAYER_SECOND_OPTION;
			case 31:
				return MenuAction.PLAYER_THIRD_OPTION;
			case 29:
				return MenuAction.PLAYER_FOURTH_OPTION;
			case 10:
				return MenuAction.PLAYER_FIFTH_OPTION;
			case 44:
				return MenuAction.PLAYER_SIXTH_OPTION;
			case 37:
				return MenuAction.PLAYER_SEVENTH_OPTION;
			case 57:
				return MenuAction.PLAYER_EIGHTH_OPTION;
			default:
				return MenuAction.UNKNOWN;
		}
	}

	boolean resort; // a row was deprioritized: the menu sorts again

	/**
	 * A row with a submenu was chosen: on the game thread, the menu opens again where it was chosen, with the submenu's
	 * rows (530's menu has none of its own; OSRS opens them beside the row on hover).
	 */
	private void openSubmenu(java.util.List<Entry> rows) {
		callbacks.clear();
		callbackEntries.clear();
		MiniMenu.size = 1;
		MiniMenu.ops[0] = LocalizedText.CANCEL;
		MiniMenu.opBases[0] = JagString.EMPTY;
		MiniMenu.actions[0] = 1005;
		MiniMenu.cursors[0] = MiniMenu.defaultCursorId;
		pending.clear();
		pending.addAll(rows);
		java.util.Collections.reverse(pending); // the first made is the top row
		for (Entry e : pending) {
			e.at = -1;
		}
		flushMenu();
		AcademySubmenu.overflow(GameShell.canvasHeight);
		int width = Fonts.b12Full.getStringWidth(LocalizedText.CHOOSE_OPTION);
		for (int i = 0; i < MiniMenu.size; i++) {
			width = Math.max(width, Fonts.b12Full.getStringWidth(MiniMenu.getOp(i)));
		}
		width += 8;
		int height = (InterfaceList.useStyledMenu ? 26 : 22) + MiniMenu.size * MiniMenu.row();
		int x = Math.max(0, Math.min(Mouse.lastMouseX - width / 2, GameShell.canvasWidth - width));
		int y = Math.max(0, Math.min(Mouse.lastMouseY - 10, GameShell.canvasHeight - height));
		InterfaceList.menuX = x;
		InterfaceList.menuY = y;
		InterfaceList.menuWidth = width;
		InterfaceList.menuHeight = height;
		MiniMenu.clickProcessingState = 0;
		Cs1ScriptRunner.isMenuOpen = true;
	}

	/** A new menu: the last one's callbacks are done with. */
	void menuStarted() {
		callbacks.clear();
		callbackEntries.clear();
		pending.clear();
	}

	/** A chosen entry; true when it was a plugin's own. */
	boolean doAction(int i) {
		if (MiniMenu.actions[i] != ACTION) {
			return false;
		}
		int k = (int) MiniMenu.keys[i];
		Consumer<MenuEntry> callback = k >= 0 && k < callbacks.size() ? callbacks.get(k) : null;
		if (callback != null) {
			Entry e = callbackEntries.get(k); // its identifier and params as the plugin set them
			AcademyRuneLite.clientThreadLater(() -> callback.accept(e));
		}
		return true;
	}

	/** A menu row: an existing one by index (reads and writes the menu), or a new plugin entry (index -1). */
	final class Entry implements MenuEntry {
		final int index;
		int at = -1;
		String option, target;
		int identifier, param0, param1;
		MenuAction type = MenuAction.RUNELITE;
		Consumer<MenuEntry> callback;

		Entry(int index) {
			this.index = index;
			if (index >= 0) {
				option = MiniMenu.ops[index] == null ? "" : MiniMenu.ops[index].toString();
				target = MiniMenu.opBases[index] == null ? "" : MiniMenu.opBases[index].toString();
				param0 = MiniMenu.intArgs1[index];
				param1 = MiniMenu.intArgs2[index];
				identifier = (int) MiniMenu.keys[index];
				int action = MiniMenu.actions[index] >= 2000 ? MiniMenu.actions[index] - 2000 : MiniMenu.actions[index]; // 2000+: the same, low priority
				type = menuAction(action);
				if (type == MenuAction.WALK && identifier == 0) {
					// the scene's "Walk here" holds its screen point: its params are the tile under it, as OSRS's are
					param0 = AcademyRuneLite.selectedX;
					param1 = AcademyRuneLite.selectedY;
				}
				if (action == MiniMenu.LOC_ACTION_1 || action == MiniMenu.LOC_ACTION_2 || action == MiniMenu.LOC_ACTION_3 || action == MiniMenu.LOC_ACTION_4
					|| action == MiniMenu.LOC_ACTION_5 || action == MiniMenu.COMPONENT_LOC_ACTION || action == MiniMenu.OBJ_LOC_ACTION) {
					identifier = (int) (MiniMenu.keys[index] >>> 32) & Integer.MAX_VALUE; // a loc's op holds its render key: its base id, as OSRS's
				}
			}
		}

		@Override
		public String getOption() {
			return option;
		}

		@Override
		public MenuEntry setOption(String option) {
			this.option = option;
			if (index >= 0) {
				MiniMenu.ops[index] = JagString.of(option);
			}
			return this;
		}

		@Override
		public String getTarget() {
			return target;
		}

		@Override
		public MenuEntry setTarget(String target) {
			this.target = target;
			if (index >= 0) {
				MiniMenu.opBases[index] = JagString.of(target);
			}
			return this;
		}

		@Override
		public int getIdentifier() {
			return identifier;
		}

		@Override
		public MenuEntry setIdentifier(int identifier) {
			this.identifier = identifier;
			return this;
		}

		@Override
		public MenuAction getType() {
			return type;
		}

		@Override
		public MenuEntry setType(MenuAction type) {
			this.type = type;
			return this;
		}

		@Override
		public int getParam0() {
			return param0;
		}

		@Override
		public MenuEntry setParam0(int param0) {
			this.param0 = param0;
			return this;
		}

		@Override
		public int getParam1() {
			return param1;
		}

		@Override
		public MenuEntry setParam1(int param1) {
			this.param1 = param1;
			return this;
		}

		@Override
		public NPC getNpc() {
			if (index < 0) {
				return null;
			}
			int action = MiniMenu.actions[index] >= 2000 ? MiniMenu.actions[index] - 2000 : MiniMenu.actions[index];
			boolean npcRow = action == MiniMenu.NPC_ACTION_1 || action == MiniMenu.NPC_ACTION_2 || action == MiniMenu.NPC_ACTION_3
				|| action == MiniMenu.NPC_ACTION_4 || action == MiniMenu.NPC_ACTION_5 || action == MiniMenu.NPC_EXAMINE
				|| action == MiniMenu.COMPONENT_NPC_ACTION || action == MiniMenu.OBJ_NPC_ACTION;
			return npcRow ? npc((int) MiniMenu.keys[index]) : null;
		}

		java.util.List<Entry> submenu;

		@Override
		public net.runelite.api.Menu createSubMenu() {
			submenu = new java.util.ArrayList<>();
			return idx -> {
				Entry child = new Entry(-1);
				child.at = idx;
				submenu.add(child);
				return child;
			};
		}

		@Override
		public MenuEntry setDeprioritized(boolean deprioritized) {
			if (index >= 0 && deprioritized && MiniMenu.actions[index] < 2000) {
				MiniMenu.actions[index] += 2000;
				resort = true;
			}
			return this;
		}

		// as RuneLite's rows compare: the same row of the menu, whatever its place (a tile's second stack of an item)
		@Override
		public boolean equals(Object o) {
			if (!(o instanceof Entry)) {
				return false;
			}
			Entry e = (Entry) o;
			return java.util.Objects.equals(option, e.option) && java.util.Objects.equals(target, e.target) && identifier == e.identifier
				&& type == e.type && param0 == e.param0 && param1 == e.param1;
		}

		@Override
		public int hashCode() {
			return java.util.Objects.hash(option, target, identifier, type, param0, param1);
		}

		@Override
		public MenuEntry onClick(Consumer<MenuEntry> callback) {
			this.callback = callback;
			return this;
		}

		@Override
		public Consumer<MenuEntry> onClick() {
			return callback;
		}

		@Override
		public Player getPlayer() {
			if (index < 0) {
				return null;
			}
			int action = MiniMenu.actions[index] >= 2000 ? MiniMenu.actions[index] - 2000 : MiniMenu.actions[index];
			boolean playerRow = action == MiniMenu.COMPONENT_PLAYER_ACTION || action == MiniMenu.OBJ_PLAYER_ACTION;
			for (short code : MiniMenu.PLAYER_OPTION_ACTION_CODES) {
				playerRow |= action == code;
			}
			return playerRow ? player((int) MiniMenu.keys[index]) : null;
		}
	}

	// the players as wrapped, by list index (PlayerList.SELF the local player): one wrapper for each while it is the same player
	private final java.util.Map<Integer, AcademyPlayer> players = new java.util.HashMap<>();

	/** The player at this list index now (its wrapper), or null. */
	AcademyPlayer player(int index) {
		rt4.Player p = index == PlayerList.SELF ? PlayerList.self : index >= 0 && index < PlayerList.players.length ? PlayerList.players[index] : null;
		if (p == null) {
			players.remove(index);
			return null;
		}
		AcademyPlayer was = players.get(index);
		if (was == null || was.player != p) {
			was = new AcademyPlayer(p, index);
			players.put(index, was);
		}
		return was;
	}

	/** An entity's faceEntity as RuneLite's interacting actor: an NPC below 32768, else a player (the local one as PlayerList.SELF). */
	net.runelite.api.Actor actor(int faceEntity) {
		if (faceEntity < 0) {
			return null;
		}
		if (faceEntity < 32768) {
			return npc(faceEntity);
		}
		int index = faceEntity - 32768;
		return player(index == PlayerList.selfId ? PlayerList.SELF : index);
	}

	// the local player's interacting actor at the last tick
	private net.runelite.api.Actor interacting;

	/** RuneLite's InteractingChanged, for the local player (the only source the ported plugins listen for). */
	void diffInteracting(net.runelite.client.eventbus.EventBus bus) {
		Player self = getLocalPlayer();
		net.runelite.api.Actor now = self == null ? null : self.getInteracting();
		if (now != interacting) {
			interacting = now;
			if (self != null) {
				bus.post(new net.runelite.api.events.InteractingChanged(self, now));
			}
		}
	}

	@Override
	public int getGameCycle() {
		return client.loop;
	}

	@Override
	public boolean isMenuOpen() {
		return Cs1ScriptRunner.isMenuOpen;
	}

	@Override
	public int getMenuX() {
		return InterfaceList.menuX;
	}

	@Override
	public int getMenuY() {
		return InterfaceList.menuY;
	}

	@Override
	public int getMenuWidth() {
		return InterfaceList.menuWidth;
	}

	@Override
	public int getMenuHeight() {
		return InterfaceList.menuHeight;
	}

	@Override
	public LocalPoint getLocalDestinationLocation() {
		return LoginManager.mapFlagX == 0 ? null : new LocalPoint(LoginManager.mapFlagX << 7 | 64, LoginManager.mapFlagY << 7 | 64);
	}

	@Override
	public int getEnergy() {
		return rt4.Player.runEnergy * 100;
	}

	/** A component's place as Cs1ScriptRunner.renderComponent draws it: its parents' places and scrolls, up to the top level. */
	@Override
	public java.awt.Rectangle getComponentBounds(int componentId) {
		Component target = loadedComponent(componentId);
		Component c = target;
		int x = 0, y = 0;
		for (int depth = 0; c != null && depth < 32; depth++) {
			if (c.if3 && InterfaceList.isHidden(c)) {
				return null;
			}
			x += c.x;
			y += c.y;
			if (c.overlayer != -1) {
				c = loadedComponent(c.overlayer);
				if (c != null) {
					x -= c.scrollX;
					y -= c.scrollY;
				}
				continue;
			}
			int group = c.id >>> 16;
			if (group == InterfaceList.topLevelInterface) {
				return new java.awt.Rectangle(x, y, target.width, target.height);
			}
			c = null; // an interface's root: drawn at the component it is open in
			for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
				if (p.interfaceId == group) {
					c = loadedComponent((int) p.key);
					break;
				}
			}
		}
		return null;
	}

	/**
	 * Where an inventory's slot is on the canvas, empty or not: an IF1 inventory component's (Cs1ScriptRunner's layout:
	 * 32 square a slot), or an IF3 component's slot child (its script's layout, an empty one hidden); null if not shown.
	 */
	public java.awt.Rectangle getSlotBounds(int componentId, int slot) {
		Component c = loadedComponent(componentId);
		java.awt.Rectangle at = getComponentBounds(componentId);
		if (c == null || at == null || slot < 0) {
			return null;
		}
		if (c.type != 2) {
			Component child = InterfaceList.getComponent(componentId, slot);
			return child == null ? null : new java.awt.Rectangle(at.x + child.x - c.scrollX, at.y + child.y - c.scrollY, child.width, child.height);
		}
		if (c.baseWidth <= 0 || slot >= c.baseWidth * c.baseHeight) {
			return null;
		}
		int x = at.x + (c.invMarginX + 32) * (slot % c.baseWidth);
		int y = at.y + (c.invMarginY + 32) * (slot / c.baseWidth);
		if (slot < 20 && c.invOffsetX != null) {
			x += c.invOffsetX[slot];
			y += c.invOffsetY[slot];
		}
		return new java.awt.Rectangle(x, y, 32, 32);
	}

	/** A component of a loaded interface (never loads one), or null. */
	private static Component loadedComponent(int id) {
		int group = id >>> 16, child = id & 0xFFFF;
		Component[][] all = InterfaceList.components;
		if (all == null || group >= all.length || all[group] == null || child >= all[group].length) {
			return null;
		}
		return all[group][child];
	}

	/** Whether the bank's container is the player's own bank: AcademyGroupStorage's side of the window comes as the same one. */
	public static boolean ownBank() {
		return !AcademyGroupStorage.shown();
	}

	public net.runelite.api.ItemContainer getItemContainer(int id) {
		final Inv inv = (Inv) Inv.objectContainerCache.get(id);
		if (inv == null) {
			return null;
		}
		net.runelite.api.Item[] items = new net.runelite.api.Item[inv.objectIds.length];
		for (int i = 0; i < items.length; i++) {
			items[i] = new net.runelite.api.Item(inv.objectIds[i], i < inv.objectStackSizes.length ? inv.objectStackSizes[i] : 0);
		}
		return new net.runelite.api.ItemContainer() {
			@Override
			public int getId() {
				return id;
			}

			@Override
			public net.runelite.api.Item[] getItems() {
				return items;
			}
		};
	}

	// the item components as last drawn (IF1 inventories, IF3 items): where on screen, in which frame, and the clip they were drawn in
	private static final java.util.Map<Component, int[]> itemsDrawn = new java.util.WeakHashMap<>();

	/** A component was drawn at x, y (AcademyComponentDraw): an item slot's place, for getWidgetItems. */
	public static void componentDrawn(Component c, int x, int y) {
		if (c.type == 2 || c.if3 && c.objId != -1) {
			itemsDrawn.put(c, GlRenderer.enabled
				? new int[]{x, y, InterfaceList.currentRenderLoop, GlRaster.clipLeft, GlRaster.clipTop, GlRaster.clipRight, GlRaster.clipBottom}
				: new int[]{x, y, InterfaceList.currentRenderLoop, SoftwareRaster.clipLeft, SoftwareRaster.clipTop, SoftwareRaster.clipRight, SoftwareRaster.clipBottom});
		}
	}

	@Override
	public net.runelite.api.widgets.WidgetItem getWidgetItem(int componentId, int index) {
		Component c = InterfaceList.getComponent(componentId);
		if (c == null) {
			return null;
		}
		if (c.type != 2) {
			c = InterfaceList.getComponent(componentId, index);
			if (c == null || !c.if3 || c.objId == -1) {
				return null;
			}
		}
		return widgetItem(c, index, itemsDrawn.get(c));
	}

	@Override
	public java.util.List<net.runelite.api.widgets.WidgetItem> getWidgetItems(int interfaceId) {
		java.util.List<net.runelite.api.widgets.WidgetItem> items = new java.util.ArrayList<>();
		for (java.util.Map.Entry<Component, int[]> e : itemsDrawn.entrySet()) {
			Component c = e.getKey();
			if (c.id >>> 16 != interfaceId || c.rectangleLoop != InterfaceList.currentRenderLoop) {
				continue; // another interface's, or not on screen this frame
			}
			InterfaceList.redraw(c); // drawn again next frame (the interfaces draw only what changed)
			if (e.getValue()[2] != InterfaceList.currentRenderLoop) {
				continue; // laid out but not drawn this frame (scrolled away, or unchanged): next frame's
			}
			if (c.type == 2) {
				for (int slot = 0; slot < c.objTypes.length; slot++) {
					net.runelite.api.widgets.WidgetItem item = widgetItem(c, slot, e.getValue());
					if (item != null && !underChat(item)) {
						items.add(item);
					}
				}
			} else {
				net.runelite.api.widgets.WidgetItem item = widgetItem(c, c.createdComponentId, e.getValue());
				if (!underChat(item)) {
					items.add(item);
				}
			}
		}
		return items;
	}

	/** The phone's chat lies over the item (a prompt over the bank): drawn over by it, so not the overlays' to mark. */
	private static boolean underChat(net.runelite.api.widgets.WidgetItem item) {
		return item.getCanvasBounds() != null && AcademyPhone.chatCovers(item.getCanvasBounds());
	}

	private static java.awt.Rectangle clip(int[] drawn, java.awt.Rectangle bounds) {
		return bounds == null ? null : new java.awt.Rectangle(drawn[3], drawn[4], drawn[5] - drawn[3], drawn[6] - drawn[4]);
	}

	/** A slot's item, with where it was drawn this frame (Cs1ScriptRunner's slot layout; an item sprite is 36x32). */
	private static net.runelite.api.widgets.WidgetItem widgetItem(Component c, int slot, int[] drawn) {
		java.awt.Rectangle bounds = null;
		if (c.type != 2) {
			if (drawn != null && drawn[2] == InterfaceList.currentRenderLoop) {
				bounds = new java.awt.Rectangle(drawn[0], drawn[1], c.width, c.height);
			}
			return new net.runelite.api.widgets.WidgetItem(c.objId, c.objCount, slot, c.id, bounds, clip(drawn, bounds));
		}
		if (slot < 0 || slot >= c.objTypes.length || c.objTypes[slot] <= 0) {
			return null;
		}
		if (drawn != null && drawn[2] == InterfaceList.currentRenderLoop && c.baseWidth > 0) {
			int x = drawn[0] + (c.invMarginX + 32) * (slot % c.baseWidth);
			int y = drawn[1] + (c.invMarginY + 32) * (slot / c.baseWidth);
			if (slot < 20) {
				x += c.invOffsetX[slot];
				y += c.invOffsetY[slot];
			}
			bounds = new java.awt.Rectangle(x, y, 36, 32);
		}
		return new net.runelite.api.widgets.WidgetItem(c.objTypes[slot] - 1, c.objCounts[slot], slot, c.id, bounds, clip(drawn, bounds));
	}

	/**
	 * RuneLite's item outline: the item's sprite with a 1px border and no shadow, the border alone in a colour. On the
	 * game thread; software sprites only (null in HD).
	 */
	public static java.awt.image.BufferedImage itemOutline(int id, int quantity, int argb) {
		Sprite sprite = Inv.getObjectSprite(1, id, false, quantity, 0);
		if (!(sprite instanceof SoftwareSprite)) {
			return null;
		}
		SoftwareSprite s = (SoftwareSprite) sprite;
		java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(s.width, s.height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < s.height; y++) {
			for (int x = 0; x < s.width; x++) {
				if (s.pixels[y * s.width + x] == 1) { // the border's colour (renderObjectSprite's drawOutline(1))
					image.setRGB(x, y, argb);
				}
			}
		}
		return image;
	}

	@Override
	public int getKeyboardIdleTicks() {
		return Keyboard.idleLoops;
	}

	@Override
	public int getMouseIdleTicks() {
		return Mouse.idleLoops;
	}

	@Override
	public long getMouseLastPressedMillis() {
		return System.currentTimeMillis() - (MonotonicClock.currentTimeMillis() - Mouse.clickTime);
	}

	@Override
	public int getIdleTimeout() {
		return 15000; // Protocol's logout: both mouse and keyboard idle past this
	}

	/** A spellbook button's icon (its lit sprite) as an image, or null; on the game thread. */
	public static java.awt.image.BufferedImage componentSprite(int componentId) {
		Component c = InterfaceList.getComponent(componentId);
		if (c == null) {
			return null;
		}
		return spriteImage(c.activeSpriteId != -1 ? c.activeSpriteId : c.spriteId);
	}

	@Override
	public java.awt.Rectangle getSpecialOrbBounds() {
		Component circle = AcademySpecOrb.circle();
		return circle == null ? null : getComponentBounds(circle.id);
	}

	@Override
	public java.util.List<net.runelite.api.Projectile> getProjectiles() {
		java.util.List<net.runelite.api.Projectile> list = new java.util.ArrayList<>();
		for (ProjAnimNode node = (ProjAnimNode) SceneGraph.projectiles.head(); node != null; node = (ProjAnimNode) SceneGraph.projectiles.next()) {
			list.add(projectile(node.value));
		}
		return list;
	}

	/** A projectile as RuneLite's. */
	static net.runelite.api.Projectile projectile(ProjAnim p) {
		return new net.runelite.api.Projectile() {
			@Override
			public int getId() {
				return p.getSpotanimId();
			}

			@Override
			public int getX1() {
				return p.getSourceX();
			}

			@Override
			public int getY1() {
				return p.getSourceY();
			}

			@Override
			public int getStartCycle() {
				return p.firstCycle;
			}
		};
	}

	@Override
	public int getComponentModelId(int componentId) {
		Component c = loadedComponent(componentId);
		return c == null ? -1 : c.modelId;
	}

	/** A legacy overlay can keep hidden sprites loaded. The component bounds check
	 * separately determines whether the interface is attached to the screen. */
	public static boolean componentShown(int componentId) {
		Component c = loadedComponent(componentId);
		return c != null && !InterfaceList.isHidden(c);
	}

	/** A loaded component's text without its tags (RuneLite's Widget.getText then Text.removeTags), or null. */
	public static String componentText(int componentId) {
		Component c = loadedComponent(componentId);
		return c == null || c.text == null ? null : c.text.toString().replaceAll("<[^>]*>", "");
	}

	/** How many components a loaded interface has, 0 for one that isn't loaded. */
	public static int componentCount(int interfaceId) {
		Component[][] all = InterfaceList.components;
		return all == null || interfaceId >= all.length || all[interfaceId] == null ? 0 : all[interfaceId].length;
	}

	/** The marker slot a plugin's hint arrow uses: the world fills its slots from 0, so the last is the freest. */
	private static final int HINT_SLOT = 3;
	private static MapMarker hintArrow;
	private static NPC hintNpc;

	@Override
	public int getVarbitValue(int varbitId) {
		return VarpDomain.getVarbit(varbitId);
	}

	@Override
	public LocalPoint getSelectedSceneTileLocation() {
		return AcademyRuneLite.selectedX < 0 ? null : LocalPoint.fromScene(AcademyRuneLite.selectedX, AcademyRuneLite.selectedY);
	}

	@Override
	public java.awt.Rectangle getViewportBounds() {
		return new java.awt.Rectangle(viewLeft, viewTop, halfWidth << 1, halfHeight << 1);
	}

	@Override
	public int getWorld() {
		return rt4.Player.worldId;
	}

	/** Every item's name by id (null for notes and unnamed ids), read from the cache; on the game thread. */
	public static String[] itemNames() {
		String[] names = new String[ObjTypeList.capacity];
		for (int id = 0; id < names.length; id++) {
			ObjType type = ObjTypeList.get(id);
			if (type != null && type.name != null && type.certtemplate == -1) {
				names[id] = type.name.toString();
			}
		}
		return names;
	}

	/** Whether an item's inventory options include this one (RuneLite's getInventoryActions), on the game thread. */
	public static boolean itemHasInventoryOp(int id, String op) {
		ObjType type = ObjTypeList.get(id);
		if (type != null && type.iops != null) {
			for (JagString o : type.iops) {
				if (o != null && o.toString().equalsIgnoreCase(op)) {
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public void setHintArrow(WorldPoint point) {
		if (hintArrow == null || hintArrow.type != 2 || hintArrow.targetX != point.getX() || hintArrow.targetY != point.getY()) {
			MapMarker marker = new MapMarker();
			marker.type = 2; // a tile, its centre (the world's type 2)
			marker.targetXFine = 64;
			marker.targetYFine = 64;
			marker.targetX = point.getX();
			marker.targetY = point.getY();
			showHintArrow(marker, null);
		} else {
			showHintArrow(hintArrow, null);
		}
	}

	@Override
	public void setHintArrow(NPC npc) {
		if (hintArrow == null || hintArrow.type != 1 || hintArrow.actorTargetId != npc.getIndex()) {
			MapMarker marker = new MapMarker();
			marker.type = 1; // an NPC, by its index
			marker.actorTargetId = npc.getIndex();
			showHintArrow(marker, npc);
		} else {
			showHintArrow(hintArrow, npc);
		}
	}

	/** Puts the arrow up, unless the world has one there. */
	private static void showHintArrow(MapMarker marker, NPC npc) {
		MapMarker current = MiniMap.hintMapMarkers[HINT_SLOT];
		if (current != null && current != hintArrow) {
			return;
		}
		marker.arrowSpriteId = 1; // the world's default arrow (HintIconManager.DEFAULT_ARROW)
		hintArrow = marker;
		hintNpc = npc;
		MiniMap.hintMapMarkers[HINT_SLOT] = marker;
	}

	@Override
	public NPC getHintArrowNpc() {
		return hintArrow != null && MiniMap.hintMapMarkers[HINT_SLOT] == hintArrow ? hintNpc : null;
	}

	@Override
	public void clearHintArrow() {
		if (hintArrow != null && MiniMap.hintMapMarkers[HINT_SLOT] == hintArrow) {
			MiniMap.hintMapMarkers[HINT_SLOT] = null;
		}
		hintArrow = null;
		hintNpc = null;
	}

	@Override
	public void scrollTo(int scrollbarId, int layerId, int... childIds) {
		Component layer = InterfaceList.getComponent(layerId), bar = InterfaceList.getComponent(scrollbarId);
		int centre = 0, found = 0;
		for (int id : childIds) {
			Component child = InterfaceList.getComponent(id);
			if (child != null) {
				centre += child.y + child.height / 2;
				found++;
			}
		}
		if (layer == null || bar == null || found == 0) {
			return;
		}
		HookRequest request = new HookRequest();
		request.source = bar;
		request.arguments = new Object[] {72, scrollbarId, layerId, Math.max(0, Math.min(layer.scrollMaxV, centre / found - layer.height / 2))};
		ScriptRunner.run(request);
	}
}
