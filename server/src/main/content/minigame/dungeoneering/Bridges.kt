package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * The bridge rooms: a gap between the way in and the doors on, crossed once the room's bridge is made. Each solves when
 * its bridge is made; until then its doors stay shut whoever jumps or walks a rope over.
 */
object Crossing {
    /** The tile past the end of [s]'s long side farther from one who may stand beside or on its near end. */
    fun across(p: Player, s: Scenery): Location = across(p.location, s)

    fun across(from: Location, s: Scenery): Location {
        val l = s.location
        return if (s.sizeX >= s.sizeY) {
            val y = from.y.coerceIn(l.y, l.y + s.sizeY - 1)
            Location.create(if (2 * from.x < 2 * l.x + s.sizeX - 1) l.x + s.sizeX else l.x - 1, y, l.z)
        } else {
            val x = from.x.coerceIn(l.x, l.x + s.sizeX - 1)
            Location.create(x, if (2 * from.y < 2 * l.y + s.sizeY - 1) l.y + s.sizeY else l.y - 1, l.z)
        }
    }

    /** [p] goes over [s] to its other side, playing [anim]; a slower walk for a longer way. */
    fun cross(p: Player, s: Scenery, anim: Int, ticks: Int = 2) {
        val to = across(p, s)
        forceMove(p, p.location, to, 0, ticks * 30, null, anim)
    }
}

/**
 * The climbing hook, the grapple and winch rooms' way over (wiki, Dungeoneering/puzzles: grapple tightrope, winch
 * bridge): a broken climbing hook head from the room's heads (or crate), smithed whole at the anvil (a hammer and
 * Smithing), meatcorn from the stash spun into rope at the spinning wheel (Crafting), the head on the rope; the hook is
 * fired across with Ranged. Which loc gives which in the winch room is ours (its crate and stash only say "Take-from").
 */
abstract class HookRoom(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            HEADS, CRATE, CRATE2 -> take(p, BROKEN_HEAD, "You take a broken climbing hook head.")
            STASH, STASH_WINCH -> take(p, MEATCORN, "You take some meatcorn.")
            ANVIL -> smith(p)
            else -> work(p, s)
        }
    }

    /** One of the room's own locs (the gap's). */
    abstract fun work(p: Player, s: Scenery)

    private fun take(p: Player, obj: Int, msg: String) {
        if (inInventory(p, Dg.obj634(obj))) { sendMessage(p, "You already have one."); return }
        if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
        animate(p, TAKE)
        addItem(p, Dg.obj634(obj))
        sendMessage(p, msg)
    }

    fun smith(p: Player) {
        if (!inInventory(p, Dg.obj634(BROKEN_HEAD))) { sendMessage(p, "You need a broken climbing hook head to work on the anvil."); return }
        if (!has(p, "Hammer", "mend the hook head") || !can(p, Skills.SMITHING, "mend the hook head")) return
        animate(p, SMITH)
        removeItem(p, Dg.obj634(BROKEN_HEAD))
        addItem(p, Dg.obj634(HEAD))
        xp(p, Skills.SMITHING)
        sendMessage(p, "You hammer the hook head back into shape.")
    }

    fun spin(p: Player) {
        if (!can(p, Skills.CRAFTING, "spin meatcorn") || !removeItem(p, Dg.obj634(MEATCORN))) return
        animate(p, SPIN)
        addItem(p, Dg.obj634(ROPE))
        xp(p, Skills.CRAFTING)
        sendMessage(p, "You spin the meatcorn into a rope.")
    }

    /** [p] fires the hook at [s]: true if it caught (a hook used, the room's Ranged level). */
    fun grapple(p: Player, s: Scenery): Boolean {
        if (!inInventory(p, Dg.obj634(HOOK))) { sendMessage(p, "You need a climbing hook to grapple across."); return false }
        if (!can(p, Skills.RANGE, "grapple across")) return false
        face(p, s)
        animate(p, THROW)
        removeItem(p, Dg.obj634(HOOK))
        xp(p, Skills.RANGE)
        return true
    }

    companion object {
        /** 634's locs: the hook heads and meatcorn stash (grapple room), the crate (two, by door set) and stash (winch room), the anvil. */
        const val HEADS = 54249; const val STASH = 54253; const val CRATE = 54645; const val CRATE2 = 54567; const val STASH_WINCH = 54568; const val ANVIL = 54257
        val LOCS = listOf(HEADS, STASH, CRATE, CRATE2, STASH_WINCH, ANVIL)
        /** 601's spinning wheel (Crafts' too: it hands meatcorn to the room). */
        const val WHEEL = 49934
        /** 634's objs. */
        const val BROKEN_HEAD = 19663; const val HEAD = 19664; const val MEATCORN = 19665; const val ROPE = 19667; const val HOOK = 19668
        const val TAKE = 832
        const val SMITH = 898
        const val SPIN = 894
        val THROW get() = Dg.seq(FishingFerret.THROW)
    }
}

