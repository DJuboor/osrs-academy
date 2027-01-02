package rt4;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.awt.image.DirectColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Skill;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.StatChanged;
import net.runelite.client.RuneLite;
import net.runelite.client.ui.overlay.OverlayLayer;

/**
 * academy: the client's hooks into the RuneLite plugins (net.runelite.client.RuneLite): their events from the game
 * thread, their menu entries, and their overlays drawn into the frame (in HD through AcademyGlOverlay).
 */
public final class AcademyRuneLite {
	public static final AcademyRuneLiteClient rl = new AcademyRuneLiteClient();
	private static final ConcurrentLinkedQueue<Runnable> clientThread = new ConcurrentLinkedQueue<>();
	private static volatile boolean started;
	private static boolean tickPending;
	private static GameState lastState;
	private static String lastAccount;
	private static int[] rasterPixels;
	private static BufferedImage raster;
	private static int viewLeft, viewTop, viewWidth, viewHeight;
	private static final int SUMMONING_SPRITE = 222;
	/** The skills tab's Dungeoneering icon (601's sprite, ported with its tab). */
	private static final int DUNGEONEERING_SPRITE = 3028;
	private static int iconWait;

	/** Every logic frame of the game thread: start once the login screen is up, then this frame's events. */
	public static void frame() {
		// academy: the game thread's queue and the hop run with or without RuneLite's layer
		// only what was queued before this frame: work that queues more (a retry, a notification's own chat line) waits a frame
		Runnable r;
		for (int queued = clientThread.size(); queued > 0 && (r = clientThread.poll()) != null; queued--) {
			try {
				r.run();
			} catch (RuntimeException e) {
				e.printStackTrace();
			}
		}
		AcademyHop.loop(); // the world hopper's hop, a step a loop
		AcademyWatch.frame(); // a watch's login on the title screen (--watch, and again after the world let it go)
		AcademyHistory.frame(); // and its plugins' history
		AcademySync.frame(); // the player's settings, one copy on the world for the desktop and the phone
		if (!started) {
			if (client.mainLoadState >= 10 && GameShell.frame != null && !"off".equals(System.getProperty("academy.plugins"))) { // -Dacademy.plugins=off: the game without RuneLite's layer
				// the XP panel draws every skill's icon at start: Summoning's (the game's sprite) first, if it comes soon
				AcademyRuneLiteClient.summoningIcon = AcademyRuneLiteClient.spriteImage(SUMMONING_SPRITE);
				AcademyRuneLiteClient.dungeoneeringIcon = AcademyRuneLiteClient.spriteImage(DUNGEONEERING_SPRITE);
				if ((AcademyRuneLiteClient.summoningIcon == null || AcademyRuneLiteClient.dungeoneeringIcon == null) && ++iconWait < 250) {
					return; // isFileReady asks the cache for it; again next frame
				}
				started = true;
				Perspective.projector = rl;
				javax.swing.SwingUtilities.invokeLater(() -> RuneLite.start(rl));
			}
			return;
		}
		if (!RuneLite.isRunning()) {
			return;
		}
		GameState state = rl.getGameState();
		if (state != lastState) {
			lastState = state;
			if (state == GameState.LOGGED_IN) {
				String account = Player.usernameInput == null ? null : Player.usernameInput.toString();
				if (account != null && !account.equals(lastAccount)) {
					lastAccount = account;
					RuneLite.configManager().setRSProfile(account);
					RuneLite.eventBus().post(new net.runelite.client.events.RuneScapeProfileChanged());
				}
			}
			GameStateChanged event = new GameStateChanged();
			event.setGameState(state);
			RuneLite.eventBus().post(event);
		}
		if (tickPending) {
			tickPending = false;
			selfChanged();
			rl.diffNpcs(RuneLite.eventBus());
			rl.diffGroundItems(RuneLite.eventBus());
			rl.diffInteracting(RuneLite.eventBus());
			if (ticking()) {
				AcademyBugReport.observeBots();
				RuneLite.eventBus().post(new GameTick());
			}
		}
	}

