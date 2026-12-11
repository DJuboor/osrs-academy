package content.quest.icthlarinslittlehelper

import content.data.Quests
import content.skill.summoning.Pet
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/*
 * The quest's four cutscenes, the private copies of the pyramid the memories are played in, and the pyramid's own
 * dangers (wall crushers, the trapped hall, scarab swarms). Scenes are staged from the 2009 wiki's account of them;
 * their lines are written for this world, as the rest of the quest's dialogue is.
 */

/**
 * A memory: a private copy of the pyramid (region 13199) for one player. Deaths in it cost nothing and wake the
 * player outside; logging out does the same. Everything in the quest's listeners works in the real pyramid's
 * coordinates, translated through [real] and [inst].
 */
object PyramidMemory {
    const val REGION = 13199
    const val BASE_X = 3264
    const val BASE_Y = 9152
    const val ATTR_BASE = "icthlarin:memory-base"
    const val ATTR_NPCS = "icthlarin:memory-npcs"
    private const val LOGOUT = "icthlarin-memory"
    /** The pyramid's mummies, as the real one spawns them. */
    private val MUMMIES = arrayOf(
        intArrayOf(2015, 3282, 9174), intArrayOf(2016, 3277, 9187), intArrayOf(2017, 3310, 9172),
        intArrayOf(2018, 3286, 9179), intArrayOf(2018, 3285, 9189), intArrayOf(2019, 3306, 9182))

    fun base(player: Player): Location? {
        val b = getAttribute<Location?>(player, ATTR_BASE, null) ?: return null
        val l = player.location
        return if (l.x >= b.x && l.x < b.x + 64 && l.y >= b.y && l.y < b.y + 64) b else null
    }
    fun inMemory(player: Player) = base(player) != null
    /** A tile of wherever the player is, as the real pyramid's tile. */
    fun real(player: Player, loc: Location): Location =
        base(player)?.let { Location.create(loc.x - it.x + BASE_X, loc.y - it.y + BASE_Y, loc.z) } ?: loc
    /** A tile of the real pyramid, in the player's memory if they are in one. */
    fun inst(player: Player, real: Location): Location =
        base(player)?.let { Location.create(real.x - BASE_X + it.x, real.y - BASE_Y + it.y, real.z) } ?: real

    fun enter(player: Player, realDest: Location) {
        cleanup(player)
        val region = DynamicRegion.create(REGION)
        val base = region.baseLocation
        PyramidZone.INSTANCE.register(getRegionBorders(region.id))
        setAttribute(player, ATTR_BASE, base)
        player.properties.isSafeZone = true
        player.properties.safeRespawn = IcthlarinListeners.OUTSIDE_PYRAMID
        registerLogoutListener(player, LOGOUT) { it.location = IcthlarinListeners.OUTSIDE_PYRAMID }
        val npcs = ArrayList<NPC>()
        for (m in MUMMIES) {
            val npc = NPC.create(m[0], Location.create(m[1] - BASE_X + base.x, m[2] - BASE_Y + base.y, 0))
            npc.isRespawn = false
            npc.init()
            npcs.add(npc)
        }
        setAttribute(player, ATTR_NPCS, npcs)
        teleport(player, Location.create(realDest.x - BASE_X + base.x, realDest.y - BASE_Y + base.y, 0))
    }

    /** Out of the memory to a tile of the real world. */
    fun leave(player: Player, dest: Location) {
        cleanup(player)
        teleport(player, dest)
    }

    fun cleanup(player: Player) {
        if (getAttribute<Location?>(player, ATTR_BASE, null) == null) return
        getAttribute<ArrayList<NPC>?>(player, ATTR_NPCS, null)?.forEach { if (it.isActive) it.clear() }
        getAttribute<NPC?>(player, IcthlarinListeners.ATTR_FOE, null)?.let { if (it.isActive) it.clear() }
        removeAttribute(player, ATTR_NPCS)
        removeAttribute(player, ATTR_BASE)
        player.properties.isSafeZone = false
        clearLogoutListener(player, LOGOUT)
    }
}

