package content.skill.agility

import org.rs09.consts.Sounds
import content.data.Quests
import core.api.*
import core.game.global.action.SpecialLadders
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.MovementPulse
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.Scenery

/**
 * The Dorgesh-Kaan agility course (20 March 2007), as the 2009 wiki's Dorgesh-Kaan Agility Course page has it: Agility
 * 70 and Death to the Dorgeshuun; Turgall, in the new power station (north-east, a floor down), asks for one heavy part
 * (cog, lever, powerbox: the boiler's) and one delicate part (capacitor, fuse, meter: the console's) from the old one
 * (south-west), taken with his spanner. Heavy parts come back only by the obstacles: the eight below, each way. Delicate
 * parts come back only by the grapple route, three pylons (70 Ranged and Strength, a crossbow and a mithril grapple
 * worn): the tunnel breaks a delicate part and a grapple with a heavy part falls. A fall drops to the dungeon floor
 * below for 10 and breaks what is carried; Turgall takes broken parts. The delivery pays 2432 Agility for the obstacles
 * both ways, 1142 Ranged for grapples both ways, half of each for one of each.
 *
 * Tiles are the 530 map's floor 3 (each platform's edge at the crossing). XP: the page gives the swinging cable's 22 and
 * 318 for the obstacles there and back (159 a way); the other seven split the rest as the RS wiki's later table does;
 * each grapple gives 18 Agility and 18 Ranged (the page's 108 Agility and 1250 Ranged for grapples both ways). No source:
 * the fail chance ("possible even at 99, not common at 70": 3% at 70 down to 0.5% at 99, on cables, swings, ladders and
 * grapples), a grapple breaking (1 in 25, the RS wiki's later figure), where a fall lands (the nearest floor tile below)
 * and the course's own animations (generic agility ones).
 */
class DorgeshKaanCourse : InteractionListener {
    enum class Kind { CABLE, SWING, LADDER, WALL, TUNNEL }

    /** A crossing from [a] (the new power station's side) to [b] (the old one's), named by the object at one of [at]. */
    class Obstacle(val id: Int, val at: List<Location>, val a: Location, val b: Location, val kind: Kind, val xp: Double)

    /** A pylon at [at], grappled across between [a] and [b]. */
    class Pylon(val at: Location, val a: Location, val b: Location)

    companion object {
        const val LEVEL = 70
        const val AGILITY_BONUS = 2432.0
        const val RANGED_BONUS = 1142.0
        const val FALL_HIT = 10
        const val ATTR_ARRIVED = "/save:dka:arrived"   // the route that last reached the old power station
        const val ATTR_OUT = "/save:dka:out"           // the route taken out for the part carried
        const val AGILITY = "agility"
        const val GRAPPLE = "grapple"

        private fun l(x: Int, y: Int) = Location(x, y, 3)

        val OBSTACLES = listOf(
            Obstacle(Scenery.CABLE_22569, listOf(l(2721, 5240), l(2721, 5231)), l(2721, 5240), l(2721, 5231), Kind.CABLE, 25.0),
            Obstacle(Scenery.CABLE_22572, listOf(l(2729, 5229)), l(2728, 5229), l(2733, 5229), Kind.SWING, 22.0),
            Obstacle(Scenery.CABLE_22572, listOf(l(2729, 5228)), l(2728, 5228), l(2733, 5228), Kind.SWING, 22.0),
            Obstacle(Scenery.LADDER_22564, listOf(l(2740, 5224), l(2740, 5215)), l(2740, 5225), l(2740, 5214), Kind.LADDER, 25.0),
            Obstacle(Scenery.CABLE_22572, listOf(l(2728, 5216)), l(2732, 5216), l(2727, 5216), Kind.SWING, 22.0),
            Obstacle(Scenery.CABLE_22572, listOf(l(2728, 5215)), l(2732, 5215), l(2727, 5215), Kind.SWING, 22.0),
            Obstacle(Scenery.JUTTING_WALL_22552, listOf(l(2721, 5214)), l(2721, 5215), l(2721, 5213), Kind.WALL, 7.5),
            Obstacle(Scenery.TUNNEL_22557, listOf(l(2721, 5206)), l(2721, 5209), l(2721, 5205), Kind.TUNNEL, 7.5),
            Obstacle(Scenery.CABLE_22569, listOf(l(2720, 5204), l(2720, 5195)), l(2720, 5204), l(2720, 5195), Kind.CABLE, 25.0),
            Obstacle(Scenery.LADDER_22564, listOf(l(2717, 5192), l(2708, 5192)), l(2718, 5192), l(2707, 5192), Kind.LADDER, 25.0)
        )

        val PYLONS = listOf(
            Pylon(l(2710, 5242), l(2719, 5241), l(2709, 5241)),
            Pylon(l(2704, 5224), l(2704, 5233), l(2704, 5223)),
            Pylon(l(2703, 5212), l(2703, 5221), l(2703, 5211))
        )

        /** Heavy parts (the boiler's) and delicate ones (the console's); each broken form is the next id. */
        val HEAVY = intArrayOf(Items.COG_10983, Items.LEVER_10991, Items.POWERBOX_10993)
        val DELICATE = intArrayOf(Items.CAPACITOR_10989, Items.FUSE_10985, Items.METER_10987)

        val CROSSBOWS = intArrayOf(Items.MITH_CROSSBOW_9181, Items.ADAMANT_CROSSBOW_9183, Items.RUNE_CROSSBOW_9185, Items.DORGESHUUN_CBOW_8880)

        fun obstacle(id: Int, at: Location) = OBSTACLES.firstOrNull { it.id == id && at in it.at }

        /** The chance an obstacle or grapple is failed: 3% at level 70, down to 0.5% at 99 (no source). */
        fun failChance(level: Int) = maxOf(0.005, 0.03 - (level - LEVEL) * (0.025 / 29))

        /** Every intact part of [parts] carried turns into its broken form. */
        fun breakParts(player: Player, parts: IntArray): Boolean {
            var broke = false
            for (part in parts) while (removeItem(player, part)) { addItem(player, part + 1); broke = true }
            return broke
        }

        /** The nearest tile on the dungeon floor under [l]. */
        fun floorBelow(l: Location): Location {
            val down = Location(l.x, l.y, 0)
            return (0..12).asSequence().flatMap { r -> (-r..r).asSequence().flatMap { dx -> (-r..r).asSequence().map { dy -> down.transform(dx, dy, 0) } } }
                .firstOrNull { RegionManager.isTeleportPermitted(it) } ?: down
        }

        /** A fall to the dungeon floor: 10 damage and every part carried breaks. */
        fun fall(player: Player, over: Location) {
            breakParts(player, HEAVY); breakParts(player, DELICATE)
            AgilityHandler.fail(player, 0, floorBelow(over), Animation(764), FALL_HIT, "You fall to the cavern floor below.")
            AgilitySounds.play(player, Sounds.FALL_LAND_2455, Animation(764).duration)
        }

        /** The delivery's bonus for a part taken out by [out] and brought back by [back]: (Agility, Ranged). */
        fun bonus(out: String, back: String): Pair<Double, Double> = when {
            out == AGILITY && back == AGILITY -> AGILITY_BONUS to 0.0
            out == GRAPPLE && back == GRAPPLE -> 0.0 to RANGED_BONUS
            else -> AGILITY_BONUS / 2 to RANGED_BONUS / 2
        }
    }

