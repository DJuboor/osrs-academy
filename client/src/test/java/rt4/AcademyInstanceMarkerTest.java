package rt4;

import static org.junit.Assert.assertEquals;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.awt.Color;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.GameState;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.plugins.groundmarkers.GroundMarkerConfig;
import net.runelite.client.plugins.groundmarkers.GroundMarkerPlugin;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** A tile marked in one copy of a map is marked in the next, wherever the world lays it. */
public class AcademyInstanceMarkerTest {
	private static final int ARENA = 7509, QUEEN = 7508; // Barbarian Assault's waves 1-9, and 10
	private final AcademyRuneLiteClient rl = AcademyRuneLite.rl;
	private final GroundMarkerPlugin plugin = new GroundMarkerPlugin();
	private final int[][][] chunksBefore = new int[4][13][13];
	private final int[] regionsBefore = LoginManager.regionBitPacked;
	private final int originX = Camera.originX, originY = Camera.originY, plane = Player.plane;
	private final int selectedX = AcademyRuneLite.selectedX, selectedY = AcademyRuneLite.selectedY;

	@Before
	public void thePluginWithItsSettingsInMemory() throws Exception {
		copy(Protocol.buildAreaChunks, chunksBefore);
		Map<String, String> saved = new HashMap<>();
		set("configManager", new ConfigManager(new EventBus(), new Gson()) {
			@Override
			public String getConfiguration(String group, String key) {
				return saved.get(group + "." + key);
			}

			@Override
			public void setConfiguration(String group, String key, String value) {
				saved.put(group + "." + key, value);
			}

			@Override
			public void unsetConfiguration(String group, String key) {
				saved.remove(group + "." + key);
			}
		});
		set("client", rl);
		set("gson", new GsonBuilder().registerTypeAdapter(Color.class, new TypeAdapter<Color>() {
			@Override
			public void write(JsonWriter out, Color color) throws IOException {
				out.value(color.getRGB());
			}

			@Override
			public Color read(JsonReader in) throws IOException {
				return new Color(in.nextInt(), true);
			}
		}).create());
		set("config", Proxy.newProxyInstance(GroundMarkerConfig.class.getClassLoader(), new Class<?>[]{GroundMarkerConfig.class}, (p, m, a) ->
			MethodHandles.privateLookupIn(GroundMarkerConfig.class, MethodHandles.lookup()).unreflectSpecial(m, GroundMarkerConfig.class).bindTo(p).invokeWithArguments(a)));
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = true;
		Player.plane = 0;
	}

	@After
	public void putBack() {
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
		copy(chunksBefore, Protocol.buildAreaChunks);
		LoginManager.regionBitPacked = regionsBefore;
		SceneGraph.dynamicMapRegion = false;
		Camera.originX = originX;
		Camera.originY = originY;
		Player.plane = plane;
		AcademyRuneLite.selectedX = selectedX;
		AcademyRuneLite.selectedY = selectedY;
		MiniMenu.size = 0;
		rl.menuStarted();
	}

	@Test
	public void theNextWavesArenaHasTheLastOnesMarkers() throws Exception {
		scene(ARENA, 64, 128, 2, 3, 0);
		click("Mark", 2 * 8 + 27, 3 * 8 + 18);
		assertEquals(List.of(new WorldPoint(64 + 27, 128 + 18, 0)), markers());

		scene(ARENA, 640, 1280, 4, 1, 0); // the next wave: another copy, the scene about another tile
		assertEquals(List.of(new WorldPoint(640 + 27, 1280 + 18, 0)), markers());

		scene(QUEEN, 64, 128, 2, 3, 0); // another map laid where the first arena was
		assertEquals(List.of(), markers());

		scene(ARENA, 64, 128, 2, 3, 0);
		click("Unmark", 2 * 8 + 27, 3 * 8 + 18);
		assertEquals(List.of(), markers());
	}

	@Test
	public void theMapItselfSharesThem() throws Exception {
		scene(ARENA, 64, 128, 2, 3, 0);
		click("Mark", 2 * 8 + 27, 3 * 8 + 18);
		SceneGraph.dynamicMapRegion = false;
		Camera.originX = (ARENA >> 8) << 6;
		Camera.originY = (ARENA & 255) << 6;
		loaded();
		assertEquals(List.of(new WorldPoint(Camera.originX + 27, Camera.originY + 18, 0)), markers());
	}

	@Test
	public void everyTileOfEveryTurnGoesBackToItsSource() {
		for (int turn = 0; turn < 4; turn++) {
			scene(ARENA, 64, 128, 2, 3, turn);
			for (int x = 0; x < 64; x++) {
				for (int y = 0; y < 64; y++) {
					WorldPoint tile = new WorldPoint(64 + x, 128 + y, 0);
					WorldPoint source = WorldPoint.fromLocalInstance(rl, LocalPoint.fromWorld(rl, tile.getX(), tile.getY()));
					assertEquals(ARENA, source.getRegionID());
					assertEquals(List.of(tile), rl.sceneCopies(source));
				}
			}
		}
	}

