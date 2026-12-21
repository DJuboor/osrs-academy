package rt4;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Field;
import net.runelite.api.MenuAction;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.game.NpcUtil;
import net.runelite.client.plugins.npchighlight.NpcIndicatorsPlugin;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Shift-click on a Daemonheim monster marks the monster, not the tile under it; elsewhere the menu is RuneLite's. */
public class AcademyDungeonMarkTest {
	private static final int INDEX = 7;
	private final AcademyRuneLiteClient rl = AcademyRuneLite.rl;
	private final NpcIndicatorsPlugin plugin = new NpcIndicatorsPlugin();
	private final NpcType type = new NpcType();
	private final HashTable open = InterfaceList.openInterfaces;

	@Before
	public void aMonsterUnderTheCursorWithShiftHeld() throws Exception {
		set("client", rl);
		set("npcUtil", new NpcUtil());
		type.id = 19000;
		type.name = JagString.of("Ramokee skinweaver");
		type.combatLevel = 60;
		Npc npc = new Npc();
		npc.type = type;
		rl.sceneNpcs.put(INDEX, new AcademyNpc(npc, INDEX));
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = true;
	}

	@After
	public void putBack() {
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
		rl.sceneNpcs.remove(INDEX);
		InterfaceList.openInterfaces = open;
		AcademyDungeonKeys.update();
		MiniMenu.size = 0;
	}

	@Test
	public void onAFloorTheShiftClickIsMarkOnTheMonster() {
		onFloor(true);
		assertEquals("Mark Ramokee skinweaver", leftClick());
	}

	@Test
	public void aFriendlyNpcKeepsTheTile() {
		onFloor(true);
		type.combatLevel = 0; // the Smuggler
		assertEquals("Mark Tile", leftClick());
	}

	@Test
	public void offAFloorItIsTheTile() {
		onFloor(false);
		assertEquals("Mark Tile", leftClick());
	}

	/** The menu's top row once Examine and Walk here have been through the plugins, the ground marker's row on Walk here's turn. */
	private String leftClick() {
		row(0, 1005, "Cancel", "", 0);
		row(1, MiniMenu.NPC_EXAMINE, "Examine", "Ramokee skinweaver", INDEX);
		row(2, MiniMenu.WALK_HERE, "Walk here", "", 0);
		MiniMenu.size = 3;
		rl.menuStarted();
		for (int i = 0; i < 3; i++) {
			plugin.onMenuEntryAdded(new MenuEntryAdded(rl.new Entry(i)));
			if (i == 2) {
				rl.createMenuEntry(-1).setOption("Mark").setTarget("Tile").setType(MenuAction.RUNELITE);
			}
		}
		plugin.onClientTick(new ClientTick());
		rl.flushMenu();
		int top = MiniMenu.size - 1;
		return MiniMenu.ops[top] + " " + MiniMenu.opBases[top];
	}

	private static void row(int i, int action, String op, String target, long key) {
		MiniMenu.ops[i] = JagString.of(op);
		MiniMenu.opBases[i] = JagString.of(target);
		MiniMenu.actions[i] = (short) action;
		MiniMenu.keys[i] = key;
	}

	private static void onFloor(boolean on) {
		InterfaceList.openInterfaces = new HashTable(8);
		if (on) {
			ComponentPointer p = new ComponentPointer();
			p.interfaceId = AcademyDungeonKeys.IFACE;
			InterfaceList.openInterfaces.put(p, 1);
		}
		AcademyDungeonKeys.update();
	}

	private void set(String field, Object value) throws Exception {
		Field f = NpcIndicatorsPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(plugin, value);
	}
}
