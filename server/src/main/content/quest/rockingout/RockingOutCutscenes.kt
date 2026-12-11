package content.quest.rockingout

import content.data.Quests
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.api.utils.CameraShakeType
import core.game.world.map.Direction
import org.rs09.consts.NPCs

/**
 * Rocking Out's scenes, lines from Transcript:Rocking Out: Heavy-Handed Harry's welcome to the Rock, and Young Ralph's
 * tale of the last fight with This Albatross, played in the cache's own flashback map (region 7249: the deck with
 * the dead crewman at 1825,5220 and Harry's cannon at 1834,5212), then the "kittens" card (interface 160).
 */
object RockingOutCutscenes {
    /** Rock Island prison: x 3008-3071, y 2944-3007. The cell is local 25,43. */
    const val PRISON_REGION = 12078
    /** The flashback: x 1792-1855, y 5184-5247. */
    const val TALE_REGION = 7249
    const val IFACE_KITTENS = 160
    const val IFACE_CANNONBALL = 166
    const val IFACE_UNDERWATER = 167
    const val IFACE_SEAGULL = 168

    class ArrestCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(RockingOut.CELL)
            loadRegion(PRISON_REGION)
            addNPC(NPCs.HEAVY_HANDED_HARRY_7840, 25, 41, Direction.NORTH)
            addNPC(NPCs.CUSTOMS_OFFICER_7839, 26, 41, Direction.NORTH)
        }

        override fun runStage(stage: Int) {
            val harry = NPCs.HEAVY_HANDED_HARRY_7840
            val officer = NPCs.CUSTOMS_OFFICER_7839
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, 25, 40)
                    moveCamera(25, 36, 600)
                    rotateCamera(25, 42)
                    timedUpdate(2)
                }
                2 -> { fadeFromBlack(); timedUpdate(3) }
                3 -> dialogueUpdate(harry, FacialExpression.EVIL_LAUGH, "Hahahahahahahaha! Your pirating days are over, scum! Nobody escapes from the Rock. Nobody escapes from Heavy-Handed Harry! Now, get in your cage, you animal.")
                4 -> playerDialogueUpdate(FacialExpression.ASKING, "This one here?")
                5 -> dialogueUpdate(harry, FacialExpression.ANGRY, "Yes, and double-time it, maggot.")
                6 -> playerDialogueUpdate(FacialExpression.WORRIED, "Err, alright.")
                7 -> {
                    dialogueClose()
                    forceWalk(player, base.transform(25, 43, 0), "smart")
                    timedUpdate(4)
                }
                8 -> dialogueUpdate(harry, FacialExpression.DISGUSTED, "You turn my stomach, you filth. Let's see how long you last before the grinding prison life breaks you.")
                9 -> dialogueUpdate(officer, FacialExpression.WORRIED, "Errr, boss, are you really going to put ${if (player.isMale) "him" else "her"} in there?")
                10 -> dialogueUpdate(harry, FacialExpression.HAPPY, "Of course! It's the tiniest cell in the building. They don't call me 'Heavy-Handed Harry' for nothing.")
                11 -> dialogueUpdate(officer, FacialExpression.WORRIED, "But it's a little-")
                12 -> dialogueUpdate(officer, FacialExpression.WORRIED, "Insecure?")
                13 -> dialogueUpdate(harry, FacialExpression.ASKING, "What do you mean? Nobody can escape from the Rock.")
                14 -> dialogueUpdate(officer, FacialExpression.WORRIED, "But there is a big hole-")
                15 -> dialogueUpdate(harry, FacialExpression.ANGRY, "Who is in charge here?")
                16 -> dialogueUpdate(officer, FacialExpression.NEUTRAL, "You are, boss.")
                17 -> dialogueUpdate(harry, FacialExpression.HAPPY, "well, I run the tightest prison there ever was. No one escapes!")
                18 -> dialogueUpdate(officer, FacialExpression.WORRIED, "Yes, boss, but the hole-")
                19 -> dialogueUpdate(harry, FacialExpression.FURIOUS, "So what if there is a hole! The water around here is infested with sharks, crabs, mogres and those little fish that rip you something rotten! Besides, I'm in charge here and what I say goes! Hey, maggot!")
                20 -> playerDialogueUpdate(FacialExpression.ASKING, "Who, me?")
                21 -> dialogueUpdate(harry, FacialExpression.FURIOUS, "I ORDER you to not escape! If you escape, then I'll slap you in solitary faster than you can blink! Is that understood?")
                22 -> playerDialogueUpdate(FacialExpression.WORRIED, "Err, yes?")
                23 -> dialogueUpdate(harry, FacialExpression.HAPPY, "There, see, ${if (player.isMale) "he" else "she"} knows who's in charge here.")
                24 -> dialogueUpdate(officer, FacialExpression.WORRIED, "Have you been taking your pills, boss? I mean, I'm not implying anything, but the doctor did say-")
                25 -> dialogueUpdate(harry, FacialExpression.FURIOUS, "Stop undermining my authority!")
                26 -> dialogueUpdate(officer, FacialExpression.NEUTRAL, "Okay, okay. Look, why don't you go up to your office and let me handle all of this?")
                27 -> dialogueUpdate(harry, FacialExpression.HAPPY, "Ah, delegation: the key to success. Come on, let's get ${if (player.isMale) "his" else "her"} paperwork done.")
                28 -> dialogueUpdate(officer, FacialExpression.NEUTRAL, "Right, Harry.")
                else -> {
                    dialogueClose()
                    resetCamera()
                    end {
                        RockingOut.setStage(player, RockingOut.ARRESTED)
                        RockingOut.refresh(player)
                    }
                }
            }
        }
    }

    /** Young Ralph's memory of the fight at anchor in the Cursed Archipelago. */
    class TaleCutscene(player: Player) : Cutscene(player) {
        private val jack = NPCs.CAPTAIN_RABID_JACK_7847
        private val giles = NPCs.BOSUN_GILES_7849
        private val lizzie = NPCs.LIZZIE_7851
        private val izzy = NPCs.CAPN_IZZY_NO_BEARD_7852
        private val ralph = NPCs.RALPH_7853
        private val harry = NPCs.BRASS_HAND_HARRY_7857
        private val bill = NPCs.BILL_TEACH_7855

        override fun setup() {
            setExit(RockingOut.CELL)
            loadRegion(TALE_REGION)
            // This Albatross's deck (plane 1, around the dead crewman at local 33,36) and Harry's gun deck (local 42,28)
            addNPC(jack, 33, 38, Direction.SOUTH, 1)
            addNPC(giles, 31, 37, Direction.EAST, 1)
            addNPC(NPCs.PIRATE_7850, 30, 36, Direction.EAST, 1)
            addNPC(NPCs.PIRATE_7856, 34, 35, Direction.NORTH, 1)
            addNPC(lizzie, 36, 36, Direction.WEST, 1)
            addNPC(izzy, 37, 37, Direction.WEST, 1)
            addNPC(bill, 37, 39, Direction.WEST, 1)
            addNPC(ralph, 42, 29, Direction.NORTH)
            addNPC(harry, 43, 29, Direction.NORTH)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, 20, 20)
                    moveCamera(33, 30, 900)
                    rotateCamera(33, 38, 300)
                    timedUpdate(2)
                }
                2 -> { fadeFromBlack(); timedUpdate(3) }
                3 -> dialogueUpdate(jack, FacialExpression.FURIOUS, "Repel! Repel them ye useless sons o' swine! Drive them bilge-drinking swabs over the rail, blast yer lazy hides!")
                4 -> dialogueUpdate(giles, FacialExpression.PANICKED, "Cap'n! They've taken the hold! The Barbarous be burning stern to stern! Yon Inebriated be scuttled and the Hangman be dead in the water!")
                5 -> dialogueUpdate(jack, FacialExpression.FURIOUS, "Useless! These lily-livered wastrels are nothin' te me. NOTHIN'!")
                6 -> {
                    getNPC(lizzie)?.let { forceWalk(it, base.transform(34, 37, 1), "smart") }
                    dialogueUpdate(lizzie, FacialExpression.ANGRY, "Yer dead, Jack!")
                }
                7 -> dialogueUpdate(izzy, FacialExpression.PANICKED, "No, Lizzie! Get back!")
                8 -> dialogueUpdate(jack, FacialExpression.EVIL_LAUGH, "Dead?")
                9 -> {
                    getNPC(jack)?.let { j -> getNPC(lizzie)?.let { face(j, it); animate(j, 390) } }
                    getNPC(lizzie)?.let { animate(it, 836) }
                    dialogueUpdate(lizzie, FacialExpression.SCARED, "Arrrgh!")
                }
                10 -> dialogueUpdate(jack, FacialExpression.EVIL_LAUGH, "Dead ye say? We'll see who dies this day, ya filthy wretches!")
                11 -> dialogueUpdate(jack, FacialExpression.FURIOUS, "On yer feet, filth. Mr. Giles, flog that man fer not fightin'.")
                12 -> dialogueUpdate(giles, FacialExpression.WORRIED, "But Cap'n – he's dead.")
                13 -> dialogueUpdate(jack, FacialExpression.FURIOUS, "Flog him anyway! Flog him 'till his back be worn away or the lash breaks! Live or dead, I will not be defied by these lackluster sluggards! I'm Rabid Jack, by god! I will be obeyed!")
                14 -> dialogueUpdate(izzy, FacialExpression.ANGRY, "Yer a monster, Jack, and ye'll never see the sunset!")
                15 -> playerDialogueUpdate(FacialExpression.AMAZED, "Wow. Where were you?")
                16 -> {
                    moveCamera(40, 22, 700)
                    rotateCamera(42, 30, 300)
                    dialogueUpdate(NPCs.YOUNG_RALPH_7834, FacialExpression.NEUTRAL, "I was on Harry's ship at that point.")
                }
                17 -> dialogueUpdate(ralph, FacialExpression.ANGRY, "I see 'im, 'Arry! I see the dog!")
                18 -> dialogueUpdate(harry, FacialExpression.FURIOUS, "Give him hell, lad! Fire!")
                19 -> {
                    dialogueClose()
                    openInterface(player, IFACE_CANNONBALL)
                    shakeCamera(CameraShakeType.TRUCK, 0, 4, 128, 4)
                    timedUpdate(4)
                }
                20 -> {
                    closeInterface(player)
                    resetCamera()
                    moveCamera(33, 30, 900)
                    rotateCamera(33, 38, 300)
                    dialogueUpdate(giles, FacialExpression.PANICKED, "Look out, Cap'n.")
                }
                21 -> {
                    getNPC(giles)?.let { animate(it, 836) }
                    dialogueUpdate(jack, FacialExpression.PANICKED, "Giles! Giles!")
                }
                22 -> dialogueUpdate(izzy, FacialExpression.ANGRY, "He's dead, ye butcher. Give it up! Mallard will take yer surrender, but I won't.")
                23 -> dialogueUpdate(jack, FacialExpression.FURIOUS, "Surrender? Surrender, ye say! I'll not surrender to the likes of ye.")
                24 -> dialogueUpdate(bill, FacialExpression.ANGRY, "Give up Jack, yer finished.")
                25 -> dialogueUpdate(izzy, FacialExpression.ANGRY, "Stay where ye are, Jack!")
                26 -> dialogueUpdate(jack, FacialExpression.EVIL_LAUGH, "What's all this talk o' dead and finished? Don't ye know me? The sea knows me, and I've given lives aplenty to her. She'll not let me die now – or ever!")
                27 -> dialogueUpdate(jack, FacialExpression.FURIOUS, "Mark this, and mark it well. Ye might break my body but my will is a fist and it will choke ye yet! I will be the albatross around yer necks, the curse upon yer lips. Ye're all dead. All of ye. And it'll be me that makes ye lie down and accept it.")
                28 -> {
                    getNPC(jack)?.let { forceWalk(it, base.transform(33, 41, 1), "smart") }
                    dialogueUpdate(bill, FacialExpression.PANICKED, "Jack!")
                }
                29 -> { dialogueClose(); getNPC(jack)?.let { animate(it, 836) }; timedUpdate(4) }
                else -> {
                    resetCamera()
                    end {
                        val ralphNpc = findLocalNPC(player, NPCs.YOUNG_RALPH_7834) ?: NPC(NPCs.YOUNG_RALPH_7834)
                        openDialogue(player, RalphEpilogueDialogue(), ralphNpc)
                    }
                }
            }
        }
    }

    /** The disclaimer card with its kittens (interface 160), then the quest's end. */
    fun kittens(player: Player) {
        lock(player, 8)
        openInterface(player, IFACE_KITTENS)
        sendMessage(player, "Disclaimer: No members of the Customs and Excise office were seriously harmed during the making of this quest*. Support your local Customs Office! In the meantime, here are some kittens.")
        sendMessage(player, "*Note – Several members of the Rock Island Guard did develop severe stomach aches as a result of consuming the dubious fish stew that Harry makes. Most recovered after using antipoison potions.")
        queueScript(player, 8) {
            closeInterface(player)
            unlock(player)
            if (!isQuestComplete(player, Quests.ROCKING_OUT)) finishQuest(player, Quests.ROCKING_OUT)
            return@queueScript stopExecuting(player)
        }
    }

    /** The gull fired at Ralph's head (interface 168), then the conversation through the window. */
    fun gull(player: Player) {
        lock(player, 4)
        openInterface(player, IFACE_SEAGULL)
        queueScript(player, 4) {
            closeInterface(player)
            unlock(player)
            val ralph = findLocalNPC(player, 7859) ?: NPC(NPCs.YOUNG_RALPH_7834)
            openDialogue(player, RalphWindowDialogue(gull = true), ralph)
            return@queueScript stopExecuting(player)
        }
    }
}
