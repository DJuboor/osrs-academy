package content.quest.templeatsenntisten

import content.quest.templeatsenntisten.TempleAtSenntisten.Companion as Q
import content.quest.templeatsenntisten.TempleIds as I
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.node.entity.player.Player
import core.game.world.map.Direction

/**
 * "Enter the Empty Lord", the communion with Zaros. The transcript's lines play as the dialogue they are ([TempleTalk]);
 * its stage directions move this scene: Azzanadra to the altar and to his knees, the workmen kneeling as the power comes,
 * the cut to the Abyss's dark mage, and to the Captured Temple, where two monks of Zamorak see their statue break.
 *
 * Not built: 575's broken statue (no such loc in 575's cache near the Captured Temple, nor a statue of Zamorak there to
 * break); the statue's breaking is the camera's shake and a burst of dust where the monks look.
 */
object TempleScenes {
    const val ABYSS = 12107            // the inner Abyss, the dark mage's ring
    const val CAPTURED_TEMPLE = 11574  // the Chaos Temple north of Falador

    fun communion(player: Player) {
        if (player.getCutscene() != null) return
        Communion(player).start()
    }

    /** A stage direction of the transcript, as it is reached. */
    fun direction(player: Player, text: String) {
        val scene = player.getCutscene() as? Communion ?: return
        when {
            text.startsWith("Azzanadra walks towards the altar.") -> scene.toAltar()
            text.startsWith("Azzanadra kneels") -> scene.kneel()
            text.startsWith("Azzanadra receives Zaros's power") -> scene.power()
            text.startsWith("Scene changes to the Abyss") -> scene.abyss()
            text.startsWith("Scene changes to the Captured Temple") -> scene.capturedTemple()
            text.startsWith("The Zamorak statue is broken") -> scene.statue()
        }
    }

    /** The section's end: back to the temple, and Azzanadra's thanks. */
    fun endCommunion(player: Player) {
        val scene = player.getCutscene() as? Communion
        val after = {
            Q.setStage(player, Q.CONTACT)
            TempleTalk.play(player, TempleTalk.REWARD, null)
        }
        if (scene == null) after() else scene.end { after() }
    }

    class Communion(player: Player) : Cutscene(player) {
        private val back = I.AZZANADRA_AT.transform(-2, -2, 0)

        override fun setup() {
            setExit(back)
            loadRegion(I.TEMPLE_REGION)
            addNPC(I.AZZANADRA, 45, 15, Direction.SOUTH)
            addNPC(I.WORKMAN, 38, 16, Direction.EAST)
            addNPC(I.WORKMAN, 52, 16, Direction.WEST)
            addNPC(I.WORKMAN, 36, 20, Direction.SOUTH_EAST)
        }

        override fun runStage(stage: Int) {
            if (stage != 0) return
            teleport(player, 43, 13)
            moveCamera(40, 20, 900)
            rotateCamera(45, 9, 300)
        }

        fun toAltar() { getNPC(I.AZZANADRA)?.let { move(it, 45, 12) } }

        fun kneel() { getNPC(I.AZZANADRA)?.let { animate(it, 645) } }

        fun power() {
            getNPC(I.AZZANADRA)?.let { visualize(it, 645, 1036) }
            getNPCs(I.WORKMAN).forEach { animate(it, 645) }
            moveCamera(45, 16, 600)
            rotateCamera(45, 9, 200)
        }

        fun abyss() {
            loadRegion(ABYSS)
            addNPC(I.DARK_MAGE, 31, 34, Direction.SOUTH)
            teleport(player, 31, 29)
            moveCamera(28, 28, 700)
            rotateCamera(31, 34, 200)
        }

        fun capturedTemple() {
            loadRegion(CAPTURED_TEMPLE)
            addNPC(I.MONK_OF_ZAMORAK, 52, 55, Direction.EAST)
            addNPC(I.MONK_OF_ZAMORAK, 54, 55, Direction.WEST)
            teleport(player, 53, 50)
            moveCamera(53, 48, 700)
            rotateCamera(53, 56, 200)
        }

        fun statue() {
            shakeCamera(CameraShakeType.PEDESTAL, 4, 6, 20, 4)
            sendGraphics(354, base.transform(53, 57, 0))
        }
    }
}
