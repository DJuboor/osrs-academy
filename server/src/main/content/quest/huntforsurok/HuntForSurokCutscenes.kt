package content.quest.huntforsurok

import content.quest.huntforsurok.HuntForSurok as H
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics

// The hunt's cutscenes, each in a private copy of its map square. Surok's casting animation (711, the standard spell
// cast), the confusion graphic on the player (104) and the portal graphic (110, the Chaos Tunnels' own) are this
// engine's ids; the 2009 originals were not recorded.

private const val CAST = 711
private const val PORTAL_GFX = 110

/** By the statue: "A distraction is needed!", a spell, and Surok is down the opening. */
class EscapeCutscene(player: Player) : Cutscene(player) {
    private val rx = player.location.x - BASE_X
    private val ry = player.location.y - BASE_Y

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        // the statue's Surok (7009) hides now; the one in the scene is the cutscene's
        setVarbit(player, H.VARBIT_SUROK_AT_STATUE, 0)
        loadRegion(REGION)
        addNPC(H.SUROK, 18, 11, Direction.SOUTH)
    }

    override fun runStage(stage: Int) {
        val surok = getNPC(H.SUROK) ?: return
        when (stage) {
            0 -> {
                teleport(player, rx, ry)
                timedUpdate(2)
            }
            1 -> {
                face(surok, player)
                face(player, surok)
                sendChat(surok, "A distraction is needed!")
                animate(surok, CAST)
                timedUpdate(2)
            }
            2 -> {
                player.graphics(Graphics(104, 96))
                sendChat(player, "Woah!")
                animate(player, 424)
                timedUpdate(2)
            }
            3 -> {
                move(surok, 19, 12)
                timedUpdate(3)
            }
            4 -> {
                surok.graphics(Graphics(PORTAL_GFX))
                timedUpdate(1)
            }
            5 -> {
                surok.clear()
                timedUpdate(1)
            }
            6 -> end {
                H.setStage(player, H.SUROK_FLED)
                sendPlayerDialogue(player, "I'd better get after him before he gets away.", FacialExpression.ANGRY)
            }
        }
    }

    companion object {
        const val REGION = 13110
        const val BASE_X = 3264
        const val BASE_Y = 3456
    }
}

/** Into the Tunnel of Chaos: Dakh'thoulan greets "Lord Magis", who takes the portal. */
class LairCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(Location.create(3179, 5191, 0))
        loadRegion(12625)
        addNPC(H.DAKH, 23, 27, Direction.SOUTH)
        addNPC(H.SUROK, 26, 26, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        val surok = getNPC(H.SUROK) ?: return
        val dakh = getNPC(H.DAKH) ?: return
        when (stage) {
            0 -> {
                teleport(player, 43, 7)
                moveCamera(30, 18, 600, 100)
                rotateCamera(24, 25, 300, 100)
                timedUpdate(2)
            }
            1 -> {
                face(dakh, surok)
                sendChat(dakh, "Goodness me! It's Lord Magis!")
                timedUpdate(3)
            }
            2 -> {
                sendChat(surok, "I must escape!")
                move(surok, 23, 24)
                timedUpdate(3)
            }
            3 -> {
                surok.graphics(Graphics(PORTAL_GFX))
                timedUpdate(1)
            }
            4 -> {
                surok.clear()
                timedUpdate(2)
            }
            5 -> end { H.setStage(player, H.SAW_PORTAL) }
        }
    }
}

/** The deadly red spider chamber: Surok kills two fire giants with a spell each. */
class FireGiantsCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(H.SPIDER_ARRIVAL)
        loadRegion(12886)
        addNPC(H.SUROK, 57, 53, Direction.WEST)
        addNPC(H.FIRE_GIANT_A, 55, 55, Direction.EAST)
        addNPC(H.FIRE_GIANT_B, 59, 56, Direction.SOUTH)
    }

    private fun strike(surok: NPC, giant: NPC?, line: String) {
        giant ?: return
        face(surok, giant)
        sendChat(surok, line)
        animate(surok, CAST)
        giant.graphics(Graphics(78, 96))
    }

    override fun runStage(stage: Int) {
        val surok = getNPC(H.SUROK) ?: return
        val first = getNPC(H.FIRE_GIANT_A)
        val second = getNPC(H.FIRE_GIANT_B)
        when (stage) {
            0 -> {
                teleport(player, 62, 48)
                moveCamera(62, 46, 500, 100)
                rotateCamera(57, 54, 300, 100)
                timedUpdate(2)
            }
            1 -> { strike(surok, first, "Pathetic creatures."); timedUpdate(2) }
            2 -> { first?.let { impact(it, it.skills.lifepoints) }; timedUpdate(3) }
            3 -> { strike(surok, second, "Feel the power of Zamorak!"); timedUpdate(2) }
            4 -> { second?.let { impact(it, it.skills.lifepoints) }; timedUpdate(3) }
            5 -> {
                sendChat(surok, "These petty distractions are no annoyance.")
                move(surok, 56, 57)
                timedUpdate(4)
            }
            6 -> { surok.graphics(Graphics(PORTAL_GFX)); timedUpdate(1) }
            7 -> { surok.clear(); timedUpdate(1) }
            8 -> end { H.setStage(player, H.SAW_GIANTS) }
        }
    }
}

