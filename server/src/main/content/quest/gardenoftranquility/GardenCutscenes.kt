package content.quest.gardenoftranquility

import content.data.Quests
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.Bed
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_CUTSCENE
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.setVb
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import org.rs09.consts.NPCs

private const val BILLY = NPCs.BILLY_A_GUARD_OF_FALADOR_2586
private const val BOB = NPCs.BOB_ANOTHER_GUARD_OF_FALADOR_2587
private const val PKMASTER = NPCs.PKMASTER0036_2589
private const val ROALD = NPCs.KING_ROALD_2590
private const val ATTACK = 390
private const val DEATH = 836
private const val BURY = 827
private const val QUEEN_READY = 2578
private const val QUEEN_SLAP = 2579
private const val SLAP_HIT = 2580

/**
 * Billy and Bob at Falador's north gate (region 11829) while the player takes the statue from the square: the
 * transcript's lines, then PKMaster0036 kills both, buries their bones and walks into the city. [then] puts the
 * statue on the trolley once the scene is over.
 */
class FaladorGuardsCutscene(player: Player, private val then: () -> Unit) : Cutscene(player) {
    override fun setup() {
        setExit(player.location)
        loadRegion(11829)
        addNPC(BILLY, 20, 5, Direction.NORTH)
        addNPC(BOB, 22, 5, Direction.NORTH)
        addNPC(PKMASTER, 21, 18, Direction.SOUTH)
    }

    private fun billy(msg: String) = dialogueUpdate(BILLY, FacialExpression.NEUTRAL, msg)
    private fun bob(msg: String) = dialogueUpdate(BOB, FacialExpression.NEUTRAL, msg)

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(3) }
            1 -> {
                player.isInvisible = true
                teleport(player, 21, 1)
                moveCamera(25, 0, 450, 100)
                rotateCamera(21, 6, 300, 100)
                fadeFromBlack()
                timedUpdate(2)
            }
            2 -> dialogueUpdate("Meanwhile, Billy - a new recruit of the Falador Guard - has just arrived for his first shift, guarding the Northern Falador gates...")
            3 -> billy("So what are you doing this weekend?")
            4 -> bob("This weekend?")
            5 -> bob("You haven't been here long I take it.")
            6 -> billy("What do you mean?")
            7 -> bob("Do you know the life expectancy of a Falador guard?")
            8 -> billy("No...")
            9 -> bob("About thirty seconds, I reckon.")
            10 -> billy("Thirty seconds???")
            11 -> billy("They didn't tell me that when I signed up!!!")
            12 -> bob("Any second now someone is going to try and kill us, for no apparent reason, completely unprovoked.")
            13 -> billy("But why, Bob???")
            14 -> billy("What have we ever done to them?")
            15 -> bob("I don't know, Billy.")
            16 -> bob("But I'm not wasting my final seconds worrying about it.")
            17 -> dialogueUpdate("Meanwhile...")
            18 -> { move(getNPC(PKMASTER)!!, 21, 8); bob("Uh-oh, someone's coming...") }
            19 -> billy("Bob???")
            20 -> bob("Steady, Billy - remember you are a guard of Falador.")
            21 -> billy("But...")
            22 -> bob("See you in the next world...")
            23 -> {
                dialogueClose()
                val pk = getNPC(PKMASTER)!!
                move(pk, 22, 6)
                timedUpdate(3)
            }
            24 -> {
                val pk = getNPC(PKMASTER)!!; val bob = getNPC(BOB)!!
                pk.faceTemporary(bob, 2)
                animate(pk, ATTACK)
                sendChat(bob, "Aaarrrgghhh!!!!")
                animate(bob, DEATH)
                timedUpdate(3)
            }
            25 -> {
                getNPC(BOB)?.isInvisible = true
                val billy = getNPC(BILLY)!!
                sendChat(billy, "NOOOOO!!!!!!!!!")
                timedUpdate(2)
            }
            26 -> { sendChat(getNPC(BILLY)!!, "Why are you doing this?!?"); move(getNPC(PKMASTER)!!, 20, 6); timedUpdate(3) }
            27 -> {
                val pk = getNPC(PKMASTER)!!; val billy = getNPC(BILLY)!!
                pk.faceTemporary(billy, 2)
                animate(pk, ATTACK)
                sendChat(billy, "Aaarrrgghhh!!!!")
                animate(billy, DEATH)
                timedUpdate(3)
            }
            28 -> {
                getNPC(BILLY)?.isInvisible = true
                moveCamera(28, 0, 900, 4)
                animate(getNPC(PKMASTER)!!, BURY)
                timedUpdate(3)
            }
            29 -> { animate(getNPC(PKMASTER)!!, BURY); timedUpdate(3) }
            30 -> { move(getNPC(PKMASTER)!!, 21, 0); timedUpdate(4) }
            31 -> {
                setVb(player, VB_CUTSCENE, 1)
                end {
                    player.isInvisible = false
                    then()
                }
            }
        }
    }
}

