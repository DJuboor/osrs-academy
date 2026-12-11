package content.quest.coldwar

import content.quest.coldwar.ColdWarIds as Ids
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.world.map.Direction

/*
 * Cold War's five cutscenes, each in its own copy of the region so other players see nothing: the penguins on
 * patrol seen from the bird hide, the army drilling outside the agility course, Ping and Pong's song, the war room
 * and Pescaling Pax, and the giant penguin suit under construction. Lines are the transcript's.
 */

/** Walks an entity to a region-local tile on its own plane (the Cutscene's move() is plane 0 only). */
private fun Cutscene.walk(entity: Entity, x: Int, y: Int) {
    val to = base.transform(x, y, entity.location.z)
    entity.walkingQueue.reset()
    entity.walkingQueue.addPath(to.x, to.y)
}

private val P = FacialExpression.PENGUIN_IDLE

/** From the bird hide: two penguins meet and greet each other with the player's three emotes. */
class ObservationCutscene(player: Player) : Cutscene(player) {
    private val first = ColdWar.stage(player) == ColdWar.OBSERVE
    private val code = ColdWar.ensureEmotes(player)

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(10558) // the iceberg; base 2624,3968 and the hide at local 40,22
        addNPC(Ids.LARRY_ICE, 39, 21, Direction.NORTH, 1)
        addNPC(Ids.PENGUIN_CUTSCENE, 30, 33, Direction.EAST, 1)
        addNPC(Ids.PENGUIN_CUTSCENE, 45, 35, Direction.WEST, 1)
    }

    override fun runStage(stage: Int) {
        val pair = getNPCs(Ids.PENGUIN_CUTSCENE)
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(3) }
            1 -> {
                teleport(player, 40, 21, 1)
                getNPC(Ids.LARRY_ICE)?.let { animate(it, Ids.ANIM_LARRY_HIDE) }
                moveCamera(38, 22, 450, 100)
                rotateCamera(38, 33, 300, 100)
                fadeFromBlack()
                timedUpdate(3)
            }
            2 -> dialogueUpdate(Ids.LARRY_ICE, FacialExpression.NEUTRAL,
                if (first) "Look, here come two penguins now." else "Looks like the penguins are on patrol again.")
            3 -> {
                if (pair.size == 2) { walk(pair[0], 37, 33); walk(pair[1], 39, 33) }
                timedUpdate(7)
            }
            4, 5, 6 -> {
                if (pair.size == 2) {
                    pair[0].faceTemporary(pair[1], 4); pair[1].faceTemporary(pair[0], 4)
                    animate(pair[0], Ids.EMOTE_ANIMS[code[stage - 4]])
                    animate(pair[1], Ids.EMOTE_ANIMS[code[stage - 4]])
                }
                timedUpdate(4)
            }
            7 -> {
                if (pair.size == 2) { walk(pair[0], 46, 33); walk(pair[1], 30, 33) }
                playerDialogueUpdate(FacialExpression.HAPPY, if (first) "Aww, they're cute." else "They're just walking around, Larry.")
            }
            8 -> dialogueUpdate(Ids.LARRY_ICE, FacialExpression.ANGRY,
                if (first) "EVIL. I mean, how fascinating." else "They are organised! ORGANISED I tell you!")
            9 -> end {
                ColdWar.setStage(player, ColdWar.OBSERVED)
                sendMessage(player, "The penguins greeted each other: " + code.joinToString(", ") { Ids.EMOTE_NAMES[it] } + ".")
            }
        }
    }
}

/** Out of the corridor's door at the course for the first time: the penguin army at its drills. */
class ArmyCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
    }

    override fun runStage(stage: Int) {
        // the course's region, 10559: base 2624,4032, the drilling army at local 9 to 17, 5 to 14
        when (stage) {
            0 -> { moveCamera(20, 2, 600, 3); rotateCamera(13, 9, 300, 3); timedUpdate(6) }
            1 -> { moveCamera(8, 3, 500, 2); rotateCamera(14, 9, 300, 2); timedUpdate(6) }
            2 -> { moveCamera(13, 18, 500, 2); rotateCamera(13, 9, 300, 2); timedUpdate(5) }
            3 -> endWithoutFade {
                resetCamera()
                setAttribute(player, ColdWar.ATTR_SEEN_ARMY, true)
                if (PenguinSuit.isPenguin(player)) PenguinSuit.transform(player)
            }
        }
    }
}

/** Ping and Pong play for the player; the booth guard comes to shut them up. */
class BardsCutscene(player: Player) : Cutscene(player) {
    private val lines = arrayOf(
        Ids.PONG to "There once was a Pescallion, who travelled in a galleon.",
        Ids.PING to "Our Pescallion went exploring and found this iceberg",
        Ids.PONG to "He travelled the world, until his toes curled.",
        Ids.PING to "Upon an iceberg he came, and our lives were never the same.",
        Ids.PONG to "As an outpost it was approved, so here our people moved.",
        Ids.PING to "To grow and learn, though our hearts did yearn...",
        Ids.PONG to "For the motherland.",
        Ids.PING to "Deep inside the 'berg lay a threat, but don't fret!",
        Ids.PONG to "For Pescaling Pax trapped those monsters behind a gate, but let's hope they don't mate.",
        Ids.PONG to "Now we have no fear",
        Ids.PONG to "But shed a small tear for the motherland.")

