package content.quest.defenderofvarrock

import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ARRAV
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.BOTTLE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.BOTTLE_OF_MIST
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.DIMINTHEIS
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ELLAMARIA_SCENE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FORGE_SEEN
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.HARTWIN_SCENE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.MET_ARRAV
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.MONK
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.MONSTER_SCENE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.PALACE_GUARD
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.RAMARNO
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SAVED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SCENE_ZOMBIES
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SEEN_ARMY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SEEN_BALCONY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SHARATHTEERK
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SHIELD_OF_ARRAV
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.TRAIBORN_SCENE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.VARROCK_TELEPORT
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.WISE_OLD_MAN_SCENE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ZEMOUREGAL
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.setVb
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location

/**
 * The quest's scenes, each in its own copy of the region it happens in. Lines are the transcript's. Positions are this
 * cache's maps (the dungeon is region 12956, Camdozaal 12186, the palace's own copy 7511); where the scene's people
 * stood is not in any source and is placed by eye on the room the scene shows.
 */
object DefenderCutscenes {
    const val DUNGEON = 12956
    const val CAMDOZAAL = 12186
    const val PALACE_COPY = 7511

    /** Region-local coordinates (0-63), which the cutscene helpers take. */
    private val Location.rx get() = x and 63
    private val Location.ry get() = y and 63