	/**
	 * RuneLite ticks a world with the player in it, and its plugins read getLocalPlayer() unchecked on a tick. A player
	 * update that comes while a login's map still loads (game state 25) is no tick of theirs: OpponentInfo's handler threw
	 * a NullPointerException on each (players' client logs).
	 */
	static boolean ticking() {
		return rl.getLocalPlayer() != null;
	}

	// RuneLite's selected scene tile: the scene tests the mouse point (as "Walk here" holds it) against its tiles
	static int hoverX, hoverY;
	static boolean hoverPending;
	private static int pickedX = -1, pickedY = -1;
	/** The scene tile under the mouse when the menu was last built (-1 off the ground). */
	static int selectedX = -1, selectedY = -1;

	/** The menu's walk point: last frame's pick is the selected tile; this point is picked in the next scene. */
	static void hover(int x, int y) {
		selectedX = pickedX;
		selectedY = pickedY;
		pickedX = pickedY = -1;
		hoverX = x;
		hoverY = y;
		hoverPending = true;
	}

	static void hoverPicked(int tileX, int tileY) {
		pickedX = tileX;
		pickedY = tileY;
	}

	// the hulls of the models drawn this frame, by their render key (software mode): building now, and the last frame's
	private static java.util.Map<Long, java.awt.Shape> hullsBuilding = new java.util.HashMap<>();
	private static volatile java.util.Map<Long, java.awt.Shape> hulls = java.util.Collections.emptyMap();
	private static final int[] hullX = new int[SoftwareModel.MAX_TRIANGLES], hullY = new int[SoftwareModel.MAX_TRIANGLES];

	// the keys plugins asked hulls for, and the frame they last asked: only these are built (a hull is a sort)
	private static final java.util.Map<Long, Integer> hullsWanted = new java.util.concurrent.ConcurrentHashMap<>();

	private static int[] hullSeen = new int[0];
	private static int hullStamp;

	/**
	 * An NPC's or a loc's model was projected (SoftwareModel.render): its hull, for RuneLite's getConvexHull, round the
	 * vertices of the faces it draws (a hidden face's, info -2, and a vertex no face uses are no part of what is seen or
	 * picked: a crumbling wall's hull stood twice its height).
	 */
	static void modelProjected(long key, int vertexCount, int[] screenX, int[] screenY, int triangleCount, int[] a, int[] b, int[] c, int[] info) {
		if (key == 0 || hullsWanted.isEmpty() || !hullsWanted.containsKey(key)) {
			return;
		}
		if (hullSeen.length < vertexCount) {
			hullSeen = new int[vertexCount];
		}
		hullStamp++;
		int count = 0;
		for (int t = 0; t < triangleCount && count < hullX.length - 3; t++) {
			if (info == null || info[t] != -2) {
				count = seen(a[t], vertexCount, count);
				count = seen(b[t], vertexCount, count);
				count = seen(c[t], vertexCount, count);
			}
		}
		hull(key, count, screenX, screenY);
	}

	/** Vertex v, of a face drawn, into hullX (once a model): the count after it. */
	private static int seen(int v, int vertexCount, int count) {
		if (v < vertexCount && hullSeen[v] != hullStamp) {
			hullSeen[v] = hullStamp;
			hullX[count++] = v;
		}
		return count;
	}

	/** HD's model (GlModel.render): its hull round the vertices of the faces it shows ([shown]; null: every vertex). */
	private static void glProjected(long key, int vertexCount, boolean[] shown, int[] screenX, int[] screenY) {
		int n = Math.min(vertexCount, hullX.length), count = 0;
		for (int v = 0; v < n; v++) {
			if (shown == null || v >= shown.length || shown[v]) {
				hullX[count++] = v;
			}
		}
		hull(key, count, screenX, screenY);
	}

