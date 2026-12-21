package content.skill.agility

import org.rs09.consts.Sounds
import core.api.*
import core.cache.def.impl.SceneryDefinition
import core.game.node.Node
import core.game.node.entity.impl.ForceMovement
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.tools.RandomFunction

/**
 * The Ape Atoll agility course by Marim (2009): Agility 48, run as a ninja monkey (a human on the atoll is knocked
 * out, and the other greegrees' monkeys are not agile enough). A lap is the stepping stone (40 xp), the tropical
 * tree (40), the monkey bars (40), the skull slope (60), the rope swing (100) and the tropical tree back down (300,
 * paid only for the whole lap): 580 a lap. The stepping stone and the climb down can be failed below 75 Agility; at
 * 69 about one lap in eight (the 2009 article), never from 75. The rope's landing is the pocket that holds Recipe
 * for Disaster's hole 12581 to the Tchiki nut bush. Tiles are the cache's, walked on world 8.
 */
@Initializable
class ApeAtollCourse @JvmOverloads constructor(player: Player? = null) : AgilityCourse(player, 6, LAP_XP) {

    override fun createInstance(player: Player): AgilityCourse = ApeAtollCourse(player)

    override fun handle(player: Player, node: Node, option: String): Boolean {
        val scenery = node as Scenery
        if (!player.appearance.isNpc) {
            sendMessage(player, "You would need to be a monkey to use this course.")
            return true
        }
        if (player.appearance.npcId !in NINJA_FORMS) {
            sendMessage(player, "Only the stealthiest and most agile monkey can use this!")
            return true
        }
        if (getStatLevel(player, Skills.AGILITY) < LEVEL) {
            sendMessage(player, "You need an Agility level of at least $LEVEL to do this.")
            return true
        }
        getCourse(player)
        when (scenery.id) {
            STEPPING_STONE -> {
                if (fails(player)) {
                    AgilityHandler.fail(player, 0, STONE_START, Animation(JUMP), getHitAmount(player), "You lose your footing and fall into the water.")
                    AgilitySounds.play(player, Sounds.JUMP_2461)
                    AgilitySounds.play(player, Sounds.WATERSPLASH_2496, Animation(JUMP).duration)
                    return true
                }
                AgilityHandler.forceWalk(player, 0, STONE_START, STONE_END, Animation(JUMP), 10, 40.0, "You jump across the stepping stone.")
                AgilitySounds.play(player, Sounds.JUMP_2461)
            }
            TREE_UP -> {
                AgilityHandler.climb(player, 1, Animation(CLIMB), TREE_UP_TOP, 40.0, "You climb the tree.")
                AgilitySounds.play(player, Sounds.TREE_CLIMBING_1705)
            }
            MONKEY_BARS_EAST, MONKEY_BARS_WEST -> {
                swing(player, 2, BARS_START, BARS_END, BARS_LANDING, Animation(SWING), 10, 40.0, "You swing across the monkey bars.")
                AgilitySounds.play(player, Sounds.MONKEYBARS_ON_2474)
                AgilitySounds.across(player, Sounds.MONKEYBARS_LOOP_2466, 3, 1)
                AgilitySounds.play(player, Sounds.MONKEYBARS_OFF_2473, 3)
            }
            SKULL_SLOPE -> {
                AgilityHandler.forceWalk(player, 3, SLOPE_START, SLOPE_END, Animation(CLIMB), 10, 60.0, "You climb up the slope.")
                AgilitySounds.play(player, Sounds.CLIMB_WALL_2453)
            }
            ROPE -> {
                swing(player, 4, ROPE_START, ROPE_END, null, Animation(ROPE_SWING), 20, 100.0, "You swing across the rope.")
                AgilitySounds.play(player, Sounds.SWING_ACROSS_2494)
            }
            TREE_DOWN -> {
                lock(player, 3)
                player.animate(Animation(CLIMB))
                AgilitySounds.play(player, Sounds.TREE_CLIMBING_1705)
                if (fails(player)) {
                    runTask(player, 2) {
                        teleport(player, ZIP_START)
                        AgilityHandler.failWalk(player, 3, ZIP_START, ZIP_FALL, ZIP_FALL.transform(0, 0, -1), Animation(ZIP), 20, getHitAmount(player), "You lose your grip and fall to the ground.")
                        AgilitySounds.play(player, Sounds.SWING_ACROSS_2494, 3)
                        AgilitySounds.play(player, Sounds.FALL_LAND_2455, 5)
                    }
                    return true
                }
                runTask(player, 2) {
                    teleport(player, ZIP_START)
                    swing(player, 5, ZIP_START, ZIP_END, LAP_END, Animation(ZIP), 20, 0.0, "You climb down the tree.")
                    AgilitySounds.play(player, Sounds.SWING_ACROSS_2494)
                }
            }
        }
        return true
    }

