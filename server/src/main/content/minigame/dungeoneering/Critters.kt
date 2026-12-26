package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager

/** The rooms of creatures to catch or herd: a template tile free to stand on. */
abstract class CritterRoom(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    fun free(t: Pair<Int, Int>) = t.first in 1..14 && t.second in 1..14 && RegionManager.getClippingFlag(tile(t.first, t.second)) == 0

    /** A critter standing still where the room puts it. */
    fun critter(id: Int, at: Pair<Int, Int>): NPC = NPC(id, tile(at.first, at.second)).also { it.isWalks = false; it.isNeverWalks = true; it.init() }

    /** [n] goes to template tile [to] (a step or two: it walks there). */
    fun move(n: NPC, to: Pair<Int, Int>) {
        val l = tile(to.first, to.second)
        n.walkingQueue.reset()
        n.walkingQueue.addPath(l.x, l.y)
    }

    /** The template tile [steps] on from [at] directly away from [from] (or a random way), as far as it is free. */
    fun away(at: Pair<Int, Int>, from: Pair<Int, Int>?, steps: Int, taken: Collection<Pair<Int, Int>> = emptyList()): Pair<Int, Int> {
        val (dx, dy) = if (from == null || from == at) listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1, 1 to -1, -1 to 1)[rnd.nextInt(8)]
            else Integer.signum(at.first - from.first) to Integer.signum(at.second - from.second)
        var t = at
        repeat(steps) { val n = t.first + dx to t.second + dy; if (free(n) && n !in taken) t = n }
        return t
    }
}

/**
 * Hunter ferret: chop the dry branches (a hatchet), make a simple trap from the logs (a knife), lay it, and the ferret
 * that runs about the room runs into it; or catch it by hand, if quick (Hunter; wiki). Ours: the ferret keeps three
 * tiles from players, a step every other tick; by hand a third of tries catch it, the rest bite (a twentieth of life
 * points); the room is solved when the ferret is caught, in the trap or by hand.
 */
class HunterFerret(dungeon: Dungeon, room: Int) : CritterRoom(dungeon, room) {
    override val solvedMessage = "You catch the ferret, and you hear a click. All the doors in the room are now unlocked."
    lateinit var ferret: NPC
    var at = 7 to 9; private set
    private var tick = 0

    override fun start() {
        ferret = critter(Dg.npc(FERRET), at)
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean { if (++tick % 2 == 0) run(); return solved || !ferret.isActive }
        })
    }

    fun run() {
        val near = party().map { local(it.location) }.filterNotNull().minByOrNull { maxOf(kotlin.math.abs(it.first - at.first), kotlin.math.abs(it.second - at.second)) }
        val close = near != null && maxOf(kotlin.math.abs(near.first - at.first), kotlin.math.abs(near.second - at.second)) <= 3
        at = away(at, if (close) near else null, 1)
        move(ferret, at)
        val trap = locs(TRAP).firstOrNull { it.location == tile(at.first, at.second) } ?: return
        SceneryBuilder.replace(trap, trap.transform(loc(SPRUNG)))
        ferret.clear()
    }

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            BRANCHES -> {
                val t = GatherTool.HATCHET.best(p) ?: run { sendMessage(p, "You need a hatchet you can use to chop these."); return }
                if (!can(p, Skills.WOODCUTTING, "chop these branches")) return
                if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
                animate(p, Dg.seq(GatherTool.HATCHET.seq601 + t))
                addItem(p, Dg.obj(LOGS))
                xp(p, Skills.WOODCUTTING)
            }
            TRAP -> {
                SceneryBuilder.remove(s)
                addItemOrDrop(p, Dg.obj(TRAP_OBJ))
            }
            SPRUNG -> {
                SceneryBuilder.remove(s)
                xp(p, Skills.HUNTER)
                solve()
            }
        }
    }

    fun makeTrap(p: Player) {
        if (!Dg.hasTool(p, Crafts.KNIFE)) { sendMessage(p, "You need a knife to make a trap."); return }
        if (!removeItem(p, Dg.obj(LOGS))) return
        animate(p, Crafts.FLETCH_ANIM)
        addItem(p, Dg.obj(TRAP_OBJ))
        sendMessage(p, "You make a simple trap.")
    }

    fun lay(p: Player) {
        if (!can(p, Skills.HUNTER, "lay the trap")) return
        val l = p.location
        if (RegionManager.getObject(l.x, l.y, l.z, type = 10) != null) { sendMessage(p, "You can't lay a trap here."); return }
        if (!removeItem(p, Dg.obj(TRAP_OBJ))) return
        animate(p, LAY)
        SceneryBuilder.add(Scenery(loc(TRAP), p.location, 10, 0))
        xp(p, Skills.HUNTER)
    }

    fun catch(p: Player) {
        if (solved || !can(p, Skills.HUNTER, "catch the ferret")) return
        animate(p, LAY)
        if (rnd.nextInt(3) != 0) {
            sendMessage(p, "The ferret bites you and wriggles free.")
            impact(p, maxOf(1, p.skills.maximumLifepoints / 20))
            return
        }
        ferret.clear()
        xp(p, Skills.HUNTER)
        solve()
    }

    companion object {
        /** 601's: the ferret, the dry branches, the trap laid and sprung; the dry logs and the simple trap. */
        const val FERRET = 11010
        const val BRANCHES = 49589
        const val TRAP = 49592; const val SPRUNG = 49593
        const val LOGS = 17377; const val TRAP_OBJ = 17378
        const val LAY = 827
    }
}

