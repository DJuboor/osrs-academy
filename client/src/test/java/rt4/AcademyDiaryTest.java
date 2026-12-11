package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyDiaryTest {
	/** A journal line broken inside a coloured or struck-through run opens it again on the next line. */
	@Test
	public void aWrappedJournalLineCarriesItsOpenColourAndStrikeThrough() {
		assertEquals("", AcademyDiary.open("Kill a duck in Falador Park"));
		assertEquals("<str>", AcademyDiary.open("<str>Kill a duck in"));
		assertEquals("<col=800000>", AcademyDiary.open("Mine some gold <col=ffffff>(<col=800000>40"));
		assertEquals("<col=ffffff>", AcademyDiary.open("<col=ffffff>(<col=000080><str>Dragon Slayer</str><col=ffffff>,"));
		assertEquals("<col=000080><str>", AcademyDiary.open("<col=ffffff>(<col=000080><str>Dragon"));
	}
}
