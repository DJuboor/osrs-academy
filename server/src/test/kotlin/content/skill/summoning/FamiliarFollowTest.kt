package content.skill.summoning

import TestUtils
import core.game.node.entity.npc.NPC
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class FamiliarFollowTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A pack yak that could not get beside its still owner was called every 3 ticks and flickered. */
    @Test fun aFollowerCalledToAStillOwnerIsNotCalledAgainUntilTheOwnerMoves() {
        TestUtils.getMockPlayer("follow_still").use { p ->
            val f = NPC.create(1, p.location.transform(4, 0, 0)).also { it.init() }
            try {
                fun lostWithin(ticks: Int) = (1..ticks).any { FamiliarFollow.lost(f, p) }
                Assertions.assertTrue(lostWithin(FamiliarFollow.LOST_TICKS + 1), "stuck out of reach: lost, so called")
                Assertions.assertFalse(lostWithin(20), "the call put it where it could be; not called again while the owner stands")
                p.location = p.location.transform(0, 1, 0)
                Assertions.assertTrue(lostWithin(FamiliarFollow.LOST_TICKS + 1), "the owner moved: lost again")
            } finally { f.clear() }
        }
    }
}
