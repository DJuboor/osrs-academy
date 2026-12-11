package rt4;

import static org.junit.Assert.assertArrayEquals;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class AcademyEquipStatsTest {
	private static Component item(int obj) {
		Component c = new Component();
		c.objId = obj;
		c.objCount = 1;
		return c;
	}

	private static int[] ids(Component[] cs) {
		return Arrays.stream(cs).mapToInt(c -> c.objId).toArray();
	}

	@Test
	public void alwaysKeptItemsMoveFromLostToKept() {
		int whip = 4151, cape = 20000, hood = 20001, dagger = 1205, defender = 8850;
		Component[] kept = {item(whip), item(whip), item(whip)};
		// script 118's lost grid: the inventory's, then the worn's (two defenders, one always kept)
		Component[] lost = {item(dagger), item(hood), item(defender), item(defender), item(cape)};
		Map<Integer, Integer> always = new HashMap<>();
		always.put(cape, 1);
		always.put(hood, 1); // the hood with a helmet fitted is one item
		always.put(defender, 1);

		Component[][] grids = AcademyEquipStats.arrange(kept, lost, always);

		assertArrayEquals(new int[] {whip, whip, whip, hood, defender, cape}, ids(grids[0]));
		assertArrayEquals(new int[] {dagger, defender}, ids(grids[1]));
	}
}