    /** Looking over the first balcony: Zemouregal, Sharathteerk and the undead Arrav below. */
    class BalconyCutscene(player: Player) : Cutscene(player) {
        private val at = player.location
        override fun setup() {
            setExit(at)
            loadRegion(DUNGEON)
            addNPC(HARTWIN_SCENE, at.rx - 1, at.ry, Direction.EAST)
            addNPC(ZEMOUREGAL, at.rx + 7, at.ry + 1, Direction.WEST)
            addNPC(SHARATHTEERK, at.rx + 6, at.ry - 2, Direction.NORTH)
            addNPC(ARRAV, at.rx + 9, at.ry - 1, Direction.WEST)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, at.rx, at.ry)
                    player.faceLocation(Location.create(base.x + at.rx + 7, base.y + at.ry, 0))
                    moveCamera(at.rx + 2, at.ry - 2, 600)
                    rotateCamera(at.rx + 7, at.ry, 300)
                    fadeFromBlack()
                    timedUpdate(4)
                }
                2 -> dialogueUpdate(SHARATHTEERK, FacialExpression.WORRIED, "Zemouregal, this magical mist feels like it's corroding my insides. This seems like a bad idea.")
                3 -> dialogueUpdate(HARTWIN_SCENE, FacialExpression.AMAZED, "Great Saradomin's beard! It's Zemouregal the mahjarrat, the ancient enemy of Varrock.")
                4 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "Shh, they'll hear us.")
                5 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "Nonsense! The mist has no side effects. Anyway, you know it's essential for my new security system. Everyone needs to be imbued with it if they want to go through the doors in the base.")
                6 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.FRIENDLY, "Now, what news do you bring from the north?")
                7 -> dialogueUpdate(SHARATHTEERK, FacialExpression.FRIENDLY, "Your cousin Lucien grows unusually strong. We should consider allying ourselves to him, maybe even combine forces.")
                8 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.ANNOYED, "While I appreciate that we should keep good diplomatic relations with Lucien, there is such a thing as going too far. Combining forces is a bad plan.")
                9 -> dialogueUpdate(SHARATHTEERK, FacialExpression.WORRIED, "My lord-")
                10 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "I won't hear of it! Lucien would likely want to lead in such an arrangement and I have no desire to serve at his behest. Besides, I have significantly powerful resources of my own.")
                11 -> {
                    rotateCamera(at.rx + 9, at.ry - 1, 300)
                    dialogueUpdate(ZEMOUREGAL, FacialExpression.FRIENDLY, "After many long years, it is time for Arrav to take command of my zombie troops.")
                }
                12 -> dialogueUpdate(HARTWIN_SCENE, FacialExpression.AMAZED, "Arrav! I'm seeing Arrav in the living flesh! Um, well, unliving flesh. But, he was one of the greatest heroes of the Fourth Age! Wow, I'd ask for his autograph if he wasn't a foul undead creature.")
                13 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.FRIENDLY, "Arrav, Sharathteerk, let's go. We have troops to inspect.")
                14 -> {
                    dialogueClose()
                    move(getNPC(ZEMOUREGAL)!!, at.rx + 14, at.ry + 1)
                    move(getNPC(SHARATHTEERK)!!, at.rx + 14, at.ry - 1)
                    move(getNPC(ARRAV)!!, at.rx + 15, at.ry)
                    timedUpdate(5)
                }
                15 -> end {
                    setVb(player, SEEN_BALCONY)
                    DefenderListeners.giveBottles(player)
                    sendNPCDialogue(player, DefenderOfVarrock.HARTWIN, "I can't believe I've actually seen Arrav. We should explore Zemouregal's base further.")
                }
            }
        }
    }

    /** Through the first mist door: Arrav, fighting his master's hold for a moment. */
    class ArravCutscene(player: Player, private val exit: Location) : Cutscene(player) {
        override fun setup() {
            setExit(exit)
            loadRegion(DUNGEON)
            addNPC(HARTWIN_SCENE, exit.rx, exit.ry + 1, Direction.WEST)
            addNPC(ARRAV, exit.rx - 4, exit.ry, Direction.EAST)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, exit.rx, exit.ry)
                    moveCamera(exit.rx - 1, exit.ry - 4, 500)
                    rotateCamera(exit.rx - 3, exit.ry, 200)
                    fadeFromBlack()
                    timedUpdate(3)
                }
                2 -> dialogueUpdate(HARTWIN_SCENE, FacialExpression.AMAZED, "Oh, it's Arrav!")
                3 -> dialogueUpdate(ARRAV, FacialExpression.PANICKED, "You must leave. It's too...urgh...arrgh...")
                4 -> dialogueUpdate(ARRAV, FacialExpression.PANICKED, "...dangerous for the likes of you here.")
                5 -> dialogueUpdate(HARTWIN_SCENE, FacialExpression.HALF_WORRIED, "Why would the minion of a mahjarrat care to give us a warning?")
                6 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "Arrav, could it be that you're fighting Zemouregal's control?")
                7 -> dialogueUpdate(ARRAV, FacialExpression.SAD, "My body is under the control of . I sometimes have enough control to speak when Zemouregal's concentration is elsewhere. Even then, it's painful to move against his will. My mind, however...gahh...")
                8 -> dialogueUpdate(ARRAV, FacialExpression.SAD, "...is still intact. The mahjarrat left it that way so I could feel the horror...urgh...")
                9 -> dialogueUpdate(ARRAV, FacialExpression.CRYING, "...the horror of the things he forces me to do. I must look upon innocent people's faces as my body is forced to kill them.")
                10 -> playerDialogueUpdate(FacialExpression.SAD, "I'm sorry. That sounds like it must be awful.")
                11 -> dialogueUpdate(HARTWIN_SCENE, FacialExpression.AMAZED, "Wow, we're talking to Arrav. Wait till I tell the guys back home about this.")
                12 -> playerDialogueUpdate(FacialExpression.ANNOYED, "Hartwin, let Arrav speak.")
                13 -> dialogueUpdate(ARRAV, FacialExpression.SAD, "I have been in constant torment for centuries. All the people I've killed haunt me in my nightmares.")
                14 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "Is there anything we can do?")
                15 -> dialogueUpdate(ARRAV, FacialExpression.PANICKED, "If only someone could help me break...arrgh!")
                16 -> dialogueUpdate(ARRAV, FacialExpression.SAD, "My master is again exerting his control over my body. It seems I must leave you here.")
                17 -> {
                    dialogueClose()
                    move(getNPC(ARRAV)!!, exit.rx - 4, exit.ry + 8)
                    timedUpdate(5)
                }
                18 -> end {
                    setVb(player, MET_ARRAV)
                    val mist = amountInInventory(player, BOTTLE_OF_MIST)
                    if (mist > 0 && removeItem(player, core.game.node.item.Item(BOTTLE_OF_MIST, mist))) addItemOrDrop(player, BOTTLE, mist)
                    sendDialogue(player, "Those bottles can't have been entirely airtight; they emptied of mist as you were talking to Arrav.")
                }
            }
        }
    }

    /** Looking over the second balcony: the army is ready; Zemouregal will claim the Shield of Arrav. */
    class ArmyCutscene(player: Player) : Cutscene(player) {
        private val at = player.location
        override fun setup() {
            setExit(at)
            loadRegion(DUNGEON)
            addNPC(HARTWIN_SCENE, at.rx - 1, at.ry, Direction.SOUTH)
            addNPC(ZEMOUREGAL, at.rx, at.ry - 6, Direction.SOUTH)
            addNPC(SHARATHTEERK, at.rx + 2, at.ry - 6, Direction.SOUTH)
            addNPC(ARRAV, at.rx + 1, at.ry - 8, Direction.SOUTH)
            for (row in 0 until 3) for (col in 0 until 6) {
                addNPC(SCENE_ZOMBIES[(row + col) % SCENE_ZOMBIES.size], at.rx - 3 + col * 2, at.ry - 11 - row * 2, Direction.NORTH)
            }
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, at.rx, at.ry)
                    moveCamera(at.rx + 1, at.ry + 2, 700)
                    rotateCamera(at.rx + 1, at.ry - 10, 200)
                    fadeFromBlack()
                    timedUpdate(5)
                }
                2 -> dialogueUpdate(SHARATHTEERK, FacialExpression.WORRIED, "I'm telling you, he may be close to finding it.")
                3 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "Enough! I don't have time to worry about fairy tales. The ritual approaches and we must be prepared. This may be our last real chance before the time comes to head north.")
                4 -> {
                    SCENE_ZOMBIES.forEach { id -> getNPCs(id).forEach { z -> animate(z, z.properties.attackAnimation) } }
                    dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "We will make our attack on Varrock as soon as possible. I will claim the Shield of Arrav!")
                }
                5 -> dialogueUpdate(HARTWIN_SCENE, FacialExpression.WORRIED, "They plan to attack Varrock. We must get back to Captain Rovin and warn him about what is going to happen. Here, I have a spare Varrock Teleport tablet.")
                6 -> {
                    dialogueClose()
                    end {
                        setVb(player, SEEN_ARMY)
                        addItemOrDrop(player, VARROCK_TELEPORT)
                        sendItemDialogue(player, VARROCK_TELEPORT, "Hartwin hands you a teleport tablet.")
                    }
                }
            }
        }
    }

    /** Ramarno lights the Sacred Forge; the forge speaks with faces from your travels, and Zemouregal finds you. */
    class ForgeCutscene(player: Player) : Cutscene(player) {
        private val at = player.location
        override fun setup() {
            setExit(at)
            loadRegion(CAMDOZAAL)
            addNPC(RAMARNO, at.rx + 1, at.ry, Direction.SOUTH)
        }

        private val forge = Location.create(3048, 9879, 0)
        private fun fx() = forge.x - 3008
        private fun fy() = forge.y - 9856

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, fx() - 1, fy() + 2)
                    teleport(getNPC(RAMARNO)!!, fx() + 1, fy() + 2)
                    player.faceLocation(Location.create(base.x + fx(), base.y + fy(), 0))
                    moveCamera(fx() - 3, fy() + 6, 500)
                    rotateCamera(fx(), fy(), 200)
                    fadeFromBlack()
                    timedUpdate(3)
                }
                2 -> dialogueUpdate(RAMARNO, FacialExpression.OLD_NORMAL, "Bron uffon afgi bami.")
                3 -> dialogueUpdate(RAMARNO, FacialExpression.OLD_NORMAL, "Look deep into the forge and think of the shield.")
                4 -> {
                    fadeToBlack()
                    player.musicPlayer.unlock(567, true) // Dream Theatre
                    addNPC(TRAIBORN_SCENE, fx(), fy() - 2, Direction.NORTH)
                    timedUpdate(4)
                }
                5 -> {
                    moveCamera(fx(), fy() + 3, 400)
                    rotateCamera(fx(), fy() - 2, 200)
                    fadeFromBlack()
                    timedUpdate(3)
                }
                6 -> dialogueUpdate(TRAIBORN_SCENE, FacialExpression.FRIENDLY, "You wish to know about the Shield of Arrav.")
                7 -> playerDialogueUpdate(FacialExpression.AMAZED, "Traiborn! What are you doing here?")
                8 -> dialogueUpdate(TRAIBORN_SCENE, FacialExpression.FRIENDLY, "This is not Traiborn, this is your mind using familiar images to filter the cacophony of information that is coming from the forge.")
                9 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "I never knew my mind was so weird.")
                10 -> dialogueUpdate(TRAIBORN_SCENE, FacialExpression.FRIENDLY, "Legend tells of days of old, when Arrav used a shield to defeat the mahjarrat, Zemouregal.")
                11 -> {
                    getNPC(TRAIBORN_SCENE)?.clear()
                    addNPC(ELLAMARIA_SCENE, fx(), fy() - 2, Direction.NORTH)
                    dialogueUpdate(ELLAMARIA_SCENE, FacialExpression.FRIENDLY, "But it was not actually Arrav who stopped the zombie horde. At the last hour, Arrav cast his shield towards Varrock, where it was taken up by the son of the founder.")
                }
                12 -> dialogueUpdate(ELLAMARIA_SCENE, FacialExpression.FRIENDLY, "Only then did the zombies meet their doom. But how did this happen?")
                13 -> {
                    getNPC(ELLAMARIA_SCENE)?.clear()
                    addNPC(MONSTER_SCENE, fx(), fy() - 2, Direction.NORTH)
                    dialogueUpdate(MONSTER_SCENE, FacialExpression.FRIENDLY, "The powers of the shield are not simple. To truly defend Varrock using the shield, one needs to be of the bloodline that founded the town. But who founded Varrock?")
                }
                14 -> {
                    getNPC(MONSTER_SCENE)?.clear()
                    addNPC(WISE_OLD_MAN_SCENE, fx(), fy() - 2, Direction.NORTH)
                    dialogueUpdate(WISE_OLD_MAN_SCENE, FacialExpression.FRIENDLY, "The leader of the tribe that founded Varrock became one of the city's first elders. There were seven elders when Zemouregal was defeated, but only one was of this founding bloodline.")
                }
                15 -> dialogueUpdate(WISE_OLD_MAN_SCENE, FacialExpression.FRIENDLY, "To this day, that bloodline is the only one that can use the shield to defend Varrock.")
                16 -> {
                    getNPC(WISE_OLD_MAN_SCENE)?.clear()
                    addNPC(ZEMOUREGAL, fx(), fy() - 2, Direction.NORTH)
                    shakeCamera(core.api.utils.CameraShakeType.values()[0], 0, 4, 128, 4)
                    dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "What's this I've found? Now, this is interesting...a snooping adventurer.")
                }
                17 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "You pathetic human wretch, you have taken too long to discover what needs to be done. My zombie army is at the walls of Varrock, even as we speak.")
                18 -> {
                    resetCamera()
                    getNPC(ZEMOUREGAL)?.clear()
                    playerDialogueUpdate(FacialExpression.SCARED, "That was scary. I must get back to Varrock as quickly as possible.")
                }
                19 -> {
                    dialogueClose()
                    end { setVb(player, FORGE_SEEN) }
                }
            }
        }
    }

    /** Entering the palace grounds after the forge: the armoured zombies are inside and overrunning the guards. */
    class InvasionCutscene(player: Player, private val exit: Location) : Cutscene(player) {
        override fun setup() {
            setExit(exit)
            loadRegion(PALACE_COPY)
            // the courtyard south of the palace (real 3204-3220, 3457-3466)
            for (i in 0 until 6) addNPC(SCENE_ZOMBIES[i % SCENE_ZOMBIES.size], 26 + i * 2, 10 + (i % 2), Direction.NORTH)
            for (i in 0 until 4) addNPC(PALACE_GUARD, 27 + i * 3, 13, Direction.SOUTH)
            addNPC(ARRAV, 32, 8, Direction.NORTH)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    player.musicPlayer.unlock(566, true) // Zombie Invasion
                    teleport(player, 32, 4)
                    moveCamera(32, 2, 600)
                    rotateCamera(32, 12, 200)
                    fadeFromBlack()
                    timedUpdate(3)
                }
                2 -> {
                    SCENE_ZOMBIES.forEach { id -> getNPCs(id).forEach { z -> animate(z, z.properties.attackAnimation) } }
                    getNPCs(PALACE_GUARD).forEach { g -> animate(g, g.properties.defenceAnimation) }
                    timedUpdate(3)
                }
                3 -> {
                    getNPCs(PALACE_GUARD).take(2).forEach { g -> animate(g, g.properties.deathAnimation) }
                    SCENE_ZOMBIES.forEach { id -> getNPCs(id).forEach { z -> animate(z, z.properties.attackAnimation) } }
                    moveCamera(30, 6, 500)
                    rotateCamera(32, 14, 250)
                    timedUpdate(4)
                }
                4 -> {
                    getNPCs(PALACE_GUARD).forEach { g -> animate(g, g.properties.deathAnimation) }
                    move(getNPC(ARRAV)!!, 32, 14)
                    timedUpdate(5)
                }
                5 -> end { setAttribute(player, DefenderOfVarrock.ATTR_INVADED, true) }
            }
        }
    }

    /** Dimintheis takes the shield to the palace; the zombies fall and Zemouregal flees north. */
    class FinaleCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(DefenderOfVarrock.ROVIN_ROOM)
            loadRegion(PALACE_COPY)
            addNPC(DefenderOfVarrock.DIMINTHEIS, 32, 4, Direction.NORTH)
            for (i in 0 until 6) addNPC(SCENE_ZOMBIES[i % SCENE_ZOMBIES.size], 26 + i * 2, 10 + (i % 2), Direction.SOUTH)
            addNPC(MONK, 30, 22, Direction.SOUTH)
            for (i in 0 until 4) addNPC(SCENE_ZOMBIES[i], 33 + i, 24, Direction.WEST)
            addNPC(ELLAMARIA_SCENE, 48, 42, Direction.SOUTH)
            for (i in 0 until 3) addNPC(SCENE_ZOMBIES[i + 1], 46 + i * 2, 38, Direction.NORTH)
            addNPC(ZEMOUREGAL, 20, 60, Direction.SOUTH)
            addNPC(SHARATHTEERK, 22, 60, Direction.SOUTH)
            addNPC(ARRAV, 21, 58, Direction.NORTH)
        }

        private fun blast(xRange: IntRange, yRange: IntRange) {
            SCENE_ZOMBIES.forEach { id ->
                getNPCs(id).filter { it.location.rx in xRange && it.location.ry in yRange }.forEach { z ->
                    animate(z, z.properties.deathAnimation)
                    runTask(z, 3) { z.clear() }
                }
            }
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, 31, 3)
                    moveCamera(32, 1, 600)
                    rotateCamera(32, 10, 200)
                    fadeFromBlack()
                    move(getNPC(DefenderOfVarrock.DIMINTHEIS)!!, 32, 7)
                    timedUpdate(4)
                }
                2 -> {
                    dialogueUpdate(DefenderOfVarrock.DIMINTHEIS, FacialExpression.ANGRY, "Die, zombie scum!")
                }
                3 -> {
                    dialogueClose()
                    blast(0..63, 0..16)
                    timedUpdate(4)
                }
                4 -> {
                    moveCamera(30, 18, 500)
                    rotateCamera(31, 23, 200)
                    timedUpdate(2)
                }
                5 -> dialogueUpdate(MONK, FacialExpression.OLD_EVIL_LAUGH, "Hurrah! Free at last.")
                6 -> {
                    dialogueClose()
                    move(getNPC(DefenderOfVarrock.DIMINTHEIS)!!, 32, 20)
                    timedUpdate(5)
                }
                7 -> {
                    blast(28..40, 18..30)
                    getNPC(MONK)?.let { animate(it, it.properties.deathAnimation) }
                    timedUpdate(3)
                }
                8 -> dialogueUpdate(MONK, FacialExpression.HALF_GUILTY, "Erm.")
                9 -> {
                    moveCamera(47, 34, 500)
                    rotateCamera(48, 40, 200)
                    dialogueUpdate(ELLAMARIA_SCENE, FacialExpression.SCARED, "Please don't eat me!")
                }
                10 -> {
                    dialogueClose()
                    blast(40..63, 30..50)
                    timedUpdate(4)
                }
                11 -> {
                    moveCamera(21, 54, 500)
                    rotateCamera(21, 60, 200)
                    dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "It's all gone wrong; Arrav, get out of there!")
                }
                12 -> dialogueUpdate(SHARATHTEERK, FacialExpression.WORRIED, "So, what do we do now?")
                13 -> dialogueUpdate(ZEMOUREGAL, FacialExpression.ANGRY, "Regardless of this disaster, it's about time for me to head north.")
                14 -> {
                    dialogueClose()
                    move(getNPC(ZEMOUREGAL)!!, 20, 63)
                    move(getNPC(SHARATHTEERK)!!, 22, 63)
                    move(getNPC(ARRAV)!!, 21, 63)
                    timedUpdate(5)
                }
                15 -> end {
                    setVb(player, SAVED)
                    removeAttribute(player, DefenderOfVarrock.ATTR_INVADED)
                }
            }
        }
    }
}