/**
 * Grapple tightrope: a chasm between the way in and the doors on; make a climbing hook, grapple it across (Ranged), and
 * walk the tightrope over (Agility: a slip drops you back, hurt).
 */
class GrappleTightrope(dungeon: Dungeon, room: Int) : HookRoom(dungeon, room) {
    override val solvedMessage = "The hook catches, and you hear a click. All the doors in the room are now unlocked."

    override fun start() {}

    override fun work(p: Player, s: Scenery) {
        when (Dg.loc601(s.id)) {
            CHASM -> if (grapple(p, s)) {
                SceneryBuilder.replace(s, s.transform(loc(ROPE_LOC)))
                sendMessage(p, "You throw the hook across the chasm, and it catches on the other side.")
                solve()
            }
            ROPE_LOC -> {
                if (!can(p, Skills.AGILITY, "walk the tightrope")) return
                if (!succeeds(p, Skills.AGILITY)) {
                    sendMessage(p, "You lose your balance and fall off the tightrope.")
                    impact(p, p.skills.maximumLifepoints / 10)
                    return
                }
                xp(p, Skills.AGILITY)
                Crossing.cross(p, s, WALK, 4)
            }
        }
    }

    companion object {
        const val CHASM = 54237
        const val ROPE_LOC = 54241
        const val WALK = 155
    }
}

/**
 * Winch bridge: a drawn-up bridge across the gap; make a climbing hook, grapple the bridge (Ranged), and wind it down at
 * the winch (Strength).
 */
class WinchBridge(dungeon: Dungeon, room: Int) : HookRoom(dungeon, room) {
    override val solvedMessage = "The bridge lowers into place, and you hear a click. All the doors in the room are now unlocked."
    var hooked = false; private set

    override fun start() {}

    override fun work(p: Player, s: Scenery) {
        when (Dg.loc601(s.id)) {
            BRIDGE -> if (grapple(p, s)) {
                hooked = true
                SceneryBuilder.replace(s, s.transform(loc(HOOKED)))
                sendMessage(p, "You throw the hook, and it catches on the bridge. Now to wind it down.")
            }
            WINCH -> {
                if (!hooked) { sendMessage(p, "There is nothing attached to the winch."); return }
                if (solved || !can(p, Skills.STRENGTH, "turn the winch")) return
                animate(p, TURN)
                xp(p, Skills.STRENGTH)
                locs(HOOKED).forEach { SceneryBuilder.replace(it, it.transform(loc(LOWERED))) }
                solve()
            }
        }
    }

    companion object {
        /** 634's: the bridge drawn up, hooked and lowered, the winch. */
        const val BRIDGE = 39912; const val HOOKED = 39914; const val LOWERED = 39915; const val WINCH = 39917
        const val TURN = 832
    }
}

/**
 * Broken plank bridge: a bridge missing its planks across the gap; jump it (Agility: a fall hurts), take planks from
 * the crate beyond, and lay them (Construction and a hammer). Ours: [PLANKS] planks.
 */