    override fun setup() {
        setExit(core.game.world.map.Location.create(2661, 10396, 0)) // the hall, outside the bards' door
        loadRegion(10658) // the outpost; base 2624,10368, the bards' room at local 39 to 47, 25 to 31
        addNPC(Ids.PING, 46, 27, Direction.WEST)
        addNPC(Ids.PONG, 46, 29, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        val songEnd = 7 + lines.size
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(2) }
            1 -> {
                teleport(player, 42, 28)
                moveCamera(41, 24, 450, 100)
                rotateCamera(46, 28, 300, 100)
                fadeFromBlack()
                timedUpdate(2)
            }
            2 -> dialogueUpdate(Ids.PONG, P, "And a 1 and a 2 and a 3...")
            3 -> dialogueUpdate(Ids.PING, P, "Wait, wait. It needs more cowbell.")
            4 -> dialogueUpdate(Ids.PONG, P, "You're right, man. Let's try this again!")
            5 -> {
                getNPC(Ids.PING)?.let { transformNpc(it, Ids.PING_PLAYING, 60) }
                getNPC(Ids.PONG)?.let { transformNpc(it, Ids.PONG_PLAYING, 60) }
                timedUpdate(3)
            }
            6 -> timedUpdate(1)
            in 7 until songEnd -> { val (who, text) = lines[stage - 7]; dialogueUpdate(who, P, text) }
            songEnd -> {
                addNPC(Ids.KGP_GUARD_CUTSCENE, 38, 28, Direction.EAST)
                getNPC(Ids.KGP_GUARD_CUTSCENE)?.let { walk(it, 41, 28); sendChat(it, "All right, that's enough racket.") }
                timedUpdate(3)
            }
            songEnd + 1 -> { getNPC(Ids.KGP_GUARD_CUTSCENE)?.let { sendChat(it, "Shut those instruments up or I'm throwing you in solitary!") }; timedUpdate(3) }
            songEnd + 2 -> { getNPC(Ids.KGP_GUARD_CUTSCENE)?.let { sendChat(it, "I don't care if your vibes are harmonious!") }; timedUpdate(3) }
            songEnd + 3 -> playerDialogueUpdate(FacialExpression.HALF_GUILTY, "Now might be a good time for me to slip out and get through those doors...")
            songEnd + 4 -> { walk(player, 39, 27); timedUpdate(3) }
            songEnd + 5 -> end {
                ColdWar.setStage(player, ColdWar.DOORS)
                if (PenguinSuit.isPenguin(player)) PenguinSuit.transform(player)
            }
        }
    }
}

/** Into the war room: the anti-magic security, Pescaling Pax and the suit. */
class CaptureCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(Ids.ICELORD_PIT)
        loadRegion(10658) // the war room at local 44 to 59, 42 to 52; its table at 53,48
        addNPC(Ids.PAX_CUTSCENE, 53, 46, Direction.NORTH)
        addNPC(Ids.PENGUIN_CUTSCENE, 51, 49, Direction.EAST)
        addNPC(Ids.PENGUIN_CUTSCENE, 55, 49, Direction.WEST)
        addNPC(Ids.KGP_GUARD_CUTSCENE, 48, 45, Direction.NORTH)
    }

    override fun runStage(stage: Int) {
        val pax = getNPC(Ids.PAX_CUTSCENE)
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(2) }
            1 -> {
                teleport(player, 46, 47)
                moveCamera(50, 42, 500, 100)
                rotateCamera(53, 48, 300, 100)
                fadeFromBlack()
                timedUpdate(2)
            }
            2 -> dialogueUpdate(Ids.PAX_CUTSCENE, P, "And we'll move this little penguin here...and KABLOOM! Heee hee.")
            3 -> { walk(player, 49, 47); timedUpdate(3) }
            4 -> {
                PenguinSuit.suitDown(player, null, keepSuit = false)
                addNPC(Ids.SUIT_NPC, 50, 47, Direction.WEST)
                pax?.faceTemporary(player, 6)
                timedUpdate(3)
            }
            5 -> dialogueUpdate(Ids.PAX_CUTSCENE, P, "It appears we have a visitor!")
            6 -> dialogueUpdate(Ids.PAX_CUTSCENE, P, "Haa haa! I am glad we installed that anti-magic security. What have we here?")
            7 -> dialogueUpdate(Ids.PAX_CUTSCENE, P, "What an ingenious little device. This will solve all our problems. Scientists! Come examine this; we have much work to do.")
            8 -> playerDialogueUpdate(FacialExpression.WORRIED, "What about me?")
            9 -> dialogueUpdate(Ids.PAX_CUTSCENE, P, "Hmm, take that human to the Ice Lords. They'll enjoy the exercise.")
            10 -> end {
                ColdWar.setStage(player, ColdWar.CAUGHT)
                setAttribute(player, ColdWar.ATTR_ICELORD_KILLS, 0)
                setAttribute(player, ColdWar.ATTR_ICELORDS_NEEDED, (1..3).random())
                sendMessage(player, "You are caught.")
            }
        }
    }
}

/** After telling Larry: the giant penguin suit under construction in the outpost, and the quest is done. */
class EndingCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(10658) // the workshop by the workbench at local 59,38
        addScenery(Ids.TROJAN_PENGUIN, base.transform(54, 34, 0), 0, 10)
        addNPC(Ids.PENGUIN_CUTSCENE, 52, 35, Direction.EAST)
        addNPC(Ids.PENGUIN_CUTSCENE, 58, 35, Direction.WEST)
        addNPC(Ids.PAX_CUTSCENE, 55, 31, Direction.NORTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(3) }
            1 -> {
                teleport(player, 40, 20)
                moveCamera(55, 28, 700, 100)
                rotateCamera(55, 36, 400, 100)
                fadeFromBlack()
                timedUpdate(4)
            }
            2 -> {
                getNPCs(Ids.PENGUIN_CUTSCENE).forEach { animate(it, Ids.ANIM_BONGO) }
                moveCamera(50, 30, 600, 2)
                timedUpdate(6)
            }
            3 -> end { finishQuest(player, content.data.Quests.COLD_WAR) }
        }
    }
}
