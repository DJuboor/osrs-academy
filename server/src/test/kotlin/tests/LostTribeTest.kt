package tests

import TestUtils
import content.data.Quests
import content.quest.thelosttribe.DukeHoracioTLTDialogue
import content.quest.thelosttribe.MistagLTDialogue
import core.game.dialogue.DialogueFile
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Lost Tribe's things go to whoever asked for them. */
class LostTribeTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theDukeKeepsTheSilverwareAndMistagTheTreaty() {
        val p = TestUtils.getMockPlayer("losttribe")
        fun last(d: DialogueFile, npc: Int, stage: Int) { d.load(p, NPC(npc), p.dialogueInterpreter); d.stage = stage; d.handle(0, 0) }
        p.inventory.add(Item(Items.SILVERWARE_5011))
        last(DukeHoracioTLTDialogue(49), 741, 8)
        assertEquals(listOf(0, 1), listOf(Items.SILVERWARE_5011, Items.PEACE_TREATY_5012).map { p.inventory.getAmount(it) })
        assertEquals(50, p.questRepository.getQuest(Quests.THE_LOST_TRIBE).getStage(p))
        last(MistagLTDialogue(false, 50), 2084, 4)
        assertEquals(0, p.inventory.getAmount(Items.PEACE_TREATY_5012))
    }
}