/**
 * The pyramid under Sophanem, real or remembered. While the quest is underway a death in it costs nothing. Its
 * dangers act on every step: a wall crusher's own tile hurts, a trapped tile of the east hall drops the walker back to
 * the entrance, and two stretches of the long passage wake a scarab swarm.
 */
class PyramidZone : MapZone("Sophanem pyramid", true) {
    companion object {
        val INSTANCE = PyramidZone()
        private fun key(x: Int, y: Int) = (x shl 14) or y

        /** Wall Crusher (6629) tiles on the ground floor. */
        val CRUSHERS: Set<Int> = setOf(
            3288 to 9171, 3289 to 9171, 3290 to 9170, 3291 to 9170, 3292 to 9171, 3293 to 9171, 3294 to 9170, 3295 to 9170,
            3296 to 9188, 3297 to 9188, 3299 to 9185, 3299 to 9189, 3300 to 9185, 3300 to 9189,
            3302 to 9184, 3302 to 9188, 3303 to 9184, 3303 to 9188).map { key(it.first, it.second) }.toSet()

        /** The trapped hall north of the first crushers: x 3308 to 3311, y 9173 to 9178. */
        const val HALL_X1 = 3308
        const val HALL_X2 = 3311
        const val HALL_Y1 = 9173
        const val HALL_Y2 = 9178
        /**
         * The safe line through it: left wall, across, right wall, across, left, across, as the 2009 walkthrough has
         * it (its picture of the exact tiles is not in the snapshot). Every other tile of the hall is a pit. Each
         * safe tile touches the next along an edge, so a route planner can follow the line.
         */
        val SAFE: Set<Location> = setOf(
            3308 to 9173, 3308 to 9174, 3309 to 9174, 3310 to 9174, 3310 to 9175, 3311 to 9175,
            3309 to 9176, 3310 to 9176, 3311 to 9176, 3308 to 9177, 3309 to 9177,
            3309 to 9178, 3310 to 9178, 3311 to 9178).map { Location.create(it.first, it.second, 0) }.toSet()
        fun trapped(real: Location) = real.z == 0 && real.x in HALL_X1..HALL_X2 && real.y in HALL_Y1..HALL_Y2 && real !in SAFE

        /** Where a swarm breaks out of the floor of the long passage. */
        private val SWARMS = setOf(key(3306, 9188), key(3306, 9189), key(3287, 9188), key(3287, 9189))
        const val SCARAB_SWARM = 2001
        const val ATTR_SWARM = "icthlarin:swarm-tick"
        /** Where a failed jump over the pit leaves you: the room past the trapped hall. */
        val AFTER_TRAPS: Location = Location.create(3309, 9181, 0)
    }

    override fun death(e: Entity, killer: Entity?): Boolean = e is Player && IcthlarinsLittleHelper.underway(e)

    override fun leave(e: Entity, logout: Boolean): Boolean {
        // two ticks on, so a step from the real pyramid into a memory is not taken for leaving one
        if (e is Player && !logout) runTask(e, 2) { if (!PyramidMemory.inMemory(e)) PyramidMemory.cleanup(e) }
        return super.leave(e, logout)
    }

    override fun locationUpdate(e: Entity, last: Location?) {
        val player = e as? Player ?: return
        if (player.locks.isMovementLocked) return
        val real = PyramidMemory.real(player, player.location)
        val k = key(real.x, real.y)
        when {
            real.z != 0 -> return
            k in CRUSHERS -> {
                impact(player, RandomFunction.random(3, 8))
                sendMessage(player, "A wall crusher slams into you!")
            }
            trapped(real) -> {
                lock(player, 3)
                player.walkingQueue.reset()
                sendMessage(player, "The floor gives way beneath you and you tumble back to the pyramid's entrance.")
                queueScript(player, 2) {
                    teleport(player, PyramidMemory.inst(player, IcthlarinListeners.INSIDE_PYRAMID))
                    return@queueScript stopExecuting(player)
                }
            }
            k in SWARMS -> {
                val now = core.game.world.GameWorld.ticks
                if (now - getAttribute(player, ATTR_SWARM, -1000) < 100) return
                setAttribute(player, ATTR_SWARM, now)
                val swarm = NPC.create(SCARAB_SWARM, player.location.transform(0, if (real.y == 9188) 1 else -1, 0))
                swarm.isRespawn = false
                swarm.init()
                swarm.attack(player)
                sendMessage(player, "A swarm of scarabs bursts out of the floor!")
                runWorldTask(100) { if (swarm.isActive) swarm.clear() }
            }
        }
    }
}

