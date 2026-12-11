package content.quest.catapultconstruction

import content.quest.catapultconstruction.CatapultConstruction.Companion.TESTED
import core.api.*
import core.api.utils.PlayerCamera
import core.game.interaction.InterfaceListener
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.rs09.consts.Components
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Testing the repaired catapult: the camera stands behind the catapult looking east over the three boulders marked
 * with a red cross (locs 29429 to 29431, varbits 4440 to 4442: 0 marked, 1 shattered); the side tab is the firing
 * panel (682: Carve-Left and Carve-Right for the direction, the counterweight arrows, Fire) and the overlay 680 is the
 * arrow at the bottom of the screen the target has to sit under. Turning the catapult turns the camera with it.
 *
 * The counterweight is varbit 4400 (0 to 6; the clientscripts fill one bar a step and stop at 6). Eight directions,
 * 0 the furthest left: the near middle boulder is direction 4 with an empty counterweight, the left one direction 0
 * with five bars, the right one direction 6 with all six (the RuneScape wiki's quick guide). Each shot lands where
 * the direction's bearing and the counterweight's range put it; only those three settings land on a boulder.
 */
class CatapultTesting : InterfaceListener {
    companion object {
        const val PANEL = 682
        const val ARROW = 680
        const val VB_WEIGHT = 4400
        const val MAX_WEIGHT = 6
        const val DIRECTIONS = 8
        private const val ATTR_DIR = "catcon:direction"
        private const val ATTR_FLYING = "catcon:flying"
        private const val ATTR_CAMERA = "catcon:camera"
        private const val ROCK_GFX = 857
        private const val IMPACT_GFX = 406
        /** The catapult's arm swinging (its loc's own sequence). */
        private const val CATAPULT_ANIM = 1223

        val CATAPULT: Location = Location.create(2185, 3183, 0)
        /** Boulder tile, its varbit. */
        val ROCKS = arrayOf(Location.create(2200, 3184, 0) to 4440, Location.create(2205, 3188, 0) to 4441, Location.create(2207, 3182, 0) to 4442)

        /** Degrees north of east for each direction: 0 lines up the left boulder, 4 the middle, 6 the right. */
        fun bearing(dir: Int) = if (dir <= 4) 14.036 - 2.557 * dir else 3.814 - 3.207 * (dir - 4)

        /** Tiles thrown for each counterweight setting: empty reaches the middle boulder, five bars the left, six the right. */
        fun range(weight: Int) = if (weight <= 5) 15.033 + 1.118 * weight else 22.023

        fun landing(dir: Int, weight: Int): Location {
            val a = Math.toRadians(bearing(dir))
            val d = range(weight)
            return Location.create(CATAPULT.x + (d * cos(a)).roundToInt(), CATAPULT.y + (d * sin(a)).roundToInt(), 0)
        }

        fun start(p: Player) {
            setAttribute(p, ATTR_DIR, 3)
            setVarbit(p, VB_WEIGHT, 3)
            lock(p, 100000)
            openInterface(p, Components.FADE_TO_BLACK_120)
            runTask(p, 3) {
                closeInterface(p)
                openInterface(p, Components.FADE_FROM_BLACK_170)
                openSingleTab(p, PANEL)
                openOverlay(p, ARROW)
                setVarc(p, 108, getVarbit(p, VB_WEIGHT))
                runcs2(p, 861)
                val camera = PlayerCamera(p)
                setAttribute(p, ATTR_CAMERA, camera)
                camera.setPosition(CATAPULT.x - 4, CATAPULT.y, 900)
                aim(p)
            }
        }

        private fun aim(p: Player) {
            val camera = getAttribute<PlayerCamera?>(p, ATTR_CAMERA, null) ?: return
            val a = Math.toRadians(bearing(getAttribute(p, ATTR_DIR, 3)))
            camera.rotateTo(CATAPULT.x + (20 * cos(a)).roundToInt(), CATAPULT.y + (20 * sin(a)).roundToInt(), 0, 100)
        }

        fun fire(p: Player) {
            if (getAttribute(p, ATTR_FLYING, false)) return
            setAttribute(p, ATTR_FLYING, true)
            val land = landing(getAttribute(p, ATTR_DIR, 3), getVarbit(p, VB_WEIGHT))
            getScenery(CATAPULT)?.let { animateScenery(p, it, CATAPULT_ANIM) }
            playAudio(p, 1440)
            val distance = CATAPULT.getDistance(land).toInt()
            val speed = 60 + distance * 5
            Projectile.create(CATAPULT, land, ROCK_GFX, 80, 0, 0, speed, 25, distance).send()
            runWorldTask(maxOf(1, speed / 30)) {
                removeAttribute(p, ATTR_FLYING)
                sendGraphics(IMPACT_GFX, land)
                val rock = ROCKS.firstOrNull { it.first == land } ?: return@runWorldTask
                if (getVarbit(p, rock.second) == 1) return@runWorldTask
                setVarbit(p, rock.second, 1, true)
                sendMessage(p, "Target hit! The rock shatters as your shot smashes down.")
                if (ROCKS.all { getVarbit(p, it.second) == 1 }) tested(p)
            }
        }

        private fun tested(p: Player) {
            CatapultConstruction.setStage(p, TESTED)
            sendDialogueLines(p, "Right on target!", "The catapult is fully tested.")
            runTask(p, 3) {
                sendNPCDialogue(p, CatapultConstructionListeners.GUARD, "That's right on target, mate. Come and have a word when yer not busy.")
                openInterface(p, Components.FADE_TO_BLACK_120)
                runTask(p, 3) { stop(p); openInterface(p, Components.FADE_FROM_BLACK_170) }
            }
        }

        /** Back to the player's own view; the shattered boulders stay shattered. */
        fun stop(p: Player) {
            getAttribute<PlayerCamera?>(p, ATTR_CAMERA, null)?.reset()
            removeAttribute(p, ATTR_CAMERA)
            removeAttribute(p, ATTR_FLYING)
            if (p.interfaceManager.singleTab?.id == PANEL) p.interfaceManager.closeSingleTab()
            closeOverlay(p)
            unlock(p)
        }

        /** For quest_helper: the presses that hit the next boulder still standing, from the panel's current setting. */
        fun puzzleClicks(p: Player): List<Map<String, Any>>? {
            if (CatapultConstruction.stage(p) != CatapultConstruction.TESTING) return null
            val wanted = arrayOf(4 to 0, 0 to 5, 6 to 6)
            val next = ROCKS.indices.firstOrNull { getVarbit(p, ROCKS[it].second) == 0 } ?: return emptyList()
            val (dir, weight) = wanted[next]
            val out = ArrayList<Map<String, Any>>()
            fun click(comp: Int, option: String) { out += linkedMapOf<String, Any>("interface" to PANEL, "component" to comp, "option" to option) }
            val d = dir - getAttribute(p, ATTR_DIR, 3)
            repeat(Math.abs(d)) { if (d > 0) click(11, "Carve-Right") else click(9, "Carve-Left") }
            val w = weight - getVarbit(p, VB_WEIGHT)
            repeat(Math.abs(w)) { if (w > 0) click(25, "Increase-Weight") else click(24, "Decrease-Weight") }
            click(3, "Fire-Catapult")
            return out
        }
    }

    override fun defineInterfaceListeners() {
        on(PANEL) { player, _, _, button, _, _ ->
            val dir = getAttribute(player, ATTR_DIR, 3)
            when (button) {
                9 -> if (dir > 0) { setAttribute(player, ATTR_DIR, dir - 1); aim(player) }
                11 -> if (dir < DIRECTIONS - 1) { setAttribute(player, ATTR_DIR, dir + 1); aim(player) }
                24 -> setVarbit(player, VB_WEIGHT, maxOf(0, getVarbit(player, VB_WEIGHT) - 1))
                25 -> setVarbit(player, VB_WEIGHT, minOf(MAX_WEIGHT, getVarbit(player, VB_WEIGHT) + 1))
                3 -> fire(player)
            }
            return@on true
        }
        onClose(PANEL) { player, _ ->
            if (getAttribute<PlayerCamera?>(player, ATTR_CAMERA, null) != null) runTask(player, 0) { stop(player) }
            return@onClose true
        }
    }
}
