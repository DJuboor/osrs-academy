package content.quest.backtomyroots

import content.skill.agility.AgilityHandler
import content.quest.backtomyroots.BackToMyRoots.Companion as Q
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import kotlin.math.abs
import kotlin.math.sign

/**
 * The jade vine maze east of Shilo Village: vines climbed between the ground (0) and three levels of branches (1-3),
 * vines cut with a machete and crawled or squeezed through, a vine to swing on, two vines across the river, holes and
 * hollow vines that drop the player somewhere else in the maze, snakes in the trees, and the five roots by the trunk.
 * Every climb keeps x and y and changes the level (the cache places each climb-up and its climb-down on one tile).
 *
 * Agility: the chances are today's wiki's chart (climb down 65.9% at level 1 to sure at 58, climb up 60.8% to 66, swing
 * 58.8% to 66, the river vines 39.2% to 86% at 99, walking the branches 39.2% to 74, a snake 39.2% to 78), the damage
 * its life points over ten. A failure gives 1 Agility XP. No source gives XP for a success, so there is none.
 */
object JadeVineMaze {
    val BORDERS = ZoneBorders(2879, 2958, 2929, 3006)
    val ENTRANCE: Location = Location.create(2888, 3006, 0)
    val SNAKE_TREES = arrayOf(Location.create(2888, 2987, 0), Location.create(2888, 2998, 0), Location.create(2920, 2975, 0), Location.create(2923, 2980, 0))
    /** Holes (27186) and hollow vines (27181, 27182): each drops the player at a random other one. */
    val DROPS = arrayOf(
        Location.create(2883, 2995, 0), Location.create(2896, 2982, 0), Location.create(2897, 2994, 0), Location.create(2905, 2983, 0),
        Location.create(2908, 2960, 0), Location.create(2909, 2986, 0), Location.create(2882, 2986, 0), Location.create(2884, 2999, 0),
        Location.create(2886, 2982, 0), Location.create(2888, 2979, 0), Location.create(2905, 2991, 0), Location.create(2926, 2978, 0),
        Location.create(2907, 2964, 0),
    )
    /** The five roots' tiles, in the order of their wrappers 27191-27195 (varbits 4058-4062, cuttings 11770-11774). */
    val ROOT_TILES = arrayOf(Location.create(2904, 2973, 0), Location.create(2905, 2975, 0), Location.create(2908, 2975, 0), Location.create(2903, 2971, 0), Location.create(2907, 2976, 0))
    /** The swinging vine (27180) on level 2 and the platforms either side of it. */
    private val SWING_WEST = Location.create(2894, 2985, 2)
    private val SWING_EAST = Location.create(2901, 2985, 2)
    /** The two vines across the river (27185, both ends at x 2911 and 2915): the platforms at x 2910 and 2916. */
    private const val RIVER_WEST_X = 2910
    private const val RIVER_EAST_X = 2916

    private val CLIMB_UP_ANIM = Animation(828)
    private val CLIMB_DOWN_ANIM = Animation(827)
    private const val CRAWL_ANIM = 2589
    private const val MACHETE_ANIM = 2382
    private const val SWING_ANIM = 751
    private const val BALANCE_ANIM = 762
    private const val FALL_ANIM = 770
    private const val CUT_VINES = 27174

    private const val ATTR_STEPS = "backtomyroots:vine-steps"
    private const val ATTR_SNAKE = "backtomyroots:snake-tick"
    private const val ATTR_POTTED = "/save:backtomyroots:potted"

    fun walkable(l: Location) = RegionManager.isTeleportPermitted(l)