/** The Wanderer's spell at her tent; the player comes round outside the pyramid in Sophanem. */
class HypnosisCutscene(player: Player) : Cutscene(player) {
    private val wanderer = IcthlarinListeners.WANDERER
    override fun setup() {
        setExit(IcthlarinListeners.ARRIVAL)
        loadRegion(13100)
        addNPC(wanderer, 51, 33, Direction.SOUTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(5) }
            1 -> { teleport(player, 51, 31); player.faceLocation(base.transform(51, 33, 0)); timedUpdate(2) }
            2 -> {
                fadeFromBlack()
                moveCamera(54, 27, 420)
                rotateCamera(51, 33, 150)
                timedUpdate(5)
            }
            3 -> dialogueUpdate(wanderer, FacialExpression.SUSPICIOUS, "Excellent. Now look at me. Look into my eyes...")
            4 -> {
                moveCamera(51, 30, 260, 3)
                rotateCamera(51, 33, 220, 3)
                dialogueUpdate(wanderer, FacialExpression.NEUTRAL, "You are tired from the desert. So tired. Listen only to my voice. There is nothing else.")
            }
            5 -> { playerDialogueUpdate(FacialExpression.SLEEPING, "So... tired...") }
            6 -> dialogueUpdate(wanderer, FacialExpression.EVIL_LAUGH, "Good. There is a pyramid in Sophanem, and a chamber in it full of jars. You are going to fetch something for me, little helper, and leave something behind.")
            7 -> {
                shakeCamera(CameraShakeType.TILT, 2, 4, 128, 2)
                dialogueLinesUpdate("The Wanderer's eyes fill your sight. Her voice is the only thing left", "in the world...")
            }
            8 -> end {
                resetCamera()
                IcthlarinListeners.arrive(player)
            }
        }
    }
}

/** The ceremony in the east chamber: Amascut shows herself and takes one of the priests. */
class CeremonyCutscene(player: Player) : Cutscene(player) {
    private val priest = IcthlarinListeners.HIGH_PRIEST
    private val wanderer = IcthlarinListeners.WANDERER
    private val acolyte = 1988
    override fun setup() {
        setExit(Location.create(3306, 9198, 0))
        loadRegion(PyramidMemory.REGION)
        addNPC(priest, 42, 44, Direction.WEST)
        addNPC(acolyte, 39, 45, Direction.SOUTH)
        addNPC(acolyte, 44, 45, Direction.SOUTH)
        addNPC(acolyte, 44, 41, Direction.NORTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(5) }
            1 -> { teleport(player, 42, 46); timedUpdate(2) }
            2 -> {
                fadeFromBlack()
                moveCamera(46, 47, 480)
                rotateCamera(41, 43, 100)
                timedUpdate(5)
            }
            3 -> dialogueUpdate(priest, FacialExpression.FRIENDLY, "You have the holy symbol. Good. Brothers, we begin.")
            4 -> {
                getNPC(priest)?.animate(Animation(645))
                dialogueUpdate(priest, FacialExpression.NEUTRAL, "Icthlarin, guide of the dead, receive your servant Klenter...")
            }
            5 -> {
                addNPC(wanderer, 40, 43, Direction.EAST)
                shakeCamera(CameraShakeType.PEDESTAL, 2, 6, 128, 2)
                moveCamera(44, 43, 300, 4)
                rotateCamera(40, 43, 200, 4)
                dialogueUpdate(wanderer, FacialExpression.EVIL_LAUGH, "How touching. Did you think I would let my brother have this one?")
            }
            6 -> { resetShake(); playerDialogueUpdate(FacialExpression.EXTREMELY_SHOCKED, "The Wanderer! What are you doing here?") }
            7 -> dialogueUpdate(wanderer, FacialExpression.ANGRY, "Wanderer? I am Amascut, the Devourer. You carried out the jar for me and defiled this chamber for me, little helper. You were supposed to stay asleep.")
            8 -> {
                moveCamera(38, 47, 420, 4)
                rotateCamera(42, 44, 150, 4)
                dialogueUpdate(priest, FacialExpression.AFRAID, "The holy symbol holds her back! She cannot touch Klenter while it is here!")
            }
            9 -> dialogueUpdate(wanderer, FacialExpression.FURIOUS, "Then I shall use other hands. You, priest: you are mine.")
            10 -> {
                val taken = getNPCs(acolyte).firstOrNull()
                if (taken != null) {
                    getNPC(wanderer)?.faceLocation(taken.location)
                    moveCamera(41, 47, 320, 4)
                    rotateCamera(39, 45, 150, 4)
                    taken.transform(IcthlarinListeners.POSSESSED_PRIEST)
                    taken.faceLocation(player.location)
                }
                dialogueLinesUpdate("One of the priests stiffens. His eyes turn black and he turns on you.")
            }
            11 -> end { resetCamera(); IcthlarinListeners.possess(player) }
        }
    }

    private fun resetShake() = shakeCamera(CameraShakeType.PEDESTAL, 0, 0, 0, 0)
}