	/** The hull round the vertices listed in hullX's first [count] (their indexes, replaced by their places). */
	private static void hull(long key, int count, int[] screenX, int[] screenY) {
		int n = 0;
		for (int i = 0; i < count; i++) {
			int v = hullX[i];
			if (v < screenX.length && screenX[v] != -5000) {
				hullX[n] = AcademyHiRes.down(screenX[v]) + rl.viewOffsetX(); // academy: the sharp 3D world's pixels as the game's (AcademyHiRes.down)
				hullY[n] = AcademyHiRes.down(screenY[v]) + rl.viewOffsetY();
				n++;
			}
		}
		java.awt.Polygon hull = Hull.of(hullX, hullY, n);
		if (hull != null) {
			java.awt.Shape had = hullsBuilding.get(key);
			if (had == null) {
				hullsBuilding.put(key, hull);
			} else { // a loc drawn in parts (its models, its shapes): one outline round them all
				java.awt.geom.Area area = new java.awt.geom.Area(had);
				area.add(new java.awt.geom.Area(hull));
				hullsBuilding.put(key, area);
			}
		}
	}

	/**
	 * HD: a GL model was drawn (GlModel.render, past its culling): its vertices projected as Perspective projects in HD
	 * (the viewport's centre, the zoom), for the same hulls software mode builds in modelProjected.
	 */
	static void glModelDrawn(long key, int count, int[] vx, int[] vy, int[] vz, boolean[] shown, int yaw, int sinPitch, int cosPitch, int sinYaw, int cosYaw, int sceneX, int sceneY, int sceneZ) {
		if (key == 0 || hullsWanted.isEmpty() || !hullsWanted.containsKey(key) || vx == null) {
			return;
		}
		int n = Math.min(count, Math.min(vx.length, hullX.length));
		if (glScreenX.length < n) {
			glScreenX = new int[n];
			glScreenY = new int[n];
		}
		int sinModel = yaw == 0 ? 0 : MathUtils.sin[yaw], cosModel = yaw == 0 ? 0 : MathUtils.cos[yaw];
		int scale = viewZoom * 512 >> 8, cx = viewWidth >> 1, cy = viewHeight >> 1;
		for (int v = 0; v < n; v++) {
			int x = vx[v], y = vy[v], z = vz[v], t;
			if (yaw != 0) {
				t = z * sinModel + x * cosModel >> 16;
				z = z * cosModel - x * sinModel >> 16;
				x = t;
			}
			x += sceneX;
			y += sceneY;
			z += sceneZ;
			t = z * sinYaw + x * cosYaw >> 16;
			z = z * cosYaw - x * sinYaw >> 16;
			x = t;
			t = y * cosPitch - z * sinPitch >> 16;
			z = y * sinPitch + z * cosPitch >> 16;
			if (z < 50) {
				glScreenX[v] = -5000;
			} else {
				glScreenX[v] = cx + scale * x / z;
				glScreenY[v] = cy + scale * t / z;
			}
		}
		glProjected(key, n, shown, glScreenX, glScreenY);
	}

	private static int[] glScreenX = new int[0], glScreenY = new int[0];
	private static int viewZoom = 256;

	/** This frame's hull for a render key (last frame's until this frame's scene is drawn), or null. */
	static java.awt.Shape hull(long key) {
		hullsWanted.put(key, client.loop);
		return hulls.get(key);
	}

	/** A Runnable for the game thread, as RuneLite's ClientThread.invokeLater. */
	/**
	 * Whether the scene draws this player (its list index; the local player is PlayerList.SELF), RuneLite's renderable draw
	 * listeners asked (the Entity Hider's): its model when drawingUI is false, its overheads when true.
	 */
	public static boolean shouldDrawPlayer(int index, boolean drawingUI) {
		if (!started || !net.runelite.client.callback.Hooks.active()) {
			return true;
		}
		AcademyPlayer p = rl.player(index == PlayerList.selfId ? PlayerList.SELF : index);
		return p == null || net.runelite.client.callback.Hooks.draw(p, drawingUI);
	}

	/** As shouldDrawPlayer, for the NPC at this list index. */
	public static boolean shouldDrawNpc(int index, boolean drawingUI) {
		if (!started || !net.runelite.client.callback.Hooks.active()) {
			return true;
		}
		net.runelite.api.NPC npc = rl.npc(index);
		return npc == null || net.runelite.client.callback.Hooks.draw(npc, drawingUI);
	}

	/** As shouldDrawPlayer, for a projectile. */
	public static boolean shouldDrawProjectile(ProjAnim p) {
		return !started || !net.runelite.client.callback.Hooks.active() || net.runelite.client.callback.Hooks.draw(AcademyRuneLiteClient.projectile(p), false);
	}

