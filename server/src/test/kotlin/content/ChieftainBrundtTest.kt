package content

import TestUtils
import content.quest.thefremenniktrials.ChieftanBrundt
import content.quest.thefremenniktrials.FremennikTrials
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.quest.QuestRepository
import core.tools.END_DIALOGUE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/** The Fremennik Trials: turning Brundt's offer down gets his answer and ends cleanly. */
class ChieftainBrundtTest {
    companion object { init {
        TestUtils.preTestSetup()
        QuestRepository.register(FremennikTrials())
    } }

    @Test fun declining_the_trials_gets_brundts_reply_then_ends() {
        TestUtils.getMockPlayer("brundt-no").use { p ->
            val d = ChieftanBrundt(p)
            d.open(NPC(1294))      // "Greetings outerlander!"
            d.handle(0, 0)         // the four options
            d.handle(0, 3)         // "Do you have any quests?"
            d.handle(0, 0)         // "Quests, you say outerlander?..."
            d.handle(0, 0)         // "No, you would not be interested..."
            d.handle(0, 0)         // Yes / No
            d.handle(0, 2)         // "No, I'm not interested." -> "You're right. I really couldn't care less."
            assertNotEquals(END_DIALOGUE, d.stage)
            d.handle(0, 0)         // "It is as I thought outerlander..."
            assertEquals(END_DIALOGUE, d.stage)
        }
    }
}
