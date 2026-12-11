package content.quest.thegiantdwarf

import content.data.Quests
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location

/**
 * The first trip down the Kelda. The river has the boatman's ship moored at four places between the mines and the
 * palace (the ship's wheels at 2839,10135, 2853,10136, 2874,10146 and 2878,10165, all on the deck's plane): the ride
 * cuts from deck to deck, and from the last the ship runs into the statue that stands over the river at 2878,10177.
 * The quest starts at the crash, so a ride cut short leaves nothing behind. Runs in the world itself, not a copy:
 * the statue is drawn per player from varbits, and the last deck and the statue lie in different map squares.
 */
class BoatRideCutscene(player: Player) : Cutscene(player) {
    private val boatman = TheGiantDwarfListeners.BOATMAN
    private fun x(x: Int) = x - base.x
    private fun y(y: Int) = y - base.y

    override fun setup() {
        setExit(player.location)
        if (player.settings.isRunToggled) player.settings.toggleRun()
    }

    private fun deck(px: Int, py: Int, bx: Int, by: Int) {
        teleport(player, x(px), y(py), 1)
        val npc = getNPC(boatman)
        if (npc == null) addNPC(boatman, x(bx), y(by), Direction.NORTH, 1) else teleport(npc, x(bx), y(by), 1)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> { deck(2839, 10134, 2838, 10135); timedUpdate(2) }
            2 -> {
                fadeFromBlack()
                moveCamera(x(2839), y(10127), 650)
                rotateCamera(x(2839), y(10136), 300)
                dialogueUpdate(boatman, FacialExpression.OLD_HAPPY, "All aboard! Cast off there! Next stop, Keldagrim!")
            }
            3 -> {
                moveCamera(x(2839), y(10131), 500, 2)
                playerDialogueUpdate(FacialExpression.ASKING, "Is this ship supposed to rattle like that?")
            }
            4 -> dialogueUpdate(boatman, FacialExpression.OLD_NORMAL, "She's steam-driven, human! Finest dwarven engineering. A bit of rattle means she's working.")
            5 -> { fadeToBlack(); timedUpdate(4) }
            6 -> { deck(2874, 10145, 2875, 10148); timedUpdate(2) }
            7 -> {
                fadeFromBlack()
                moveCamera(x(2874), y(10138), 700)
                rotateCamera(x(2876), y(10165), 500)
                dialogueUpdate(boatman, FacialExpression.OLD_HAPPY, "There she is: Keldagrim! And the great statue of King Alvis, who founded the Consortium. Five hundred years he's stood over the Kelda.")
            }
            8 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "Aren't we going a bit fast?")
            9 -> dialogueUpdate(boatman, FacialExpression.OLD_NORMAL, "Fast? I've made this run a thousand times! I just ease her off like so, and... that's odd. She's not answering the wheel.")
            10 -> { fadeToBlack(); timedUpdate(4) }
            11 -> { deck(2879, 10164, 2879, 10166); timedUpdate(2) }
            12 -> {
                fadeFromBlack()
                moveCamera(x(2879), y(10155), 900)
                rotateCamera(x(2879), y(10178), 900)
                sendChat(getNPC(boatman)!!, "Hold on to something!")
                timedUpdate(3)
            }
            13 -> {
                moveCamera(x(2879), y(10162), 900, 3)
                sendChat(player, "Look out!")
                timedUpdate(3)
            }
            14 -> {
                // the crash: the quest begins here, and with it the statue's body and head are gone
                shakeCamera(CameraShakeType.TRUCK, 4, 6, 20, 4)
                shakeCamera(CameraShakeType.PEDESTAL, 4, 6, 20, 4)
                if (startQuest(player, Quests.THE_GIANT_DWARF)) {
                    setExit(TheGiantDwarfListeners.VELDABAN_TILE)
                    setAttribute(player, "/save:keldagrim-visited", true)
                }
                sendMessage(player, "The ship smashes into the statue of King Alvis!")
                timedUpdate(5)
            }
            15 -> dialogueLinesUpdate("The statue cracks at the waist and crashes into the river.", "Dwarves come running along both banks. The Black Guard is among them.")
            16 -> dialogueUpdate(boatman, FacialExpression.OLD_NORMAL, "Er. It was only a little accident. ...It was the human's idea!")
            17 -> end {
                resetCamera()
                if (TheGiantDwarf.stage(player) == TheGiantDwarf.ARRESTED) {
                    player.musicPlayer.unlock(396, true) // Land of the Dwarves
                    sendMessage(player, "The Black Guard arrests you and marches you to their headquarters.")
                    val veldaban = findLocalNPC(player, TheGiantDwarfListeners.VELDABAN)
                    if (veldaban != null) DialogueLabeller.open(player, VeldabanDialogue(), veldaban)
                }
            }
        }
    }
}

