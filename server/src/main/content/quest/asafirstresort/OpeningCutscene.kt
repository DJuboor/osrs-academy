package content.quest.asafirstresort

import content.data.Quests
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location

/**
 * The grand opening (the quest transcript's "A holiday to remember"): the Varrock Herald's front page, three fairies
 * cutting the ribbon, the crowd at the gate, the Wise Old Man in the Bandos pool with Muggh, then Balnea and Chief Tess
 * by Chargurr's spit while two gnomes eat chompy. Played in the cache's own copy of Oo'glog (region 10326, the town
 * shifted 54 east and 2677 north), whose region coordinates these are; the quest completes as it ends at the bank.
 * Crowd, fairy and gnome ids are generic ones (the cache has no cutscene-only versions of them).
 */
class OpeningCutscene(player: Player) : Cutscene(player) {

    override fun setup() {
        setExit(Location(2556, 2838, 0))
        loadRegion(10326)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, 51, 11)
                openInterface(player, 465)   // the Varrock Herald: "Oo'glog Ogresses Open Health Spa!"
                timedUpdate(10)
            }
            2 -> {
                closeInterface(player)
                addNPC(4443, 6, 13, Direction.SOUTH)
                addNPC(4444, 7, 13, Direction.SOUTH)
                addNPC(4445, 8, 13, Direction.SOUTH)
                moveCamera(7, 7, 400, 100)
                rotateCamera(7, 13, 300, 100)
                fadeFromBlack()
                timedUpdate(3)
            }
            3 -> {
                getNPCs(4443).plus(getNPCs(4444)).plus(getNPCs(4445)).forEach { animate(it, 711) }
                timedUpdate(5)
            }
            4 -> { fadeToBlack(); timedUpdate(3) }
            5 -> {
                addNPC(100, 9, 12, Direction.WEST)
                addNPC(101, 10, 13, Direction.WEST)
                addNPC(1, 11, 12, Direction.WEST)
                addNPC(4, 11, 14, Direction.WEST)
                addNPC(2, 12, 13, Direction.WEST)
                moveCamera(14, 8, 400, 100)
                rotateCamera(9, 13, 300, 100)
                fadeFromBlack()
                timedUpdate(3)
            }
            6 -> {
                getNPCs(100).plus(getNPCs(101)).plus(getNPCs(1)).plus(getNPCs(4)).plus(getNPCs(2)).forEach { animate(it, 862) }
                timedUpdate(5)
            }
            7 -> { fadeToBlack(); timedUpdate(3) }
            8 -> {
                addNPC(7090, 18, 18, Direction.SOUTH)
                addNPC(7062, 17, 17, Direction.EAST)
                addNPC(7081, 19, 17, Direction.WEST)
                moveCamera(18, 12, 350, 100)
                rotateCamera(18, 18, 300, 100)
                fadeFromBlack()
                timedUpdate(3)
            }
            9 -> dialogueUpdate(7062, FacialExpression.NEUTRAL, "So how you like it here, little human?")
            10 -> dialogueUpdate(7090, FacialExpression.NEUTRAL, "Sat sapienti...")
            11 -> { dialogueClose(); fadeToBlack(); timedUpdate(3) }
            12 -> {
                addNPC(7088, 51, 26, Direction.SOUTH)
                addNPC(7087, 50, 23, Direction.EAST)
                addNPC(7089, 53, 24, Direction.WEST)
                addNPC(66, 55, 23, Direction.WEST)
                addNPC(67, 55, 25, Direction.WEST)
                teleport(player, 47, 21)
                moveCamera(50, 16, 400, 100)
                rotateCamera(51, 23, 300, 100)
                fadeFromBlack()
                getNPCs(66).plus(getNPCs(67)).forEach { animate(it, 829) }
                move(player, 49, 23)
                timedUpdate(5)
            }
            13 -> dialogueUpdate(7087, FacialExpression.HAPPY, "Thank you so much for all your help, ${player.username.replaceFirstChar { it.uppercase() }}. All your hard work has really paid off.")
            14 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "Yeah, yeah. So. when can I try out these pools?")
            15 -> dialogueUpdate(7087, FacialExpression.NEUTRAL, "Come chat with me at the bank once things have settled down around here.")
            16 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "Will do.")
            17 -> end {
                finishQuest(player, Quests.AS_A_FIRST_RESORT)
                openDialogue(player, BalneaThanksDialogue(), findLocalNPC(player, 7047) ?: core.game.node.entity.npc.NPC(7047))
            }
        }
    }
}

/** Balnea at the bank once the opening is over. */
class BalneaThanksDialogue : core.game.dialogue.DialogueLabeller() {
    override fun addConversation() {
        npc(7047, "Thank you so much for all your help, ${player?.username?.replaceFirstChar { it.uppercase() }}. Please feel free to use the pools, free of charge, whenever you like.")
        player("Thanks!")
        npc(7047, "There's also some good hunting outside the gates. You can squash as many diseased kebbits and catch as many wimpy birds as you like. Also, I'll let you in on a secret. If you have the skill to care for it, you can catch a baby platypus and raise it as a pet. You can only keep one at a time, though.")
    }
}