    override fun defineListeners() {
        flagInstant() // the far end of a crossing is reached by walking to its near end first, not to the object
        // the course's stairs and ladder, each to a tile the map lets you stand on
        for ((from, to) in listOf(
            Location(2716, 5241, 0) to l(2720, 5241), l(2719, 5241) to Location(2715, 5241, 0),
            l(2702, 5196) to Location(2703, 5194, 2), l(2703, 5196) to Location(2703, 5194, 2),
            Location(2702, 5195, 2) to l(2702, 5197), Location(2703, 5195, 2) to l(2703, 5197),
            l(2742, 5237) to Location(2742, 5239, 2), l(2743, 5237) to Location(2742, 5239, 2),
            Location(2742, 5238, 2) to l(2742, 5236), Location(2743, 5238, 2) to l(2743, 5236)
        )) SpecialLadders.add(from, to)

        on(intArrayOf(Scenery.CABLE_22569, Scenery.CABLE_22572, Scenery.LADDER_22564, Scenery.JUTTING_WALL_22552, Scenery.TUNNEL_22557), IntType.SCENERY,
            "walk-across", "swing", "swing-across", "squeeze-past", "squeeze-through") { player, node ->
            val o = obstacle(node.id, node.location) ?: return@on false
            if (!mayUse(player)) return@on true
            if (!hasLevelDyn(player, Skills.AGILITY, LEVEL)) {
                sendMessage(player, "You need an Agility level of at least $LEVEL to do this.")
                return@on true
            }
            val forward = player.location.getDistance(o.a) <= player.location.getDistance(o.b)
            cross(player, o, forward, o.kind != Kind.WALL && o.kind != Kind.TUNNEL && rollsFall(player))
            return@on true
        }

        on(Scenery.PYLON_22664, IntType.SCENERY, "grapple") { player, node ->
            val p = PYLONS.firstOrNull { it.at == node.location } ?: return@on false
            if (!mayUse(player)) return@on true
            if (!inEquipment(player, Items.MITH_GRAPPLE_9419) || !anyInEquipment(player, *CROSSBOWS)) {
                sendDialogue(player, "You need a Mithril crossbow and a Mithril grapple in order to do this.")
                return@on true
            }
            if (!hasLevelDyn(player, Skills.AGILITY, LEVEL) || !hasLevelDyn(player, Skills.RANGE, LEVEL) || !hasLevelDyn(player, Skills.STRENGTH, LEVEL)) {
                sendDialogueLines(player, "You need at least $LEVEL Agility, $LEVEL Ranged,", "and $LEVEL Strength to use this.")
                return@on true
            }
            val forward = player.location.getDistance(p.a) <= player.location.getDistance(p.b)
            grapple(player, p, forward, HEAVY.any { inInventory(player, it) } || rollsFall(player))
            return@on true
        }

        // the escape rocks on the grapple route's platforms: down to the floor, a delicate part broken on the way
        on(Scenery.ROCKS_22667, IntType.SCENERY, "climb-down") { player, node ->
            player.pulseManager.run(object : MovementPulse(player, node) {
                override fun pulse(): Boolean {
                    breakParts(player, DELICATE)
                    core.game.global.action.ClimbActionHandler.climb(player, core.game.global.action.ClimbActionHandler.CLIMB_DOWN, floorBelow(node.location))
                    return true
                }
            })
            return@on true
        }
    }

