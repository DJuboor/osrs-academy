package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class AcademyQuestingTest {
	@Test
	public void theWorldsRowsReadAsKindsAndFields() {
		List<String[]> rows = AcademyQuesting.rows("H|Very Short~Q|Cook's Assistant|1:31.2|1:02.4|1|0~~Q|Ernest the Chicken|-|3:12.8|0|1");
		assertEquals(3, rows.size());
		assertArrayEquals(new String[] {"H", "Very Short"}, rows.get(0));
		assertEquals("Cook's Assistant", AcademyQuesting.field(rows.get(1), 1));
		assertEquals("", AcademyQuesting.field(rows.get(1), 9));
		assertArrayEquals(new String[] {"0", "", ""}, AcademyQuesting.fields("0||"));
		assertEquals(7, AcademyQuesting.number(" 7", -1));
		assertEquals(-1, AcademyQuesting.number("x", -1));
	}

	@Test
	public void theShopsColourCodesAndAKitsItemNamesReadAsTheMockupsDo() {
		assertEquals(AcademyQuesting.QGREEN, AcademyQuesting.colour("g"));
		assertEquals(AcademyQuesting.SOFTRED, AcademyQuesting.colour("r"));
		assertEquals(AcademyQuesting.GREY, AcademyQuesting.colour("w"));
		assertEquals(AcademyQuesting.YELLOW, AcademyQuesting.colour("y"));
		assertEquals("Super energy", AcademyQuesting.shortName("Super energy(4)"));
		assertEquals("Lobster", AcademyQuesting.shortName("Lobster"));
	}

	@Test
	public void everyPageHasItsMockupsSize() {
		assertEquals(6, AcademyQuesting.SIZE.length);
		assertArrayEquals(new int[] {488, 370}, AcademyQuesting.SIZE[AcademyQuesting.SELECT]);
		assertArrayEquals(new int[] {660, 476}, AcademyQuesting.SIZE[AcademyQuesting.OPEN]);
		assertArrayEquals(new int[] {640, 470}, AcademyQuesting.SIZE[AcademyQuesting.SHOP_PAGE]);
	}

	@Test
	public void aListsThumbFillsTheTrackUntilItsContentOutgrowsIt() {
		assertArrayEquals(new int[] {134, 0}, AcademyListBar.thumb(166, 0, 166));
		assertArrayEquals(new int[] {22, 0}, AcademyListBar.thumb(166, 0, 1000));
		assertArrayEquals(new int[] {22, 112}, AcademyListBar.thumb(166, 834, 1000)); // scrolled to the end: the thumb at the track's foot
	}

	@Test
	public void diangosListReadsAsItemsBrightOrNot() {
		int[][] cells = AcademyDiango.parse("1419:1,1037:0,4079:1");
		assertEquals(3, cells.length);
		assertArrayEquals(new int[] {1419, 1}, cells[0]);
		assertArrayEquals(new int[] {1037, 0}, cells[1]);
		assertEquals(0, AcademyDiango.parse("").length);
		assertNotNull(AcademyDiango.parse("1:1,".repeat(80)));
		assertTrue(AcademyDiango.parse("1:1,".repeat(80)).length <= AcademyDiango.CELLS);
	}
}
