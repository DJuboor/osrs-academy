package content.quest.forgettabletale

import content.data.Quests
import content.quest.forgettabletale.ForgettableTale.Companion as Q
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation

/** In-world cutscenes (no copied region), as The Giant Dwarf's are: tiles are given as world coordinates. */
abstract class FtCutscene(player: Player) : Cutscene(player) {
    init { base = Location.create(0, 0, 0) } // no copied region: region-local arguments are world coordinates
    protected fun x(x: Int) = x - base.x
    protected fun y(y: Int) = y - base.y
    protected fun npcSays(id: Int, text: String, expression: FacialExpression = FacialExpression.OLD_NORMAL) = dialogueUpdate(id, expression, text)
    protected fun playerSays(text: String, expression: FacialExpression = FacialExpression.NEUTRAL) = playerDialogueUpdate(expression, text)
}

/** Veldaban's send-off: the rebuilt statue, the quest's title, then the drunken dwarf's house. */
class OpeningCutscene(player: Player) : FtCutscene(player) {
    override fun setup() { setExit(Location.create(2913, 10221, 0)) }
    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, x(2879), y(10164), 1)
                moveCamera(x(2879), y(10155), 900)
                rotateCamera(x(2879), y(10178), 900)
                timedUpdate(2)
            }
            2 -> { fadeFromBlack(); dialogueLinesUpdate("Rise of the Red Axe, Part II", "Forgettable Tale of a Drunken Dwarf") }
            3 -> { fadeToBlack(); timedUpdate(4) }
            4 -> {
                teleport(player, x(2913), y(10221), 0)
                moveCamera(x(2905), y(10214), 900)
                rotateCamera(x(2912), y(10222), 300)
                timedUpdate(2)
            }
            5 -> { fadeFromBlack(); moveCamera(x(2909), y(10218), 600, 2); timedUpdate(5) }
            6 -> playerSays("Well, here I am... at the drunken dwarf's relative's residence, who is also drunken. I wonder what drunken tales he can tell me.")
            7 -> end { resetCamera() }
        }
    }
}

/** The camera pans across the railroad, and the player wonders how to cross. */
class ChasmCutscene(player: Player, private val line: String) : FtCutscene(player) {
    override fun setup() { setExit(player.location) }
    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { moveCamera(x(1862), y(4950), 700); rotateCamera(x(1880), y(4962), 200); timedUpdate(3) }
            1 -> { moveCamera(x(1870), y(4957), 900, 2); rotateCamera(x(1895), y(4975), 200, 2); timedUpdate(6) }
            2 -> playerSays(line)
            3 -> end(false) { resetCamera() }
        }
    }
}

/** Room 6: Hreidmar, Colonel Grimsson and the gnome emissary watch the first chaos dwarves march in; Grunsh finds the spy. */
class RedAxeCutscene(player: Player) : FtCutscene(player) {
    private val director = 2410
    private val grimsson = 2415
    private val grunsh = 2419
    private val emissary = 2420
    private val chaosDwarf = 2423

    override fun setup() { setExit(ForgettableTaleListeners.STATION) }
    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                addNPC(director, x(1873), y(4946), Direction.EAST, 2)
                addNPC(grimsson, x(1875), y(4947), Direction.WEST, 2)
                addNPC(emissary, x(1875), y(4945), Direction.WEST, 2)
                moveCamera(x(1865), y(4940), 700)
                rotateCamera(x(1874), y(4946), 300)
                playerSays("There's the Red Axe director again!")
            }
            1 -> npcSays(director, "How did the experiment go?")
            2 -> npcSays(grimsson, "The test subjects are still alive, director. They will suffice as soldiers.")
            3 -> npcSays(director, "Excellent! We are improving. Laneel!")
            4 -> npcSays(director, "Return to Arposandra and tell your superiors we've had a partial success.")
            5 -> npcSays(emissary, "I will tell them, but I'd like to see some of your test subjects first, if I may.")
            6 -> {
                for (i in 0 until 6) addNPC(chaosDwarf, x(1890 + i % 2), y(4945 + i / 2), Direction.WEST, 2)
                for ((i, dwarf) in getNPCs(chaosDwarf).withIndex()) move(dwarf, x(1879 + i % 2), y(4945 + i / 2))
                rotateCamera(x(1884), y(4946), 300, 3)
                npcSays(grimsson, "Look, here comes the first group!")
            }
            7 -> npcSays(director, "Behold the power of Zamorak!", FacialExpression.OLD_EVIL1)
            8 -> playerSays("Chaos dwarves!!!", FacialExpression.SCARED)
            9 -> playerSays("I must tell Veldaban!!!", FacialExpression.SCARED)
            10 -> {
                addNPC(grunsh, x(1866), y(4941), Direction.WEST, 2)
                move(getNPC(grunsh)!!, x(1864), y(4940))
                moveCamera(x(1868), y(4946), 500, 3)
                rotateCamera(x(1863), y(4940), 200, 3)
                timedUpdate(4)
            }
            11 -> npcSays(grunsh, "Lookings likes we's finding da spying creatures'ies!")
            12 -> {
                getNPC(grunsh)?.let { face(it, player); animate(it, Animation(711)) }
                visualize(player, -1, 80)
                timedUpdate(3)
            }
            13 -> playerSays("Nooooooo!", FacialExpression.SCARED)
            14 -> end {
                resetCamera()
                Q.setStage(player, Q.REPORT)
                ForgettableTaleListeners.resetRoom(player)
                sendPlayerDialogue(player, "Er, what? Where am I? Errrrr... I must tell Veldaban... something. Yes... ehm. I don't remember what though. Errr...")
            }
        }
    }
}

