package content.skill

import core.api.ShutdownListener
import core.api.addItemOrDrop
import core.api.registerLogoutListener
import core.api.rewardXP
import core.api.sendGraphics
import core.api.sendMessage
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.tools.RandomFunction

/**
 * The Rich pickings unlock ([SkillingUnlock.RICH_PICKINGS]), the Skilling master's Bigger and badder: an on-task gather
 * may bring, 1 in [SPAWN_CHANCE] ([roll]), a bountiful version of what is being gathered, the player's alone for
 * [LIFE_TICKS], then gone. It yields [YIELD] gathers, each one a normal gather (its resources, XP and task count), and
 * when it is spent pays a task's base skilling points ([reward]), as a superior pays Slayer points, and may bring the
 * harvest gem ([SkillingRing.rollGem]).
 *  - Mining and Woodcutting: a glittering vein / ancient tree, a copy of the same rock or tree beside the player that
 *    doesn't deplete until its [YIELD] gathers are done, glinting ([GLOW]).
 *  - Fishing: a golden shoal, a copy of the fishing spot beside it and the player, which doesn't move.
 *  - Pickpocketing: a rich mark, a copy of the target beside the player, which doesn't wander, fight others or drop loot.
 *  - Farming, Hunter and stalls, which have no node to copy cleanly, and any node kind with no free tile for its copy:
 *    a bumper haul instead ([extra]), the next gather of that kind giving [BUMPER_EXTRA] more of what it yields (a
 *    Farming harvest [HARVEST_BONUS_PERCENT]% more, at least [HARVEST_BONUS_MIN]), with their XP.
 *
 * A node takes only a free tile ([free]), lasts while its owner stays within [LEASH] tiles, alive and logged in, and
 * one at a time per player. Nodes are world-only: never saved, and cleared on shutdown ([Cleanup]).
 */
object RichPickings {
    const val SPAWN_CHANCE = 200
    const val LIFE_TICKS = 200 // 2 minutes
    /** A bountiful node's gathers. */
    const val YIELD = 10
    /** A bumper catch, theft or node gather's extra: this many more of what it yields. */
    const val BUMPER_EXTRA = 3
    /** A bumper Farming harvest's extra: this share of the harvest, rounded down, and at least [HARVEST_BONUS_MIN]. */
    const val HARVEST_BONUS_PERCENT = 50
    const val HARVEST_BONUS_MIN = 1
    /** A node goes when its owner is further than this (a teleport, or walking off). */
    const val LEASH = 16
    /** High Alchemy's gold burst, every [GLOW_TICKS] on a bountiful rock, tree or shoal. */
    const val GLOW = 113
    const val GLOW_TICKS = 4

    const val NOT_YOURS = "This isn't yours to gather."
    private const val BUMPER = "academy:rich-pickings-bumper"
    internal const val LOGOUT = "academy:rich-pickings"

    class Bounty(val owner: Player, val kind: Kind, var left: Int, val until: Int)

    private val bounties = HashMap<Node, Bounty>()

    fun of(node: Node): Bounty? = bounties[node]

    /** [player]'s bountiful node, if one stands. */
    fun active(player: Player): Node? = bounties.entries.firstOrNull { it.value.owner == player }?.key

    /** Whether [player] may gather from [node]: anyone from a normal one, the owner alone from a bountiful one. */
    @JvmStatic fun mayUse(player: Player, node: Node): Boolean {
        val b = of(node) ?: return true
        if (b.owner == player) return true
        sendMessage(player, NOT_YOURS)
        return false
    }

    /** Whether [attacker] may fight [npc] (NPC.isAttackable): a rich mark's owner alone. */
    @JvmStatic fun canAttack(npc: NPC, attacker: Entity, message: Boolean): Boolean {
        val b = of(npc) ?: return true
        val player = (attacker as? content.skill.summoning.Familiar)?.owner ?: attacker as? Player
        if (player == b.owner) return true
        if (message && player != null) sendMessage(player, "That isn't yours to attack.")
        return false
    }