	public static void clientThreadLater(Runnable r) {
		clientThread.add(r);
	}

	/** The server's player update: a game tick, posted once the frame's packets are read. */
	public static void tick() {
		tickPending = true;
	}

	/** A stat packet: StatChanged, as RuneLite posts it. */
	public static void statChanged(int skill) {
		if (!RuneLite.isRunning() || skill < 0 || skill >= Skill.values().length) {
			return;
		}
		Skill s = Skill.values()[skill];
		RuneLite.eventBus().post(new StatChanged(s, rl.getSkillExperience(s), rl.getRealSkillLevel(s), rl.getBoostedSkillLevel(s)));
	}

	/** A container the world sent, once it has been sent whole: ItemContainerChanged. A change to one not held yet tells of its slots alone. */
	static void containerChanged(int id) {
		Inv inv = (Inv) Inv.objectContainerCache.get(id);
		if (RuneLite.isRunning() && inv != null && inv.whole) {
			RuneLite.eventBus().post(new net.runelite.api.events.ItemContainerChanged(id, rl.getItemContainer(id)));
		}
	}

	/** A varp the world set: VarbitChanged. */
	public static void varpChanged(int id, int value) {
		if (RuneLite.isRunning()) {
			RuneLite.eventBus().post(new net.runelite.api.events.VarbitChanged(id, value));
		}
	}

	/** An NPC's or player's overhead point as the scene places it (ScriptRunner.drawOverheads). */
	public interface Overhead {
		void drawn(PathingEntity entity, int x, int y);
	}

	/** The Overhead Debug plugin's, while it is on. */
	public static volatile Overhead overheads;

	static void overheadDrawn(PathingEntity entity, int x, int y) {
		Overhead o = overheads;
		if (o != null) {
			try {
				o.drawn(entity, x, y);
			} catch (RuntimeException e) { // a plugin's fault is not the frame's: its hook goes, said once
				overheads = null;
				e.printStackTrace();
			}
		}
	}

