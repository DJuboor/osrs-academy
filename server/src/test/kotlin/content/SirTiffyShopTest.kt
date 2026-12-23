package content

import TestUtils
import content.data.Quests
import content.quest.whileguthixsleeps.WgsTalk
import content.quest.whileguthixsleeps.WhileGuthixSleeps
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.shops.Shops
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.NPCs

/** Sir Tiffy sells his armour after Recruitment Drive, and still does after While Guthix Sleeps, once he has spoken of it. */
class SirTiffyShopTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(WhileGuthixSleeps())
            if (Shops.shopsById.isEmpty()) Shops().startup()
        }
    }

    private fun done(p: Player, quest: Quests) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(quest), 100)

    /** His menu's third line, "Can I buy some armour?", picked from [greetings] continues on, and his answer read. */
    private fun buyArmour(p: Player, greetings: Int) {
        repeat(greetings) { p.dialogueInterpreter.handle(0, 0) }
        p.dialogueInterpreter.handle(0, 4)
        repeat(2) { p.dialogueInterpreter.handle(0, 0) }
        TestUtils.advanceTicks(2, false)
        assertEquals(Components.SHOP_TEMPLATE_620, p.interfaceManager.opened?.id)
    }

    @Test fun hisShopOpensAfterWhileGuthixSleeps() = TestUtils.getMockPlayer("tiffy-shop").use { p ->
        for (q in listOf(Quests.RECRUITMENT_DRIVE, Quests.THE_SLUG_MENACE, Quests.WHILE_GUTHIX_SLEEPS)) done(p, q)
        val tiffy = NPC(NPCs.SIR_TIFFY_CASHIEN_2290, p.location)
        assertTrue(WgsTalk.answer(p, tiffy), "he speaks of the quest")
        buyArmour(p, greetings = 4) // three lines of it, and his own greeting
        p.interfaceManager.close()
        assertFalse(WgsTalk.answer(p, tiffy), "he speaks of it once")
        core.api.openDialogue(p, content.area.falador.SirTiffyCashienAfterRecruitmentDriveQuestDialogueFile(), tiffy)
        buyArmour(p, greetings = 1)
    }
}