    /** The tile itself when it can be stood on and walked away from, else the first such tile beside it (by the trunk,
     *  a tile hemmed in by the vine's own stem and the roots would leave the player stuck in a pocket). */
    fun landing(l: Location): Location {
        val around = listOf(0 to 0, 0 to 1, 0 to -1, 1 to 0, -1 to 0, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        val tiles = around.map { l.transform(it.first, it.second, 0) }
        return tiles.firstOrNull { walkable(it) && roomy(it) } ?: tiles.firstOrNull { walkable(it) } ?: nearest(l)
    }

    /** At least [ROOM] tiles can be walked to from [l] without going more than 5 tiles from it. */
    private fun roomy(l: Location): Boolean {
        val seen = hashSetOf(l); val queue = ArrayDeque(listOf(l))
        while (queue.isNotEmpty() && seen.size < ROOM) {
            val at = queue.removeFirst()
            for ((dx, dy) in listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)) {
                val n = at.transform(dx, dy, 0)
                if (n in seen || maxOf(abs(n.x - l.x), abs(n.y - l.y)) > 5 || !walkable(n)) continue
                if (!core.game.world.map.path.Pathfinder.SMART.find(at, 1, n, 1, 1, 0, 0, 0, false, RegionManager::getClippingFlag).let { it.isSuccessful && !it.isMoveNear && it.points.size <= 2 }) continue
                seen.add(n); queue.add(n)
            }
        }
        return seen.size >= ROOM
    }
    private const val ROOM = 12

    fun nearest(l: Location, radius: Int = 6): Location {
        for (r in 1..radius) for (dx in -r..r) for (dy in -r..r) {
            if (maxOf(abs(dx), abs(dy)) != r) continue
            val t = l.transform(dx, dy, 0)
            if (walkable(t)) return t
        }
        return l
    }

    /** A success roll, linear from [atOne] at level 1 to [atTop] at level [top] (99 when the chart never reaches 100%). */
    fun passes(p: Player, atOne: Double, top: Int, atTop: Double = 1.0): Boolean {
        val lvl = getDynLevel(p, Skills.AGILITY).coerceIn(1, 99)
        val chance = if (lvl >= top) atTop else atOne + (atTop - atOne) * (lvl - 1) / (top - 1).toDouble()
        return Math.random() < chance
    }

    private fun failXp(p: Player) = rewardXP(p, Skills.AGILITY, 1.0)

    fun climbUp(p: Player, obj: Scenery): Boolean {
        if (obj.id == 27127 || obj.location == ENTRANCE) {
            if (Q.stage(p) < Q.GARTH_SPOKEN) return true
            if (p.familiarManager.hasFamiliar()) {
                sendDialogue(p, "You don't think your follower will be able to navigate the maze.")
                return true
            }
        }
        val dest = landing(obj.location.transform(0, 0, 1))
        lock(p, 3)
        animate(p, CLIMB_UP_ANIM)
        if (!passes(p, 0.608, 66)) {
            runTask(p, 2) {
                impact(p, 4)
                failXp(p)
                sendMessage(p, "You lose your grip on the vine and slide back down.")
            }
            return true
        }
        runTask(p, 2) { teleport(p, dest) }
        return true
    }

    fun climbDown(p: Player, obj: Scenery): Boolean {
        val dest = landing(obj.location.transform(0, 0, -1))
        lock(p, 3)
        animate(p, CLIMB_DOWN_ANIM)
        val ok = passes(p, 0.659, 58)
        runTask(p, 2) {
            teleport(p, dest)
            if (!ok) {
                impact(p, 2)
                failXp(p)
                sendMessage(p, "You slip and fall the last part of the way down the vine.")
            }
        }
        return true
    }

    /** Through hanging vines to the far side: the tile past the vine, away from the player. */
    fun through(p: Player, obj: Scenery, squeeze: Boolean): Boolean {
        val v = obj.location
        var dx = sign((v.x - p.location.x).toDouble()).toInt()
        var dy = sign((v.y - p.location.y).toDouble()).toInt()
        if (dx != 0 && dy != 0) { if (walkable(v.transform(dx, 0, 0))) dy = 0 else dx = 0 }
        if (dx == 0 && dy == 0) dy = 1
        val dest = listOf(v.transform(dx, dy, 0), v.transform(dx * 2, dy * 2, 0)).firstOrNull { walkable(it) } ?: return true
        AgilityHandler.forceWalk(p, -1, p.location, dest, Animation(CRAWL_ANIM), 8, 0.0,
            if (squeeze) "You squeeze through the vines." else "You crawl through the vines.")
        return true
    }

    fun cut(p: Player, obj: Scenery): Boolean {
        if (!Q.hasMachete(p)) {
            sendMessage(p, "You need a machete to cut through these vines.")
            return true
        }
        lock(p, 3)
        animate(p, MACHETE_ANIM)
        runTask(p, 2) {
            replaceScenery(obj, CUT_VINES, 50)
            sendMessage(p, "You hack away at the vines.")
        }
        return true
    }

