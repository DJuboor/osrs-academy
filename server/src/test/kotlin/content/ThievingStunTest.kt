package content

import TestUtils
import content.skill.thieving.Pickpockets
import core.ServerConstants
import core.api.*
import core.cache.def.impl.AnimationDefinition
import core.cache.def.impl.GraphicDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** A caught thief's stun and the birds round the head: ServerConstants.OSRS_THIEVING_STUNS, core.api.stunBirds. */
class ThievingStunTest {
    companion object { init { TestUtils.preTestSetup(); content.skill.thieving.ThievingListeners().defineListeners() } }

    private val was = ServerConstants.OSRS_THIEVING_STUNS
    @AfterEach fun putBack() { ServerConstants.OSRS_THIEVING_STUNS = was }

    private fun cycles(graphic: Int) = AnimationDefinition.forId(GraphicDefinition.forId(graphic).animationId).cycles

    @Test fun theBirdsEndWithTheStun() {
        for (ticks in 2..13) assertTrue(abs(cycles(stunBirds(ticks).id) - ticks * 30) <= 52, "$ticks ticks: ${cycles(stunBirds(ticks).id)} cycles")
        assertEquals(245, stunBirds(8).id, "the caught thief's own birds")
        assertEquals(124, stunBirds(8).height)
        assertEquals(254, stunBirds(5).id, "the dragon spear's")
    }

    @Test fun aStunLastsAsLongAsTheWorldSays() {
        ServerConstants.OSRS_THIEVING_STUNS = true
        assertEquals(mapOf(7 to 2, 8 to 16, 10 to 2), Pickpockets.values().groupingBy { it.caught }.eachCount())
        ServerConstants.OSRS_THIEVING_STUNS = false
        assertEquals(mapOf(4 to 2, 5 to 17, 6 to 1), Pickpockets.values().groupingBy { it.caught }.eachCount())
    }

    private fun stunnedUntil(p: core.game.node.entity.player.Player) = p.clocks[core.game.interaction.Clocks.STUN]

    /** Caught by a level 80 hero at level 80: held for the whole stun, free right after it, no pickpocket in between. */
    private fun caught(osrs: Boolean, ticks: Int, birds: Int) {
        ServerConstants.OSRS_THIEVING_STUNS = osrs
        TestUtils.getMockPlayer("caught-$osrs").use { p ->
            p.skills.setStaticLevel(Skills.THIEVING, 80); p.skills.setLevel(Skills.THIEVING, 80)
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.setLifepoints(99)
            val hero = NPC(21, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                for (i in 0 until 400) { // until caught; a success holds a player two ticks
                    if (stunnedUntil(p) > 0) break
                    InteractionListeners.run(21, IntType.NPC, "pickpocket", p, hero)
                    TestUtils.advanceTicks(1, false)
                }
                assertTrue(stunnedUntil(p) > 0, "caught")
                val from = stunnedUntil(p) - ticks
                assertEquals(birds, p.animator.graphics?.id)
                while (p.locks.isMovementLocked) {
                    assertFalse(InteractionListeners.run(21, IntType.NPC, "pickpocket", p, hero), "no pickpocket while stunned")
                    TestUtils.advanceTicks(1, false)
                }
                assertEquals(ticks, getWorldTicks() - from)
                assertEquals(95, p.skills.lifepoints, "a hero hits 4")
            } finally { hero.clear() }
        }
    }

    @Test fun aHerosStunAsInOsrs() = caught(true, 10, 981)
    @Test fun aHerosStunWithTheSwitchOff() = caught(false, 6, 245)
}
