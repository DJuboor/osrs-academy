package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademySlayerRewardsTest {
	private static final String RING = "G|13281:0|Ring bling|Learn to craft rings of slaying.|0|0|c||<col=ff0000>300 points</col>";
	private static final String POUCH = "G|g0:1|Rune pouch|Next: Holds four types of rune.|3|1||"
		+ "g0:1^Rune pouch^Holds three types.^600 points~g0:2^Divine rune pouch^Holds four types.^300 points~g0:3^Rune collector^Collects.^300 points|300 points";
	private static final String LOST = "G|g1:2|Large herb sack|You no longer have it.|4|2|d|g1:1^a^b^1~g1:2^a^b^1~g1:3^a^b^1~g1:4^a^b^1";
	private static final String CAP = "C|4162:0|Gargoyle smasher|Smash gargoyles.|0|0|c||120 points";

	@Test
	public void worldsComponentsAreWhereItLooks() {
		Component[] all = AcademySlayerRewards.build(900);
		for (int id = AcademySlayerRewards.CLOSE; id < AcademySlayerRewards.VISUALS; id++) {
			assertNotNull("164:" + id, all[id]);
			assertEquals(164 << 16 | id, all[id].id);
		}
		assertEquals("Unlock", all[AcademySlayerRewards.ENTRY].ops[0].toString());
		assertEquals("Reclaim", all[AcademySlayerRewards.RECLAIM + 23].ops[0].toString());
		assertEquals(4, all[AcademySlayerRewards.ENTRY_DATA + 23].type);
		assertEquals(5, all[AcademySlayerRewards.BUY].ops.length);
		assertEquals("Buy-50", all[AcademySlayerRewards.BUY + 9].ops[4].toString());
		assertEquals("Unblock", all[AcademySlayerRewards.blocked(7)].ops[0].toString());
		assertEquals(5, all[AcademySlayerRewards.BUY_ICON + 9].type);
		for (int id : AcademySlayerRewards.RETIRED) {
			assertTrue("Task storage's, removed: 164:" + id, all[id].hidden);
		}
	}

	@Test
	public void blockSkillShowsOnlyForTheSkillingMaster() {
		Component[] all = AcademySlayerRewards.build(900);
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 3);
		assertTrue("the Slayer master's has none", all[AcademySlayerRewards.BLOCK_SKILL].hidden);
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 3 | AcademySlayerRewards.SKILLING);
		assertFalse(all[AcademySlayerRewards.BLOCK_SKILL].hidden);
		assertEquals("Block skill", all[AcademySlayerRewards.BLOCK_SKILL].ops[0].toString());
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 3 | AcademySlayerRewards.SKILLING | AcademySlayerRewards.CONFIRMING);
		assertTrue("the confirm box is modal", all[AcademySlayerRewards.BLOCK_SKILL].hidden);
	}

	@Test
	public void entriesAreLaidOutUnderTheirHeadersTwoToARow() {
		Component[] all = AcademySlayerRewards.build(900);
		all[AcademySlayerRewards.ENTRY_DATA].text = JagString.of(RING);
		all[AcademySlayerRewards.ENTRY_DATA + 1].text = JagString.of(POUCH);
		all[AcademySlayerRewards.ENTRY_DATA + 2].text = JagString.of(LOST);
		all[AcademySlayerRewards.ENTRY_DATA + 3].text = JagString.of(CAP);
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED);
		Component ring = up(all, AcademySlayerRewards.ENTRY, 1), pouch = up(all, AcademySlayerRewards.ENTRY + 1, 1);
		Component lost = up(all, AcademySlayerRewards.ENTRY + 2, 1), cap = up(all, AcademySlayerRewards.ENTRY + 3, 1);
		assertEquals("Gear's header first", AcademySlayerRewards.HEADER_H + 2, ring.y);
		assertEquals(ring.y, pouch.y);
		assertEquals(AcademySlayerRewards.PANEL_W + AcademySlayerRewards.PANEL_GAP, pouch.x);
		assertEquals(0, lost.x);
		assertTrue("Capabilities start a row of their own, under their header", cap.y >= lost.y + AcademySlayerRewards.PANEL_H + AcademySlayerRewards.HEADER_H);
		assertTrue(up(all, AcademySlayerRewards.ENTRY + 4, 1).hidden);
		assertFalse("a lost gear offers Reclaim", all[AcademySlayerRewards.RECLAIM + 2].hidden);
		assertTrue("and not Unlock", all[AcademySlayerRewards.ENTRY + 2].hidden);
		assertTrue(all[AcademySlayerRewards.RECLAIM + 1].hidden);
		assertFalse(all[AcademySlayerRewards.ENTRY + 1].hidden);
	}

	@Test
	public void entriesParseTheirTiersAndPath() {
		AcademySlayerRewards.Entry e = new AcademySlayerRewards.Entry(POUCH);
		assertTrue(e.gear);
		assertEquals(3, e.tiers);
		assertEquals(1, e.have);
		assertEquals(3, e.path.length);
		assertEquals("Divine rune pouch", e.path[1][1]);
		assertEquals("300 points", e.path[2][3]);
		assertEquals("the price is a field of its own", "300 points", e.price);
		assertFalse(e.maxed());
		assertTrue(new AcademySlayerRewards.Entry(LOST).dark);
		assertTrue(new AcademySlayerRewards.Entry(RING.replace("|0|c|", "|1|c|")).maxed());
		assertEquals(30731, AcademyObjIcons.gearSprite(1, 2));
		assertEquals("a tier past the last is the last", 30752, AcademyObjIcons.gearSprite(8, 9));
	}

	@Test
	public void showsTheTabAndTheConfirmBoxAndTheShopHasNoTabs() {
		Component[] all = AcademySlayerRewards.build(900);
		all[AcademySlayerRewards.BUY_PRICE].text = JagString.of("75");
		all[AcademySlayerRewards.BUY_ICON].objId = 13281;
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 2);
		assertTrue("the Unlock page is hidden on Buy", up(all, AcademySlayerRewards.ENTRY, 3).hidden);
		assertFalse(up(all, AcademySlayerRewards.BUY, 2).hidden);
		assertFalse(up(all, AcademySlayerRewards.BUY, 1).hidden);
		assertTrue(up(all, AcademySlayerRewards.BUY + 1, 1).hidden);
		Component box = up(all, AcademySlayerRewards.CONFIRM, 2);
		assertTrue(box.hidden);
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 2 | AcademySlayerRewards.CONFIRMING);
		assertFalse(box.hidden);
		assertTrue("the box is modal", all[AcademySlayerRewards.BUY].hidden);
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 2 | AcademySlayerRewards.SKILLING);
		assertFalse("the skilling mode keeps its tabs", all[AcademySlayerRewards.TAB].hidden);
		assertFalse("and the tab's page", up(all, AcademySlayerRewards.BUY, 2).hidden);
	}

	@Test
	public void blockSlotsShowWhatTheyHold() {
		Component[] all = AcademySlayerRewards.build(900);
		all[AcademySlayerRewards.blockedName(0)].text = JagString.of("Abyssal demon");
		all[AcademySlayerRewards.blockedName(1)].text = JagString.of("<col=9f9f9f>Empty</col>");
		all[AcademySlayerRewards.blockedName(7)].text = JagString.of("<col=9f9f9f>Requires 146 quest points</col>");
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 3);
		assertFalse(all[AcademySlayerRewards.blocked(0)].hidden);
		assertTrue("Empty can't be unblocked", all[AcademySlayerRewards.blocked(1)].hidden);
		assertFalse("but shows its button, as OSRS's", up(all, AcademySlayerRewards.blocked(1), 1).hidden);
		assertTrue(up(all, AcademySlayerRewards.blocked(7), 1).hidden);
	}

	@Test
	public void textStandsClearOfTheIconAndThePriceHasALineOfItsOwn() {
		Component[] all = AcademySlayerRewards.build(900);
		all[AcademySlayerRewards.ENTRY_DATA].text = JagString.of(RING);
		all[AcademySlayerRewards.ENTRY_DATA + 1].text = JagString.of(POUCH);
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED);
		for (int i = 0; i < 2; i++) {
			int iconRight = AcademySlayerRewards.cellIcon[i].x + AcademySlayerRewards.cellIcon[i].width;
			assertTrue("name clear of the icon", AcademySlayerRewards.cellName[i].x >= iconRight + AcademySlayerRewards.PAD);
			assertEquals("description lined up with the name", AcademySlayerRewards.cellName[i].x, AcademySlayerRewards.cellDesc[i].x);
			assertTrue("description above the price", AcademySlayerRewards.cellDesc[i].y + AcademySlayerRewards.cellDesc[i].height <= AcademySlayerRewards.cellPrice[i].y);
		}
		Component check = AcademySlayerRewards.cellCheck[0];
		assertTrue("the checkbox beside the name, not on it", check.x >= AcademySlayerRewards.cellName[0].x + AcademySlayerRewards.cellName[0].width);
		AcademySlayerRewards.path(new AcademySlayerRewards.Entry(POUCH));
		assertTrue("the count under the title", AcademySlayerRewards.hoverCount.y >= AcademySlayerRewards.hoverTitle.y + 14);
		for (int t = 0; t < 3; t++) {
			Component name = AcademySlayerRewards.hoverNames[t], cost = AcademySlayerRewards.hoverCosts[t], text = AcademySlayerRewards.hoverTexts[t];
			assertTrue("price or Unlocked under the name", cost.y >= name.y + 14);
			assertTrue("what it does under the price", text.y >= cost.y + 14);
		}
	}

	@Test
	public void extendsFillUnlocksListWithNoHeaderAndScroll() {
		Component[] all = AcademySlayerRewards.build(900);
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 1);
		assertTrue("Slayer's Extend: no entries, the list stays hidden", up(all, AcademySlayerRewards.ENTRY, 3).hidden);
		for (int i = 0; i < 11; i++) { // the skilling mode's: one a skill
			all[AcademySlayerRewards.ENTRY_DATA + i].text = JagString.of("E|1275:0|I'd like more Runecrafting|Runecrafting tasks are half as long again.|0|0|c||<col=ff0000>100 points</col>");
		}
		AcademySlayerRewards.show(AcademySlayerRewards.HANDLED | 1 | AcademySlayerRewards.SKILLING);
		Component first = up(all, AcademySlayerRewards.ENTRY, 1), last = up(all, AcademySlayerRewards.ENTRY + 10, 1);
		Component list = all[first.overlayer & 0xFFFF];
		assertFalse("the list shows on Extend", up(all, AcademySlayerRewards.ENTRY, 3).hidden);
		assertEquals("no header above them", 2, first.y);
		assertEquals("two to a row: the 11th starts the sixth", 5 * (AcademySlayerRewards.PANEL_H + AcademySlayerRewards.PANEL_GAP) + 2, last.y);
		assertEquals(0, last.x);
		assertTrue("taller than the view: it scrolls", list.scrollMaxV > AcademySlayerRewards.CONTENT_H);
		assertTrue(list.scrollMaxV >= last.y + last.height);
		assertFalse(all[AcademySlayerRewards.ENTRY + 10].hidden);
	}

	/** A font from the cache's metrics (fonts/<name>.metrics, archive 13): its glyph widths and line height. */
	private static Font metrics(String name) throws java.io.IOException {
		try (java.io.InputStream in = AcademySlayerRewardsTest.class.getResourceAsStream("/fonts/" + name + ".metrics")) {
			return new SoftwareFont(in.readAllBytes());
		}
	}

	/**
	 * Every Slayer and Skilling reward panel the world sends (academy-rewards-cells.txt: each entry at every tier, owned and
	 * not, lost, and the skilling mode's extends, as the world's entryData writes them), laid out with the window's
	 * fonts: the name on its line left of the check or tier circles, uncut; the description in its two lines above the
	 * price, uncut; the price on its line.
	 */
	@Test
	public void everyRewardPanelsTextFitsWithTheWindowsFonts() throws java.io.IOException {
		Font p11 = Fonts.p11Full, p12 = Fonts.p12Full;
		try {
			Fonts.p11Full = metrics("p11_full");
			Fonts.p12Full = metrics("p12_full");
			Component[] all = AcademySlayerRewards.build(900);
			java.util.List<String> cells;
			try (java.io.InputStream in = AcademySlayerRewardsTest.class.getResourceAsStream("/academy-rewards-cells.txt")) {
				cells = java.util.Arrays.asList(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n"));
			}
			assertTrue("every panel, both modes", cells.size() > 60);
			for (String data : cells) {
				all[AcademySlayerRewards.ENTRY_DATA].text = JagString.of(data);
				AcademySlayerRewards.show(AcademySlayerRewards.HANDLED);
				AcademySlayerRewards.Entry e = new AcademySlayerRewards.Entry(data);
				Component name = AcademySlayerRewards.cellName[0], desc = AcademySlayerRewards.cellDesc[0], price = AcademySlayerRewards.cellPrice[0];
				Font nameFont = name.font == Sprites.p11FullId ? Fonts.p11Full : Fonts.p12Full;
				assertEquals("name uncut: " + data, e.name, name.text.toString());
				assertTrue("name in its box: " + data, nameFont.getStringWidth(name.text) <= name.width);
				int right = e.check ? AcademySlayerRewards.cellCheck[0].x : e.tiers > 0 ? AcademySlayerRewards.PANEL_W - 4 - e.tiers * (AcademySlayerRewards.CIRCLE + 2) : AcademySlayerRewards.PANEL_W;
				assertTrue("name clear of the check or circles: " + data, name.x + name.width <= right);
				assertEquals("description uncut: " + data, e.desc, desc.text.toString());
				int lines = Fonts.p11Full.getParagraphLineCount(desc.text, desc.width);
				assertTrue("description in its two lines: " + data, lines <= AcademySlayerRewards.DESC_LINES && lines * Fonts.p11Full.lineHeight <= desc.height);
				assertTrue("description above the price: " + data, desc.y + desc.height <= price.y);
				assertTrue("price on its line: " + data, Fonts.p11Full.getStringWidth(JagString.of(e.price)) <= price.width);
			}
			String longer = "A description of the world's that runs well past the two lines a panel has for it, so it is cut short.";
			all[AcademySlayerRewards.ENTRY_DATA].text = JagString.of("C|4162:0|Long|" + longer + "|0|0|c||10 points");
			AcademySlayerRewards.show(AcademySlayerRewards.HANDLED);
			Component desc = AcademySlayerRewards.cellDesc[0];
			assertTrue("a longer one is cut short", desc.text.toString().endsWith("..."));
			assertTrue(Fonts.p11Full.getParagraphLineCount(desc.text, desc.width) <= AcademySlayerRewards.DESC_LINES);
		} finally {
			Fonts.p11Full = p11;
			Fonts.p12Full = p12;
		}
	}

	@Test
	public void layoutFitsTheWindow() {
		Component[] all = AcademySlayerRewards.build(900);
		Component lastCell = up(all, AcademySlayerRewards.BUY + AcademySlayerRewards.BUYS - 1, 1);
		assertTrue(lastCell.x + lastCell.width <= AcademySlayerRewards.CONTENT_W);
		assertTrue(lastCell.y + lastCell.height <= AcademySlayerRewards.CONTENT_H);
		assertTrue("two panels and the scrollbar", 2 * AcademySlayerRewards.PANEL_W + AcademySlayerRewards.PANEL_GAP <= AcademySlayerRewards.LIST_W);
		assertEquals(AcademySlayerRewards.CONTENT_W, AcademySlayerRewards.LIST_W + AcademySlayerRewards.BAR_W);
		assertTrue(4 * AcademySlayerRewards.TAB_STEP + AcademySlayerRewards.TABS_X <= AcademySlayerRewards.W);
	}

	/** The component n layers above id. */
	private static Component up(Component[] all, int id, int n) {
		Component c = all[id];
		for (int i = 0; i < n; i++) {
			c = all[c.overlayer & 0xFFFF];
		}
		return c;
	}

	@Test
	public void aLongTitleIsCutShortBeforeItsTierCircles() {
		java.util.function.ToIntFunction<String> sixEach = n -> 6 * n.length();
		assertEquals("Toolbelt", AcademySlayerRewards.fit("Toolbelt", 60, sixEach));
		String cut = AcademySlayerRewards.fit("Master gardener's toolbelt", 90, sixEach);
		assertEquals("Master garde...", cut);
		assertTrue(sixEach.applyAsInt(cut) <= 90);
	}

	@Test
	public void theHoverFlipsAndStaysInsideTheArea() {
		assertArrayEquals("right of and below the mouse when there's room", new int[] {62, 34}, AcademySlayerRewards.tipAt(50, 50, 262, 200, 0, 0, 512, 334));
		assertArrayEquals("flipped left near the right edge", new int[] {226, 34}, AcademySlayerRewards.tipAt(500, 50, 262, 200, 0, 0, 512, 334));
		int[] cramped = AcademySlayerRewards.tipAt(270, 330, 262, 200, 0, 0, 512, 334);
		assertEquals("no room either side: kept whole on the left", 0, cramped[0]);
		assertEquals("flipped above near the bottom", 130, cramped[1]);
		assertArrayEquals("inside a canvas narrower than the area", new int[] {20, 10}, AcademySlayerRewards.tipAt(30, 0, 262, 200, 20, 10, 300, 334));
	}

	@Test
	public void theHoverWaitsOnACellAndForTheScrollToSettle() {
		AcademySlayerRewards.tipDue(-1, 0, false);
		AcademySlayerRewards.scrolled(-1000);
		assertFalse("not at once", AcademySlayerRewards.tipDue(3, 1000, false));
		assertFalse(AcademySlayerRewards.tipDue(3, 1499, false));
		assertTrue("after the delay on one cell", AcademySlayerRewards.tipDue(3, 1500, false));
		assertFalse("a new cell starts over", AcademySlayerRewards.tipDue(4, 1600, false));
		assertTrue(AcademySlayerRewards.tipDue(4, 2100, false));
		assertFalse("not while the thumb is held", AcademySlayerRewards.tipDue(4, 2200, true));
		AcademySlayerRewards.scrolled(2200);
		assertFalse("nor just after a scroll", AcademySlayerRewards.tipDue(4, 2499, false));
		assertTrue(AcademySlayerRewards.tipDue(4, 2500, false));
	}
}