/**
 * Coloured ferrets: five ferrets and a pressure plate of each one's colour; herd each onto its own (wiki: they run from
 * players; scare one to send it off). A ferret a player comes within two tiles of waits two ticks, then runs two tiles
 * straight away from where they stood (diagonally from a diagonal), round what blocks it west or east first, then south
 * before north; stepped on or scared, it scatters two or three tiles a random way; it settles on its own plate the moment
 * it touches it, not only where its run ends. Which ferret is which colour is ours, in 634's order (red, blue, green,
 * yellow, orange).
 */
class ColouredFerrets(dungeon: Dungeon, room: Int) : CritterRoom(dungeon, room) {
    override val solvedMessage = "Every ferret sits on its plate, and you hear a click. All the doors in the room are now unlocked."
    val ferrets = ArrayList<NPC>()
    val at = ArrayList<Pair<Int, Int>>()
    val plates = ArrayList<Pair<Int, Int>>()
    val home = BooleanArray(5)

    override fun start() {
        for ((k, id) in PLATES.withIndex()) plates += locs(id).firstOrNull()?.let { local(it.location) } ?: (0 to 0)
        val spots = (1..14).flatMap { x -> (1..14).map { y -> x to y } }.filter { free(it) && it !in plates }.shuffled(java.util.Random(rnd.nextLong()))
        for (k in 0 until 5) {
            at += spots[k]
            ferrets += critter(Dg.npc634(FERRETS[k]), spots[k])
        }
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean { tick(); return solved }
        })
    }

    /** A ferret's watch: ticks left before it runs (0, none), and the tile of the player it saw last. */
    class Watch { var wait = 0; var from: Pair<Int, Int>? = null; fun reset() { wait = 0; from = null } }

    /** Each ferret's watch. */
    val watch = List(5) { Watch() }

    fun tick() {
        val players = party().mapNotNull { local(it.location) }
        for (k in 0 until 5) {
            if (home[k] || ferrets[k].walkingQueue.isMoving) continue
            if (at[k] in players) { scatter(k); continue }
            watched(watch[k], at[k], players)?.let { from -> run(k, path(at[k], from, 2) { t -> free(t) && t !in at.filterIndexed { i, _ -> i != k } }) }
        }
    }

    /** [k] runs along [path], settling on the first tile of it that is its own plate. */
    fun run(k: Int, path: List<Pair<Int, Int>>) {
        if (path.isEmpty()) return
        val stop = path.indexOfFirst { it == plates[k] }.let { if (it >= 0) path.take(it + 1) else path }
        ferrets[k].walkingQueue.reset()
        for ((x, y) in stop) tile(x, y).let { ferrets[k].walkingQueue.addPath(it.x, it.y) } // tile by tile, round what blocks it
        go(k, stop.last(), walked = true)
    }

    fun go(k: Int, to: Pair<Int, Int>, walked: Boolean = false) {
        at[k] = to
        if (!walked) move(ferrets[k], to)
        if (to != plates[k]) return
        home[k] = true
        ferrets[k].transform(Dg.npc634(FERRETS[k] + 1))
        locs(PLATES[k]).forEach { SceneryBuilder.replace(it, it.transform(loc(PLATES[k] + 1))) }
        if (home.all { it }) solve()
    }

    /** Two or three tiles a random way, settling on its plate if it crosses it. */
    private fun scatter(k: Int) {
        watch[k].reset()
        run(k, path(at[k], null, 2 + rnd.nextInt(2), java.util.Random(rnd.nextLong())) { t -> free(t) && t !in at.filterIndexed { i, _ -> i != k } })
    }

    fun scare(p: Player, n: NPC) {
        val k = ferrets.indexOf(n)
        if (k < 0 || home[k]) return
        animate(p, SCARE)
        scatter(k) // as stepping on it
    }

    companion object {
        /** 634's ferrets (each with Scare; the next id is it settled) and plates (the next id pressed): red, blue, green, yellow, orange. */
        val FERRETS = listOf(12165, 12167, 12169, 12171, 12173)
        val PLATES = listOf(54364, 54372, 54380, 54388, 54396)
        const val SCARE = 863
        /** How near a player sets a ferret off, and how many ticks it waits before it runs. */
        const val SIGHT = 2
        const val WAIT = 2

        /**
         * One tick of [w], a ferret at [at] with the room's [players]: the tile to run from once its wait is over, else
         * null. The wait starts when a player comes within [SIGHT], and follows them while it lasts; one who goes off ends it.
         */
        fun watched(w: Watch, at: Pair<Int, Int>, players: List<Pair<Int, Int>>): Pair<Int, Int>? {
            val near = players.filter { cheb(it, at) <= SIGHT }.minByOrNull { cheb(it, at) }
            if (near == null) { w.reset(); return null }
            w.from = near
            if (w.wait == 0) { w.wait = WAIT; return null }
            if (--w.wait > 0) return null
            return near.also { w.reset() }
        }

        /**
         * The [steps] tiles a ferret at [at] runs: straight away from [from] (diagonally from a diagonal), or a random way if
         * [from] is null; where that is blocked, west or east first, then south before north, never back toward [from].
         */
        fun path(at: Pair<Int, Int>, from: Pair<Int, Int>?, steps: Int, rnd: java.util.Random = java.util.Random(), free: (Pair<Int, Int>) -> Boolean): List<Pair<Int, Int>> {
            val ways = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1, 1 to -1, -1 to 1)
            val dir = if (from == null || from == at) ways[rnd.nextInt(ways.size)] else Integer.signum(at.first - from.first) to Integer.signum(at.second - from.second)
            val path = ArrayList<Pair<Int, Int>>()
            var t = at
            repeat(steps) {
                val tries = listOf(dir, -1 to 0, 1 to 0, 0 to -1, 0 to 1).distinct()
                val next = tries.map { (dx, dy) -> t.first + dx to t.second + dy }.firstOrNull { n ->
                    free(n) && n !in path && n != at && (from == null || cheb(n, from) >= cheb(t, from))
                } ?: return path
                path += next; t = next
            }
            return path
        }

        private fun cheb(a: Pair<Int, Int>, b: Pair<Int, Int>) = maxOf(kotlin.math.abs(a.first - b.first), kotlin.math.abs(a.second - b.second))
    }
}

