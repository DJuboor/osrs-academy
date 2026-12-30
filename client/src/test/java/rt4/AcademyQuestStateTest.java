package rt4;

import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.*;

/** A quest's state on the world map comes from the quest list's script and the varps, whatever the list's rows are painted. */
public class AcademyQuestStateTest {
	private static final int VARP = 3999;

	/** A script that returns varp [VARP], in the quest list's members' script's place. */
	private static void script() {
		ClientScript s = new ClientScript();
		s.intLocals = 1;
		s.intArgs = 1;
		s.opcodes = new int[] {1, 21};
		s.intOperands = new int[] {VARP, 0};
		s.stringOperands = new JagString[2];
		ClientScriptList.scripts.put(s, 5);
	}

	@After
	public void clear() {
		ClientScriptList.scripts.clear();
		VarpDomain.activeVarps[VARP] = 0;
		VarpDomain.activeVarps[281] = 0;
	}

	@Test
	public void theScriptsAnswerFollowsTheVarps() {
		script();
		for (int state = 0; state < 3; state++) {
			VarpDomain.activeVarps[VARP] = state;
			assertEquals(state, AcademyDiary.questState(5, 7));
		}
		VarpDomain.activeVarps[VARP] = 9;
		assertEquals(-1, AcademyDiary.questState(5, 7)); // no state at all
	}

	@Test
	public void theTutorialByItsVarp() {
		assertEquals(0, AcademyDiary.questState(0, 0));
		VarpDomain.activeVarps[281] = 500;
		assertEquals(1, AcademyDiary.questState(0, 0));
		VarpDomain.activeVarps[281] = 1000;
		assertEquals(2, AcademyDiary.questState(0, 0));
	}
}
