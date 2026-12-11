package core.game.activity

import TestUtils
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** A cutscene's copy of a region comes without the region's own NPCs unless the scene keeps them. */
class CutsceneTest {
    companion object { init { TestUtils.preTestSetup() } }

    private class Bare(player: core.game.node.entity.player.Player) : Cutscene(player) {
        override fun setup() {}
        override fun runStage(stage: Int) {}
    }

    private fun copied(scene: Cutscene) = (0 until 4).flatMap { scene.region.assembleNpcList(it) }.map { it.id }

    @Test
    fun a_copied_region_has_no_npcs_of_its_own_unless_kept() {
        TestUtils.getMockPlayer("cutscene-bare").use { p ->
            val scene = Bare(p)
            scene.loadRegion(9033) // the King Black Dragon's lair
            assertTrue(copied(scene).isEmpty(), "${copied(scene)}")
            scene.loadRegion(9033, keepNpcs = true)
            assertTrue(NPCs.KING_BLACK_DRAGON_50 in copied(scene), "${copied(scene)}")
            (0 until 4).flatMap { scene.region.assembleNpcList(it) }.forEach { it.clear() }
        }
    }
}