    /** Whether this attempt falls (no source for the chance: [failChance]). */
    private fun rollsFall(player: Player) = RandomFunction.randomDouble(1.0) < failChance(getDynLevel(player, Skills.AGILITY))

    /** Walks to the obstacle's near end, then crosses it ([forward]: towards the old power station), or falls. */
    fun cross(player: Player, o: Obstacle, forward: Boolean, fails: Boolean) {
        val from = if (forward) o.a else o.b
        val to = if (forward) o.b else o.a
        if (player.location != from) {
            player.pulseManager.run(object : MovementPulse(player, from) {
                override fun pulse(): Boolean { cross(player, o, forward, fails); return true }
            })
            return
        }
        if (fails) {
            fall(player, Location((from.x + to.x) / 2, (from.y + to.y) / 2, 3))
            return
        }
        if (o.kind == Kind.TUNNEL && breakParts(player, DELICATE)) sendMessage(player, "The part you are carrying breaks in the tunnel.")
        if (o === OBSTACLES.last() && forward) setAttribute(player, ATTR_ARRIVED, AGILITY)
        val tiles = from.getDistance(to).toInt()
        when (o.kind) {
            Kind.CABLE -> {
                AgilityHandler.walk(player, -1, from, to, Animation(155), o.xp, null)
                AgilitySounds.across(player, Sounds.TIGHTROPE_2495, tiles)
            }
            Kind.LADDER -> {
                AgilityHandler.walk(player, -1, from, to, Animation(662), o.xp, null)
                AgilitySounds.play(player, Sounds.MONKEYBARS_ON_2474)
                AgilitySounds.across(player, Sounds.MONKEYBARS_LOOP_2466, tiles - 1, 1)
                AgilitySounds.play(player, Sounds.MONKEYBARS_OFF_2473, tiles)
            }
            Kind.WALL -> {
                AgilityHandler.walk(player, -1, from, to, Animation(756), o.xp, null)
                AgilitySounds.across(player, Sounds.SIDESTEP_2485, tiles)
            }
            Kind.SWING -> {
                AgilityHandler.forceWalk(player, -1, from, to, Animation(751), 50, o.xp, null, 1)
                AgilitySounds.play(player, Sounds.SWING_ACROSS_2494, 1)
            }
            Kind.TUNNEL -> {
                AgilityHandler.forceWalk(player, -1, from, to, Animation(2590), 60, o.xp, null)
                AgilitySounds.play(player, Sounds.SQUEEZE_IN_2489)
                AgilitySounds.play(player, Sounds.SQUEEZE_OUT_2490, 2)
            }
        }
    }

    /** Grapples to the pylon's far side: 18 Agility and 18 Ranged; a heavy part, or a failed shot, falls. */
    fun grapple(player: Player, p: Pylon, forward: Boolean, fails: Boolean) {
        val from = if (forward) p.a else p.b
        val to = if (forward) p.b else p.a
        if (player.location != from) {
            player.pulseManager.run(object : MovementPulse(player, from) {
                override fun pulse(): Boolean { grapple(player, p, forward, fails); return true }
            })
            return
        }
        lock(player, 6)
        face(player, to)
        animate(player, 4230)
        AgilitySounds.play(player, Sounds.CROSSBOW_2695, 1)
        queueScript(player, 3, QueueStrength.SOFT) {
            if (fails) {
                fall(player, Location((from.x + to.x) / 2, (from.y + to.y) / 2, 3))
                return@queueScript stopExecuting(player)
            }
            teleport(player, to)
            rewardXP(player, Skills.AGILITY, 18.0)
            rewardXP(player, Skills.RANGE, 18.0)
            if (p === PYLONS.last() && forward) setAttribute(player, ATTR_ARRIVED, GRAPPLE)
            if (RandomFunction.random(25) == 0 && removeItem(player, Items.MITH_GRAPPLE_9419, Container.EQUIPMENT)) {
                sendMessage(player, "Your mithril grapple breaks.")
            }
            return@queueScript stopExecuting(player)
        }
    }

    /** The course is the Dorgeshuun's: Death to the Dorgeshuun first, as the 2009 page has it (the fairy ring AJQ reaches its floor). */
    fun mayUse(player: Player): Boolean {
        if (isQuestComplete(player, Quests.DEATH_TO_THE_DORGESHUUN)) return true
        sendMessage(player, "You need to complete Death to the Dorgeshuun to use this course.")
        return false
    }
}