/**
 * The King's tour of the garden (region 12854): the transcript's lines, the Queen's slap, then her thanks and the
 * reward once the scene is over.
 */
class GardenTourCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(12854)
        addNPC(ELLAMARIA, 28, 21, Direction.NORTH)
        addNPC(ROALD, 30, 29, Direction.SOUTH)
    }

    private fun roald(msg: String) = dialogueUpdate(ROALD, FacialExpression.NEUTRAL, msg)
    private fun queen(msg: String) = dialogueUpdate(ELLAMARIA, FacialExpression.NEUTRAL, msg)
    private fun queenAngry(msg: String) = dialogueUpdate(ELLAMARIA, FacialExpression.FURIOUS, msg)
    private fun me(msg: String) = playerDialogueUpdate(FacialExpression.NEUTRAL, msg)

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(3) }
            1 -> {
                teleport(player, 31, 29)
                moveCamera(34, 18, 500, 100)
                rotateCamera(29, 24, 300, 100)
                fadeFromBlack()
                move(getNPC(ROALD)!!, 29, 23)
                move(player, 30, 23)
                timedUpdate(5)
            }
            2 -> roald("This is murder on my hay fever you know...")
            3 -> queen("Ah, Rollie my love!")
            4 -> roald("What have you been up to now, pumpkin?")
            5 -> queen("Behold your new garden!!")
            6 -> roald("Have you been spending my money again?")
            7 -> me("Here's some orchids from Morytania.")
            8 -> roald("Orchids bring me out in a rash.")
            9 -> me("Vines from Burthorpe!")
            10 -> roald("Oh great, let's hope they don't eat into the walls.")
            11 -> me("Snowdrops from Ardougne!")
            12 -> roald("What a boring colour.")
            13 -> me("The last surviving White Tree!")
            14 -> roald("Should make a nice table and chairs.")
            15 -> me("Delphiniums from Falador!")
            16 -> roald("I hate delphiniums.")
            17 -> queen("Rollie?")
            18 -> roald("Yes pumpkin?")
            19 -> {
                dialogueClose()
                val queen = getNPC(ELLAMARIA)!!; val king = getNPC(ROALD)!!
                move(queen, 28, 22)
                queen.faceTemporary(king, 4)
                animate(queen, QUEEN_READY)
                timedUpdate(2)
            }
            20 -> {
                animate(getNPC(ELLAMARIA)!!, QUEEN_SLAP)
                animate(getNPC(ROALD)!!, SLAP_HIT)
                timedUpdate(3)
            }
            21 -> queenAngry("One has gone to great pains to provide you with this beautiful garden!")
            22 -> queenAngry("YOU CAN SHOW ONE A LITTLE GRATITUDE!!")
            23 -> me("Actually I think I did most of-")
            24 -> queenAngry("SILENCE!!")
            25 -> queen("Well? Are you going to thank one, Rollie?")
            26 -> roald("Pumpkin I-")
            27 -> queenAngry("SPEAK UP, I CAN'T HEAR YOU!!")
            28 -> roald("Thank you very much my darling.")
            29 -> queen("Much better. Now get back to the castle and rule our kingdom.")
            30 -> roald("Yes pumpkin.")
            31 -> { dialogueClose(); move(getNPC(ROALD)!!, 30, 30); timedUpdate(4) }
            32 -> end {
                val queen = findLocalNPC(player, ELLAMARIA) ?: core.game.node.entity.npc.NPC(ELLAMARIA)
                saySeq(player, queen,
                    true to "Excuse my husband, he can be so rude sometimes.",
                    false to "Only sometimes?",
                    true to "Are you being rude again ... ?",
                    true to "Yes, and that's all he deserves! Here you go, your help here has proved invaluable.") { p ->
                    if (!isQuestComplete(p, Quests.GARDEN_OF_TRANQUILITY)) {
                        setVb(p, Bed.WHITE_TREE.varbit, 8)
                        GardenListeners.regrowFruit(p)
                        p.questRepository.getQuest(Quests.GARDEN_OF_TRANQUILITY).finish(p)
                    }
                }
            }
        }
    }
}