/**
 * Pondskaters: pondskaters skate about the pond's edge, one with the key; catch it from a fishing ledge (a fly fishing
 * rod and Fishing; wiki), from two tiles away at most. Four pondskaters gather as a square in the pond's middle, the key's
 * south-west and only it yawning (the key on its tongue), then swim out to the ledges and about, and back, every [CYCLE]
 * ticks; they swim, never jump. The wrong one bites (a twentieth of life points); the key's has its own look (634's).
 */
class Pondskaters(dungeon: Dungeon, room: Int) : CritterRoom(dungeon, room) {
    override val solvedMessage = "You catch the pondskater and take its key; you hear a click. All the doors in the room are now unlocked."
    val skaters = ArrayList<NPC>()
    /** The water tile before each ledge, and which ledge each skater is at. */
    val water = ArrayList<Pair<Int, Int>>()
    val at = ArrayList<Int>()
    private var tick = 0
    /** The pond's middle four, south-west first (the key's), where the four gather; whether they are gathered now (the companions wait till they part, platform.bots.minigames.daemonheim.PuzzleHands). */
    var middle: List<Pair<Int, Int>> = emptyList(); private set
    var gathered = true; private set

    override fun start() {
        for (s in locs(LEDGE)) {
            val (x, y) = local(s.location)!!
            // a step from the ledge toward the pond's middle, along the way it faces
            val dx = 15 - 2 * x; val dy = 15 - 2 * y
            water += if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) x + Integer.signum(dx) to y else x to y + Integer.signum(dy)
        }
        // they spawn as a square of four in the pond's middle, the key's always south-west, and spread out from there
        middle = middleOf(locs(LEDGE).mapNotNull { local(it.location) })
        for (k in 0 until minOf(4, water.size)) {
            at += -1
            skaters += critter(Dg.npc634(if (k == 0) KEY else PLAIN), middle[k]).also { it.isWalks = false }
        }
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (solved) return true
                cycle(++tick % CYCLE)
                return false
            }
        })
    }

    /** One turn of the cycle: gathered, the key's yawns; then they swim out to the edges, about, and back. */
    private fun cycle(t: Int) {
        when {
            t == 0 -> { gathered = true; for (k in skaters.indices) { at[k] = -1; swim(k, middle[k]) } }
            t < GATHER -> if (t % 3 == 1 && !skaters[0].walkingQueue.isMoving) animate(skaters[0], Dg.seq(YAWN)) // only the key's yawns, the key on its tongue
            t == GATHER || (t > GATHER && t % SKATE == 0) -> { gathered = false; skate() }
        }
    }

    private fun swim(k: Int, to: Pair<Int, Int>) = move(skaters[k], to) // swims there, as a skater does: never a jump

    private fun skate() {
        for (k in skaters.indices) {
            val free = water.indices.filter { it !in at }
            if (free.isEmpty()) return
            at[k] = free[rnd.nextInt(free.size)]
            swim(k, water[at[k]])
        }
    }

    fun catch(p: Player, n: NPC) {
        val k = skaters.indexOf(n)
        if (k < 0 || solved) return
        // a pondskater is caught only within two tiles of where you stand (the wiki's "from two tiles away")
        if (p.location.getDistance(n.location) > CATCH_RANGE) { sendMessage(p, "The pondskater is too far away to catch."); return }
        if (!has(p, "Fly fishing rod", "catch a pondskater") || !can(p, Skills.FISHING, "catch a pondskater")) return
        animate(p, CAST)
        if (k != 0) {
            n.sendChat("Yum!") // it bites, and swims on
            sendMessage(p, "This pondskater has no key, and it bites you.")
            impact(p, maxOf(1, p.skills.maximumLifepoints / 20))
            return
        }
        xp(p, Skills.FISHING)
        skaters.forEach { it.walkingQueue.reset() } // the seals fail: they stop where they are
        solve()
    }

    companion object {
        /** 634's: the fishing ledge, the pondskater with the key and those without, their yawn. */
        const val LEDGE = 53983
        const val KEY = 12089
        const val PLAIN = 12090
        const val YAWN = 14405
        const val SKATE = 8
        const val CAST = 622
        /** Ticks of one gather-and-spread round (about 17 seconds), the first [GATHER] of them gathered. */
        const val CYCLE = 28
        const val GATHER = 8
        /** A pondskater is caught from two tiles away (wiki). */
        const val CATCH_RANGE = 2

        /** The pond's middle four tiles, south-west, south-east, north-west, north-east, from its [ledges] round it. */
        fun middleOf(ledges: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
            val x = if (ledges.isEmpty()) 7 else kotlin.math.floor(ledges.map { it.first }.average() - 0.5).toInt()
            val y = if (ledges.isEmpty()) 7 else kotlin.math.floor(ledges.map { it.second }.average() - 0.5).toInt()
            return listOf(x to y, x + 1 to y, x to y + 1, x + 1 to y + 1)
        }
    }
}

