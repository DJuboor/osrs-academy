package content.quest.perilsoficemountain

import content.quest.perilsoficemountain.PerilsOfIceMountain.Companion as Q
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.component.Component
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Components

/** The quest's fades; its three scenes are the Cutscene classes below, each in its own copy of the map. */
object PerilsScenes {
    fun fadeOut(player: Player) {
        player.interfaceManager.closeOverlay()
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
    }

    fun fadeIn(player: Player) {
        player.interfaceManager.closeOverlay()
        player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
    }

    /** The cutscene-only people the cache keeps for these scenes (no options, so nobody can talk to them). */
    const val CS_ARBLENAP = 7717
    const val CS_BORDISS = 7718
    const val CS_ALTHRIC = 7719
    const val CS_DRORKAR = 7720
    const val CS_NURMOF = 7721
    /** A gnome under a parachute, the cache's own landing object for the garden scene. */
    const val PARACHUTE = 31029
}

/**
 * Watering Brother Althric's roses: they recover, and Professor Arblenap lands in the garden by parachute and asks the
 * way to the mountain. Unlocks "Icy a Worried Gnome". Played in a copy of the Monastery's region (12086, base 3008,3456).
 */
class RosesCutscene(player: Player) : Cutscene(player) {
    private fun lx(x: Int) = x - 3008
    private fun ly(y: Int) = y - 3456
    private var chute: Scenery? = null

    override fun setup() {
        setExit(player.location)
        loadRegion(12086)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, lx(3047), ly(3504))
                addNPC(PerilsScenes.CS_ALTHRIC, lx(3049), ly(3506), Direction.WEST)
                addNPC(PerilsScenes.CS_BORDISS, lx(3051), ly(3504), Direction.WEST)
                setVarbit(player, Q.VARBIT, 49)
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                face(player, base.transform(lx(3048), ly(3504), 0))
                moveCamera(lx(3043), ly(3500), 450)
                rotateCamera(lx(3048), ly(3505), 300)
                animate(player, Animation(2293))
                timedUpdate(4)
            }
            3 -> {
                setVarbit(player, Q.VARBIT, 50)
                playerDialogueUpdate(FacialExpression.HAPPY, "There we go!")
            }
            4 -> {
                dialogueClose()
                val landing = base.transform(lx(3052), ly(3499), 0)
                chute = addScenery(PerilsScenes.PARACHUTE, landing, 0, 10)
                face(player, landing)
                getNPC(PerilsScenes.CS_ALTHRIC)?.let { face(it, landing) }
                getNPC(PerilsScenes.CS_BORDISS)?.let { face(it, landing) }
                moveCamera(lx(3047), ly(3496), 500, 3)
                rotateCamera(lx(3053), ly(3500), 300, 3)
                timedUpdate(5)
            }
            5 -> dialogueUpdate(PerilsScenes.CS_ALTHRIC, FacialExpression.AMAZED, "What's that?")
            6 -> dialogueUpdate(PerilsScenes.CS_BORDISS, FacialExpression.OLD_ANGRY1, "Holy, flaming-")
            7 -> dialogueUpdate(PerilsScenes.CS_ALTHRIC, FacialExpression.ANGRY, "Bordiss! Language!")
            8 -> {
                dialogueClose()
                chute?.let { removeScenery(it) }
                addNPC(PerilsScenes.CS_ARBLENAP, lx(3053), ly(3500), Direction.NORTH_WEST)
                timedUpdate(2)
            }
            9 -> dialogueUpdate(PerilsScenes.CS_ARBLENAP, FacialExpression.OLD_DISTRESSED, "Where am I? Where's the mountain? How do I get to the mountain?")
            10 -> dialogueUpdate(PerilsScenes.CS_ALTHRIC, FacialExpression.NEUTRAL, "Um, hello? Welcome to the Monastery of Saradomin.")
            11 -> dialogueUpdate(PerilsScenes.CS_ARBLENAP, FacialExpression.OLD_DISTRESSED, "The mountain! How do I get to it?")
            12 -> dialogueUpdate(PerilsScenes.CS_ALTHRIC, FacialExpression.NEUTRAL, "Just go out of the main doors to the south and then head west-")
            13 -> dialogueUpdate(PerilsScenes.CS_ARBLENAP, FacialExpression.OLD_HAPPY, "Thank you! Got to go!")
            14 -> {
                dialogueClose()
                getNPC(PerilsScenes.CS_ARBLENAP)?.let { move(it, lx(3053), ly(3490)) }
                getNPC(PerilsScenes.CS_ALTHRIC)?.let { face(it, player) }
                rotateCamera(lx(3050), ly(3500), 300, 2)
                timedUpdate(5)
            }
            15 -> dialogueUpdate(PerilsScenes.CS_ALTHRIC, FacialExpression.THINKING, "What an odd little man. Perhaps you should see what he wants.")
            16 -> end {
                Q.setStage(player, Q.GNOME)
                player.musicPlayer.unlock(Q.MUSIC_WORRIED_GNOME, true)
            }
        }
    }
}

/**
 * The fourth baby icefiend: the ground shakes, Professor Arblenap cowers and escapes by grand seed pod, and an avalanche
 * strikes the northern end of the mountain. Unlocks "Icy Trouble Ahead". A copy of region 12086.
 */
class AvalancheCutscene(player: Player) : Cutscene(player) {
    private fun lx(x: Int) = x - 3008
    private fun ly(y: Int) = y - 3456