/** The ending: a kebab, a beer, a tale nobody believes, and Colonel Grimsson watching from the door. */
class PubCutscene(player: Player) : FtCutscene(player) {
    private val drunkenDwarf = 2429
    private val nolar = 2425
    private val worker = 2426
    private val gauss = 2428
    private val gunslik = 2424
    private val grimsson = 2416
    private val who = Ft.who(player)

    override fun setup() { setExit(Location.create(2914, 10193, 0)) }
    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, x(2914), y(10193), 0)
                addNPC(drunkenDwarf, x(2915), y(10193), Direction.WEST, 0)
                addNPC(nolar, x(2913), y(10194), Direction.SOUTH, 0)
                addNPC(worker, x(2915), y(10194), Direction.SOUTH, 0)
                addNPC(gauss, x(2912), y(10193), Direction.EAST, 0)
                addNPC(gunslik, x(2915), y(10192), Direction.NORTH, 0)
                moveCamera(x(2914), y(10188), 500)
                rotateCamera(x(2914), y(10193), 200)
                timedUpdate(2)
            }
            2 -> { fadeFromBlack(); playerSays("I knew it were you matey! 'Ere, have some of the good stuff!", FacialExpression.DRUNK) }
            3 -> npcSays(drunkenDwarf, "Very kind ob you, $who!", FacialExpression.OLD_DRUNK_LEFT)
            4 -> npcSays(nolar, "Tell us another tale, $who!", FacialExpression.OLD_HAPPY)
            5 -> npcSays(worker, "Tell us more about your kebabs!", FacialExpression.OLD_HAPPY)
            6 -> npcSays(gauss, "Haha, kebabs!", FacialExpression.OLD_LAUGH1)
            7 -> playerSays("Right, these kebabsh, right? *hic* A whole g-g-group of kebabs came marching in! I'm telling you! Marching in line!", FacialExpression.DRUNK)
            8 -> {
                getNPC(gunslik)?.let { sendChat(it, "Hahaha!") }
                getNPC(worker)?.let { sendChat(it, "Tee hee hee!") }
                playerSays("And then, I'll tell you... Then! Ehm...", FacialExpression.DRUNK)
            }
            9 -> playerSays("Then I'll have another drink!", FacialExpression.DRUNK)
            10 -> {
                // the player falls off the chair
                animate(player, Animation(836))
                getNPC(nolar)?.let { sendChat(it, "Hahaha!") }
                getNPC(worker)?.let { sendChat(it, "Hahaha, idiot!") }
                getNPC(gunslik)?.let { sendChat(it, "Tee hee hee!") }
                timedUpdate(5)
            }
            11 -> {
                addNPC(grimsson, x(2915), y(10190), Direction.NORTH, 0)
                rotateCamera(x(2915), y(10190), 200, 3)
                npcSays(grimsson, "Ha, the spell has worked its magic again.", FacialExpression.OLD_EVIL1)
            }
            12 -> {
                getNPC(grimsson)?.transform(2415) // Grimsson puts his helmet on
                npcSays(2415, "No one will believe that drunken fool now!", FacialExpression.OLD_EVIL1)
            }
            13 -> end {
                resetCamera()
                animate(player, Animation(-1))
                removeAttributes(player, Ft.ATTR_ATE, Ft.ATTR_DRANK)
                finishQuest(player, Quests.FORGETTABLE_TALE)
            }
        }
    }
}
