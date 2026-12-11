package content

import TestUtils
import content.quest.demonslayer.DemonSlayerCutscene
import content.quest.demonslayer.WallyCutscenePlugin
import core.game.activity.CutscenePlugin
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Demon Slayer: its two cutscenes play in a copy of the stone circle south of Varrock. */
class DemonSlayerTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun copiedNpcs(scene: CutscenePlugin): List<String> {
        scene.configure()
        val region = RegionManager.forId(scene.base.regionId)
        return (0..3).flatMap { region.assembleNpcList(it) }.map { it.name }
    }

    // the circle's aggressive dark wizards came along, attacked the locked player and closed the scene's dialogue
    @Test
    fun the_cutscenes_bring_none_of_the_circle_s_monsters() {
        TestUtils.getMockPlayer("ds-scenes").use { p ->
            assertEquals(emptyList<String>(), copiedNpcs(WallyCutscenePlugin(p)))
            assertEquals(emptyList<String>(), copiedNpcs(DemonSlayerCutscene(p)))
        }
    }
}