    fun swing(p: Player, obj: Scenery): Boolean {
        val east = p.location.x <= obj.location.x
        val dest = if (east) SWING_EAST else SWING_WEST
        lock(p, 4)
        if (!passes(p, 0.588, 66)) {
            animate(p, SWING_ANIM)
            runTask(p, 2) {
                animate(p, FALL_ANIM)
                val below = nearest(Location.create((obj.location.x + dest.x) / 2, obj.location.y, 0))
                teleport(p, below)
                impact(p, maxOf(1, p.skills.lifepoints / 20))
                failXp(p)
                sendMessage(p, "You lose your grip on the vine and fall to the ground below.")
            }
            return true
        }
        AgilityHandler.forceWalk(p, -1, p.location, dest, Animation(SWING_ANIM), 15, 0.0, "You swing across on the vine.")
        return true
    }

    fun cross(p: Player, obj: Scenery): Boolean {
        val y = obj.location.y
        val dest = Location.create(if (p.location.x <= obj.location.x) RIVER_EAST_X else RIVER_WEST_X, y, 2)
        lock(p, 8)
        if (!passes(p, 0.392, 99, 0.86)) {
            animate(p, BALANCE_ANIM)
            runTask(p, 3) {
                animate(p, FALL_ANIM)
                teleport(p, nearest(Location.create(2913, y, 0)))
                impact(p, 2)
                failXp(p)
                sendMessage(p, "You lose your balance and fall into the river. You swim to the shore.")
            }
            return true
        }
        AgilityHandler.forceWalk(p, -1, p.location, dest, Animation(BALANCE_ANIM), 8, 0.0, "You make your way across the vine.")
        return true
    }

    fun drop(p: Player, obj: Scenery): Boolean {
        val here = obj.location
        val dest = DROPS.filter { it.getDistance(here) > 2 }.random()
        lock(p, 3)
        animate(p, CRAWL_ANIM)
        runTask(p, 2) {
            teleport(p, landing(dest))
            sendMessage(p, "You squeeze inside and find yourself somewhere else in the maze.")
        }
        return true
    }

    /** One of the five roots: loose soil to dig (spade), a root to cut (secateurs), a cut root. */
    fun root(p: Player, obj: Scenery, option: String): Boolean {
        val i = ROOT_TILES.indexOf(obj.location).takeIf { it >= 0 } ?: Q.ROOT_WRAPPERS.indexOf(obj.id).takeIf { it >= 0 } ?: return false
        val vb = Q.ROOT_VARBITS[i]
        if (Q.stage(p) != Q.GARTH_SPOKEN) {
            sendMessage(p, "You have no reason to disturb the vine's roots.")
            return true
        }
        when (option) {
            "dig" -> {
                if (getVarbit(p, vb) != 0) return true
                if (!inInventory(p, Q.SPADE)) { sendMessage(p, "You need a spade to dig here."); return true }
                if (hasAnItem(p, Q.SEALED_POT_ITEM, true).container != null) {
                    animate(p, 830)
                    sendMessage(p, "You dig frantically to no effect.")
                    return true
                }
                lock(p, 3)
                animate(p, 830)
                runTask(p, 2) {
                    setVarbit(p, vb, 1)
                    sendDialogue(p, "You dig at the soil and expose the Vine's root.")
                }
            }
            "cut" -> {
                if (getVarbit(p, vb) != 1) return true
                if (!Q.hasSecateurs(p)) { sendMessage(p, "You need a pair of secateurs to take a cutting."); return true }
                if (freeSlots(p) < 1) { sendDialogue(p, "You will need a free space in your pack to take the cutting."); return true }
                lock(p, 3)
                animate(p, 2279)
                runTask(p, 2) {
                    setVarbit(p, vb, 2)
                    addItem(p, Q.ROOT_CUTTINGS[i])
                    sendDialogue(p, "You carefully take a root cutting.")
                }
            }
        }
        return true
    }

