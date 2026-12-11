package content.quest.onesmallfavour

import content.quest.onesmallfavour.OneSmallFavour as F
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location

/*
 * One Small Favour's four camera scenes, played where the player stands (no copy of the map is made): the rock
 * standing up as the Slagilith, the mended weathervane swinging into the wind, the landing lights coming on down the
 * strip, and Hammerspike's gang closing in. The camera tiles and heights are chosen for this world's map; no local
 * source records the original camera script.
 */

/** A scene on the live map: camera tiles are given as world coordinates. */
abstract class FavourScene(player: Player) : Cutscene(player) {
    override fun setup() {}
    protected fun camera(at: Location, height: Int, speed: Int = 100) = moveCamera(at.x - base.x, at.y - base.y, height, speed)
    protected fun look(at: Location, height: Int, speed: Int = 100) = rotateCamera(at.x - base.x, at.y - base.y, height, speed)
}

/**
 * The animate rock scroll is read: the rock pile beside the sculpture heaves itself upright (the cache's rising
 * animation, 1753, the stand of NPC 1804) while the cave shakes, then the Slagilith goes for whoever woke it.
 */
class SlagilithScene(player: Player) : FavourScene(player) {
    private lateinit var slagilith: NPC

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                val pile = FavourListeners.ROCK_PILE_AT
                player.faceLocation(pile)
                playAudio(player, FavourListeners.SOUND_ANIMATE_ROCK)
                camera(Location.create(2615, 9838, 0), 520)
                look(pile, 250)
                timedUpdate(2)
            }
            1 -> {
                slagilith = FavourListeners.wakeSlagilith(player)
                shakeCamera(CameraShakeType.PEDESTAL, 2, 6, 128, 2)
                shakeCamera(CameraShakeType.TRUCK, 1, 4, 128, 2)
                sendMessage(player, "The rock around the girl heaves, tears itself loose and stands up.")
                timedUpdate(4)
            }
            2 -> {
                camera(Location.create(2616, 9836, 0), 380, 4)
                look(FavourListeners.ROCK_PILE_AT, 300, 4)
                timedUpdate(3)
            }
            3 -> {
                shakeCamera(CameraShakeType.PEDESTAL, 0, 0, 0, 0)
                shakeCamera(CameraShakeType.TRUCK, 0, 0, 0, 0)
                resetCamera()
                endWithoutFade { if (slagilith.isActive) slagilith.attack(player) }
            }
        }
    }
}

/** The last part goes back on: the camera lifts off the roof and circles as the vane swings round into the wind. */
class WeathervaneScene(player: Player) : FavourScene(player) {
    override fun runStage(stage: Int) {
        val vane = Location.create(2702, 3476, 3)
        when (stage) {
            0 -> {
                player.faceLocation(vane)
                camera(Location.create(2706, 3471, 3), 1250)
                look(vane, 1050)
                timedUpdate(2)
            }
            1 -> {
                FavourListeners.vaneDone(player)
                playAudio(player, FavourListeners.SOUND_FIX_VANE)
                sendMessage(player, "The weathervane swings round into the wind.")
                camera(Location.create(2699, 3471, 3), 1350, 3)
                look(vane, 1050, 3)
                timedUpdate(6)
            }
            2 -> {
                resetCamera()
                endWithoutFade { sendMessage(player, "You should tell Phantuwti.") }
            }
        }
    }
}

/** The eighth gem is fitted: the camera rises over the east end of the strip and runs west as the lights begin to flash. */
class LandingLightsScene(player: Player) : FavourScene(player) {
    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                camera(Location.create(2558, 2971, 0), 700)
                look(Location.create(2545, 2971, 0), 150)
                timedUpdate(2)
            }
            1 -> {
                FavourListeners.lightsDone(player)
                sendMessage(player, "All eight landing lights flicker, catch, and begin to flash.")
                camera(Location.create(2548, 2971, 0), 450, 3)
                look(Location.create(2540, 2970, 0), 150, 3)
                timedUpdate(7)
            }
            2 -> {
                resetCamera()
                endWithoutFade { sendMessage(player, "You should tell Gnormadium Avlafrim.") }
            }
        }
    }
}

/** "Get 'im, lads!": the camera pulls back over the cavern as the three gang members turn on the player. */
class GangScene(player: Player, private val hammerspike: NPC) : FavourScene(player) {
    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                camera(player.location.transform(4, -4, 0), 650)
                look(hammerspike.location, 200)
                sendChat(hammerspike, "Get 'im, lads!")
                timedUpdate(2)
            }
            1 -> {
                for (id in FavourListeners.GANG) {
                    val member = findLocalNPC(player, id) ?: continue
                    member.faceLocation(player.location)
                    sendChat(member, "Right, boss!")
                }
                camera(player.location.transform(-3, -5, 0), 500, 3)
                look(player.location, 150, 3)
                timedUpdate(4)
            }
            2 -> {
                resetCamera()
                endWithoutFade { FavourListeners.gangAttack(player, hammerspike) }
            }
        }
    }
}
