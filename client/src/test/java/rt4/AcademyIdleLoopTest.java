package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** An idle or walking loop gives its first frame as long as any other, and no step before its start, when it goes round (NpcList.processAnimations). */
public class AcademyIdleLoopTest {
	@Test
	public void everyTurnOfALoopIsAsLongAsTheLast() {
		SeqType seq = new SeqType();
		seq.frames = new int[] {0, 1, 2};
		seq.frameDelay = new int[] {3, 2, 4};
		SeqTypeList.types.put(seq, 60000);
		Npc npc = new Npc();
		npc.movementSeqId = 60000;
		npc.movementSeqFrame = 0;
		npc.movementSeqDelayClock = 0;
		StringBuilder shown = new StringBuilder();
		for (int tick = 0; tick < 27; tick++) {
			NpcList.processAnimations(npc);
			shown.append(npc.movementSeqFrame).append(npc.movementSeqDelayClock).append(npc.movementSeqNextFrame).append(' ');
		}
		String once = "011 021 031 112 122 210 220 230 240 ";
		assertEquals(once + once + once, shown.toString());
	}
}