/** The skeletons' chamber: words, then two big wolves set on the player, and Surok through the next portal. */
class WolvesCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(H.SKELETON_ARRIVAL)
        loadRegion(12629)
        addNPC(H.SUROK, 49, 50, Direction.NORTH_EAST)
    }

    override fun runStage(stage: Int) {
        val surok = getNPC(H.SUROK) ?: return
        when (stage) {
            0 -> {
                teleport(player, 55, 55)
                face(player, surok)
                face(surok, player)
                moveCamera(56, 48, 500, 100)
                rotateCamera(51, 52, 300, 100)
                timedUpdate(2)
            }
            1 -> playerDialogueUpdate(FacialExpression.ANGRY, "Surok! Give yourself up. You can't get away.")
            2 -> dialogueUpdate(H.SUROK, FacialExpression.EVIL_LAUGH, "Fool! You are in my lair now. These tunnels belong to my people: the Dagon'hai. Here is where you meet your doom.")
            3 -> playerDialogueUpdate(FacialExpression.ANGRY, "If you will not come peacefully, I will have to arrest you by force.")
            4 -> dialogueUpdate(H.SUROK, FacialExpression.EVIL_LAUGH, "So be it. Let's see how you deal with some of my pets...")
            5 -> {
                dialogueClose()
                animate(surok, CAST)
                addNPC(H.BIG_WOLF, 51, 52, Direction.NORTH_EAST)
                addNPC(H.BIG_WOLF, 50, 54, Direction.EAST)
                getNPCs(H.BIG_WOLF).forEach { it.graphics(Graphics(PORTAL_GFX)) }
                timedUpdate(2)
            }
            6 -> {
                sendChat(surok, if (player.appearance.isMale) "Kill him!" else "Kill her!")
                timedUpdate(2)
            }
            7 -> {
                sendChat(player, "Aargh!")
                move(surok, 55, 42)
                timedUpdate(5)
            }
            8 -> { surok.graphics(Graphics(PORTAL_GFX)); timedUpdate(1) }
            9 -> { surok.clear(); timedUpdate(1) }
            10 -> end {
                H.setStage(player, H.SAW_WOLVES)
                setWolvesOn(player)
            }
        }
    }

    /** The two big wolves Surok summoned, for real now: they hunt the player and fade after a while. */
    private fun setWolvesOn(player: Player) {
        for (offset in arrayOf(intArrayOf(-2, -2), intArrayOf(-4, 0))) {
            val wolf = NPC.create(H.BIG_WOLF, H.SKELETON_ARRIVAL.transform(offset[0], offset[1], 0))
            wolf.isRespawn = false
            wolf.isAggressive = true
            wolf.init()
            wolf.attack(player)
            runWorldTask(300) { if (wolf.isActive) wolf.clear() }
        }
    }
}

/** The dagannoth chamber: Surok's footsteps lead into the western portal, and he is gone through it. */
class FootstepsCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(H.DAGANNOTH_ARRIVAL)
        loadRegion(12630)
        addNPC(H.SUROK, 8, 38, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        val surok = getNPC(H.SUROK) ?: return
        when (stage) {
            0 -> {
                teleport(player, 11, 37)
                moveCamera(13, 34, 500, 100)
                rotateCamera(7, 40, 300, 100)
                timedUpdate(2)
            }
            1 -> { move(surok, 6, 41); timedUpdate(4) }
            2 -> { surok.graphics(Graphics(PORTAL_GFX)); timedUpdate(1) }
            3 -> { surok.clear(); timedUpdate(1) }
            4 -> end { H.setStage(player, H.FOOTSTEPS) }
        }
    }
}
