package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyCollectBoxTest {
	@Test
	public void slotsSitFourARowInTwoRows() {
		assertEquals(30, AcademyCollectBox.x(0));
		assertEquals(378, AcademyCollectBox.x(3));
		assertEquals(95, AcademyCollectBox.y(3));
		assertEquals(30, AcademyCollectBox.x(4));
		assertEquals(185, AcademyCollectBox.y(7));
	}

	@Test
	public void scriptsLoopAndListenForEightSlots() {
		// 654: push 656, push 523 .. 528, push 6, push "Y", push component, if_setoninvtransmit
		ClientScript triggers = script(new int[] {0, 0, 0, 0, 0, 0, 0, 0, 3, 0, 2414}, new int[] {656, 523, 524, 525, 526, 527, 528, 6, 0, 7143439, 0});
		AcademyCollectBox.scriptLoaded(654, triggers);
		assertArrayEquals(new int[] {656, 523, 524, 525, 526, 527, 528, 529, 530, 8, 0, 7143439, 0}, triggers.intOperands);
		assertEquals(13, triggers.opcodes.length);
		assertEquals(3, triggers.opcodes[10]);
		assertEquals("Y", triggers.stringOperands[10].toString());

		// 657: slot = 0; while (slot < 6) ...
		ClientScript loop = script(new int[] {0, 34, 33, 0, 9, 6}, new int[] {0, 0, 0, 6, 1, 7});
		AcademyCollectBox.scriptLoaded(657, loop);
		assertEquals(AcademyCollectBox.SLOTS, loop.intOperands[3]);
	}

	@Test
	public void enumsAnswerForSlotsSixAndSeven() {
		EnumType inv = new EnumType();
		inv.table = new HashTable(8);
		AcademyCollectBox.enumLoaded(1079, inv);
		assertEquals(530, inv.getInt(7));
		EnumType items = new EnumType();
		items.table = new HashTable(8);
		AcademyCollectBox.enumLoaded(1080, items);
		assertEquals(109 << 16 | 60, items.getInt(6));
		assertEquals(109 << 16 | 65, items.getInt(7));
	}

	@Test
	public void osrsBoxButtonsTakeTheWorldsIds() {
		// the server's OsrsExchange.BOX_INVENTORY, BOX_BANK and BOX_SQUARE (slot * 2 + box)
		assertEquals(68, AcademyCollectBox.INVENTORY);
		assertEquals(69, AcademyCollectBox.BANK);
		assertEquals(70, AcademyCollectBox.SQUARE);
	}

	@Test
	public void slotsPastTheWorldsOfferCountAreGreyed() {
		assertEquals(true, AcademyCollectBox.usable(7, AcademyCollectBox.OFFER_SLOTS));
		assertEquals(false, AcademyCollectBox.usable(6, 6));
		assertEquals(true, AcademyCollectBox.usable(5, 6));
	}

	private static ClientScript script(int[] opcodes, int[] operands) {
		ClientScript s = new ClientScript();
		s.opcodes = opcodes;
		s.intOperands = operands;
		s.stringOperands = new JagString[opcodes.length];
		if (opcodes.length > 8) {
			s.stringOperands[8] = JagString.of("Y");
		}
		return s;
	}
}