    /**
     * After an on-task gather (SkillingTasks.gathered): with the unlock, 1 in [oneIn] a bountiful [node] beside the
     * player, or a bumper haul for the kinds without one or with no free tile. Returns the node spawned, if one was.
     */
    @JvmStatic @JvmOverloads
    fun roll(player: Player, kind: Kind, node: Node?, oneIn: Int = SPAWN_CHANCE): Node? {
        if (kind == Kind.CRAFT || kind == Kind.GROW || kind in Kind.HORIZONS || !SkillingUnlock.RICH_PICKINGS.has(player)) return null
        if ((node != null && of(node) != null) || active(player) != null) return null
        if (!RandomFunction.roll(oneIn)) return null
        val spawned = when (kind) {
            Kind.MINE, Kind.CUT -> (node as? Scenery)?.let { spawnScenery(player, it, kind) }
            Kind.FISH, Kind.PICKPOCKET -> (node as? NPC)?.let { spawnNpc(player, it, kind) }
            else -> null
        }
        if (spawned == null) {
            player.setAttribute(BUMPER, kind.name)
            sendMessage(player, "<col=ffaa00>Rich pickings! Your next ${noun(kind)} will be a bumper one.</col>")
        }
        return spawned
    }

    private fun noun(kind: Kind) = when (kind) {
        Kind.HARVEST -> "harvest"
        Kind.HUNT, Kind.FISH -> "catch"
        Kind.STALL, Kind.PICKPOCKET -> "theft"
        else -> "haul"
    }

    /** The tiles around [centre], in order. */
    private fun around(centre: Location) = Direction.values().map { centre.transform(it) }

    /**
     * The ring of tiles around the [w] x [h] rectangle at [sw], clockwise from its south-west corner, so that
     * neighbours in the list are neighbours on the map.
     */
    private fun ring(sw: Location, w: Int, h: Int): List<Location> {
        val out = ArrayList<Location>()
        for (y in -1..h) out += sw.transform(-1, y, 0)
        for (x in 0..w) out += sw.transform(x, h, 0)
        for (y in h - 1 downTo -1) out += sw.transform(w, y, 0)
        for (x in w - 1 downTo 0) out += sw.transform(x, -1, 0)
        return out
    }

    /** Whether any object at [loc] opens or closes. */
    private fun door(loc: Location): Boolean {
        Region.load(RegionManager.forId(loc.regionId))
        return RegionManager.getRegionChunk(loc).getObjects(loc.chunkOffsetX, loc.chunkOffsetY)
            .any { it != null && it.isRenderable && (it.definition.hasAction("open") || it.definition.hasAction("close")) }
    }

    private fun walkable(loc: Location) = !RegionManager.isClipped(loc) && bounties.keys.none { it.location == loc }

    /** No player, NPC, object or bountiful node on [loc], nor a door on or beside it. */
    private fun empty(loc: Location) = RegionManager.getLocalPlayers(loc, 0).isEmpty() && RegionManager.getLocalNPCs(loc, 0).isEmpty() &&
        RegionManager.getObject(loc) == null && bounties.keys.none { it.location == loc } && (around(loc) + loc).none { door(it) }

    /**
     * Whether a [w] x [h] node may stand at [sw]: every tile walkable and [empty], and blocking them cuts no path
     * around it (the walkable tiles of its ring form one unbroken run), so it can't wall anyone in.
     */
    fun free(sw: Location, w: Int = 1, h: Int = 1): Boolean {
        for (x in 0 until w) for (y in 0 until h) {
            val t = sw.transform(x, y, 0)
            if (!walkable(t) || !empty(t)) return false
        }
        val open = ring(sw, w, h).map { walkable(it) }
        if (open.none { it }) return false
        val runs = open.indices.count { open[it] && !open[(it + open.size - 1) % open.size] }
        return runs <= 1
    }

    private fun spawnScenery(player: Player, node: Scenery, kind: Kind): Node? {
        val w = node.sizeX
        val h = node.sizeY
        val tile = around(player.location).firstOrNull { free(it, w, h) } ?: return null
        val copy = SceneryBuilder.add(Scenery(node.id, tile, node.type, node.rotation))
        track(player, copy, kind, if (kind == Kind.MINE) "A glittering vein" else "An ancient tree")
        return copy
    }

    private fun spawnNpc(player: Player, node: NPC, kind: Kind): Node? {
        val tile = if (kind == Kind.FISH) {
            // a water tile beside both the spot and the player, so they fish it where they stand
            around(node.location).firstOrNull { it.withinMaxnormDistance(player.location, 1) && it != player.location && RegionManager.isClipped(it) && empty(it) }
        } else {
            around(player.location).firstOrNull { free(it) }
        } ?: return null
        val copy = NPC(node.id, tile)
        copy.isRespawn = false
        copy.isWalks = false
        copy.isNeverWalks = true
        copy.isAggressive = false
        copy.init()
        copy.removeAttribute("fishing:spot") // a golden shoal stays put (FishingNPC moves only a known spot)
        copy.setAttribute("disable:drop", true)
        track(player, copy, kind, if (kind == Kind.FISH) "A golden shoal" else "A rich mark")
        return copy
    }