	/** Dungeoneering's unopened rooms: the world sends a chunk it has built nothing on as a copy of its own place. */
	@Test
	public void aMarkerOnceSavedByTheCopysOwnPlaceStaysOutOfTheVoid() throws Exception {
		String old = "[{\"regionId\":512,\"regionX\":30,\"regionY\":20,\"z\":0}]"; // region 512, where an arena's copy was once laid
		Field field = GroundMarkerPlugin.class.getDeclaredField("configManager");
		field.setAccessible(true);
		((ConfigManager) field.get(plugin)).setConfiguration("groundMarker", "region_512", old);

		scene(ARENA, 128, 0, 2, 3, 0);
		for (int i = 3; i < 8; i++) { // the arena's western chunks built, the rest of this floor not yet
			for (int j = 0; j < 8; j++) {
				Protocol.buildAreaChunks[0][2 + i][3 + j] = (128 / 8 + i) << 14 | j << 3;
			}
		}
		LoginManager.regionBitPacked = new int[]{ARENA, 512};
		loaded();
		assertEquals(List.of(), markers());

		click("Mark", 2 * 8 + 5, 3 * 8 + 6);
		assertEquals(List.of(new WorldPoint(128 + 5, 6, 0)), markers()); // the built part has its own
	}

	@Test
	public void outsideTheCopyATileIsItself() {
		scene(ARENA, 64, 128, 2, 3, 0);
		WorldPoint empty = new WorldPoint(Camera.originX, Camera.originY, 0), away = new WorldPoint(3200, 3200, 0);
		assertEquals(empty, rl.sceneSource(empty));
		assertEquals(away, rl.sceneSource(away));
	}

	/** A scene holding a copy of [region] at tile ([x], [y]), which is its chunk ([cx], [cy]), each chunk turned [turn] times. */
	private void scene(int region, int x, int y, int cx, int cy, int turn) {
		SceneGraph.dynamicMapRegion = true;
		Camera.originX = x - cx * 8;
		Camera.originY = y - cy * 8;
		LoginManager.regionBitPacked = new int[]{region};
		for (int[][] level : Protocol.buildAreaChunks) {
			for (int[] row : level) {
				java.util.Arrays.fill(row, -1);
			}
		}
		for (int i = 0; i < 8; i++) {
			for (int j = 0; j < 8; j++) {
				Protocol.buildAreaChunks[0][cx + i][cy + j] = ((region >> 8) * 8 + i) << 14 | ((region & 255) * 8 + j) << 3 | turn << 1;
			}
		}
		loaded();
	}

	private void loaded() {
		GameStateChanged event = new GameStateChanged();
		event.setGameState(GameState.LOGGED_IN);
		plugin.onGameStateChanged(event);
	}

	/** Shift + right-click on a scene tile, and the plugin's row [option]. */
	private void click(String option, int x, int y) throws Exception {
		AcademyRuneLite.selectedX = x;
		AcademyRuneLite.selectedY = y;
		MiniMenu.ops[0] = JagString.of("Walk here");
		MiniMenu.opBases[0] = JagString.of("");
		MiniMenu.actions[0] = MiniMenu.WALK_HERE;
		MiniMenu.keys[0] = 0;
		MiniMenu.size = 1;
		rl.menuStarted();
		plugin.onMenuEntryAdded(new MenuEntryAdded(rl.new Entry(0)));
		rl.flushMenu();
		for (int i = 0; i < MiniMenu.size; i++) {
			if (MiniMenu.ops[i].toString().equals(option)) {
				rl.doAction(i);
				Field queue = AcademyRuneLite.class.getDeclaredField("clientThread"); // a chosen row runs on the next loop
				queue.setAccessible(true);
				for (Runnable r; (r = (Runnable) ((java.util.Queue<?>) queue.get(null)).poll()) != null; ) {
					r.run();
				}
				return;
			}
		}
		throw new AssertionError("no " + option + " row");
	}

	private List<WorldPoint> markers() throws Exception {
		Method points = GroundMarkerPlugin.class.getDeclaredMethod("getPoints");
		points.setAccessible(true);
		List<WorldPoint> out = new ArrayList<>();
		for (Object marker : (List<?>) points.invoke(plugin)) {
			Method tile = marker.getClass().getDeclaredMethod("getWorldPoint");
			tile.setAccessible(true);
			out.add((WorldPoint) tile.invoke(marker));
		}
		return out;
	}

	private static void copy(int[][][] from, int[][][] to) {
		for (int z = 0; z < 4; z++) {
			for (int x = 0; x < 13; x++) {
				System.arraycopy(from[z][x], 0, to[z][x], 0, 13);
			}
		}
	}

	private void set(String field, Object value) throws Exception {
		Field f = GroundMarkerPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(plugin, value);
	}
}