class PlankBridge(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You finish the bridge, and you hear a click. All the doors in the room are now unlocked."

    override fun start() {}

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            CRATE -> {
                val n = minOf(PLANKS - amountInInventory(p, Dg.obj634(PLANK)), freeSlots(p))
                if (n <= 0) { sendMessage(p, "You have all the planks you can carry."); return }
                animate(p, HookRoom.TAKE)
                addItem(p, Dg.obj634(PLANK), n)
                sendMessage(p, "You take some planks from the crate.")
            }
            BRIDGE -> if (option == "jump") jump(p, s) else repair(p, s)
        }
    }

    private fun jump(p: Player, s: Scenery) {
        if (!can(p, Skills.AGILITY, "jump the gap")) return
        if (!succeeds(p, Skills.AGILITY)) {
            sendMessage(p, "You misjudge the jump, and stumble back.")
            impact(p, p.skills.maximumLifepoints / 10)
            return
        }
        xp(p, Skills.AGILITY)
        Crossing.cross(p, s, JUMP)
    }

    private fun repair(p: Player, s: Scenery) {
        if (amountInInventory(p, Dg.obj634(PLANK)) < PLANKS) { sendMessage(p, "You need $PLANKS planks to repair the bridge."); return }
        if (!has(p, "Hammer", "repair the bridge") || !can(p, Skills.CONSTRUCTION, "repair the bridge")) return
        animate(p, HookRoom.SMITH)
        removeItem(p, core.game.node.item.Item(Dg.obj634(PLANK), PLANKS))
        xp(p, Skills.CONSTRUCTION)
        SceneryBuilder.replace(s, s.transform(loc(REPAIRED)))
        solve()
    }

    companion object {
        /** 634's: the unfinished bridge, the bridge laid, the crate of planks; the plank. */
        const val BRIDGE = 54009; const val REPAIRED = 54013; const val CRATE = 54021
        const val PLANK = 19651
        const val PLANKS = 5
        const val JUMP = 839
    }
}

/**
 * Damaged bridge (keystone): islands at the doors and in the middle over a pit, the bridge to the doors on missing its
 * keystone; mine a rock from the mining rock (Mining and a pickaxe), carve it into a keystone (Crafting; a fail hurts),
 * and set it in the bridge (Construction), which mends it (wiki). Ours: the carving takes a hammer, as the floor's kit
 * has one, and the mended bridge's tiles are walkable.
 */
class KeystoneBridge(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The keystone settles into place, and you hear a click. All the doors in the room are now unlocked."

    override fun start() {}

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            ROCK -> {
                if (!can(p, Skills.MINING, "mine this rock") || !pickaxe(p)) return
                if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
                lock(p, 3)
                if (!succeeds(p, Skills.MINING)) {
                    sendMessage(p, "You fail to mine the rock, and some rocks fall on you.")
                    impact(p, p.skills.maximumLifepoints / 10)
                    return
                }
                addItem(p, Dg.obj634(ROCK_OBJ))
                xp(p, Skills.MINING)
                sendMessage(p, "You mine a rock.")
            }
            BRIDGE -> {
                if (!inInventory(p, Dg.obj634(KEYSTONE))) { sendMessage(p, "The bridge is missing its keystone."); return }
                if (!can(p, Skills.CONSTRUCTION, "repair the bridge")) return
                animate(p, HookRoom.SMITH)
                removeItem(p, Dg.obj634(KEYSTONE))
                xp(p, Skills.CONSTRUCTION)
                val mended = s.transform(loc(REPAIRED))
                SceneryBuilder.replace(s, mended)
                for (x in 0 until s.sizeX) for (y in 0 until s.sizeY) RegionManager.removeClippingFlag(s.location.transform(x, y, 0), false, BLOCKED)
                solve()
            }
        }
    }

    /** [p] carves a rock into a keystone. */
    fun carve(p: Player) {
        if (!inInventory(p, Dg.obj634(ROCK_OBJ))) return
        if (!has(p, "Hammer", "carve the rock") || !can(p, Skills.CRAFTING, "carve the rock")) return
        animate(p, StoneWeapons.CARVE)
        lock(p, 3)
        removeItem(p, Dg.obj634(ROCK_OBJ))
        if (!succeeds(p, Skills.CRAFTING)) {
            sendMessage(p, "The rock splits as you carve it, and a shard catches you.")
            impact(p, p.skills.maximumLifepoints / 10)
            return
        }
        addItem(p, Dg.obj634(KEYSTONE))
        xp(p, Skills.CRAFTING)
        sendMessage(p, "You carve the rock into a keystone.")
    }

    companion object {
        /** 634's: the mining rock, the damaged bridge and the bridge mended; the rock and the carved keystone. */
        const val ROCK = 54182; const val BRIDGE = 54186; const val REPAIRED = 54190
        const val ROCK_OBJ = 19660; const val KEYSTONE = 19661
        private const val BLOCKED = 0x200100
    }
}

