package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AcademyExchangeTest {
	@Test
	public void worldsComponentsAreWhereItLooks() {
		InterfaceList.components = new Component[AcademyExchange.GE + 1][];
		Component[] old = new Component[214];
		for (int i = 0; i < old.length; i++) {
			old[i] = new Component();
		}
		InterfaceList.components[AcademyExchange.GE] = old;
		AcademyExchange.loaded(AcademyExchange.GE);
		Component[] all = InterfaceList.components[AcademyExchange.GE];
		for (int id = AcademyExchange.BOX; id < AcademyExchange.VISUALS; id++) {
			assertNotNull("105:" + id, all[id]);
			assertEquals(AcademyExchange.GE << 16 | id, all[id].id);
		}
		assertNull("-X% has no left click until X is set", all[AcademyExchange.PRICE_DOWN_X].ops[0]);
		assertEquals("Customise", all[AcademyExchange.PRICE_UP_X].ops[1].toString());
		assertEquals("Buy-offer", all[AcademyExchange.HISTORY_ROW + 39].ops[0].toString());
		assertEquals("Examine", all[AcademyExchange.HISTORY_ROW + 39].ops[1].toString());
		assertEquals("the world's history rows are texts", 4, all[AcademyExchange.HISTORY_DATA + 39].type);
		assertEquals("Collect to bank", all[AcademyExchange.COLLECT_ALL].ops[1].toString());
	}

	@Test
	public void historyRowsReadAsOsrsWritesThem() {
		assertArrayEquals(new int[] {1, 4151, 3, 300}, AcademyExchange.historyRow(JagString.of("1:4151:3:300")));
		assertNull(AcademyExchange.historyRow(JagString.of("")));
		assertEquals("<col=ffb83f>300 coins</col><br>= 100 each", AcademyExchange.historyPrice(3, 300));
		assertEquals("<col=ffb83f>1 coin</col>", AcademyExchange.historyPrice(1, 1));
		assertEquals("<col=ffb83f>Shark</col><br>x 1,000", AcademyExchange.historyName("Shark", 1000));
		assertEquals("<col=ffb83f>Shark</col>", AcademyExchange.historyName("Shark", 1));
	}

	@Test
	public void statusAndPercentTextAsOsrs() {
		assertEquals("You have bought a total of <col=ffb83f>4</col> so far<br>for a total price of <col=ffb83f>400</col> coins.", AcademyExchange.statusLine(false, false, 4, 400));
		assertEquals("You sold a total of <col=ffb83f>1</col><br>for a total price of <col=ffb83f>one</col> coin.", AcademyExchange.statusLine(true, true, 1, 1));
		assertEquals("X%", AcademyExchange.percentLabel(0));
		assertEquals("12%", AcademyExchange.percentLabel(12));
	}

	@Test
	public void itemSearchShowsOnlyWhatTheWorldSaysTheExchangeLists() {
		InterfaceList.components = new Component[AcademyExchange.GE + 1][];
		Component[] old = new Component[214];
		for (int i = 0; i < old.length; i++) {
			old[i] = new Component();
		}
		InterfaceList.components[AcademyExchange.GE] = old;
		AcademyExchange.loaded(AcademyExchange.GE);
		Component listed = InterfaceList.components[AcademyExchange.GE][AcademyExchange.LISTED];
		int[] found = {466, 468, 1275, 1359}; // pickaxe handle, broken pickaxe, rune pickaxe, rune axe
		assertArrayEquals("everything until the world says", found, AcademyGeSearch.listedOnly(found));
		listed.text = JagString.of("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACAAAAAAAAAAAAIA="); // the world's OsrsExchange.listedText: rune pickaxe and rune axe
		assertArrayEquals(new int[] {1275, 1359}, AcademyGeSearch.listedOnly(found));
	}
}
