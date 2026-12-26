package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyItemOpsTest {
	@Test
	public void optionsComeFromTheParamsTheCacheToolWrites() {
		// opcode 249 as server/tools/cache Obj.withParams writes it: count, then per param string flag, key (3 bytes), value
		java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
		b.write(249);
		b.write(3);
		param(b, 451, "Edgeville");
		param(b, 453, "Draynor Village");
		param(b, 9451, "Karamja");
		b.write(0);
		ObjType obj = new ObjType();
		obj.decode(new Buffer(b.toByteArray()));

		JagString[] worn = AcademyItemOps.ops(obj, AcademyItemOps.WORN_PARAM);
		assertEquals("Edgeville", worn[0].toString());
		assertNull("a gap stays a gap", worn[1]);
		assertEquals("Draynor Village", worn[2].toString());
		assertEquals("Karamja", AcademyItemOps.ops(obj, AcademyItemOps.INVENTORY_PARAM)[0].toString());
		assertNull(AcademyItemOps.ops(new ObjType(), AcademyItemOps.WORN_PARAM)[0]);
	}

	@Test
	public void optionsPastTheEighthComeFromTheirOwnParams() {
		java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
		b.write(249);
		b.write(4);
		param(b, 9460, "Teleport>Yanille");
		param(b, 9491, "Recolour>Black");
		param(b, 9492, "Spellbook>Lunar");
		param(b, 9507, "Recolour>Rainbow");
		b.write(0);
		ObjType obj = new ObjType();
		obj.decode(new Buffer(b.toByteArray()));

		assertEquals("Teleport>Yanille", AcademyItemOps.ops(obj, AcademyItemOps.WORN_PARAM)[8].toString());
		assertEquals("Recolour>Black", AcademyItemOps.ops(obj, AcademyItemOps.INVENTORY_PARAM)[23].toString());
		assertNull(AcademyItemOps.ops(obj, AcademyItemOps.INVENTORY_PARAM)[8]);
		assertEquals("Spellbook>Lunar", AcademyItemOps.ops(obj, AcademyItemOps.WORN_PARAM)[24].toString());
		assertEquals("Recolour>Rainbow", AcademyItemOps.ops(obj, AcademyItemOps.INVENTORY_PARAM)[31].toString());
	}

	@Test
	public void noWornItemListsOperate() {
		Component equipment = new Component(), stats = new Component(), backpack = new Component();
		equipment.id = AcademyItemOps.EQUIPMENT;
		stats.id = AcademyItemOps.EQUIP_STATS;
		backpack.id = AcademyItemOps.BACKPACK;

		assertTrue(AcademyItemOps.hidesOperate(equipment, JagString.of("Operate")));
		assertTrue(AcademyItemOps.hidesOperate(stats, JagString.of("Operate")));
		assertFalse("Remove stays", AcademyItemOps.hidesOperate(equipment, JagString.of("Remove")));
		assertFalse("only worn", AcademyItemOps.hidesOperate(backpack, JagString.of("Operate")));
	}

	@Test
	public void gemAndHeartOptionsShowOnlyWhileSet() {
		JagString gem = JagString.of("Remove gem"), invigorate = JagString.of("Invigorate"), heart = JagString.of("Remove heart");
		JagString[] plain = {null, JagString.of("Get new task"), JagString.of("Teleport>Task master"), gem};
		int saved = VarpDomain.varp[AcademyItemOps.HELD_VARP];
		try {
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = 0;
			assertFalse(AcademyItemOps.shown(gem, plain) || AcademyItemOps.shown(invigorate, plain) || AcademyItemOps.shown(heart, plain));
			for (String op : new String[]{"Task master", "Teleport>Task master"}) {
				assertFalse("a plain helmet", AcademyItemOps.shown(JagString.of(op), plain));
				assertTrue("a ring in it", AcademyItemOps.shown(JagString.of(op), new JagString[]{null, JagString.of(op.replace("Task master", "Slayer Tower"))}));
			}
			assertFalse(AcademyItemOps.shown(null, plain));
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = AcademyItemOps.GEM_BIT;
			assertTrue(AcademyItemOps.shown(gem, plain));
			assertTrue("the gem set", AcademyItemOps.shown(JagString.of("Teleport>Task master"), plain));
			assertFalse(AcademyItemOps.shown(invigorate, plain) || AcademyItemOps.shown(heart, plain));
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = AcademyItemOps.HEART_BIT;
			assertTrue(AcademyItemOps.shown(invigorate, plain) && AcademyItemOps.shown(heart, plain));
			assertFalse(AcademyItemOps.shown(gem, plain));
		} finally {
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = saved;
		}
	}

	@Test
	public void noItemListsGetNewTaskWhereOnlyTheMastersGiveOne() {
		JagString task = JagString.of("Get new task");
		JagString[] gem = {JagString.of("Activate"), JagString.of("Check"), task, null, JagString.of("Drop")};
		int saved = VarpDomain.varp[AcademyItemOps.HELD_VARP];
		try {
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = 0;
			assertTrue(AcademyItemOps.shown(task, gem));
			assertSame("nothing to hide", gem, AcademyItemOps.listed(gem));
			assertNull(AcademyItemOps.listed(null));
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = AcademyItemOps.IN_PERSON_BIT;
			assertFalse(AcademyItemOps.shown(task, gem));
			assertArrayEquals(new JagString[]{gem[0], gem[1], null, null, gem[4]}, AcademyItemOps.listed(gem));
			assertSame("the item's own options stay", task, gem[2]);
		} finally {
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = saved;
		}
	}

	/** The Fire max cape's options (the server's Edits.kt maxCape(fire = true)), a few of each sub-menu, worn and in the backpack alike. */
	private static final String[] FIRE_MAX_CAPE = {"Teleport>Home & POH>Home", "Teleport>Guilds>Warriors' Guild", "Spellbook>Standard", "Spellbook>Ancient",
		"Ring of Life", "Scrolls>Fill", "Scrolls>Check", "Invigorate", "Remove heart", "Remove fire cape", "Recolour>Blue", "Recolour>Black"};

	private static ObjType cape(String name, String... ops) {
		java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
		if (ops.length > 0) {
			b.write(249);
			b.write(ops.length * 2);
			for (int i = 0; i < ops.length; i++) {
				param(b, AcademyItemOps.param(AcademyItemOps.WORN_PARAM, i), ops[i]);
				param(b, AcademyItemOps.param(AcademyItemOps.INVENTORY_PARAM, i), ops[i]);
			}
		}
		b.write(0);
		ObjType obj = new ObjType();
		obj.decode(new Buffer(b.toByteArray()));
		obj.name = JagString.of(name);
		obj.iops = new JagString[]{JagString.of("Wear"), null, null, null, JagString.of("Drop")};
		return obj;
	}

	/** The item's menu, worn or in the backpack, as the client builds and sorts it, then folds its sub-menus; with swaps, its left click swapped. */
	private static String menu(ObjType obj, boolean worn, java.util.Map<String, String> swaps) throws Exception {
		Component c = new Component();
		c.id = worn ? AcademyItemOps.EQUIPMENT : AcademyItemOps.BACKPACK;
		c.invOptions = worn ? new JagString[]{JagString.of("Remove"), JagString.of("Operate"), null, null, null} : null;
		MiniMenu.size = 1;
		MiniMenu.ops[0] = LocalizedText.CANCEL;
		MiniMenu.opBases[0] = JagString.EMPTY;
		MiniMenu.actions[0] = 1005;
		MiniMenu.addObjEntries(c, obj, 3, new ServerActiveProperties(worn ? 0 : 1 << 30 | 1 << 31, -1));
		MiniMenu.sort();
		AcademySubmenu.fold();
		if (swaps != null) {
			java.lang.reflect.Field f = AcademyMenu.class.getDeclaredField("swaps");
			f.setAccessible(true);
			f.set(null, swaps);
			AcademyMenu.swapLeftClick();
		}
		StringBuilder b = new StringBuilder();
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			b.append(MiniMenu.ops[i]).append(MiniMenu.actions[i] == AcademySubmenu.ACTION ? " >" : "").append(i > 0 ? ", " : "");
		}
		return b.toString();
	}

	@Test
	public void everyItemsMenuReadsFirstOptionActionsSubmenusThenTheRest() throws Exception {
		int saved = VarpDomain.varp[AcademyItemOps.HELD_VARP];
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = 0; // no heart in it: no Invigorate, no Remove heart
			ObjType fire = cape("Fire max cape", FIRE_MAX_CAPE);
			assertEquals("Remove, Ring of Life, Remove fire cape, Teleport >, Spellbook >, Scrolls >, Recolour >, Examine, Cancel", menu(fire, true, null));
			assertEquals("Wear, Ring of Life, Remove fire cape, Teleport >, Spellbook >, Scrolls >, Recolour >, Use, Drop, Examine, Cancel", menu(fire, false, null));
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = AcademyItemOps.HEART_BIT;
			assertEquals("Remove, Ring of Life, Invigorate, Remove heart, Remove fire cape, Teleport >, Spellbook >, Scrolls >, Recolour >, Examine, Cancel", menu(fire, true, null));
			assertEquals("Teleport's children in param order", " > #Home & POH; Home; #Guilds; Warriors' Guild;", AcademySubmenu.describe(MiniMenu.size - 6));
			assertEquals("an item without academy options reads as 530's", "Wear, Use, Drop, Examine, Cancel", menu(cape("Max hood"), false, null));
		} finally {
			VarpDomain.varp[AcademyItemOps.HELD_VARP] = saved;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
			MiniMenu.size = 0;
		}
	}

	@Test
	public void theLeftClickIsTheFirstOptionUnlessSwapped() throws Exception {
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Font font = Fonts.b12Full;
		int canvasW = GameShell.canvasWidth, canvasH = GameShell.canvasHeight;
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			ObjType max = cape("Max cape", FIRE_MAX_CAPE);
			assertTrue("unswapped: Wear", menu(max, false, new java.util.TreeMap<>()).startsWith("Wear, Ring of Life, "));
			assertEquals(47, MiniMenu.actions[MiniMenu.size - 1]); // the obj's op 1

			java.util.Map<String, String> swaps = new java.util.TreeMap<>();
			swaps.put("max cape", "Teleport");
			assertTrue("swapped: Teleport", menu(max, false, swaps).startsWith("Teleport >, Wear, Ring of Life, "));
			byte[] metrics = new byte[257];
			java.util.Arrays.fill(metrics, (byte) 6);
			Fonts.b12Full = new SoftwareFont(metrics);
			GameShell.canvasWidth = 765;
			GameShell.canvasHeight = 503;
			int top = MiniMenu.size - 1;
			assertTrue("the left click is the group's", AcademySubmenu.doAction(top));
			assertTrue("its sub-menu opens on its own", Cs1ScriptRunner.isMenuOpen && AcademySubmenu.alone && AcademySubmenu.open == top);
		} finally {
			java.lang.reflect.Field f = AcademyMenu.class.getDeclaredField("swaps");
			f.setAccessible(true);
			f.set(null, null);
			AcademySubmenu.open = -1;
			AcademySubmenu.alone = false;
			Fonts.b12Full = font;
			GameShell.canvasWidth = canvasW;
			GameShell.canvasHeight = canvasH;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
			MiniMenu.size = 0;
		}
	}

	private static void param(java.io.ByteArrayOutputStream b, int key, String value) {
		b.write(1);
		b.write(key >> 16);
		b.write(key >> 8);
		b.write(key);
		byte[] text = value.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
		b.write(text, 0, text.length);
		b.write(0);
	}
}