/**
 * Statue bridge: a broken statue and a pressure plate beside it; mine a lump of stone from the rock, mend the statue with
 * it (Construction), and push it onto the plate, which slides the bridge out across the gap.
 */
class StatueBridge(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The bridge slides out across the gap, and you hear a click. All the doors in the room are now unlocked."
    var statue: NPC? = null; private set

    override fun start() {}

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            ROCK -> {
                if (!can(p, Skills.MINING, "mine this rock") || !pickaxe(p)) return
                if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
                addItem(p, Dg.obj634(LUMP))
                xp(p, Skills.MINING)
                sendMessage(p, "You mine a lump of stone.")
            }
            BROKEN -> {
                if (!inInventory(p, Dg.obj634(LUMP))) { sendMessage(p, "You need a lump of stone to repair the statue."); return }
                if (!can(p, Skills.CONSTRUCTION, "repair the statue")) return
                animate(p, HookRoom.SMITH)
                removeItem(p, Dg.obj634(LUMP))
                xp(p, Skills.CONSTRUCTION)
                SceneryBuilder.remove(s)
                val n = NPC(Dg.npc634(STATUE), s.location)
                n.isWalks = false; n.isNeverWalks = true
                n.init()
                RegionManager.addClippingFlag(n.location, false, BLOCKED)
                statue = n
            }
        }
    }

    /** [p] pushes the statue a step away from them: onto the plate beside it, and no other way, where nothing would bring it back. */
    fun push(p: Player, n: NPC) {
        if (n != statue || solved) return
        val dx = n.location.x - p.location.x; val dy = n.location.y - p.location.y
        if (kotlin.math.abs(dx) + kotlin.math.abs(dy) != 1) { sendMessage(p, "You need to stand beside the statue to push it."); return }
        val to = n.location.transform(dx, dy, 0)
        if (locs(PLATE).none { it.location == to }) { sendMessage(p, "The statue won't go that way."); return }
        RegionManager.removeClippingFlag(n.location, false, BLOCKED)
        n.walkingQueue.reset()
        n.walkingQueue.addPath(to.x, to.y)
        runTask(n, 1) { RegionManager.addClippingFlag(to, false, BLOCKED) }
        forceMove(p, p.location, p.location.transform(dx, dy, 0), 0, 30, null, PUSH)
        if (locs(PLATE).any { it.location == to }) {
            for (b in locs(BRIDGE)) {
                // Frozen's and Warped's bridges slide only in a held pose, so the bridge laid out takes their place
                val out = STILL_BRIDGES[Dg.themeOf(b.id)]
                if (out != null) { SceneryBuilder.replace(b, b.transform(out)); continue }
                animateScenery(b, Dg.seq(SLIDE))
                // the bridge's own tiles open once it is out
                for (x in 0 until b.sizeX) for (y in 0 until b.sizeY) RegionManager.removeClippingFlag(b.location.transform(x, y, 0), false, BLOCKED)
            }
            solve()
        }
    }

    companion object {
        /** 634's: the mining rock, the broken statue, the pressure plate, the bridge; the statue mended (an npc); the lump. */
        const val ROCK = 39977; const val BROKEN = 40155; const val PLATE = 40106; const val BRIDGE = 39990
        const val STATUE = 13079
        const val LUMP = 19877
        const val SLIDE = 14944
        private const val BLOCKED = 0x100
        /**
         * The bridge laid out across its gap, by theme (Theme.ordinal): Frozen's and Warped's are 634's, held in a pose that
         * stacks the bridge at the near edge, and the cache tool's twin of each (server/tools/cache/src/StillBridges.kt, ids
         * in step) is the bridge out and walkable. The other themes' bridges hold no pose.
         */
        val STILL_BRIDGES = mapOf(Theme.FROZEN.ordinal to 65399, Theme.WARPED.ordinal to 65398)
        private val PUSH get() = Dg.seq(3065)
    }
}
