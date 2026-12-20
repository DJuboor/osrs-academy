package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AcademyMakeXTest {
	@Test
	public void notesAndBagUnitsAreAddedOnce() {
		AcademyRecipe recipe = AcademyRecipe.parse("13:30;440:1:0:8,453:2:0:4");
		assertEquals(9, recipe.have(0, 1));
		assertEquals(4, recipe.have(1, 0));
		assertEquals(1, AcademyRecipe.parse("13:30;440:1").have(0, 1));
	}

	@Test
	public void theChosenQuantityTogglesItsButton() {
		assertEquals(0, AcademyMakeX.chosenButton(0, 0)); // 1
		assertEquals(2, AcademyMakeX.chosenButton(2, 0)); // 10
		assertEquals(AcademyMakeX.ALL, AcademyMakeX.chosenButton(4, 0));
		assertEquals(AcademyMakeX.OTHER, AcademyMakeX.chosenButton(3, 14));
		assertEquals("Other with no custom amount falls back to 1", 0, AcademyMakeX.chosenButton(3, 0));
		assertEquals(0, AcademyMakeX.chosenButton(9, 0));
	}

	@Test
	public void theCustomAmountShortensAsOsrsDoes() {
		assertEquals("27", AcademyMakeX.shortAmount(27));
		assertEquals("99999", AcademyMakeX.shortAmount(99_999));
		assertEquals("150K", AcademyMakeX.shortAmount(150_000));
		assertEquals("12M", AcademyMakeX.shortAmount(12_000_000));
	}

	@Test
	public void boxesAreOsrsWidthUntilTheyNoLongerFit() {
		assertEquals(100, AcademyMakeX.boxWidth(1));
		assertEquals(100, AcademyMakeX.boxWidth(4));
		assertEquals(49, AcademyMakeX.boxWidth(9)); // the furnace's bars
	}

	@Test
	public void anvilCellsNameTheItemWithoutItsMetal() {
		assertEquals("Platebody", AcademyAnvil.shortName("Bronze platebody"));
		assertEquals("Grapple tip", AcademyAnvil.shortName("Mith grapple tip"));
		assertEquals("Bullseye lantern (unf)", AcademyAnvil.shortName("Bullseye lantern (unf)"));
	}

	@Test
	public void anvilQuantityButtonsStayEvenlySpacedWithoutACustomAmount() {
		int step = AcademyAnvil.qtyY(1, false) - AcademyAnvil.qtyY(0, false);
		assertEquals("OSRS's 312 sets them 45 apart", 45, step);
		assertEquals(step, AcademyAnvil.qtyY(2, false) - AcademyAnvil.qtyY(1, false));
		assertEquals("X follows 10 with no gap", step, AcademyAnvil.qtyY(AcademyMakeX.X, false) - AcademyAnvil.qtyY(2, false));
		assertEquals(step, AcademyAnvil.qtyY(AcademyMakeX.ALL, false) - AcademyAnvil.qtyY(AcademyMakeX.X, false));
		assertEquals("with a custom amount it sits between 10 and X", step, AcademyAnvil.qtyY(AcademyMakeX.X, true) - AcademyAnvil.qtyY(AcademyMakeX.OTHER, true));
	}

	@Test
	public void recipesReadAsTheWorldSendsThem() {
		AcademyRecipe r = AcademyRecipe.parse("13:50;447:1,453:4");
		assertEquals(13, r.skill);
		assertEquals(50, r.level);
		assertArrayEquals(new int[] {447, 453}, r.items);
		assertArrayEquals(new int[] {1, 4}, r.amounts);
		assertEquals(0, AcademyRecipe.parse("12:1;").items.length);
		assertNull("no recipe: never greyed", AcademyRecipe.parse(""));
		assertNull(AcademyRecipe.parse("smithing"));
	}

	@Test
	public void theToolbeltsThreadCountsAsCarried() {
		AcademyRecipe body = AcademyRecipe.parse("12:77;2507:3,1734:1:1"); // red d'hide body, its thread on the toolbelt
		assertEquals("the leather counts as the inventory holds it", 2, body.have(0, 2));
		assertEquals("the belt's thread is there with none carried", 1, body.have(1, 0));
		assertEquals(0, AcademyRecipe.parse("12:77;2507:3,1734:1").have(1, 0));
	}

	@Test
	public void theTooltipsLinesAreEvenlySpaced() {
		int nameBottom = AcademyRecipe.CAP_BOTTOM, rule = nameBottom + 1 + AcademyRecipe.RULE_GAP, rowTop = AcademyRecipe.firstRow() + AcademyRecipe.CAP_TOP;
		assertEquals("as clear above the rule as below it", rule - nameBottom - 1, rowTop - rule - 1);
		int lastBottom = AcademyRecipe.firstRow() + 2 * AcademyRecipe.PITCH + AcademyRecipe.CAP_BOTTOM; // three rows, from the name's line
		int top = 1 + AcademyRecipe.PAD_Y - AcademyRecipe.CAP_TOP; // the name's line in the box
		assertEquals("as clear under the last line as over the first", AcademyRecipe.PAD_Y, AcademyRecipe.height(3) - 1 - (top + lastBottom) - 1);
	}
}
