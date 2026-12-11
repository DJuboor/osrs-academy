package content.skill.magic

import TestUtils
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Blood Barrage and Blitz as the 2009 wiki has them: a quarter of each target's damage back, nine targets at most (as
 *  every barrage). */
class BloodSpellsTest {
    companion object { init {
        TestUtils.preTestSetup()
        BloodSpells().newInstance(null); IceSpells().newInstance(null); ShadowSpells().newInstance(null); SmokeSpells().newInstance(null)
    } }

    private val barrage get() = SpellBook.ANCIENT.getSpell(7) as BloodSpells

    @Test fun everyBarrageInMultiCombatHitsNineAtMost() {
        TestUtils.getMockPlayer("blood-nine").use { p ->
            val at = Location(3100, 3505, 0)
            p.location = at.transform(0, 3, 0)
            p.properties.isMultiZone = true
            val crowd = (0 until 12).map { i -> NPC.create(100, at.transform(i % 3 - 1, i / 3 % 3 - 1, 0)).also { it.isRespawn = false; it.init(); it.properties.isMultiZone = true } }
            // blood 7, ice 3, shadow 15, smoke 11: the Ancient book's barrage buttons
            for (button in listOf(7, 3, 15, 11)) {
                val spell = SpellBook.ANCIENT.getSpell(button) as core.game.node.entity.combat.spell.CombatSpell
                assertEquals(9, spell.getTargets(p, crowd[4]).size, "${spell.javaClass.simpleName}: 29 x 9 = 261 a blood barrage at most, 270 an ice")
            }
            crowd.forEach { it.clear() }
        }
    }

    @Test fun eachTargetHealsAQuarterOfWhatItTookSevenAtMost() {
        TestUtils.getMockPlayer("blood-heal").use { p ->
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 50
            val npc = NPC.create(100, Location(3100, 3505, 0)).also { it.isRespawn = false; it.init() }
            for ((hit, healed) in listOf(29 to 7, 3 to 0, 0 to 0)) {
                val before = p.skills.lifepoints
                barrage.fireEffect(p, npc, BattleState(p, npc).also { it.estimatedHit = hit })
                assertEquals(healed, p.skills.lifepoints - before, "a hit of $hit")
            }
            npc.clear()
        }
    }
}