/** The last memory, by the ladder: Icthlarin and Klenter's ghost stop the sleepwalker on the way out. */
class IcthlarinCutscene(player: Player) : Cutscene(player) {
    private val icthlarin = IcthlarinListeners.ICTHLARIN
    private val klenter = IcthlarinListeners.KLENTER
    override fun setup() {
        setExit(IcthlarinListeners.OUTSIDE_PYRAMID)
        loadRegion(PyramidMemory.REGION)
        addNPC(icthlarin, 16, 19, Direction.WEST)
        addNPC(klenter, 15, 18, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(5) }
            1 -> { teleport(player, 22, 19); timedUpdate(2) }
            2 -> {
                fadeFromBlack()
                moveCamera(13, 22, 420)
                rotateCamera(17, 19, 150)
                dialogueLinesUpdate("You remember now: on your way out of the pyramid, the jar under your", "arm, somebody was waiting by the ladder.")
            }
            3 -> { move(player, 18, 19); timedUpdate(5) }
            4 -> dialogueUpdate(icthlarin, FacialExpression.ANGRY, "Stop, thief. You walk in your sleep, and my sister holds the strings.")
            5 -> dialogueUpdate(klenter, FacialExpression.FURIOUS, "That's the one! Walked off with my liver, or my lungs, or whichever bit it was. No respect for the dead!")
            6 -> {
                moveCamera(19, 21, 300, 3)
                rotateCamera(16, 19, 220, 3)
                dialogueUpdate(icthlarin, FacialExpression.NEUTRAL, "Peace, Klenter. This one did not choose it. Amascut needed living hands to do what she cannot.")
            }
            7 -> dialogueUpdate(icthlarin, FacialExpression.NEUTRAL, "I will loosen her grip. The memories will come back in their own time, and with them the chance to put things right.")
            8 -> { getNPC(icthlarin)?.animate(Animation(711)); playerDialogueUpdate(FacialExpression.SLEEPING, "Who... where am I?") }
            9 -> dialogueUpdate(icthlarin, FacialExpression.FRIENDLY, "Wake, little helper. You have work to do for me.")
            10 -> end { resetCamera(); IcthlarinListeners.freed(player) }
        }
    }
}

/**
 * After the quest, a cat hears its owner wearing the catspeak amulet and tells the rest: the scene at the tent as the
 * cat saw it, the Wanderer handing over the unholy symbol, and what she wanted with Klenter.
 */
