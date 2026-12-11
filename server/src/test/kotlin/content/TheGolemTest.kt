package content

import TestUtils
import content.data.Quests
import content.quest.thegolem.TheGolemListeners
import content.quest.thegolem.TheGolemQuest
import core.game.node.entity.player.link.quest.QuestRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The Golem: the strange implement opens the golem's skull as soon as it has refused the news of the demon. */
class TheGolemTest {
    companion object { init {
        TestUtils.preTestSetup()
        QuestRepository.register(TheGolemQuest())
    } }

    @Test fun the_implement_works_once_the_golem_refuses_the_news() {
        TestUtils.getMockPlayer("golem-key").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GOLEM), 6)
            p.setAttribute("the-golem:varmen-notes-read", true)
            TheGolemListeners().implementOnGolem(p)
            assertEquals(8, p.questRepository.getStage(Quests.THE_GOLEM))
        }
    }

    @Test fun the_statuette_opens_the_door_when_the_others_already_face_the_answer() {
        // round 4: the four statuettes started turned to the answer; placing the last left the door shut, nothing to turn
        TestUtils.getMockPlayer("golem-door").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GOLEM), 3)
            p.setAttribute("the-golem:statuette-rotation:initialized", true)
            for ((i, r) in listOf(1, 1, 0, 0).withIndex()) p.setAttribute("the-golem:statuette-rotation:$i", r)
            p.inventory.add(core.game.node.item.Item(4618))
            TheGolemListeners().placeStatuette(p)
            assertEquals(true, p.getAttribute("the-golem:door-open", false))
        }
    }
}
