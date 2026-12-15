package rt4;

import static org.junit.Assert.assertEquals;

import com.google.gson.Gson;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;

/** The Fleet view's Bank: the world's answer read, one character's bank picked out of all, search, sort, the words. */
public class AcademyFleetBankTest {
	/** zander and woody_alt: coins and rune scimitars both hold, a toolkit only woody_alt, which the exchange does not price. */
	private static final String ANSWER = "{\"world\":\"express\",\"kinds\":3,\"value\":46500,\"unpriced\":1,"
		+ "\"characters\":[{\"character\":\"zander@express\",\"name\":\"zander\",\"live\":true,\"kinds\":2,\"value\":16000},"
		+ "{\"character\":\"woody_alt@express\",\"name\":\"woody_alt\",\"live\":false,\"kinds\":3,\"value\":30500}],"
		+ "\"items\":[{\"id\":1333,\"name\":\"Rune scimitar\",\"total\":3,\"value\":45000,\"holders\":[{\"character\":\"zander@express\",\"count\":1},{\"character\":\"woody_alt@express\",\"count\":2}]},"
		+ "{\"id\":995,\"name\":\"Coins\",\"total\":1500,\"value\":1500,\"holders\":[{\"character\":\"zander@express\",\"count\":1000},{\"character\":\"woody_alt@express\",\"count\":500}]},"
		+ "{\"id\":1,\"name\":\"Toolkit\",\"total\":3,\"value\":0,\"holders\":[{\"character\":\"woody_alt@express\",\"count\":3}]}]}";

	private static AcademyFleetBank.Bank bank() {
		return new Gson().fromJson(ANSWER, AcademyFleetBank.Bank.class);
	}

	private static List<String> names(List<AcademyFleetBank.Item> items) {
		return items.stream().map(i -> i.name).collect(Collectors.toList());
	}

	@Test
	public void allBanksSortByValueCountOrName() {
		AcademyFleetBank.Bank b = bank();
		assertEquals(List.of("Rune scimitar", "Coins", "Toolkit"), names(AcademyFleetBank.shown(b, null, "", 0, null)));
		assertEquals(List.of("Coins", "Rune scimitar", "Toolkit"), names(AcademyFleetBank.shown(b, null, "", 1, null)));
		assertEquals(List.of("Coins", "Rune scimitar", "Toolkit"), names(AcademyFleetBank.shown(b, null, "", 2, null)));
		List<AcademyFleetBank.Item> all = AcademyFleetBank.shown(b, null, "", 0, null);
		assertEquals(46_500L, AcademyFleetBank.worth(all));
		assertEquals(1, AcademyFleetBank.unpriced(all));
		assertEquals("46,500 gp + 1 unpriced", AcademyFleetBank.worthLine(46_500L, 1));
		assertEquals("1,500 gp", AcademyFleetBank.worthLine(1500L, 0));
	}

	@Test
	public void oneCharactersBankHasItsOwnCountsAndWorth() {
		List<AcademyFleetBank.Item> zander = AcademyFleetBank.shown(bank(), "zander@express", "", 0, null);
		assertEquals(List.of("Rune scimitar", "Coins"), names(zander));
		assertEquals(1L, zander.get(0).total);
		assertEquals(15_000L, zander.get(0).value);
		assertEquals(16_000L, AcademyFleetBank.worth(zander));
		assertEquals("every holder still listed", 2, zander.get(0).holders.size());
	}

	@Test
	public void searchMatchesAnyPartOfTheName() {
		assertEquals(List.of("Rune scimitar"), names(AcademyFleetBank.shown(bank(), null, "SCIM", 0, null)));
		assertEquals(List.of(), names(AcademyFleetBank.shown(bank(), "zander@express", "tool", 0, null)));
	}

	@Test
	public void theChooserStepsThroughAllAndEachCharacter() {
		AcademyFleetBank.Bank b = bank();
		assertEquals("All characters (2 banks)", AcademyFleetBank.title(b, -1));
		assertEquals("Woody Alt", AcademyFleetBank.title(b, 1));
		assertEquals(0, AcademyFleetBank.step(-1, 2, 1));
		assertEquals(-1, AcademyFleetBank.step(1, 2, 1));
		assertEquals(1, AcademyFleetBank.step(-1, 2, -1));
		assertEquals("Woody Alt: 1,234", AcademyFleetBank.holder(held("woody_alt@express", 1234)));
	}

	@Test
	public void theGridTakesEightColumnsUpToTheWideBanksTen() {
		assertEquals(8, AcademyFleetBank.columns(300));
		assertEquals(9, AcademyFleetBank.columns(542));
		assertEquals(10, AcademyFleetBank.columns(981));
	}

	/** Where each holder keeps the item in its own bank: zander coins first (tab 1), its scimitar in the main tab;
	 *  woody_alt the toolkit, a scimitar, then coins. */
	private static final String PLACED = ANSWER
		.replace("{\"character\":\"zander@express\",\"count\":1}", "{\"character\":\"zander@express\",\"count\":1,\"tab\":10,\"slot\":3}")
		.replace("{\"character\":\"woody_alt@express\",\"count\":2}", "{\"character\":\"woody_alt@express\",\"count\":2,\"tab\":10,\"slot\":1}")
		.replace("{\"character\":\"zander@express\",\"count\":1000}", "{\"character\":\"zander@express\",\"count\":1000,\"tab\":1,\"slot\":0}")
		.replace("{\"character\":\"woody_alt@express\",\"count\":500}", "{\"character\":\"woody_alt@express\",\"count\":500,\"tab\":10,\"slot\":2}")
		.replace("{\"character\":\"woody_alt@express\",\"count\":3}", "{\"character\":\"woody_alt@express\",\"count\":3,\"tab\":10,\"slot\":0}");

	@Test
	public void stackSortsByTheLargestSingleStack() {
		AcademyFleetBank.Bank b = bank();
		// Count adds the banks up (scimitars 3, toolkits 3); Stack goes by the largest one stack (scimitars 2, toolkits 3)
		assertEquals(List.of("Coins", "Toolkit", "Rune scimitar"), names(AcademyFleetBank.shown(b, null, "", 3, null)));
		assertEquals(List.of("Coins", "Toolkit", "Rune scimitar"), names(AcademyFleetBank.shown(b, "woody_alt@express", "", 3, null)));
	}

	@Test
	public void bankSortsAsTheBankLaysItOut() {
		AcademyFleetBank.Bank b = new Gson().fromJson(PLACED, AcademyFleetBank.Bank.class);
		assertEquals("one bank: its tabs, then slots", List.of("Coins", "Rune scimitar"), names(AcademyFleetBank.shown(b, "zander@express", "", 4, null)));
		assertEquals(List.of("Toolkit", "Rune scimitar", "Coins"), names(AcademyFleetBank.shown(b, "woody_alt@express", "", 4, null)));
		assertEquals("all: the character played first, then what it lacks in the next one's order",
			List.of("Coins", "Rune scimitar", "Toolkit"), names(AcademyFleetBank.shown(b, null, "", 4, "zander")));
		assertEquals(List.of("Toolkit", "Rune scimitar", "Coins"), names(AcademyFleetBank.shown(b, null, "", 4, "woody_alt")));
		assertEquals("none played: the world's order of characters", List.of("Coins", "Rune scimitar", "Toolkit"), names(AcademyFleetBank.shown(b, null, "", 4, null)));
	}

	private static AcademyFleetBank.Held held(String c, long n) {
		AcademyFleetBank.Held h = new AcademyFleetBank.Held();
		h.character = c;
		h.count = n;
		return h;
	}
}
