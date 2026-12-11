package content

import TestUtils
import content.quest.familycrest.ChronozonNPC
import core.api.getAttribute
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.player.link.SpellBookManager
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** Family Crest: what Chronozon has been weakened by shows on the player, so a guide can cast the blast not yet landed. */
class FamilyCrestTest {
    companion object { init { TestUtils.preTestSetup(); content.skill.magic.AirSpell().newInstance(null) } }

    @Test fun each_blast_that_weakens_chronozon_is_marked_on_its_player() {
        TestUtils.getMockPlayer("fc-chronozon").use { p ->
            val chronozon = ChronozonNPC(NPCs.CHRONOZON_667, Location(3086, 9936, 0))
            chronozon.setPlayer(p)
            val state = BattleState(p, chronozon).also {
                it.style = CombatStyle.MAGIC
                it.spell = SpellBookManager.SpellBook.MODERN.getSpell(24) as CombatSpell // Wind Blast
                it.estimatedHit = 5
            }
            chronozon.checkImpact(state)
            assertTrue(getAttribute(p, ChronozonNPC.WEAKENED + "wind", false))
            assertFalse(getAttribute(p, ChronozonNPC.WEAKENED + "fire", false))
        }
    }
}