/**
 * Magical construct: a damaged construct missing a part; carve a lump of stone from the crate of magic rocks into the
 * part (a chisel and Crafting), imbue it (Runecrafting: a failure hurts and drains your Magic), fit it, and charge the
 * construct (Magic): it clears the rune-covered doors (wiki). Ours: which part each damaged construct lacks (arm, leg,
 * head, in 601's order), where it stands, the chisel by the crate.
 */
class MagicalConstruct(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The construct clears the way, and you hear a click. All the doors in the room are now unlocked."
    val part = rnd.nextInt(3)
    lateinit var construct: NPC
    var repaired = false; private set
    override val once get() = listOf(Dg.obj(StoneWeapons.CHISEL))

    override fun start() {
        construct = NPC(Dg.npc(DAMAGED + part), tile(5, 2)).also { it.isWalks = false; it.isNeverWalks = true; it.init() }
        for (dx in 0..1) for (dy in 0..1) RegionManager.addClippingFlag(construct.location.transform(dx, dy, 0), false, 0x100)
        DungeonDrops.place(Dg.obj(StoneWeapons.CHISEL), 1, tile(CHISEL_TILE.first, CHISEL_TILE.second))
    }

    override fun use(p: Player, s: Scenery, option: String) {
        if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
        animate(p, HookRoom.TAKE)
        addItem(p, Dg.obj(LUMP))
    }

    /** [p] carves a lump into a part ([k]: arm, leg, head). */
    fun carve(p: Player, k: Int) {
        if (!inInventory(p, Dg.obj(StoneWeapons.CHISEL))) { sendMessage(p, "You need a chisel to carve the stone."); return }
        if (!can(p, Skills.CRAFTING, "carve the stone") || !removeItem(p, Dg.obj(LUMP))) return
        animate(p, StoneWeapons.CARVE)
        addItem(p, Dg.obj(UNIMBUED + k))
        xp(p, Skills.CRAFTING)
    }

    fun ask(p: Player) {
        sendDialogueOptions(p, "What would you like to carve?", "An arm.", "A leg.", "A head.")
        addDialogueAction(p) { _, button -> if (button in 2..4) carve(p, button - 2) }
    }

    /** [p] imbues the unimbued part [k]. */
    fun imbue(p: Player, k: Int) {
        if (!can(p, Skills.RUNECRAFTING, "imbue the part") || !inInventory(p, Dg.obj(UNIMBUED + k))) return
        animate(p, IMBUE)
        if (!succeeds(p, Skills.RUNECRAFTING)) {
            sendMessage(p, "The magic backfires on you.")
            impact(p, p.skills.maximumLifepoints / 10)
            p.skills.updateLevel(Skills.MAGIC, -maxOf(1, getDynLevel(p, Skills.MAGIC) / 10), 0)
            return
        }
        removeItem(p, Dg.obj(UNIMBUED + k))
        addItem(p, Dg.obj(IMBUED[k]))
        xp(p, Skills.RUNECRAFTING)
    }

    fun repair(p: Player) {
        if (repaired) return
        if (!removeItem(p, Dg.obj(IMBUED[part]))) { sendMessage(p, "The construct is missing its ${NAMES[part]}; you need an imbued one to fit."); return }
        animate(p, HookRoom.SMITH)
        repaired = true
        construct.transform(Dg.npc(DORMANT))
    }

    fun charge(p: Player) {
        if (!repaired || solved || !can(p, Skills.MAGIC, "charge the construct")) return
        animate(p, IMBUE)
        xp(p, Skills.MAGIC)
        construct.transform(Dg.npc(ALIVE))
        locs(DOOR).forEach { SceneryBuilder.remove(it) }
        solve()
    }

    companion object {
        /** 601's: the damaged constructs (each lacking a part), dormant and alive; the crate, the rune-covered door. */
        const val DAMAGED = 11002; const val DORMANT = 11005; const val ALIVE = 11006
        const val CRATE = 49543; const val DOOR = 49540
        /** In front of the crate of magic rocks, which stands at (2, 6) in all seven construct templates (601's squares). */
        val CHISEL_TILE = 2 to 5
        /** 601's objs: the lump of stone, the arm, leg and head unimbued, and imbued. */
        const val LUMP = 17364; const val UNIMBUED = 17365
        val IMBUED = listOf(17368, 17370, 17372)
        val NAMES = listOf("arm", "leg", "head")
        const val IMBUE = 791
    }
}