    /** Whether [b]'s node must go: its time is up, it's gone, or its owner logged out, died or went off. */
    private fun expired(node: Node, b: Bounty): Boolean {
        val o = b.owner
        return GameWorld.ticks >= b.until || !node.isActive || !o.isActive || DeathTask.isDead(o) ||
            o.location.z != node.location.z || !o.location.withinDistance(node.location, LEASH)
    }

    /** Registers a bountiful node, glinting until it is spent or [expired]. */
    private fun track(player: Player, node: Node, kind: Kind, name: String) {
        bounties[node] = Bounty(player, kind, YIELD, GameWorld.ticks + LIFE_TICKS)
        registerLogoutListener(player, LOGOUT) { release(it) } // left in place: logout iterates the listeners
        sendMessage(player, "<col=ffaa00>Rich pickings! $name appears beside you. It's yours for 2 minutes.</col>")
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                val b = bounties[node] ?: return true
                if (expired(node, b)) {
                    remove(node)
                    return true
                }
                if (node is Scenery && GameWorld.ticks % GLOW_TICKS == 0) sendGraphics(GLOW, node.location)
                return false
            }
        })
    }

    /** [player]'s node goes: at logout. */
    fun release(player: Player) {
        active(player)?.let { remove(it) }
    }

    private fun remove(node: Node) {
        bounties.remove(node) ?: return
        when (node) {
            is Scenery -> if (node.isActive) SceneryBuilder.remove(node)
            is NPC -> if (node.isActive) node.clear()
        }
    }

    /**
     * A successful gather from [node] (SkillingTasks.gathered): a bountiful one counts down, and at zero is gone and
     * pays [reward]. True if [node] is (or was, just now) bountiful, so the skill doesn't deplete it its own way.
     */
    @JvmStatic fun gathered(player: Player, node: Node): Boolean {
        val b = of(node) ?: return false
        if (--b.left > 0) return true
        remove(node)
        reward(player, b.kind)
        return true
    }

    /** Whether [node] is bountiful: its skill leaves it standing. */
    @JvmStatic fun holds(node: Node): Boolean = of(node) != null

    /**
     * The next gather of [kind] after a bumper roll: its extra, paying [reward] once; else 0. A harvest of [yielded]
     * gets [HARVEST_BONUS_PERCENT]% more (at least [HARVEST_BONUS_MIN]); anything else [BUMPER_EXTRA] more of what one
     * gather yields.
     */
    @JvmStatic @JvmOverloads fun extra(player: Player, kind: Kind, yielded: Int = 1): Int {
        if (player.getAttribute(BUMPER, "") != kind.name) return 0
        player.removeAttribute(BUMPER)
        sendMessage(player, "<col=ffaa00>A bumper haul!</col>")
        reward(player, kind)
        return if (kind == Kind.HARVEST) maxOf(HARVEST_BONUS_MIN, yielded * HARVEST_BONUS_PERCENT / 100) else BUMPER_EXTRA
    }

    /**
     * A node gather's bumper (mining, woodcutting, fishing, pickpocketing, when the node had no free tile): with one
     * pending, [BUMPER_EXTRA] more of each of [items] and [xp] (one gather's) for each.
     */
    @JvmStatic fun haul(player: Player, kind: Kind, xp: Double, vararg items: Item) {
        val extra = extra(player, kind)
        if (extra == 0) return
        for (item in items) addItemOrDrop(player, item.id, item.amount * extra)
        rewardXP(player, kind.skill, xp * extra)
    }

    /** The points a spent bountiful node or used bumper pays: a task's base points in [kind]'s skill, scaled by the preset as a task's are (SkillingTasks.complete). */
    fun points(player: Player, kind: Kind): Int {
        val scale = platform.scaling.Scaling.slayerPoints
        val base = SkillingTasks.base(player.skills.getStaticLevel(kind.skill))
        return if (scale > 1) (base * scale).toInt() else base
    }

    fun reward(player: Player, kind: Kind) {
        val s = SkillingTasks.of(player)
        val points = points(player, kind)
        s.points = minOf(SkillingTasks.MAX_POINTS, s.points + points)
        SkillingTaskVarps.send(player)
        sendMessage(player, "You receive $points skilling ${if (points == 1) "point" else "points"} for your rich pickings; you have ${s.points}.")
        SkillingRing.rollGem(player)
    }

    /** Every bountiful node goes with the server. */
    class Cleanup : ShutdownListener {
        override fun shutdown() {
            bounties.keys.toList().forEach { remove(it) }
        }
    }
}