    /** A root cutting into a plant pot of soil: it takes only if it came from the one good root. */
    fun pot(p: Player, cutting: Int): Boolean {
        val i = Q.ROOT_CUTTINGS.indexOf(cutting)
        if (i < 0 || !removeItem(p, cutting)) return true
        if (!removeItem(p, Q.FILLED_PLANT_POT)) { addItem(p, cutting); return true }
        addItem(p, Q.POTTED_ROOT)
        setAttribute(p, ATTR_POTTED, i)
        removeAttribute(p, Q.ATTR_TAKEN)
        sendItemDialogue(p, Q.POTTED_ROOT, "You carefully plant the cutting in the pot. Now to wait and see if it grows!")
        runTask(p, 5) {
            if (!inInventory(p, Q.POTTED_ROOT)) return@runTask
            if (i == Q.goodRoot(p)) {
                setAttribute(p, Q.ATTR_TAKEN, true)
                sendMessage(p, "Your cutting seems to have taken successfully.")
                sendDialogue(p, "Your cutting seems to have taken successfully.")
            } else {
                wilt(p, "The cutting wilts in the pot: it hasn't taken. Perhaps a cutting from another root will.")
            }
        }
        return true
    }

    private fun wilt(p: Player, message: String) {
        if (removeItem(p, Q.POTTED_ROOT)) {
            addItemOrDrop(p, Q.FILLED_PLANT_POT)
            addItemOrDrop(p, Q.WILTED_CUTTING)
            removeAttribute(p, Q.ATTR_TAKEN)
            sendMessage(p, message)
        }
    }

    /** The potted root sealed with Cromperty's lid. */
    fun seal(p: Player): Boolean {
        if (!getAttribute(p, Q.ATTR_TAKEN, false)) { sendMessage(p, "You should wait and see whether the cutting takes first."); return true }
        if (!inInventory(p, Q.POT_LID)) { sendMessage(p, "You need the pot lid you made for Wizard Cromperty to seal the pot."); return true }
        if (!getAttribute(p, Q.ATTR_NEW_LID, false)) { sendMessage(p, "This pot lid won't do: it has to be the one you made for Wizard Cromperty."); return true }
        if (!removeItemsIfPlayerHasEnough(p, core.game.node.item.Item(Q.POTTED_ROOT), core.game.node.item.Item(Q.EMPTY_POT), core.game.node.item.Item(Q.POT_LID))) return true
        addItem(p, Q.SEALED_POT_ITEM)
        removeAttribute(p, Q.ATTR_TAKEN)
        removeAttribute(p, Q.ATTR_NEW_LID)
        Q.setStage(p, Q.SEALED_POT)
        sendItemDialogue(p, Q.SEALED_POT_ITEM, "You put the potted cutting in the empty pot and press the lid on tight.")
        return true
    }

    /** The maze: snakes strike from the trees, the branches are slippery, and an unsealed cutting dies outside. */
    object MazeZone : MapZone("Jade vine maze", true) {
        override fun configure() { register(BORDERS) }

        override fun locationUpdate(e: Entity, last: Location?) {
            if (e !is Player) return
            val l = e.location
            if (l.z == 0) {
                if (SNAKE_TREES.any { abs(it.x - l.x) <= 1 && abs(it.y - l.y) <= 1 }) {
                    val now = core.game.world.GameWorld.ticks
                    if (now - getAttribute(e, ATTR_SNAKE, 0) >= 8) {
                        setAttribute(e, ATTR_SNAKE, now)
                        if (!passes(e, 0.392, 78)) {
                            impact(e, maxOf(1, e.skills.lifepoints / 20))
                            e.settings.updateRunEnergy(10.0)
                            applyPoison(e, e, 28)
                            sendMessage(e, "A snake strikes at you from the tree!")
                        }
                    }
                }
                return
            }
            val steps = getAttribute(e, ATTR_STEPS, 0) + 1
            setAttribute(e, ATTR_STEPS, steps)
            if (steps % 12 == 0 && !passes(e, 0.392, 74) && Math.random() < 0.34) {
                val below = nearest(Location.create(l.x, l.y, 0))
                lock(e, 2)
                animate(e, FALL_ANIM)
                runTask(e, 1) {
                    teleport(e, below)
                    impact(e, 2)
                    failXp(e)
                    sendMessage(e, "You slip and fall from the vine.")
                }
            }
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player && !logout) {
                if (inInventory(e, Q.POTTED_ROOT)) wilt(e, "Away from the vine, the unsealed cutting withers in its pot.")
                for (vb in Q.ROOT_VARBITS) setVarbit(e, vb, 0)
            }
            return super.leave(e, logout)
        }
    }
}
