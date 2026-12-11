package content

import TestUtils
import content.quest.rovingelves.RovingElvesBehavior
import core.game.node.entity.npc.NPC
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.tools.minutesToTicks
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** Eluned and Islwyn move together between their two camps every five minutes (RovingElvesBehavior). */
class RovingElvesTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theElvesSwapCampsTogetherEveryFiveMinutes() {
        val five = minutesToTicks(5)
        assertEquals(RovingElvesBehavior.LLETYA, RovingElvesBehavior.camp(0))
        assertEquals(RovingElvesBehavior.LLETYA, RovingElvesBehavior.camp(five - 1))
        assertEquals(RovingElvesBehavior.TYRAS, RovingElvesBehavior.camp(five))
        assertEquals(RovingElvesBehavior.LLETYA, RovingElvesBehavior.camp(2 * five))
    }

    @Test fun bothCampsAreStoodOnAndAnElfOutOfPlaceIsMoved() {
        for (camp in listOf(RovingElvesBehavior.LLETYA, RovingElvesBehavior.TYRAS)) for (l in camp.values) {
            Region.load(RegionManager.forId(l.regionId))
            assertTrue(RegionManager.isTeleportPermitted(l), "$l can be stood on")
        }
        val elf = NPC(NPCs.ISLWYN_1680, RovingElvesBehavior.LLETYA.getValue(NPCs.ISLWYN_1680))
        elf.behavior = RovingElvesBehavior()
        val now = RovingElvesBehavior.camp(core.game.world.GameWorld.ticks).getValue(NPCs.ISLWYN_1680)
        elf.properties.spawnLocation = if (now == RovingElvesBehavior.LLETYA.getValue(NPCs.ISLWYN_1680)) RovingElvesBehavior.TYRAS.getValue(NPCs.ISLWYN_1680) else RovingElvesBehavior.LLETYA.getValue(NPCs.ISLWYN_1680)
        elf.behavior.tick(elf)
        assertEquals(now, elf.properties.spawnLocation)
        assertEquals(now, elf.properties.teleportLocation)
    }
}
