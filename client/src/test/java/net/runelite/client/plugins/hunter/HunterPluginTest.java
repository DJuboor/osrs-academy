package net.runelite.client.plugins.hunter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.plugins.hunter.HunterTrap.State;
import org.junit.Before;
import org.junit.Test;

public class HunterPluginTest
{
	private static final String HUNTER = "../server/src/main/content/skill/hunter/";
	private static final WorldPoint TILE = new WorldPoint(2525, 2915, 0);
	private static final int SNARE = 19175, BOULDER = 19205, DEADFALL = 19206, YOUNG_TREE = 19679, BENT_TREE = 19678, NET = 19651;

	private final HunterPlugin plugin = new HunterPlugin();
	private final Map<WorldPoint, Integer> scene = new HashMap<>();
	private WorldPoint player = TILE;
	private int baseX = 2480, plane;

	@Before
	public void setUp() throws Exception
	{
		Player local = (Player) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Player.class}, (p, m, a) ->
			m.getName().equals("getWorldLocation") ? player : null);
		Client client = (Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Client.class}, (p, m, a) ->
		{
			switch (m.getName())
			{
				case "getLocalPlayer":
					return local;
				case "getBaseX":
					return baseX;
				case "getBaseY":
					return 2880;
				case "getPlane":
					return plane;
				case "getTileObjects":
					Integer id = scene.get(new WorldPoint(baseX + (int) a[0], 2880 + (int) a[1], plane));
					return id == null ? List.of() : List.of(object(id));
				default:
					throw new UnsupportedOperationException(m.getName());
			}
		});
		Field field = HunterPlugin.class.getDeclaredField("client");
		field.setAccessible(true);
		field.set(plugin, client);
		tick(5);
	}

	private static TileObject object(int id)
	{
		return (TileObject) Proxy.newProxyInstance(TileObject.class.getClassLoader(), new Class[]{TileObject.class}, (p, m, a) ->
			m.getName().equals("getId") ? id : null);
	}

	private void tick(int times)
	{
		for (int i = 0; i < times; i++)
		{
			plugin.onGameTick(new GameTick());
		}
	}

	private void settingUp()
	{
		ChatMessage message = new ChatMessage();
		message.setType(ChatMessageType.GAMEMESSAGE);
		message.setMessage(HunterPlugin.SETTING_UP);
		plugin.onChatMessage(message);
	}

	/** A trap laid on the player's tile, who steps west as it appears. */
	private void lay(int id)
	{
		settingUp();
		tick(3);
		scene.put(player, id);
		player = player.dx(-1);
		tick(1);
	}

	private State state(WorldPoint tile)
	{
		HunterTrap trap = plugin.getTraps().get(tile);
		return trap == null ? null : trap.getState();
	}

	@Test
	public void aSnareIsFollowedFromLayingToDismantling()
	{
		lay(SNARE);
		assertEquals(State.OPEN, state(TILE));
		scene.put(TILE, 19179);
		tick(1);
		assertEquals(State.TRANSITION, state(TILE));
		scene.put(TILE, 19180);
		tick(1);
		assertEquals(State.FULL, state(TILE));
		scene.remove(TILE);
		tick(1);
		assertTrue(plugin.getTraps().isEmpty());
	}

	@Test
	public void anotherHuntersTrapIsNotThePlayers()
	{
		scene.put(TILE, SNARE); // under the player, who set nothing up
		tick(1);
		settingUp(); // and stands there still as they start on their own
		tick(2);
		assertTrue(plugin.getTraps().isEmpty());
		scene.put(TILE.dx(2), SNARE); // laid beside them meanwhile
		tick(1);
		assertTrue(plugin.getTraps().isEmpty());
	}

	@Test
	public void aDeadfallIsGoneWhenItsBoulderIsBack()
	{
		WorldPoint boulder = TILE.dx(2);
		scene.put(boulder, BOULDER);
		tick(1);
		settingUp();
		scene.put(boulder, DEADFALL);
		tick(1);
		assertEquals(State.OPEN, state(boulder));
		scene.put(boulder, BOULDER);
		tick(1);
		assertNull(state(boulder));
	}

	@Test
	public void aNetTrapShowsItsTreesStateOnTheNet()
	{
		WorldPoint tree = TILE.dy(1);
		scene.put(TILE.dy(-1), BENT_TREE + 1000);
		scene.put(tree, BENT_TREE);
		lay(NET);
		assertEquals(Set.of(tree), plugin.getTraps().keySet());
		assertEquals(TILE, plugin.getTraps().get(tree).getWorldLocation());
		scene.remove(TILE); // the net leaves its tile as a lizard walks in
		scene.put(tree, 19674);
		tick(1);
		assertEquals(State.TRANSITION, state(tree));
		scene.put(tree, 19675);
		tick(1);
		assertEquals(State.FULL, state(tree));
		scene.put(tree, YOUNG_TREE);
		tick(1);
		assertNull(state(tree));
	}

	@Test
	public void aTrapOutlastsAMapLoadAndAnotherFloor()
	{
		lay(SNARE);
		baseX += 8;
		int snare = scene.remove(TILE);
		tick(2);
		scene.put(TILE, snare);
		tick(5);
		assertEquals(State.OPEN, state(TILE));
		plane = 1;
		tick(5);
		plane = 0;
		assertEquals(State.OPEN, state(TILE));
		baseX += 200; // far away: kept, as the world keeps it
		tick(5);
		assertEquals(State.OPEN, state(TILE));
	}

	@Test
	public void loggingOutTakesTheTrapsDown()
	{
		lay(SNARE);
		GameStateChanged event = new GameStateChanged();
		event.setGameState(GameState.LOGIN_SCREEN);
		plugin.onGameStateChanged(event);
		assertTrue(plugin.getTraps().isEmpty());
	}

	@Test
	public void theTimerIsTheWorlds()
	{
		Instant laid = Instant.EPOCH;
		Instant half = laid.plus(HunterTrap.trapTime().dividedBy(2));
		HunterTrap failed = new HunterTrap(TILE, laid);
		assertEquals(0.5, failed.getTrapTimeRelative(half), 1e-6);
		failed.setState(State.TRANSITION, half);
		failed.setState(State.EMPTY, half);
		assertEquals("four ticks more, once, and no new minute", 0.46, failed.getTrapTimeRelative(half), 1e-6);
		HunterTrap caught = new HunterTrap(TILE, laid);
		caught.setState(State.TRANSITION, half);
		caught.setState(State.FULL, half);
		assertEquals("a new minute from a catch", 0, caught.getTrapTimeRelative(half), 1e-6);
		assertEquals(1, caught.getTrapTimeRelative(half.plusSeconds(600)), 0);
	}

	/** The world's own tables: a trap or creature added there must be added here. */
	@Test
	public void theLocsAreTheWorlds() throws IOException
	{
		Map<Integer, State> world = new HashMap<>();
		String traps = read("Traps.java");
		traps = traps.substring(0, traps.indexOf("private final List<TrapHook>"));
		for (String trap : traps.split("(?m)^\\t(?=[A-Z_]+\\(new )"))
		{
			if (trap.startsWith("RABBIT_SNARE") || !trap.contains("TrapNode("))
			{
				continue; // RuneLite follows no rabbit snares
			}
			Matcher setting = Pattern.compile("new TrapSetting\\(\\d+, new int\\[\\] \\{ (\\d+) }, new int\\[\\] \\{[^}]*}, \"lay\", (\\d+)").matcher(trap);
			if (setting.find())
			{
				world.put(Integer.parseInt(setting.group(1)), State.OPEN);
				world.put(Integer.parseInt(setting.group(2)), State.EMPTY);
			}
			Matcher node = Pattern.compile("new TrapNode\\(new int\\[\\] \\{[^}]*}, \\d+, [\\d.]+, new int\\[\\] \\{ ([-\\d, ]+) }").matcher(trap);
			while (node.find())
			{
				String[] ids = node.group(1).split(", ");
				for (int i = 0; i < ids.length; i++)
				{
					world.put(Integer.parseInt(ids[i]), i == ids.length - 1 ? State.FULL : State.TRANSITION);
				}
			}
		}
		world.remove(-1); // the magic box has no loc for an imp on its way in
		Matcher box = Pattern.compile("new int\\[\\] \\{ (\\d+), (\\d+) }, rewards").matcher(read("BoxTrapNode.java"));
		assertTrue(box.find());
		world.put(Integer.parseInt(box.group(1)), State.TRANSITION);
		world.put(Integer.parseInt(box.group(2)), State.FULL);
		Matcher magic = Pattern.compile("super\\(10025, new int\\[\\] \\{ (\\d+) }, new int\\[\\] \\{[^}]*}, \"activate\", (\\d+)").matcher(read("MagicBoxSetting.java"));
		assertTrue(magic.find());
		world.put(Integer.parseInt(magic.group(1)), State.OPEN);
		world.put(Integer.parseInt(magic.group(2)), State.EMPTY);
		Matcher deadfall = Pattern.compile("new int\\[\\] \\{ (\\d+), (\\d+) },\\s*new int\\[\\] \\{ 10138").matcher(read("DeadfallSetting.java"));
		assertTrue(deadfall.find());
		world.put(Integer.parseInt(deadfall.group(1)), State.OPEN);
		world.put(Integer.parseInt(deadfall.group(2)), State.OPEN);

		Set<Integer> laid = new TreeSet<>();
		Matcher net = Pattern.compile("[A-Z]+\\((\\d+), (\\d+), (\\d+), (\\d+), (\\d+), (\\d+), (\\d+)\\)[,;]").matcher(read("NetTrapSetting.java"));
		while (net.find())
		{
			world.put(Integer.parseInt(net.group(2)), State.OPEN);
			world.put(Integer.parseInt(net.group(3)), State.TRANSITION);
			world.put(Integer.parseInt(net.group(4)), State.EMPTY);
			world.put(Integer.parseInt(net.group(5)), State.TRANSITION);
			world.put(Integer.parseInt(net.group(6)), State.FULL);
			assertEquals(Integer.parseInt(net.group(2)), TrapObjects.treeOf(Integer.parseInt(net.group(7))));
			laid.add(Integer.parseInt(net.group(7)));
		}
		assertEquals(5, laid.size());
		assertEquals(world, TrapObjects.states());
		assertFalse(TrapObjects.states().containsKey(BOULDER));
		assertTrue(read("TrapCreatePulse.java").contains("\"" + HunterPlugin.SETTING_UP + "\""));
		assertTrue(read("TrapWrapper.java").contains("this.ticks = GameWorld.getTicks() + (100);"));
	}

	private static String read(String file) throws IOException
	{
		return new String(Files.readAllBytes(Paths.get(HUNTER + file)));
	}
}