	/** After every MiniMenu.sort, while the menu is closed: MenuEntryAdded for each row, then the plugins' rows. */
	public static void menuBuilt() {
		if (!RuneLite.isRunning() || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		rl.menuStarted();
		for (int i = 0; i < MiniMenu.size; i++) {
			RuneLite.eventBus().post(new MenuEntryAdded(rl.new Entry(i)));
		}
		RuneLite.eventBus().post(new ClientTick()); // after the rows, as a plugin's rewrite of the menu needs them
		if (rl.resort) {
			rl.resort = false;
			MiniMenu.sort();
		}
		rl.flushMenu();
	}

	/** A key event, before the game has it: true when a plugin consumed it. */
	public static boolean keyEvent(java.awt.event.KeyEvent e) {
		if (AcademyPhoneSheet.typing()) { // a line typed into one of the phone's sheets: its keys are not the game's
			if (e.getID() == java.awt.event.KeyEvent.KEY_PRESSED) {
				AcademyPhoneSheet.key(e);
			}
			return true;
		}
		if (RuneLite.isRunning()) {
			if (e.getID() == java.awt.event.KeyEvent.KEY_PRESSED) {
				RuneLite.keyManager().processKeyPressed(e);
			} else if (e.getID() == java.awt.event.KeyEvent.KEY_RELEASED) {
				RuneLite.keyManager().processKeyReleased(e);
			} else {
				RuneLite.keyManager().processKeyTyped(e);
			}
		}
		return e.isConsumed();
	}

	/** A mouse press, before the game has it: true when a plugin consumed it. */
	public static boolean mousePressed(java.awt.event.MouseEvent e) {
		return RuneLite.isRunning() && RuneLite.mouseManager().processMousePressed(e).isConsumed();
	}

	/** A turn of the mouse wheel, before the game has it: true when a plugin (or the phone's sheet) consumed it. */
	static boolean mouseWheel(java.awt.event.MouseWheelEvent e) {
		return RuneLite.isRunning() && RuneLite.mouseManager().processMouseWheelMoved(e).isConsumed();
	}

	/** A mouse move, drag or release: RuneLite's mouse listeners see it (the game sees it too). */
	public static void mouseMotion(java.awt.event.MouseEvent e) {
		if (!RuneLite.isRunning()) {
			return;
		}
		switch (e.getID()) {
			case java.awt.event.MouseEvent.MOUSE_MOVED:
				RuneLite.mouseManager().processMouseMoved(e);
				break;
			case java.awt.event.MouseEvent.MOUSE_DRAGGED:
				RuneLite.mouseManager().processMouseDragged(e);
				break;
			case java.awt.event.MouseEvent.MOUSE_RELEASED:
				RuneLite.mouseManager().processMouseReleased(e);
				break;
			default:
		}
	}

	/** The canvas lost the keyboard: held hotkeys let go. */
	public static void focusLost() {
		if (RuneLite.isRunning()) {
			net.runelite.api.events.FocusChanged event = new net.runelite.api.events.FocusChanged();
			event.setFocused(false);
			RuneLite.eventBus().post(event);
		}
	}

	/** A line in the game's chat (Notifier). */
	public static void gameMessage(String text) {
		Chat.add(JagString.EMPTY, 0, JagString.of(text));
	}

	/** RuneLite's MessageNode.setValue for the line a ChatMessage has just told of: the newest line reading so reads this instead. */
	public static void replaceMessage(String from, String to) {
		for (int i = 0; i < Chat.messages.length && Chat.messages[i] != null; i++) {
			if (Chat.messages[i].toString().equals(from)) {
				Chat.messages[i] = JagString.of(to);
				Chat.transmitAt = InterfaceList.transmitTimer; // the chat box is laid out again
				return;
			}
		}
	}

	/** A chosen menu row; true when it was a plugin's own (its onClick runs). */
	public static boolean doAction(int i) {
		menuOptionClicked(i);
		return rl.doAction(i);
	}

	/** The scene was drawn (where its overheads are placed): the camera for Perspective, the viewport for overlays. */
	public static void sceneDrawn(int left, int top, int width, int height, int zoomH, int zoomV) {
		rl.sceneDrawn(left, top, width, height, zoomH, zoomV);
		hulls = hullsBuilding;
		AcademyOutline.sceneDrawn();
		if (client.loop % 50 == 0) { // asked for no more: stop building
			hullsWanted.values().removeIf(asked -> client.loop - asked > 50);
		}
		hullsBuilding = new java.util.HashMap<>();
		viewLeft = left;
		viewTop = top;
		viewWidth = width;
		viewHeight = height;
		viewZoom = zoomH;
	}

	public static void minimapDrawn(int x, int y, int width, int height) {
		rl.minimapDrawn(x, y, width, height);
	}

	/** In the viewport's draw: the overlays under the interfaces, clipped to the viewport. */
	public static void drawScene() {
		Graphics2D g = graphics();
		if (g == null) {
			return;
		}
		g.setClip(viewLeft, viewTop, viewWidth, viewHeight);
		RuneLite.renderOverlays(g, OverlayLayer.ABOVE_SCENE);
		RuneLite.renderOverlays(g, OverlayLayer.UNDER_WIDGETS);
		g.dispose();
		if (GlRenderer.enabled) {
			AcademyGlOverlay.present();
		}
	}

	/** After the interfaces, before the academy's windows and the right-click menu: the overlays over the interfaces, as RuneLite's sit under its menu. */
	public static void drawAboveWidgets() {
		draw(OverlayLayer.ABOVE_WIDGETS);
	}

	/** The frame is done, before it is shown: the overlays over everything, the menu too. */
	public static void drawOnTop() {
		draw(OverlayLayer.ALWAYS_ON_TOP);
		if (AcademyPhone.on) {
			AcademyPhoneWorlds.hopPicked();
		}
		if (AcademyPhoneSheet.up()) { // one of the phone's sheets (the plugin list, the world switcher), over all of it
			Graphics2D g = graphics(true);
			if (g != null) {
				AcademyPhoneSheet.draw(g, GameShell.canvasWidth, GameShell.canvasHeight);
				g.dispose();
				for (int i = 0; i < InterfaceList.rectangles; i++) {
					InterfaceList.rectangleRedraw[i] = true;
				}
			}
		}
	}

	/** One layer of overlays; then the whole frame is shown again, as the overlays are drawn over it. */
	private static void draw(OverlayLayer layer) {
		if (!RuneLite.hasOverlays(layer)) {
			return;
		}
		Graphics2D g = graphics();
		if (g == null) {
			return;
		}
		RuneLite.renderOverlays(g, layer);
		g.dispose();
		if (GlRenderer.enabled) {
			AcademyGlOverlay.present();
		}
		for (int i = 0; i < InterfaceList.rectangles; i++) {
			InterfaceList.rectangleRedraw[i] = true;
		}
	}

	/** Java2D over the software frame's own pixels (no copy), in HD over AcademyGlOverlay's layer; null before the game draws. */
	private static Graphics2D graphics() {
		return graphics(false);
	}

	/** The frame to draw on; [always]: on the login screen too (the phone's world switcher shows there). */
	private static Graphics2D graphics(boolean always) {
		if (!RuneLite.isRunning() || client.gameState != 30 && !always) {
			return null;
		}
		if (GlRenderer.enabled) {
			Graphics2D g = AcademyGlOverlay.graphics();
			if (g != null) {
				g.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
			}
			return g;
		}
		int[] pixels = SoftwareRaster.pixels;
		if (pixels == null) {
			return null;
		}
		int w = SoftwareRaster.width, h = pixels.length / Math.max(1, w);
		if (pixels != rasterPixels || raster == null || raster.getWidth() != w || raster.getHeight() != h) {
			DirectColorModel model = new DirectColorModel(24, 0xFF0000, 0xFF00, 0xFF);
			WritableRaster wr = Raster.createPackedRaster(new DataBufferInt(pixels, w * h), w, h, w, model.getMasks(), null);
			raster = new BufferedImage(model, wr, false, null);
			rasterPixels = pixels;
		}
		Graphics2D g = raster.createGraphics();
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
		return g;
	}

	/** The canvas moved or resized: the sidebar keeps the right edge. */
	public static void canvasResized() {
		if (started) {
			RuneLite.canvasResized();
		}
	}

	private AcademyRuneLite() {
	}

	/**
	 * A menu row was chosen (a left click is the top row): RuneLite's MenuOptionClicked, before it runs. A sub-menu's
	 * child runs from the slot just past the menu's last (AcademySubmenu.run).
	 */
	static void menuOptionClicked(int i) {
		if (RuneLite.isRunning() && i >= 0 && i <= MiniMenu.size && i < MiniMenu.ops.length) {
			RuneLite.eventBus().post(new net.runelite.api.events.MenuOptionClicked(rl.new Entry(i)));
		}
	}
	/** A line added to the chat (Chat.add): RuneLite's ChatMessage, on the game thread. */
	static void chatMessage(int type, JagString name, JagString message) {
		if (!RuneLite.isRunning() || message == null) {
			return;
		}
		String sender = name == null ? "" : name.toString();
		RuneLite.eventBus().post(new net.runelite.api.events.ChatMessage(net.runelite.api.ChatMessageType.of(type), sender,
			message.toString(), null, (int) (System.currentTimeMillis() / 1000)));
	}

	// the local player's animation and spotanim (and its start) at the last tick
	private static int lastSeq = -1, lastSpot = -1, lastSpotStart = -1;

	/** At a tick, before the NPCs: RuneLite's AnimationChanged and GraphicChanged for the local player. */
	private static void selfChanged() {
		rt4.Player self = PlayerList.self;
		if (self == null || client.gameState != 30) {
			return;
		}
		if (self.seqId != lastSeq) {
			lastSeq = self.seqId;
			net.runelite.api.events.AnimationChanged event = new net.runelite.api.events.AnimationChanged();
			event.setActor(rl.getLocalPlayer());
			RuneLite.eventBus().post(event);
		}
		if (self.spotAnimId != lastSpot || self.spotAnimStart != lastSpotStart) {
			lastSpot = self.spotAnimId;
			lastSpotStart = self.spotAnimStart;
			net.runelite.api.events.GraphicChanged event = new net.runelite.api.events.GraphicChanged();
			event.setActor(rl.getLocalPlayer());
			RuneLite.eventBus().post(event);
		}
	}

}