    override fun setup() {
        setExit(player.location)
        loadRegion(12086)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, lx(3011), ly(3466))
                addNPC(PerilsScenes.CS_ARBLENAP, lx(3010), ly(3466), Direction.EAST)
                face(player, base.transform(lx(3010), ly(3466), 0))
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                moveCamera(lx(3015), ly(3461), 400)
                rotateCamera(lx(3010), ly(3466), 300)
                dialogueUpdate(PerilsScenes.CS_ARBLENAP, FacialExpression.OLD_HAPPY, "Thank you!")
            }
            3 -> {
                dialogueClose()
                player.musicPlayer.unlock(Q.MUSIC_TROUBLE_AHEAD, true)
                shakeCamera(CameraShakeType.TRUCK, 2, 6, 128, 3)
                timedUpdate(3)
            }
            4 -> {
                resetCamera()
                moveCamera(lx(3015), ly(3461), 400)
                rotateCamera(lx(3010), ly(3466), 300)
                dialogueUpdate(PerilsScenes.CS_ARBLENAP, FacialExpression.OLD_DISTRESSED, "What was that? Ground shaking. Not good!")
            }
            5 -> {
                dialogueClose()
                shakeCamera(CameraShakeType.PEDESTAL, 3, 8, 128, 3)
                getNPC(PerilsScenes.CS_ARBLENAP)?.let { animate(it, Animation(2105)) }
                timedUpdate(3)
            }
            6 -> {
                resetCamera()
                moveCamera(lx(3015), ly(3461), 400)
                rotateCamera(lx(3010), ly(3466), 300)
                dialogueUpdate(PerilsScenes.CS_ARBLENAP, FacialExpression.OLD_DISTRESSED, "I, well, um, I think I've got enough icefiends anyway. Got to go!")
            }
            7 -> {
                dialogueClose()
                getNPC(PerilsScenes.CS_ARBLENAP)?.let { visualize(it, Animation(4547), Graphics(768)) }
                timedUpdate(3)
            }
            8 -> {
                getNPC(PerilsScenes.CS_ARBLENAP)?.clear()
                moveCamera(lx(3012), ly(3478), 900, 2)
                rotateCamera(lx(3014), ly(3503), 400, 2)
                shakeCamera(CameraShakeType.TRUCK, 4, 10, 128, 4)
                for (x in 3010..3018 step 4) for (y in 3496..3506 step 5) sendGraphics(Graphics(364), base.transform(lx(x), ly(y), 0))
                timedUpdate(6)
            }
            9 -> end {
                resetCamera()
                sendPlayerDialogue(player, "The avalanche seemed to be centred on the northern end of the mountain. Maybe I should see if it has done any damage there.", FacialExpression.THINKING)
            }
        }
    }
}

/**
 * Some time later: Bordiss's wind power station stands where Drorkar's was, and Nurmof sends Drorkar home. Ends the
 * quest. A copy of the power station's region (11829, base 2944,3392), drawn at stage 150.
 */
class WindmillCutscene(player: Player) : Cutscene(player) {
    private fun lx(x: Int) = x - 2944
    private fun ly(y: Int) = y - 3392

    override fun setup() {
        setExit(player.location)
        loadRegion(11829)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                setVarbit(player, Q.VARBIT, Q.VARBIT_COMPLETE)
                teleport(player, lx(3001), ly(3459))
                addNPC(PerilsScenes.CS_DRORKAR, lx(2999), ly(3457), Direction.SOUTH)
                addNPC(PerilsScenes.CS_BORDISS, lx(3000), ly(3457), Direction.SOUTH)
                addNPC(PerilsScenes.CS_NURMOF, lx(3002), ly(3457), Direction.SOUTH)
                face(player, base.transform(lx(3000), ly(3452), 0))
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                moveCamera(lx(3001), ly(3464), 450)
                rotateCamera(lx(3000), ly(3452), 300)
                dialogueUpdate("Some time later...")
            }
            3 -> dialogueUpdate(PerilsScenes.CS_DRORKAR, FacialExpression.OLD_ANGRY1, "The wind power station will never work! Windmills are only good for grinding flour! Wind could never generate the power required.")
            4 -> {
                moveCamera(lx(3001), ly(3466), 1400, 1)
                rotateCamera(lx(3000), ly(3451), 1000, 1)
                dialogueUpdate(PerilsScenes.CS_BORDISS, FacialExpression.OLD_HAPPY, "Nurmof, the wind power station is attached to your pickaxe machine and both are running smoothly.")
            }
            5 -> dialogueUpdate(PerilsScenes.CS_NURMOF, FacialExpression.OLD_HAPPY, "Thank you, Bordiss.")
            6 -> dialogueUpdate(PerilsScenes.CS_DRORKAR, FacialExpression.OLD_ANGRY1, "You fools! Don't you see that, um, my power station was staving off a new ice age? Yes! You have doomed yourselves!")
            7 -> {
                moveCamera(lx(3001), ly(3463), 450, 2)
                rotateCamera(lx(3000), ly(3457), 300, 2)
                dialogueUpdate(PerilsScenes.CS_NURMOF, FacialExpression.OLD_ANGRY1, "Shut up, Drorkar!")
            }
            8 -> dialogueUpdate(PerilsScenes.CS_NURMOF, FacialExpression.OLD_ANGRY1, "Go back to Keldagrim and tell your masters not to interfere with us any more.")
            9 -> {
                dialogueClose()
                getNPC(PerilsScenes.CS_NURMOF)?.let { face(it, player) }
                getNPC(PerilsScenes.CS_DRORKAR)?.let { move(it, lx(2996), ly(3466)) }
                timedUpdate(3)
            }
            10 -> dialogueUpdate(PerilsScenes.CS_NURMOF, FacialExpression.OLD_HAPPY, "Thank you, ${player.username}. I cannot reward you financially, but I think I have a better reward.")
            11 -> end {
                removeItem(player, Q.PLANS)
                finishQuest(player, content.data.Quests.PERILS_OF_ICE_MOUNTAIN)
                Q.quest(player).updateVarps(player)
            }
        }
    }
}
