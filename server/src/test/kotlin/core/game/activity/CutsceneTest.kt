package core.game.activity

import MockSession
import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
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

    // the fading end stopped at its teleport, before the fade back in: the black (120) stayed as the open overlay
    @Test
    fun a_fading_end_fades_back_in_and_leaves_no_overlay() {
        TestUtils.getMockPlayer("cutscene-fade").use { p ->
            val scene = Bare(p)
            scene.start()
            scene.end()
            TestUtils.advanceTicks(12, false)
            assertEquals(Components.FADE_FROM_BLACK_170, p.interfaceManager.overlay?.id)
            TestUtils.advanceTicks(core.game.node.entity.player.link.InterfaceManager.FADE_IN_TICKS + 8, false)
            assertEquals(null, p.interfaceManager.overlay)
        }
    }

    /** A new overlay covers the one before it only in the same place on the screen: from another, the client is told to take it off. */
    @Test
    fun an_overlay_replaced_from_another_place_is_taken_off_the_screen() {
        TestUtils.getMockPlayer("overlay-swap").use { p ->
            fun closes() = core.net.packet.PacketWriteQueue.flush().let { (p.session as MockSession).getPacketsWithOpcode(149).size }
            val telekinetic = 198; val dungeon = 1174 // one at the corner, one over the view
            p.interfaceManager.openOverlay(core.game.component.Component(telekinetic))
            val before = closes()
            p.interfaceManager.openOverlay(core.game.component.Component(dungeon))
            assertEquals(before + 1, closes(), "the first one's place is cleared")
            p.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_FROM_BLACK_170))
            assertEquals(before + 1, closes(), "one in the same place is covered, with nothing to clear")
        }
    }

    /** In the fixed frame some overlays share the main window's place: one closed or opened behind a window leaves it up, and the open one comes back as the window closes. */
    @Test
    fun an_overlay_behind_the_main_window_leaves_it_on_the_screen() {
        TestUtils.getMockPlayer("overlay-behind").use { p ->
            fun sent(opcode: Int) = core.net.packet.PacketWriteQueue.flush().let { (p.session as MockSession).getPacketsWithOpcode(opcode) }
            val m = p.interfaceManager
            val bank = Components.BANK_V2_MAIN_762
            fun place(id: Int) = core.game.component.ComponentDefinition.forId(id).let { it.getWindowPaneId(false) to it.getChildId(false) }
            val shared = core.game.component.ComponentDefinition.getDefinitions().entries
                .first { it.value.type == core.game.component.InterfaceType.OVERLAY_B && it.value.isWalkable && it.key != Components.FADE_FROM_BLACK_170 }.key
            assertEquals(place(bank), place(shared))
            fun opens() = sent(155).count { it.takeLast(2) == listOf((shared shr 8).toByte(), shared.toByte()) } // the interface's id last
            m.openOverlay(core.game.component.Component(shared))
            m.openComponent(bank)
            val (closes, shown) = sent(149).size to opens()
            m.closeOverlay()
            m.openOverlay(core.game.component.Component(shared))
            assertEquals(closes to shown, sent(149).size to opens(), "the window stays up")
            fun texts() = sent(171).size
            p.packetDispatch.sendString("Level: 12", shared, 1)
            val said = texts()
            m.close()
            assertEquals(shown + 1 to said + 1, opens() to texts(), "the overlay is back as it closes, its text with it")
            m.closeOverlay()
            m.openOverlay(core.game.component.Component(shared))
            m.openComponent(bank)
            m.close()
            assertEquals(said + 1, texts(), "opened anew, it has none of the last one's")
        }
    }
}