class CatspeakCutscene(player: Player, private val cat: Int) : Cutscene(player) {
    private val wanderer = IcthlarinListeners.WANDERER
    override fun setup() {
        setExit(player.location)
        loadRegion(13100)
        addNPC(wanderer, 51, 33, Direction.SOUTH)
        addNPC(cat, 49, 30, Direction.NORTH_EAST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> dialogueUpdate(cat, FacialExpression.FRIENDLY, "At last, you can hear me! Sit down. I've been trying to tell you what I saw at that tent since the day it happened.")
            1 -> { fadeToBlack(); timedUpdate(5) }
            2 -> { teleport(player, 51, 31); player.faceLocation(base.transform(51, 33, 0)); timedUpdate(2) }
            3 -> {
                fadeFromBlack()
                moveCamera(47, 28, 380)
                rotateCamera(51, 32, 150)
                dialogueUpdate(wanderer, FacialExpression.EVIL_LAUGH, "Asleep on your feet. Good. Now listen, little helper.")
            }
            4 -> dialogueUpdate(wanderer, FacialExpression.NEUTRAL, "Under the pyramid of Sophanem the priests are burying Klenter. Bring me one of his jars: without it his burial is undone and his soul has nowhere to go.")
            5 -> {
                moveCamera(51, 29, 260, 3)
                rotateCamera(51, 33, 220, 3)
                getNPC(wanderer)?.animate(Animation(881))
                sendItemDialogue(player, IcthlarinsLittleHelper.UNHOLY_SYMBOL, "The Wanderer presses an unholy symbol into your hands.")
                player.dialogueInterpreter.addAction { _, _ -> incrementStage() }
            }
            6 -> dialogueUpdate(wanderer, FacialExpression.SUSPICIOUS, "And hide this in a sarcophagus of the east chamber. When they call on my brother over it, it is I who will answer. Now go.")
            7 -> {
                moveCamera(46, 27, 300, 3)
                rotateCamera(49, 30, 120, 3)
                dialogueUpdate(cat, FacialExpression.AFRAID, "I hissed at her and she nearly jumped out of her skin. She can't abide cats. That's when I knew what she was.")
            }
            8 -> dialogueUpdate(cat, FacialExpression.NEUTRAL, "Amascut, the Devourer. She eats the souls of the dead before her brother Icthlarin can lead them on. A high priest's soul would have been a feast.")
            9 -> dialogueUpdate(cat, FacialExpression.HAPPY, "But she needed your hands to do it, and you had me. Cats have guarded the dead of Sophanem since before she turned. You're welcome, by the way.")
            10 -> end {
                resetCamera()
                setAttribute(player, IcthlarinsLittleHelper.ATTR_CAT_SCENE, true)
            }
        }
    }
}

/** Talking to your own cat. With the catspeak amulet on it answers; once, after the quest, it tells the whole story. */
class CatTalkListener : InteractionListener {
    companion object {
        /** Every kitten, cat, overgrown, wily and lazy cat and hellcat with a Talk-to option in this cache. */
        val CATS = intArrayOf(761, 762, 763, 764, 765, 766, 768, 769, 770, 771, 772, 773, 774, 775, 776, 777, 778, 779,
            2662, 2663, 2664, 2665, 2666, 2667, 2668, 2669, 2670, 2671, 2672, 2673, 3503, 3504, 3505, 3506, 3507,
            8214, 8215, 8216, 8217, 8218) // Meiyerditch's street cats 4768/4769 talk through Darkness of Hallowvale
        fun wearingAmulet(player: Player) = inEquipment(player, IcthlarinsLittleHelper.CATSPEAK_AMULET) || inEquipment(player, 6544)
    }

    override fun defineListeners() {
        on(CATS, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.tailoftwocats.TwoCatsListeners.cat(player, node as core.game.node.entity.npc.NPC)) return@on true // academy: A Tail of Two Cats' chores
            val pet = node as? Pet
            when {
                pet == null -> sendMessage(player, "The cat ignores you.")
                pet.owner != player -> sendMessage(player, "This is not your cat.")
                !wearingAmulet(player) -> sendNPCDialogue(player, node.id, "Miaow!", FacialExpression.NEUTRAL)
                isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER) && !getAttribute(player, IcthlarinsLittleHelper.ATTR_CAT_SCENE, false) ->
                    CatspeakCutscene(player, node.id).start()
                else -> sendNPCDialogue(player, node.id, "Yes, yes, I can hear you. Have you got any fish?", FacialExpression.NEUTRAL)
            }
            return@on true
        }
    }
}
