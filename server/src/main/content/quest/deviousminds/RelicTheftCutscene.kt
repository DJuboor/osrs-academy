package content.quest.deviousminds

import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import org.rs09.consts.Sounds

/**
 * The theft in Entrana's church, played in a copy of the church's region (11316) after the glowing pouch goes on the
 * altar: three monks carry the relic up the aisle, the assassin teleports in with the bow-sword and cuts the first
 * down, the High Priest cries "Protect the relic!", the relic-bearer runs and is shot, the last monk strikes with his
 * staff ("You won't have it!") and is cut down, and the assassin takes the relic and teleports out as the pouch on
 * the altar explodes and the High Priest shields himself. Order and overhead lines are the transcript's; the jingle is
 * "Assassin Attack!" (OSRS cache jingle 92). The cache's own quest animations are used (2993-2996 relic carry and walk,
 * the monks' death, the assassin's teleport; spot animations 503-505); the weapon swings, the bow shot, the staff
 * blow, the pick-up and the priest's flinch are generic human animations, and the camera tiles are this world's.
 */
class RelicTheftCutscene(player: Player) : Cutscene(player) {

    companion object {
        const val REGION = 11316            // Entrana church; region-local tiles below are from (2816, 3328)
        const val HIGH_PRIEST = 3078
        const val MONK = 3079
        const val RELIC_MONK = 3080         // bas 814: the relic carry stand and walk (seq 2993, 2994)
        const val ASSASSIN = 3081

        const val ANIM_DEAD = 2995          // DEVIOUS_DEAD
        const val ANIM_TELEPORT = 2996      // DEVIOUS_ASSASSIN_TELEPORT
        const val GFX_TELEPORT_IN = 503
        const val GFX_TELEPORT_OUT = 504
        const val GFX_EXPLOSION = 505
        const val JINGLE_ASSASSIN_ATTACK = 92

        const val ANIM_SLASH = 407          // two-handed slash
        const val ANIM_SHOOT = 426          // bow shot
        const val ANIM_STAFF = 393          // staff blow
        const val ANIM_PICK_UP = 827
        const val ANIM_FLINCH = 424         // defend
        const val PROJECTILE_ARROW = 10
    }

    private val first get() = getNPCs(MONK)[0]
    private val last get() = getNPCs(MONK)[1]
    private val bearer get() = getNPC(RELIC_MONK)!!
    private val priest get() = getNPC(HIGH_PRIEST)!!
    private val assassin get() = getNPC(ASSASSIN)!!

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(REGION)
        addNPC(HIGH_PRIEST, 35, 20, Direction.WEST)
        addNPC(MONK, 28, 20, Direction.EAST)
        addNPC(RELIC_MONK, 27, 20, Direction.EAST)
        addNPC(MONK, 26, 20, Direction.EAST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                timedUpdate(4)
            }
            1 -> {
                teleport(player, 36, 23)
                setVarbit(player, DeviousMinds.VARBIT_ALTAR, 1)
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                moveCamera(29, 25, 650)
                rotateCamera(33, 20, 200)
                move(first, 33, 20)
                move(bearer, 32, 20)
                move(last, 31, 20)
                timedUpdate(7)
            }
            3 -> {
                addNPC(ASSASSIN, 32, 21, Direction.SOUTH)
                visualize(assassin, ANIM_TELEPORT, GFX_TELEPORT_IN)
                playJingle(player, JINGLE_ASSASSIN_ATTACK)
                moveCamera(30, 24, 500, 4)
                timedUpdate(2)
            }
            4 -> {
                face(assassin, first)
                animate(assassin, ANIM_SLASH)
                timedUpdate(1)
            }
            5 -> {
                animate(first, ANIM_DEAD)
                face(priest, assassin)
                sendChat(priest, "Protect the relic!")
                timedUpdate(2)
            }
            6 -> {
                move(bearer, 26, 20)
                rotateCamera(29, 20, 200, 4)
                timedUpdate(3)
            }
            7 -> {
                face(assassin, bearer)
                animate(assassin, ANIM_SHOOT)
                spawnProjectile(assassin, bearer, PROJECTILE_ARROW)
                timedUpdate(2)
            }
            8 -> {
                animate(bearer, ANIM_DEAD)
                sendChat(last, "You won't have it!")
                move(last, 31, 21)
                rotateCamera(32, 21, 200, 4)
                timedUpdate(2)
            }
            9 -> {
                face(last, assassin)
                animate(last, ANIM_STAFF)
                timedUpdate(1)
            }
            10 -> {
                face(assassin, last)
                animate(assassin, ANIM_SLASH)
                timedUpdate(1)
            }
            11 -> {
                animate(last, ANIM_DEAD)
                val at = bearer.location
                move(assassin, at.x - base.x + 1, at.y - base.y)
                rotateCamera(at.x - base.x, at.y - base.y, 200, 4)
                timedUpdate(5)
            }
            12 -> {
                face(assassin, bearer)
                animate(assassin, ANIM_PICK_UP)
                timedUpdate(2)
            }
            13 -> {
                visualize(assassin, ANIM_TELEPORT, GFX_TELEPORT_OUT)
                rotateCamera(37, 20, 200, 4)
                timedUpdate(2)
            }
            14 -> {
                assassin.clear()
                sendGraphics(GFX_EXPLOSION, base.transform(37, 20, 0))
                playAudio(player, Sounds.EXPLOSION_1487)
                setVarbit(player, DeviousMinds.VARBIT_ALTAR, 2)
                face(priest, base.transform(37, 20, 0))
                animate(priest, ANIM_FLINCH)
                shakeCamera(CameraShakeType.PEDESTAL, 1, 4, 128, 2)
                timedUpdate(4)
            }
            15 -> {
                shakeCamera(CameraShakeType.PEDESTAL, 0, 0, 0, 0)
                resetCamera()
                end {
                    findLocalNPC(player, org.rs09.consts.NPCs.HIGH_PRIEST_216)?.let {
                        DialogueLabeller.open(player, HighPriestDeviousDialogue(), it)
                    }
                }
            }
        }
    }

    private fun face(npc: NPC, at: core.game.world.map.Location) = npc.faceLocation(at)
}
