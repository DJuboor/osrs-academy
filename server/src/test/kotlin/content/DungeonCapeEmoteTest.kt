package content

import TestUtils
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.KinshipListeners
import core.cache.def.impl.NPCDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Dungeoneering capes' Skillcape emotes: the 99 cape's wearer takes one of the three forms, the master cape's all three. */
class DungeonCapeEmoteTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val forms = (11227..11229).map { Dg.npc(it) }

    @Test fun the_forms_and_moves_are_ported() {
        assertEquals(listOf("Dungeoneering skillcape (melee)", "Dungeoneering skillcape (mage)", "Dungeoneering skillcape (ranger)"), forms.map { NPCDefinition.forId(it).name })
        for (id in listOf(13190, 13192, 13193, 13194, 14608, 14609, 14610)) assertTrue(Dg.seq(id) > 0, "seq $id")
        for (id in listOf(2442) + (2777..2782)) assertTrue(Dg.spot(id) > 0, "spot $id")
    }

    @Test fun the_99_cape_turns_its_wearer_into_a_form_and_back() {
        val p = TestUtils.getMockPlayer("dg-cape-99")
        try {
            p.equipment.replace(Item(KinshipListeners.CAPE), EquipmentContainer.SLOT_CAPE)
            Emotes.SKILLCAPE.play(p)
            TestUtils.advanceTicks(2, false)
            assertTrue(p.appearance.npcId in forms, "a form: ${p.appearance.npcId}")
            TestUtils.advanceTicks(8, false)
            assertEquals(-1, p.appearance.npcId)
        } finally { p.close() }
    }

    @Test fun the_master_cape_goes_through_all_three_forms() {
        val p = TestUtils.getMockPlayer("dg-cape-120")
        try {
            p.equipment.replace(Item(KinshipListeners.MASTER_CAPE), EquipmentContainer.SLOT_CAPE)
            Emotes.SKILLCAPE.play(p)
            val seen = LinkedHashSet<Int>()
            for (i in 0 until 12) { TestUtils.advanceTicks(1, false); p.appearance.npcId.takeIf { it >= 0 }?.let { seen += it } }
            assertEquals(listOf(Dg.npc(11229), Dg.npc(11228), Dg.npc(11227)), seen.toList())
            assertEquals(-1, p.appearance.npcId)
        } finally { p.close() }
    }
}
