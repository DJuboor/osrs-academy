package content.quest.rumdeal

import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import org.rs09.consts.Components
import org.rs09.consts.NPCs

/**
 * Rum Deal's scenes: Pete's bottle (the knockout and every lift after it), the first cutscene in Captain Braindeath's
 * office (Transcript:Rum Deal, "Cutscene 1"), the captain pointing out of the window at the protest, and 50% Luke's
 * "500 hit combo". Lines are the transcript's.
 */
object RumDealCutscenes {
    /** Pete's swing with the bottle (a human punch: the cache names no bottle swing for him; see the report). */
    const val PETE_SMACK = 422
    const val UNCONSCIOUS = 838
    const val GET_UP = 534
    /** "rum_deal_title", the quest's title card, shown while the screen is black on the way to the island. */
    const val TITLE = 295
    /** The brewery's region: x 2112-2175, y 5056-5119. */
    const val REGION = 8527

    private fun smack(player: Player, pete: NPC) {
        face(pete, player)
        animate(pete, PETE_SMACK)
        sendChat(player, "Ow!")
    }

    /** "What diversion?": Pete's bottle, then the first cutscene, then the captain. */
    fun knockOut(player: Player, pete: NPC) {
        lock(player, 4)
        smack(player, pete)
        queueScript(player, 2) {
            RumDeal.setStage(player, RumDeal.ON_ISLAND) // a logout mid-scene still wakes on the island, ready for the captain
            ArrivalCutscene(player).start()
            return@queueScript stopExecuting(player)
        }
    }

    /** Every lift after the first: the bottle, the dark, the other side and Pete's excuse. */
    fun lift(player: Player, pete: NPC) {
        val toIsland = !RumDeal.onIsland(player)
        val dest = if (toIsland) RumDeal.ISLAND_LANDING else RumDeal.DOCK
        val other = if (toIsland) NPCs.PIRATE_PETE_2826 else NPCs.PIRATE_PETE_2825
        lock(player, 12)
        smack(player, pete)
        sendChat(player, "OW!")
        queueScript(player, 1) { stage ->
            when (stage) {
                0 -> { openOverlay(player, Components.FADE_TO_BLACK_120); return@queueScript delayScript(player, 4) }
                1 -> { teleport(player, dest); animate(player, UNCONSCIOUS); return@queueScript delayScript(player, 2) }
                2 -> { openOverlay(player, Components.FADE_FROM_BLACK_170); animate(player, GET_UP); return@queueScript delayScript(player, 3) }
                else -> {
                    closeOverlay(player)
                    unlock(player)
                    val npc = findLocalNPC(player, other) ?: NPC(other)
                    openDialogue(player, PeteWakeDialogue(), npc)
                    return@queueScript stopExecuting(player)
                }
            }
        }
    }

    /** "The captian points out of the window....": the protest, then the rest of the meeting. */
    fun window(player: Player) = WindowCutscene(player).start(false)

    /** 50% Luke's answer to a tinderbox: black, "One 500 hit combo later...", and his lesson. */
    fun comboLesson(player: Player, luke: NPC) {
        lock(player, 10)
        queueScript(player, 1) { stage ->
            when (stage) {
                0 -> { openOverlay(player, Components.FADE_TO_BLACK_120); return@queueScript delayScript(player, 4) }
                1 -> { sendMessage(player, "One 500 hit combo later..."); sendDialogue(player, "One 500 hit combo later..."); return@queueScript delayScript(player, 3) }
                else -> {
                    closeDialogue(player)
                    openOverlay(player, Components.FADE_FROM_BLACK_170)
                    unlock(player)
                    openDialogue(player, FiftyPercentLukeDialogue("lesson"), luke)
                    return@queueScript stopExecuting(player)
                }
            }
        }
    }

    /** Cutscene 1: Pete brings the hero up to the captain's office while they lie tied up and unconscious. */
    class ArrivalCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(RumDeal.WAKE_UP)
            loadRegion(REGION)
            addNPC(NPCs.CAPTAIN_BRAINDEATH_2827, 32, 53, Direction.NORTH, 1)
            addNPC(NPCs.PIRATE_PETE_2826, 40, 53, Direction.WEST, 1)
        }

        override fun runStage(stage: Int) {
            val captain = NPCs.CAPTAIN_BRAINDEATH_2827
            val pete = NPCs.PIRATE_PETE_2826
            when (stage) {
                0 -> { fadeToBlack(); openInterface(player, TITLE); timedUpdate(6) }
                1 -> {
                    closeInterface(player)
                    teleport(player, 37, 52, 1)
                    animate(player, UNCONSCIOUS, true)
                    moveCamera(35, 46, 700)
                    rotateCamera(33, 53)
                    timedUpdate(2)
                }
                2 -> { fadeFromBlack(); timedUpdate(5) }
                3 -> dialogueUpdate(captain, FacialExpression.SAD, "Arrr... 'Tis lookin' bleak...")
                4 -> {
                    getNPC(pete)?.let { forceWalk(it, base.transform(34, 53, 1), "smart") }
                    dialogueUpdate(pete, FacialExpression.HAPPY, "Cap'n!")
                }
                5 -> { getNPC(captain)?.let { n -> getNPC(pete)?.let { face(n, it) } }; dialogueUpdate(pete, FacialExpression.HAPPY, "Good news Cap'n!") }
                6 -> dialogueUpdate(pete, FacialExpression.HAPPY, "I found us a hero down by the docks!")
                7 -> dialogueUpdate(captain, FacialExpression.ASKING, "Be they heroic, brave and true?")
                8 -> dialogueUpdate(pete, FacialExpression.LAUGH, "Aye! They also be gullible, tied up and unconscious!")
                9 -> dialogueLinesUpdate(pete, FacialExpression.NEUTRAL, "They were willing to help out some random stranger with a", "good enough sob story, so I smacked them with a bottle", "and rowed them over.")
                10 -> dialogueUpdate(captain, FacialExpression.HAPPY, "Brilliant! The island's location will remain a secret!")
                11 -> dialogueUpdate(captain, FacialExpression.NEUTRAL, "Bring 'em here and wake 'em up.")
                12 -> dialogueUpdate(captain, FacialExpression.WORRIED, "We may make it through this yet...")
                13 -> {
                    dialogueClose()
                    resetCamera()
                    end {
                        animate(player, GET_UP, true)
                        RumDeal.setStage(player, RumDeal.ON_ISLAND)
                        val captainNpc = findLocalNPC(player, NPCs.CAPTAIN_BRAINDEATH_2827) ?: NPC(NPCs.CAPTAIN_BRAINDEATH_2827)
                        openDialogue(player, CaptainBraindeathDialogue(), captainNpc)
                    }
                }
            }
        }
    }

    /** The captain points out of the window at the protest below the front door, in the player's own world. */
    class WindowCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(player.location.transform(0, 0, 0))
        }

        override fun runStage(stage: Int) {
            // the protest sits around 2150,5086: local 38,30 of the brewery's region
            when (stage) {
                0 -> {
                    moveCamera(38, 40, 900, 4)
                    rotateCamera(38, 29, 0, 4)
                    dialogueUpdate("The captain points out of the window....")
                }
                1 -> { dialogueClose(); timedUpdate(6) }
                2 -> {
                    resetCamera()
                    endWithoutFade {
                        val captainNpc = findLocalNPC(player, NPCs.CAPTAIN_BRAINDEATH_2827) ?: NPC(NPCs.CAPTAIN_BRAINDEATH_2827)
                        openDialogue(player, CaptainBraindeathDialogue("meeting_after_window"), captainNpc)
                    }
                }
            }
        }
    }
}
