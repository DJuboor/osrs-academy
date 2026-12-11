package content

import TestUtils
import content.data.Quests
import content.quest.templeofikov.GuardianOfArmadylDialogueFile
import content.quest.templeofikov.TempleOfIkov
import content.quest.templeofikov.TempleOfIkovListeners
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Temple of Ikov: once a side is chosen, the guardians hold the player to it. */
class TempleOfIkovTest {
    companion object { init {
        TestUtils.preTestSetup()
        QuestRepository.register(TempleOfIkov())
        TempleOfIkovListeners().defineListeners()
    } }

    private fun chose(p: Player, ending: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TEMPLE_OF_IKOV), 6)
        p.setAttribute(TempleOfIkov.attributeChosenEnding, ending)
    }

    @Test fun a_guardian_attacks_the_thief_even_without_the_pendant() {
        TestUtils.getMockPlayer("ikov-thief").use { p ->
            chose(p, 2)   // the staff is taken, the pendant of Lucien unequipped
            val npc = NPC(NPCs.GUARDIAN_OF_ARMADYL_274, Location(2641, 9904, 0))
            p.dialogueInterpreter.open(GuardianOfArmadylDialogueFile(), npc)
            p.dialogueInterpreter.handle(0, 1)   // "Thou is a foul agent of Lucien!..." then the attack
            assertEquals(p, npc.properties.combatPulse.getVictim())
        }
    }

    /** Takes a staff of Armadyl lying at the player's feet, with no guardian near. */
    private fun takeStaff(p: Player): Int {
        val staff = GroundItemManager.create(Item(Items.STAFF_OF_ARMADYL_84), p.location, p)
        InteractionListeners.run(Items.STAFF_OF_ARMADYL_84, IntType.GROUNDITEM, "take", p, staff)
        TestUtils.advanceTicks(3, false)
        return p.inventory.getAmount(Items.STAFF_OF_ARMADYL_84)
    }

    @Test fun the_guardians_ally_cannot_take_the_staff() {
        TestUtils.getMockPlayer("ikov-thief2").use { p -> chose(p, 2); assertEquals(1, takeStaff(p)) }
        TestUtils.getMockPlayer("ikov-ally").use { p -> chose(p, 1); assertEquals(0, takeStaff(p)) }
    }
}