    /** A force move from [start] to [end] that puts the monkey down at [landing] (another plane) when it ends. */
    private fun swing(player: Player, index: Int, start: Location, end: Location, landing: Location?, anim: Animation, speed: Int, xp: Double, message: String) {
        lock(player, start.getDistance(end).toInt() * 3)
        val movement = object : ForceMovement(player, start, end, anim, speed) {
            override fun stop() {
                super.stop()
                if (landing != null) player.properties.teleportLocation = landing
                sendMessage(player, message)
                if (xp > 0.0) player.skills.addExperience(Skills.AGILITY, xp, true)
                AgilityHandler.setObstacleFlag(player, index)
            }
        }
        movement.start()
        GameWorld.Pulser.submit(movement)
    }

    override fun getDestination(node: Node, n: Node): Location? = when (n.id) {
        STEPPING_STONE -> STONE_START
        TREE_UP -> TREE_UP_FOOT
        MONKEY_BARS_EAST, MONKEY_BARS_WEST -> BARS_START
        SKULL_SLOPE -> SLOPE_START
        ROPE -> ROPE_START
        TREE_DOWN -> TREE_DOWN_FOOT
        else -> null
    }

    override fun configure() {
        SceneryDefinition.forId(STEPPING_STONE).handlers["option:jump-to"] = this
        SceneryDefinition.forId(TREE_UP).handlers["option:climb"] = this
        SceneryDefinition.forId(MONKEY_BARS_EAST).handlers["option:swing across"] = this
        SceneryDefinition.forId(MONKEY_BARS_WEST).handlers["option:swing across"] = this
        SceneryDefinition.forId(SKULL_SLOPE).handlers["option:climb-up"] = this
        SceneryDefinition.forId(ROPE).handlers["option:swing"] = this
        SceneryDefinition.forId(TREE_DOWN).handlers["option:climb-down"] = this
    }

    companion object {
        const val LEVEL = 48
        const val NO_FAIL_LEVEL = 75
        const val LAP_XP = 300.0
        /** The ninja monkeys, the greegrees 4024 and 4025. */
        val NINJA_FORMS = intArrayOf(1480, 1481)

        const val STEPPING_STONE = 12568      // 2754,2742
        const val TREE_UP = 12570             // 2752,2741
        const val MONKEY_BARS_EAST = 12573    // 2752,2741,2
        const val MONKEY_BARS_WEST = 12575    // 2747,2741,2
        const val SKULL_SLOPE = 12576         // 2746,2741
        const val ROPE = 12578                // 2752,2731, four tiles long
        const val TREE_DOWN = 12618           // 2757,2734

        val STONE_START = Location(2755, 2742, 0)
        val STONE_END = Location(2753, 2742, 0)
        val TREE_UP_FOOT = Location(2752, 2742, 0)
        val TREE_UP_TOP = Location(2753, 2742, 2)
        val BARS_START = Location(2752, 2741, 2)
        val BARS_END = Location(2747, 2741, 2)
        val BARS_LANDING = Location(2747, 2741, 0)
        val SLOPE_START = Location(2747, 2741, 0)
        val SLOPE_END = Location(2744, 2741, 0)
        val ROPE_START = Location(2751, 2731, 0)
        val ROPE_END = Location(2756, 2731, 0)         // the pocket with the hole to the nut bush
        val TREE_DOWN_FOOT = Location(2757, 2735, 0)
        val ZIP_START = Location(2759, 2735, 1)        // along the vines, north-east to the hut by the start
        val ZIP_END = Location(2770, 2746, 1)
        val ZIP_FALL = Location(2764, 2740, 1)
        val LAP_END = Location(2770, 2746, 0)

        const val JUMP = 1381
        const val CLIMB = 1382
        const val SWING = 1391
        const val ROPE_SWING = 1392
        const val ZIP = 1394

        /** Below 75 the stone and the climb down slip (75 - level)% of the time: about a lap in eight at 69, never from 75. */
        fun fails(player: Player): Boolean {
            val level = getDynLevel(player, Skills.AGILITY)
            return level < NO_FAIL_LEVEL && RandomFunction.random(100) < NO_FAIL_LEVEL - level
        }
    }
}
