package content.quest.coldwar

import content.quest.coldwar.ColdWarIds as Ids
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * The KGP agility course (the "physical"), north of the outpost on the iceberg: down the ice steps into the
 * crushers' water, up and across the stepping stones, under the icicles four times, down the ice and a slide over
 * the snow jumps to the Agility Instructor. Experience per obstacle is the OSRS course's (540 a lap); no obstacle is
 * ever safe, and the first stone jump and the last ice step never fail.
 */
class ColdWarCourse : InteractionListener {

    override fun defineListeners() {
        on(Ids.ICE_STEPS, IntType.SCENERY, "climb") { player, node ->
            if (!penguin(player)) return@on true
            lock(player, 2)
            animate(player, CLIMB_DOWN)
            queueScript(player, 1, QueueStrength.SOFT) { _ ->
                teleport(player, Location.create(node.location.x, node.location.y - 1, 0))
                animate(player, Ids.ANIM_SWIM_READY)
                watchWater(player)
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        on(Ids.WATER_STONE, IntType.SCENERY, "climb") { player, _ ->
            if (!inWater(player.location)) return@on true
            lock(player, 2)
            animate(player, CLIMB_UP)
            queueScript(player, 1, QueueStrength.SOFT) { _ ->
                teleport(player, Location.create(STONES[0].first, STONES[0].second, 1))
                lap(player, BIT_CRUSHERS, 55.0)
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        on(Ids.JUMP_STONES, IntType.SCENERY, "jump") { player, node ->
            val to = STONES.indexOf(node.location.x to node.location.y)
            val from = STONES.indexOf(player.location.x to player.location.y)
            if (to < 1 || from < 0 || to != from + 1) return@on true
            val dest = Location.create(node.location.x, node.location.y, player.location.z)
            lock(player, 3)
            if (to > 1 && !success(player)) {
                animate(player, Ids.ANIM_JUMP_FAIL)
                queueScript(player, 2, QueueStrength.SOFT) { _ ->
                    teleport(player, FALL_IN)
                    impact(player, RandomFunction.random(1, 4))
                    sendMessage(player, "You slip and fall into the icy water.")
                    watchWater(player)
                    return@queueScript stopExecuting(player)
                }
                return@on true
            }
            forceMove(player, player.location, dest, 0, animationCycles(Ids.ANIM_JUMP), null, Ids.ANIM_JUMP) {
                if (to == STONES.lastIndex) lap(player, BIT_STONES, 80.0)
            }
            return@on true
        }

        on(Ids.ICICLES, IntType.SCENERY, "tread-softly") { player, node ->
            val shelf = ICICLE_X.indexOf(node.location.x)
            if (shelf < 0) return@on true
            val east = player.location.x < node.location.x
            val dest = Location.create(node.location.x + if (east) 1 else -1, node.location.y, player.location.z)
            lock(player, 3)
            if (!success(player)) {
                animate(player, Ids.ANIM_ICICLE_WALK_FAIL)
                player.graphics(Graphics(Ids.GFX_ICICLE_FALL))
                impact(player, RandomFunction.random(1, 3))
                sendMessage(player, "An icicle falls on your head.")
                return@on true
            }
            forceMove(player, player.location, dest, 0, animationCycles(Ids.ANIM_ICICLE_WALK), null, Ids.ANIM_ICICLE_WALK) {
                if (east) lap(player, BIT_ICICLE shl shelf, 40.0)
            }
            return@on true
        }

        on(Ids.ICE, IntType.SCENERY, "cross") { player, node ->
            val row = ICE_Y.indexOf(node.location.y)
            if (row < 0 || player.location.y - node.location.y != 1) return@on true
            val dest = Location.create(node.location.x, node.location.y, player.location.z)
            lock(player, 3)
            if (row < ICE_Y.lastIndex && !success(player)) {
                animate(player, Ids.ANIM_SLIPPERY_FAIL)
                impact(player, 2)
                sendMessage(player, "You slip on the ice.")
                return@on true
            }
            forceMove(player, player.location, dest, 0, animationCycles(Ids.ANIM_SLIPPERY_WALK), null, Ids.ANIM_SLIPPERY_WALK) {
                if (row == ICE_Y.lastIndex) {
                    lap(player, BIT_ICE, 180.0)
                    slide(player, 0)
                }
            }
            return@on true
        }

        on(Ids.SNOW_JUMPS, IntType.SCENERY, "jump") { player, node ->
            val from = SLIDE.indexOfFirst { node.location.withinDistance(Location.create(it.first, it.second, node.location.z), 2) }
            slide(player, if (from < 0) 0 else from)
            return@on true
        }
    }

    companion object {
        const val ATTR_LAP = "/save:coldwar:lap"     // a lap finished during the quest: the instructor signs it off
        private const val ATTR_WATER = "coldwar:in-water"
        private const val CLIMB_DOWN = 827
        private const val CLIMB_UP = 828
        private const val BIT_CRUSHERS = 1
        private const val BIT_STONES = 2
        private const val BIT_ICICLE = 4      // four shelves: bits 4, 8, 16 and 32
        private const val BIT_ICE = 64

        /** The stepping stones in order, from the one the water stone climbs onto. */
        private val STONES = listOf(2631 to 4057, 2631 to 4059, 2633 to 4059, 2635 to 4059, 2635 to 4061, 2635 to 4063, 2635 to 4065)
        private val ICICLE_X = listOf(2644, 2652, 2658, 2662)
        private val ICE_Y = listOf(4077, 4076, 4075, 4074, 4073, 4072, 4071, 4070, 4069)
        /** The slide from the foot of the ice over the snow jumps to the finish by the instructor. */
        private val SLIDE = listOf(2662 to 4064, 2661 to 4057, 2656 to 4043, 2655 to 4040)
        private val FALL_IN: Location = Location.create(2632, 4056, 0)

        fun inWater(loc: Location) = loc.z == 0 && loc.x in 2628..2635 && loc.y in 4053..4065

        private fun penguin(player: Player): Boolean {
            if (PenguinSuit.isPenguin(player)) return true
            sendMessage(player, "You need to be in the penguin suit to use the course.")
            return false
        }

        /** Never safe, better with Agility: 55% at level 30 to 92% from level 92. */
        fun success(player: Player): Boolean {
            val chance = (55 + (getDynLevel(player, Skills.AGILITY) - 30) * 0.6).coerceIn(55.0, 92.0)
            return RandomFunction.random(100).toDouble() < chance
        }

        private fun lap(player: Player, bit: Int, xp: Double) {
            rewardXP(player, Skills.AGILITY, xp)
            setAttribute(player, ColdWar.ATTR_ROUTE, getAttribute(player, ColdWar.ATTR_ROUTE, 0) or bit)
        }

        /** The crushers sweep the water: one that reaches the player hurts and pushes them a tile over. */
        private fun watchWater(player: Player) {
            if (getAttribute(player, ATTR_WATER, false)) return
            setAttribute(player, ATTR_WATER, true)
            submitIndividualPulse(player, object : Pulse(1) {
                override fun pulse(): Boolean {
                    if (!player.isActive || !inWater(player.location)) {
                        removeAttribute(player, ATTR_WATER)
                        return true
                    }
                    val hit = findLocalNPCs(player, Ids.CRUSHERS, 1).any { it.location.withinDistance(player.location, 0) }
                    if (hit) {
                        impact(player, RandomFunction.random(1, 4))
                        val push = player.location.transform(1, 0, 0)
                        teleport(player, if (inWater(push)) push else player.location.transform(-1, 0, 0))
                        sendMessage(player, "The ice crushes into you.")
                    }
                    return false
                }
            })
        }

        /** Down the snow jumps from [from] to the finish; a full lap ends there. */
        fun slide(player: Player, from: Int) {
            lock(player, 3 * (SLIDE.size - from) + 2)
            queueScript(player, 0, QueueStrength.SOFT) { stage ->
                val i = from + stage
                if (i >= SLIDE.size) {
                    finish(player)
                    return@queueScript stopExecuting(player)
                }
                val anim = if (i == from) Ids.ANIM_SLIDE else Ids.ANIM_SLIDE_JUMPS[(i - 1).coerceIn(0, Ids.ANIM_SLIDE_JUMPS.lastIndex)]
                val dest = Location.create(SLIDE[i].first, SLIDE[i].second, 1)
                forceMove(player, player.location, dest, 0, 60, null, anim)
                return@queueScript delayScript(player, 3)
            }
        }

        private fun finish(player: Player) {
            lap(player, 0, 65.0)
            val route = getAttribute(player, ColdWar.ATTR_ROUTE, 0)
            setAttribute(player, ColdWar.ATTR_ROUTE, 0)
            if (ColdWar.stage(player) == ColdWar.AGILITY && route and BIT_ICE != 0) setAttribute(player, ATTR_LAP, true)
            sendMessage(player, "You slide down to the finish.")
        }
    }
}