/**
 * The Consortium's meeting, in the chamber on the palace's top floor: the eight directors (their cutscene NPCs, 2219
 * and 2221 to 2227) round the Consortium's table, Commander Veldaban (2228) and you before them.
 */
class ConsortiumMeetingCutscene(player: Player) : Cutscene(player) {
    companion object {
        const val VELDABAN = 2228
        const val RED_AXE = 2227
        /** A company's director as the meeting shows him. */
        fun director(company: TheGiantDwarf.Company) = when (company) {
            TheGiantDwarf.Company.PURPLE_PEWTER -> 2219
            TheGiantDwarf.Company.BLUE_OPAL -> 2221
            TheGiantDwarf.Company.YELLOW_FORTUNE -> 2222
            TheGiantDwarf.Company.GREEN_GEMSTONE -> 2223
            TheGiantDwarf.Company.WHITE_CHISEL -> 2224
            TheGiantDwarf.Company.SILVER_COG -> 2225
            TheGiantDwarf.Company.BROWN_ENGINE -> 2226
        }
    }

    private val company = TheGiantDwarf.company(player) ?: TheGiantDwarf.Company.BLUE_OPAL
    private val mine = director(company)
    /** A director who is neither yours nor the Red Axe's, to argue the other side. */
    private val rival = if (company == TheGiantDwarf.Company.PURPLE_PEWTER) 2221 else 2219
    private val rivalName = if (company == TheGiantDwarf.Company.PURPLE_PEWTER) "Blue Opal" else "Purple Pewter"
    private fun x(x: Int) = x - base.x
    private fun y(y: Int) = y - base.y

    override fun setup() {
        setExit(TheGiantDwarfListeners.VELDABAN_TILE)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, x(2880), y(10195), 2)
                addNPC(VELDABAN, x(2879), y(10195), Direction.NORTH, 2)
                // west of the table, south to north, then east of it, then the Red Axe at its head
                addNPC(2219, x(2877), y(10197), Direction.EAST, 2)
                addNPC(2221, x(2877), y(10198), Direction.EAST, 2)
                addNPC(2222, x(2877), y(10199), Direction.EAST, 2)
                addNPC(2223, x(2877), y(10200), Direction.EAST, 2)
                addNPC(2224, x(2882), y(10197), Direction.WEST, 2)
                addNPC(2225, x(2882), y(10198), Direction.WEST, 2)
                addNPC(2226, x(2882), y(10199), Direction.WEST, 2)
                addNPC(RED_AXE, x(2880), y(10201), Direction.SOUTH, 2)
                timedUpdate(2)
            }
            2 -> {
                face(player, base.transform(x(2880), y(10199), 2))
                fadeFromBlack()
                moveCamera(x(2880), y(10190), 600)
                rotateCamera(x(2880), y(10199), 250)
                dialogueUpdate(VELDABAN, FacialExpression.OLD_NORMAL, "Directors of the Consortium: I bring before you the human who is rebuilding the statue of King Alvis.")
            }
            3 -> {
                moveCamera(x(2880), y(10194), 450, 3)
                dialogueUpdate(RED_AXE, FacialExpression.OLD_ANGRY1, "The Red Axe is the largest and wealthiest mining company, we have all rights here! The statue shall bear my head, and there is an end of it.")
            }
            4 -> dialogueUpdate(rival, FacialExpression.OLD_ANGRY1, "Your head, Hreidmar? The $rivalName dug half the tunnels of this city! If any director is to stand over the Kelda, it is I.")
            5 -> dialogueUpdate(mine, FacialExpression.OLD_NORMAL, "And so we have gone round this table for weeks. Enough. Let the outsider speak, who has no seat here to gain. Human: whose head should the statue bear?")
            6 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "I support the director of the ${company.title}.")
            7 -> {
                rotateCamera(x(2880), y(10201), 250, 3)
                dialogueUpdate(RED_AXE, FacialExpression.OLD_ANGRY1, "A human, choosing for the dwarves! ...So be it. But the Red Axe has a long memory.")
            }
            8 -> {
                rotateCamera(x(2880), y(10199), 250, 3)
                dialogueUpdate(mine, FacialExpression.OLD_HAPPY, "Then it is settled, by the Consortium's own rules. Blasidar shall have his head by morning. Long live the ${company.title}!")
            }
            9 -> dialogueUpdate(VELDABAN, FacialExpression.OLD_NORMAL, "The meeting is closed. Come, human. You have done what you promised.")
            10 -> end {
                resetCamera()
                if (TheGiantDwarf.stage(player) == TheGiantDwarf.MEETING) {
                    addItemOrDrop(player, TheGiantDwarf.MEETING_NOTES)
                    finishQuest(player, Quests.THE_GIANT_DWARF)
                    TheGiantDwarf.sync(player)
                }
            }
        }
    }
}
