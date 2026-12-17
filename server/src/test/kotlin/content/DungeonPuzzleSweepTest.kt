package content

import MockPlayer
import MockSession
import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Why a puzzle room could not be played through. */
class Stuck(message: String) : Exception(message)

/**
 * A player alone in a floor's room, acting by the client's own packets: an option clicked, an item used, a tile walked to.
 * Its life points never run out; what it was told since [said] was last read is kept.
 */
class DungeonHand(val p: MockPlayer, val d: Dungeon, val room: Int) {
    private val inventory = 149
    val puzzle get() = d.puzzles.getValue(room)
    var ticks = 0

    fun tick(n: Int = 1) = repeat(n) {
        p.skills.lifepoints = p.skills.maximumLifepoints
        TestUtils.advanceTicks(1, false); ticks++
        if (ticks > 12000) throw Stuck("12,000 ticks and not done")
    }

    /** What the player was told since the last call. */
    fun said(): List<String> {
        PacketWriteQueue.flush()
        val s = p.details.session as MockSession
        return s.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1).filter { c -> c in ' '..'~' } }.also { s.clear() }
    }

    private fun busy() = p.walkingQueue.isMoving || p.pulseManager.hasPulseRunning() || p.locks.isMovementLocked || p.locks.isInteractionLocked
    fun settle(most: Int = 60) {
        tick()
        var still = 0; var n = 0
        while (still < 2 && n++ < most) { if (busy()) still = 0 else still++; tick() }
    }

    private fun send(pkt: Packet) { said(); PacketProcessor.enqueue(pkt); settle() }
    private fun slot(id: Int): Int = p.inventory.getSlot(Item(id)).also { if (it < 0) throw Stuck("no ${Item(id).name} in the pack") }

    /** Clicks [option] (any of them) on [n]; the lines it was answered with. Nothing doing it, or no way to it, is being stuck. */
    fun click(n: Node, vararg option: String): List<String> {
        val options = (when (n) {
            is NPC -> n.definition.options; is Scenery -> n.getChild(p).definition.options; is GroundItem -> n.definition.groundOptions; else -> (n as Item).definition.inventoryOptions
        }).orEmpty()
        val i = options.indexOfFirst { o -> o != null && (option.isEmpty() && o != "null" || option.any { it.equals(o, true) }) }
        if (i < 0) throw Stuck("${name(n)} has no ${option.toList()}, only ${options.toList()}")
        when (n) {
            is NPC -> send(Packet.NpcAction(p, i, n.clientIndex))
            is Scenery -> send(Packet.SceneryAction(p, i, n.id, n.location.x, n.location.y))
            is GroundItem -> send(Packet.GroundItemAction(p, i, n.id, n.location.x, n.location.y))
            is Item -> send(Packet.ItemAction(p, i, n.id, slot(n.id), inventory, 0))
        }
        return answered("${options[i]} on ${name(n)}")
    }
    fun item(id: Int, option: String) = click(Item(id), option)

    /** Uses the pack's [id] on [n] (a loc, an npc, or another item by its id). */
    fun use(id: Int, n: Node): List<String> {
        when (n) {
            is NPC -> send(Packet.UseWithNpc(p, id, n.clientIndex, inventory, slot(id)))
            is Scenery -> send(Packet.UseWithScenery(p, id, slot(id), n.id, n.location.x, n.location.y))
            else -> send(Packet.UseWithItem(p, id, (n as Item).id, slot(id), slot(n.id), inventory, inventory, 0, 0))
        }
        return answered("${Item(id).name} used on ${name(n)}")
    }

    private fun answered(what: String): List<String> {
        val lines = said()
        if (lines.any { "can't reach" in it }) throw Stuck("can't reach: $what")
        if (lines.any { "Nothing interesting" in it }) throw Stuck("nothing happens: $what")
        return lines
    }

    fun name(n: Node) = when (n) { is NPC -> "npc ${n.name}"; is Scenery -> "loc ${n.name} (601's ${Dg.loc601(n.id)})"; else -> "item ${n.name}" }

    /** Picks the [i]th choice of the chatbox menu that is open. */
    fun choose(i: Int) {
        val box = p.interfaceManager.chatbox?.id ?: throw Stuck("no menu is open")
        if (box !in listOf(228, 230, 232, 234)) throw Stuck("chatbox $box is no menu")
        send(Packet.ContinueOption(p, box, i + 2, -1, 132))
    }
    fun shut() { if (p.interfaceManager.hasChatbox()) { p.interfaceManager.closeChatbox(); p.dialogueInterpreter.close() } }

    fun reaches(to: Node, from: Location = p.location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }

    /** Walks to [l]; false if the way ends elsewhere. */
    fun walk(l: Location): Boolean {
        if (p.location == l) return true
        if (!reaches(l)) return false
        repeat(3) {
            shut(); send(Packet.WorldspaceWalk(p, l.x, l.y, true))
            if (p.location == l) return true
        }
        return false
    }
    /** One click on the ground at [l], wherever it ends. */
    fun step(l: Location) { shut(); send(Packet.WorldspaceWalk(p, l.x, l.y, true)) }
    fun walk(x: Int, y: Int) = walk(puzzle.tile(x, y))
    fun mustWalk(x: Int, y: Int, why: String) { if (!walk(x, y)) throw Stuck("can't walk to $x,$y: $why (stands on ${puzzle.local(p.location)})") }

    fun locs(vararg ids: Int): List<Scenery> = puzzle.locs(*ids).filter { it.isRenderable }
    fun loc(vararg ids: Int): Scenery = locs(*ids).let { all -> all.firstOrNull { reaches(it) } ?: all.firstOrNull() ?: throw Stuck("no loc ${ids.toList()} in the room") }
    fun has(id: Int) = core.api.inInventory(p, id)

    /** An item lying in the room, taken. */
    fun take(id: Int) {
        val g = GroundItemManager.getItems().firstOrNull { it.id == id && d.map.roomAt(it.location) == room } ?: throw Stuck("no ${Item(id).name} lies in the room")
        click(g, "take")
        if (!has(id)) throw Stuck("${g.name} could not be taken")
    }

    /** The floor's tool [name]: carried, or the Smuggler's at this complexity. */
    fun need(name: String, n: Int = 1) {
        val id = Supplies.byName.getValue(name)
        if (core.api.amountInInventory(p, id) >= n || n == 1 && has(id)) return
        if (id !in Smuggler.stock(d.settings.complexity)) throw Stuck("needs a $name, which complexity ${d.settings.complexity} gives nowhere")
        p.inventory.add(Item(id, n))
    }

    fun kill(m: NPC) {
        if (m.isActive && m.skills.lifepoints > 0) m.impactHandler.manualHit(p, m.skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        var n = 0
        while (m.isActive && m.skills.lifepoints > 0 || (m as? DungeonMonster)?.let { it.isActive && it.diedAt == null } == true) { if (++n > 30) throw Stuck("${m.name} does not die"); tick() }
    }

    /** Tries [act] until [done], at most [times]. */
    fun until(what: String, times: Int = 60, done: () -> Boolean, act: () -> Unit) {
        var n = 0
        while (!done()) { if (d.players.isEmpty()) throw Stuck("off the floor while at: $what"); if (++n > times) throw Stuck("$times tries and not done: $what; last told ${said().takeLast(2)}"); act() }
    }

    private val crossing = setOf("go-through", "jump", "jump-over", "walk-the", "walk-across", "step-onto", "enter", "cross", "open", "go-across")

    /** Goes from where it stands to where [there] holds, over the room's crossings where walking does not do; null if it can't. */
    fun cross(there: () -> Boolean): Boolean {
        if (there()) return true
        val start = p.location
        val seen = HashSet<Location>()
        fun flood(from: Location) {
            val q = ArrayDeque(listOf(from)); seen += from
            while (q.isNotEmpty()) { val a = q.removeFirst()
                for (dir in listOf(core.game.world.map.Direction.NORTH, core.game.world.map.Direction.EAST, core.game.world.map.Direction.SOUTH, core.game.world.map.Direction.WEST)) {
                    val to = a.transform(dir.stepX, dir.stepY, 0)
                    if (d.map.roomAt(to) == room && to !in seen && dir.canMove(to)) { seen += to; q += to }
                } }
        }
        val ids = Puzzle.values().flatMap { it.locs }.toIntArray()
        fun go(depth: Int): Boolean {
            if (there()) return true
            if (depth > 14) return false
            flood(p.location)
            val at = p.location
            for (s in puzzle.locs(*ids)) {
                val o = Sweep.options(s.definition.options).firstOrNull { it.lowercase() in crossing } ?: continue
                for (attempt in 0 until 6) {
                    if (p.location != at) { p.location = at; tick() }
                    if (!s.isActive || !reaches(s)) break
                    try { click(s, o) } catch (e: Stuck) { break }
                    if (p.location in seen) continue
                    if (go(depth + 1)) return true
                    p.location = at; tick()
                    break
                }
            }
            return false
        }
        return go(0).also { if (!it) { p.location = start; tick() } }
    }
}

/** Each puzzle played through as a player does, by [DungeonHand]; its answer read from the room where the room hides it. */
object DungeonSolvers {
    private val ALONG = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

    fun solve(h: DungeonHand) {
        when (val z = h.puzzle) {
            is LeverPuzzle -> h.until("the levers in time", 4, { z.solved }) { while (!z.solved) h.click(h.locs(LeverPuzzle.SWITCH).minByOrNull { it.location.getDistance(h.p.location) } ?: break, "pull"); if (!z.solved) h.tick(30) }
            is FlipTilesPuzzle -> flip(h, z)
            is IcyPadPuzzle -> ice(h, z)
            is SeekerSentinel -> {
                val goal = h.d.plan.getValue(h.room).template.doors.filter { it != Side.SOUTH }.flatMap { SeekerSentinel.ALCOVES.getValue(it) }
                h.until("a far door past the sentinel", 60, { z.solved }) { goal.shuffled().first().let { (x, y) -> h.walk(x, y) } }
            }
            is SleepingGuards -> {
                val key = Dg.obj(SleepingGuards.KEY)
                h.until("a guard's key", 30, { h.has(key) }) {
                    if (!z.awake) h.click((z.guards.firstOrNull { it.hasKey && h.reaches(it.npc) } ?: throw Stuck("no guard can be walked to")).npc, "take-key")
                    else { z.guards.forEach { h.kill(it.npc) }; h.tick(3); h.take(key) }
                }
            }
            is ColouredBookcases -> books(h, z)
            is PortalMaze -> portals(h, z)
            is ToxinMaze -> h.click(h.loc(ToxinMaze.SWITCH), "pull")
            is CrystalPuzzle -> crystal(h, z)
            is SlidingStatues -> statues(h, z)
            is SuspiciousGrooves -> for (r in 0 until 3) {
                h.mustWalk(6 + z.safe[r], 2 + 2 * r, "before the safe grooves of row $r")
                h.click(h.loc(SuspiciousGrooves.GROOVES[4 * r + z.safe[r]]), "step-onto")
            }
            is FremennikCamp -> {
                h.click(z.scout, "talk-to"); h.shut()
                for (j in FremennikCamp.JOBS) { h.click(h.loc(j.crate)); h.shut() }
            }
            is FishingFerret -> ferret(h, z)
            is SlidingTiles -> h.until("the tiles", 20, { z.solved }) { h.click(z.slots[z.walk.last()]!!, "move") }
            is ColouredRecess -> recess(h, z)
            is Monolith -> h.until("the monolith charged", 400, { z.solved }) {
                if (!z.charging) h.click(z.monolith, "activate")
                z.monsters.filter { z.alive(it) }.forEach { it.impactHandler.manualHit(h.p, it.skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL) }
                h.tick()
            }
            is CollapsingRoom -> {
                h.need("Hammer"); h.need("Novite pickaxe")
                val ids = (CollapsingRoom.SMALL + CollapsingRoom.LARGE).toIntArray()
                h.until("the rocks", 60, { z.solved }) {
                    val strut = h.locs(CollapsingRoom.STRUT).firstOrNull { h.reaches(it) }
                    h.click(strut ?: h.locs(*ids).firstOrNull { h.reaches(it) } ?: throw Stuck("no rock or strut left can be walked to: ${h.locs(*ids).map { z.local(it.location) }}"))
                }
            }
            is GhostsPuzzle -> h.until("the ghosts", 10, { z.solved }) { h.kill(z.spirit!!); h.tick(2) }
            is ThreeStatueWeapon -> { weapon(h, z.unarmed); h.click(z.statues[z.unarmed], "arm") }
            is TenStatueWeapon -> for (c in 0 until 5) { weapon(h, StoneWeapons.beats(z.weapons[c]), c == 0); h.click(z.unarmed[c], "arm") }
            is FollowTheLeader -> {
                FollowTheLeader.PADS[0].let { (x, y) -> h.mustWalk(x, y, "the pad") }
                h.until("the emotes", 40, { z.solved }) { h.said(); z.asked?.let { core.game.node.entity.player.link.emote.Emotes.handle(h.p, it.buttonId) }; h.tick() }
            }
            is LodestonePower -> {
                h.take(Dg.obj(LodestonePower.CRYSTAL))
                h.until("the lodestone over the gaps", 30, { z.solved }) {
                    if (h.cross { h.reaches(h.loc(LodestonePower.LODESTONE)) }) h.click(h.loc(LodestonePower.LODESTONE), "unlock")
                }
            }
            is AgilityMaze -> {
                fun ring(t: Scenery) = tiles(t).flatMap { l -> ALONG.map { (dx, dy) -> l to l.transform(dx, dy, 0) } }.filter { it.second !in tiles(t) && h.d.map.roomAt(it.second) == h.room }
                h.until("the traps", 120, { z.solved }) {
                    val grooves = h.loc(AgilityMaze.GROOVES)
                    if (AgilityMaze.GROOVES !in z.passed[h.p].orEmpty()) { if (h.reaches(grooves)) h.click(grooves) else throw Stuck("the grooves can't be reached from ${z.local(h.p.location)}"); return@until }
                    val (into, beside) = AgilityMaze.TRAPS.filter { it !in z.passed[h.p].orEmpty() }.flatMap { ring(h.loc(it)) }.filter { (into, beside) -> h.reaches(beside) && h.reaches(into, beside) }.randomOrNull()
                        ?: throw Stuck("no trap left can be stepped into from ${z.local(h.p.location)}, passed ${z.passed[h.p]}")
                    h.walk(beside); if (h.p.location == beside) { h.step(into); h.tick(5) }
                }
                h.until("out of the traps", 20, { h.locs(AgilityMaze.DOOR).any { h.reaches(it) } }) { val l = AgilityMaze.TRAPS.flatMap { ring(h.loc(it)) }.map { it.second }.filter { h.reaches(it) }.randomOrNull() ?: throw Stuck("shut in at ${z.local(h.p.location)}"); h.walk(l) }
                h.click(h.locs(AgilityMaze.DOOR).first { h.reaches(it) }, "open")
            }
            is HunterFerret -> {
                // the trap, as the room has it; then by hand
                h.need("Novite hatchet"); h.need("Knife")
                h.click(h.loc(HunterFerret.BRANCHES)); h.item(Dg.obj(HunterFerret.LOGS), "make-trap")
                h.until("the trap laid", 10, { h.locs(HunterFerret.TRAP).isNotEmpty() || z.solved }) { h.item(Dg.obj(HunterFerret.TRAP_OBJ), "lay") }
                h.until("the ferret", 150, { z.solved }) { h.locs(HunterFerret.SPRUNG).firstOrNull()?.let { h.click(it) } ?: try { h.click(z.ferret, "catch") } catch (e: Stuck) { h.tick() } }
            }
            is MagicalConstruct -> {
                if (!h.has(Dg.obj(StoneWeapons.CHISEL))) h.take(Dg.obj(StoneWeapons.CHISEL))
                h.click(h.loc(MagicalConstruct.CRATE))
                h.item(Dg.obj(MagicalConstruct.LUMP), "carve"); h.choose(z.part)
                h.until("the part imbued", 30, { h.has(Dg.obj(MagicalConstruct.IMBUED[z.part])) }) { h.item(Dg.obj(MagicalConstruct.UNIMBUED + z.part), "imbue") }
                h.click(z.construct, "repair"); h.click(z.construct, "charge")
            }
            is GrappleTightrope -> { hook(h); h.click(h.loc(GrappleTightrope.CHASM), "grapple") }
            is WinchBridge -> { hook(h); h.click(h.loc(WinchBridge.BRIDGE), "grapple"); h.click(h.loc(WinchBridge.WINCH), "operate") }
            is Pondskaters -> { h.need("Fly fishing rod"); h.until("the pondskater with the key", 40, { z.solved }) { try { h.click(z.skaters[0], "catch") } catch (e: Stuck) { h.tick(3) } } }
            is UnhappyGhost -> {
                h.take(Dg.obj634(UnhappyGhost.RING))
                for (id in listOf(UnhappyGhost.BOX, UnhappyGhost.POT, UnhappyGhost.PILLAR, UnhappyGhost.COFFIN, UnhappyGhost.COFFIN_OPEN)) h.click(h.loc(id))
            }
            is PlankBridge -> {
                h.need("Hammer")
                val crate = h.loc(PlankBridge.CRATE)
                if (!h.cross { h.reaches(crate) }) throw Stuck("the planks can't be reached")
                h.click(crate)
                h.click(h.loc(PlankBridge.BRIDGE), "repair")
            }
            is StatueBridge -> {
                h.need("Novite pickaxe")
                h.click(h.loc(StatueBridge.ROCK)); h.click(h.loc(StatueBridge.BROKEN))
                val plate = z.local(h.loc(StatueBridge.PLATE).location)!!; val at = z.local(z.statue!!.location)!!
                h.mustWalk(2 * at.first - plate.first, 2 * at.second - plate.second, "behind the statue")
                h.click(z.statue!!, "push")
            }
            is ReturnTheFlow -> {
                h.need("Hammer"); h.need("Novite pickaxe")
                h.until("the flow", 20, { z.solved }) { h.click(h.loc(ReturnTheFlow.PILLAR_BROKEN, ReturnTheFlow.RUBBLE, ReturnTheFlow.RUBBLE_FLOW)) }
            }
            is MercenaryLeader -> h.kill(z.leader)
            is RamokeeFamiliars -> z.monsters.toList().forEach { h.kill(it) }
            is ColouredFerrets -> h.until("the ferrets home", 3500, { z.solved }) { val k = (0 until 5).filter { !z.home[it] }.random(); try { h.click(z.ferrets[k], "scare") } catch (e: Stuck) { h.tick() } }
            is Hoardstalker -> hoard(h, z)
            is FlowerRoots -> {
                h.need("Novite hatchet")
                h.until("the flowers", 200, { z.solved }) {
                    val big = core.api.getScenery(z.big.at)
                    if (big != null && h.reaches(big)) { if (Sweep.options(big.definition.options).isEmpty()) h.tick() else h.click(big) } else {
                        val small = z.plants.filter { it.kind != 0 }.mapNotNull { pl -> core.api.getScenery(pl.at)?.let { pl to it } }.filter { h.reaches(it.second) }
                        if (small.isEmpty()) throw Stuck("no flower can be walked to")
                        // one turning colour has no option till it has turned
                        small.firstOrNull { it.first.colour == z.big.colour && Sweep.options(it.second.definition.options).isNotEmpty() }?.let { h.click(it.second) } ?: h.tick()
                    }
                }
            }
            is Poltergeist -> {
                h.need("Tinderbox")
                h.click(h.loc(Poltergeist.SARCOPHAGUS), "read"); h.shut()
                repeat(Poltergeist.HERBS_IN_PATCH) {
                    h.click(h.loc(Poltergeist.PATCH)); val i = z.herb.ordinal
                    if (i >= 4) { h.choose(4); h.choose(i - 4) } else h.choose(i)
                }
                repeat(Poltergeist.HERBS_IN_PATCH) { h.item(Dg.obj634(z.herb.obj), "consecrate") }
                repeat(4) { h.use(Dg.obj634(Poltergeist.CONSECRATED), h.loc(Poltergeist.CENSER)) }
                repeat(4) { h.click(h.loc(Poltergeist.CENSER_FULL), "light") }
                h.click(h.loc(Poltergeist.SARCOPHAGUS), "open")
            }
            is KeystoneBridge -> {
                h.need("Novite pickaxe"); h.need("Hammer")
                h.until("a keystone", 60, { h.has(Dg.obj634(KeystoneBridge.KEYSTONE)) }) {
                    if (h.has(Dg.obj634(KeystoneBridge.ROCK_OBJ))) h.item(Dg.obj634(KeystoneBridge.ROCK_OBJ), "carve") else h.click(h.loc(KeystoneBridge.ROCK))
                }
                h.click(h.loc(KeystoneBridge.BRIDGE))
            }
            else -> throw Stuck("no solution is written for ${z.javaClass.simpleName}")
        }
    }

    private fun tiles(s: Scenery) = (0 until s.sizeX).flatMap { x -> (0 until s.sizeY).map { y -> s.location.transform(x, y, 0) } }

    /** The fewest presses that make the grid one colour, by imbuing alone. */
    private fun flip(h: DungeonHand, z: FlipTilesPuzzle) {
        fun mask(x: Int, y: Int) = listOf(x to y, x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).filter { it.first in 0..4 && it.second in 0..4 }.fold(0) { m, (a, b) -> m or (1 shl (a * 5 + b)) }
        val grid = (0 until 25).fold(0) { m, i -> if (z.white[i / 5][i % 5]) m or (1 shl i) else m }
        var best: List<Int>? = null
        for (want in listOf(0, (1 shl 25) - 1)) for (first in 0 until 32) {
            var g = grid xor want; val presses = ArrayList<Int>()
            fun press(i: Int) { g = g xor mask(i / 5, i % 5); presses += i }
            for (y in 0 until 5) if (first shr y and 1 == 1) press(y)
            for (x in 1 until 5) for (y in 0 until 5) if (g shr ((x - 1) * 5 + y) and 1 == 1) press(x * 5 + y)
            if (g == 0 && presses.size < (best?.size ?: 99)) best = presses
        }
        for (i in best ?: throw Stuck("the grid can't be made one colour by imbuing")) {
            val l = z.tile(5 + i / 5, 5 + i % 5)
            h.click(RegionManager.getObject(l.x, l.y, l.z, type = 22) ?: throw Stuck("no tile at ${i / 5},${i % 5}"), "imbue")
        }
    }

    private fun ice(h: DungeonHand, z: IcyPadPuzzle) {
        var at = IcyPadPuzzle.ENTRIES.firstOrNull { it == z.local(h.p.location) } ?: IcyPadPuzzle.ENTRIES[0].also { h.mustWalk(it.first, it.second, "the way in") }
        for (k in 0 until 4) {
            if (z.down[k]) continue
            val parents = z.reach(listOf(at)); val pad = z.pads[k]
            for ((a, b) in generateSequence(pad) { parents[it] }.toList().reversed().zipWithNext()) {
                val to = z.tile(a.first + Integer.signum(b.first - a.first), a.second + Integer.signum(b.second - a.second))
                h.said(); PacketProcessor.enqueue(Packet.WorldspaceWalk(h.p, to.x, to.y, true)); h.settle()
                if (h.p.location != z.tile(b.first, b.second)) throw Stuck("slid from $a toward $b, stopped on ${z.local(h.p.location)}")
                at = b
            }
        }
    }

    private fun books(h: DungeonHand, z: ColouredBookcases) {
        fun home(b: List<Int>, c: Int) = z.colour[b[c]] == c
        fun swap(b: List<Int>, k: Int) = b.indices.map { c -> if (home(b, c)) b[c] else when (b[c]) { k -> k + 1; k + 1 -> k; else -> b[c] } }
        val log = ArrayList<String>()
        try { h.until("the books", 500, { z.solved }) {
            log += "${z.book.toList()} ${z.north.toList()}"
            val start = z.book.toList(); val prev = hashMapOf<List<Int>, Pair<List<Int>, Int>?>(start to null); val q = ArrayDeque(listOf(start)); var goal: List<Int>? = null
            while (q.isNotEmpty()) { val b = q.removeFirst(); if ((0..3).all { home(b, it) }) { goal = b; break }; for (k in 0..2) swap(b, k).let { if (it !in prev) { prev[it] = b to k; q += it } } }
            var b = goal ?: throw Stuck("the books can't all come home from $start in ${z.colour.toList()}")
            var k = -1
            while (prev[b] != null) { k = prev[b]!!.second; b = prev[b]!!.first }
            // every other case away from its neighbours, then the pair that throws
            val want = BooleanArray(4) { it > k }.also { if (k >= 0) { it[k] = true; it[k + 1] = false } }
            (0..3).filter { z.north[it] != want[it] }.minByOrNull { if (it == k || it == k + 1) 1 else 0 }?.let { i -> val (x, y) = z.cases[i]; h.click(h.locs(*ColouredBookcases.ROTATING.toIntArray()).first { z.local(it.location) == x to y }, "rotate") } ?: h.tick()
        } } catch (e: Stuck) { throw Stuck("${e.message} colours ${z.colour.toList()} cases ${z.cases} ${log.takeLast(8)}") }
    }

    private fun portals(h: DungeonHand, z: PortalMaze) {
        // the portals through, then a pad
        h.until("the maze's centre", 12, { z.local(h.p.location)?.let { z.cell(it.first, it.second) } == PortalMaze.CENTRE }) {
            val here = z.local(h.p.location)!!.let { z.cell(it.first, it.second) }
            val next = z.portals.filter { here in it.sides || here == PortalMaze.ENTRY && -1 in it.sides || here == -1 && PortalMaze.ENTRY in it.sides }.minByOrNull { (z.hops(it.to) ?: 99) } ?: throw Stuck("no portal out of $here")
            h.click(h.locs(PortalMaze.OUTER, PortalMaze.INNER).first { z.local(it.location) == next.at })
        }
        z.pads[0].let { (x, y) -> h.mustWalk(x, y, "the pad") }
        h.d.players.filter { it != h.p }.zip(z.pads.drop(1)).forEach { (o, pad) -> o.location = z.tile(pad.first, pad.second) }
        h.until("the pads held", 12, { z.solved }) { h.tick() }
    }

    private fun crystal(h: DungeonHand, z: CrystalPuzzle) {
        for (c in 0 until 4) if (!z.active[c]) h.click(h.loc(CrystalPuzzle.LODESTONE_OFF[c]), "power-up")
        for (c in 0 until 4) {
            val (x, y) = CrystalPuzzle.PLATE[c]
            val beside = ALONG.filter { it != CrystalPuzzle.STEP[c] /* its light's row */ }.map { (dx, dy) -> x + dx to y + dy }.first { (a, b) -> h.walk(a, b) }
            var tries = 0
            // a step onto the pad as the light comes to the middle: the lead is found by trying
            h.until("colour $c's light stopped", 40, { z.held[c] }) {
                val lead = tries++ % 5
                val plate = CrystalPuzzle.PLATE[c]; val step = CrystalPuzzle.STEP[c]
                var n = 0
                while (kotlin.math.abs(CrystalPuzzle.CENTRE.first - z.light[c].first) + kotlin.math.abs(CrystalPuzzle.CENTRE.second - z.light[c].second) != lead) { if (++n > 20) break; h.tick() }
                val l = z.tile(plate.first, plate.second)
                PacketProcessor.enqueue(Packet.WorldspaceWalk(h.p, l.x, l.y, false)); h.tick(3)
                if (!z.held[c]) { h.walk(beside.first, beside.second); h.tick() }
            }
            h.walk(beside.first, beside.second)
        }
        h.until("the crystal lit", 10, { z.solved }) { h.tick() }
    }

    private fun statues(h: DungeonHand, z: SlidingStatues) {
        fun target(i: Int) = z.fixed[i].first to z.fixed[i].second - 7
        fun clear(t: Pair<Int, Int>) = t.first in 1..14 && t.second in 1..14
        for (first in listOf(0, 2)) {
            val sq = SlidingStatues.MOVABLE[first / 2]
            fun inSquare(t: Pair<Int, Int>) = t.first in sq.first until sq.first + 5 && t.second in sq.second until sq.second + 5
            val goal = target(first) to target(first + 1); val start = z.movable[first] to z.movable[first + 1]
            val prev = HashMap<Pair<Pair<Int, Int>, Pair<Int, Int>>, Pair<Pair<Pair<Int, Int>, Pair<Int, Int>>, Pair<Int, Pair<Int, Int>>>?>().also { it[start] = null }
            val q = ArrayDeque(listOf(start))
            while (q.isNotEmpty() && goal !in prev) { val at = q.removeFirst()
                for (k in 0..1) for (dir in ALONG) {
                    val me = if (k == 0) at.first else at.second; val other = if (k == 0) at.second else at.first
                    val to = me.first + dir.first to me.second + dir.second; val stand = me.first - dir.first to me.second - dir.second
                    if (!inSquare(to) || to == other || stand == other || !clear(stand)) continue
                    val next = if (k == 0) to to other else other to to
                    if (next !in prev) { prev[next] = at to (first + k to dir); q += next }
                } }
            if (goal !in prev) throw Stuck("the statues of square ${first / 2} can't be pushed home")
            for ((i, dir) in generateSequence(goal) { prev[it]?.first }.mapNotNull { prev[it]?.second }.toList().reversed()) {
                val (x, y) = z.movable[i]
                h.mustWalk(x - dir.first, y - dir.second, "behind statue $i at $x,$y")
                h.click(z.npcs[4 + i], "push")
                if (z.movable[i] != x + dir.first to y + dir.second) throw Stuck("statue $i at $x,$y did not move by $dir")
            }
        }
    }

    private fun ferret(h: DungeonHand, z: FishingFerret) {
        h.need("Fly fishing rod"); h.need("Feather", 60)
        fun hole(t: Pair<Int, Int>) = t in z.holes
        val prev = hashMapOf(z.start to z.start); val q = ArrayDeque(listOf(z.start))
        while (q.isNotEmpty()) { val a = q.removeFirst(); for (dx in -1..1) for (dy in -1..1) { val b = a.first + dx to a.second + dy; if (b in z.island && !hole(b) && b !in prev) { prev[b] = a; q += b } } }
        if (z.plate !in prev) throw Stuck("no way round the holes to the plate")
        val way = generateSequence(z.plate) { if (it == z.start) null else prev.getValue(it) }.toList().reversed().drop(1)
        val raw = Dg.obj(FishingFerret.RAW_VILE_FISH); val vile = Dg.obj(FishingFerret.VILE_FISH)
        for (t in way) {
            h.click(h.loc(FishingFerret.SPOT), "fish")
            h.use(raw, h.loc(FishingFerret.FIRE))
            val l = z.tile(t.first, t.second)
            h.use(vile, listOf(FishingFerret.TILE, FishingFerret.PLATE).firstNotNullOf { RegionManager.getObject(l.x, l.y, l.z, z.loc(it)) })
        }
        h.until("the ferret on the plate", 80, { z.solved }) { h.tick() }
    }

    private fun recess(h: DungeonHand, z: ColouredRecess) {
        fun blocked(t: Pair<Int, Int>, n: NPC) = z.tile(t.first, t.second).let { it != n.location && RegionManager.isClipped(it) }
        // each block to a recess, whichever order works
        val order = (0 until 4).toMutableList(); var tries = 0
        while (order.isNotEmpty()) {
            if (++tries > 12) throw Stuck("blocks $order can't be moved onto a recess")
            val b = order.removeAt(0); val n = z.blocks[b]; val goal = ColouredRecess.RECESSES[b]
            val start = z.local(n.location)!!
            val prev = HashMap<Pair<Int, Int>, Triple<Pair<Int, Int>, Pair<Int, Int>, Boolean>?>().also { it[start] = null }
            val q = ArrayDeque(listOf(start))
            while (q.isNotEmpty() && goal !in prev) { val at = q.removeFirst()
                for ((dx, dy) in ALONG) for (push in listOf(true, false)) {
                    val stand = at.first - dx to at.second - dy // the player's tile; a push goes (dx, dy), a pull the other way
                    val to = if (push) at.first + dx to at.second + dy else stand
                    val after = if (push) at else at.first - 2 * dx to at.second - 2 * dy
                    if (to.first !in 4..11 || to.second !in 4..11 || blocked(stand, n) || blocked(to, n) || blocked(after, n) || to in prev) continue
                    prev[to] = Triple(at, stand, push); q += to
                } }
            if (goal !in prev) { order += b; continue }
            for (m in generateSequence(goal) { prev[it]?.first }.mapNotNull { prev[it] }.toList().reversed()) {
                h.mustWalk(m.second.first, m.second.second, "beside block $b at ${m.first}")
                h.click(n, if (m.third) "push" else "pull")
            }
            if (n.location != z.tile(goal.first, goal.second)) throw Stuck("block $b stopped on ${z.local(n.location)}, not $goal")
        }
        for (c in 0 until 4) {
            val vial = Dg.obj634(ColouredRecess.VIALS[c])
            h.until("a vial", 40, { h.has(vial) }) { h.click(h.loc(ColouredRecess.SHELVES)); h.choose(c) }
            h.use(vial, z.blocks[c])
        }
    }

    private fun weapon(h: DungeonHand, w: Int, first: Boolean = true) {
        val chisel = Dg.obj(StoneWeapons.CHISEL)
        if (first && !h.has(chisel)) h.take(chisel)
        h.need("Hammer"); h.need("Novite pickaxe")
        h.until("a stone weapon", 60, { h.has(Dg.obj(StoneWeapons.WEAPONS[w])) }) {
            if (h.has(Dg.obj(StoneWeapons.BLOCK))) { h.item(Dg.obj(StoneWeapons.BLOCK), "carve"); h.choose(w) } else h.click(h.loc(StoneWeapons.WALL))
        }
    }

    private fun hook(h: DungeonHand) {
        h.need("Hammer")
        h.click(h.loc(HookRoom.HEADS, HookRoom.CRATE, HookRoom.CRATE2)); h.click(h.loc(HookRoom.STASH, HookRoom.STASH_WINCH))
        h.click(h.loc(HookRoom.ANVIL)); h.use(Dg.obj634(HookRoom.MEATCORN), h.loc(HookRoom.WHEEL))
        h.use(Dg.obj634(HookRoom.HEAD), Item(Dg.obj634(HookRoom.ROPE)))
        if (!h.has(Dg.obj634(HookRoom.HOOK))) throw Stuck("no climbing hook made")
    }

    private fun hoard(h: DungeonHand, z: Hoardstalker) {
        h.click(z.stalker, "talk-to", "get-riddle"); h.shut()
        val item = Dg.obj(z.riddle.objs[0])
        h.until("the riddle's item", 30, { h.has(item) }) {
            val lying = GroundItemManager.getItems().firstOrNull { it.id == item && h.d.map.roomAt(it.location) == h.room }
            val where = when {
                lying != null -> lying
                z.barrel != null -> h.locs(Hoardstalker.FOOD_BARREL).first { z.local(it.location) == z.barrel }
                else -> h.loc(Hoardstalker.CHEST)
            }
            if (h.reaches(where)) h.click(where, "take", "search", "open")
            else h.click(h.locs(Hoardstalker.LOCKED_DOOR).firstOrNull { h.reaches(it) } ?: throw Stuck("the riddle's item can't be reached at ${z.local(where.location)} (${h.name(where)}) from ${z.local(h.p.location)}; doors ${h.locs(Hoardstalker.LOCKED_DOOR).map { z.local(it.location) to it.rotation }}"))
        }
        h.use(item, z.stalker)
    }
}

/**
 * Every puzzle room Daemonheim can hold, played by clicks alone: its tools can be had at the complexity it first comes
 * at, its puzzle solved, each door on walked to, opened, gone through and come back by. `-Dsweep=1` plays every template of
 * every theme; the gate one room of each theme.
 */
class DungeonPuzzleSweepTest {
    companion object { init { Sweep.boot() } }

    private val depth = mapOf(Theme.FROZEN to 1, Theme.ABANDONED to 12, Theme.FURNISHED to 18, Theme.OCCULT to 36, Theme.WARPED to 48)
    private val settings = DungeonSettings(1, 3, DungeonSize.SMALL, 1)

    @Test fun every_puzzle_room_can_be_played_through() {
        val broken = Broken("dungeon-puzzles")
        val only = System.getProperty("sweep.puzzle")
        val all = Rooms.all.filter { it.kind == RoomKind.PUZZLE && Puzzle.of(it) != null && (only == null || Puzzle.of(it)!!.name in only.split(',')) }
        val rooms = if (Sweep.full > 0) all.filterIndexed { i, _ -> Sweep.takes(i) } else all.filter { it.doors.size == 4 }.groupBy { Puzzle.of(it) }.entries.filterIndexed { i, _ -> i % 4 == 0 }.map { (_, l) -> l[l.size / 2] }
        val began = System.currentTimeMillis(); var played = 0
        for ((i, t) in rooms.withIndex()) {
            play(t, i, broken)
            if (++played % 25 == 0) { broken.write(); println("SWEEP $played of ${rooms.size} rooms, ${(System.currentTimeMillis() - began) / played} ms each") }
        }
        broken.write()
        assertTrue(broken.empty) { "$played rooms:\n$broken" }
    }

    /** A floor of [t]'s theme whose plan has a puzzle room of its shape, with [t] put in its place. */
    private fun play(t: RoomTemplate, i: Int, broken: Broken) {
        val z = Puzzle.of(t)!!
        val p = TestUtils.getMockPlayer("pzs-$i")
        p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.settings.isRunToggled = true
        val s = settings.copy(floor = depth.getValue(t.theme))
        var d: Dungeon? = null
        try {
            for (seed in i * 50L until i * 50L + 4000) {
                val layout = DungeonGenerator.generate(Floors.rules(s) { 99 }, seed)
                val room = layout.rooms.firstOrNull { r -> layout.role[r] == RoomRole.PUZZLE && t.turnsFor(layout.sides(r), entry(layout, r)) != null } ?: continue
                d = Dungeon(s, listOf(p), seed)
                @Suppress("UNCHECKED_CAST")
                (d.plan as MutableMap<Int, Placed>)[room] = Placed(t, t.turnsFor(layout.sides(room), entry(layout, room))!!)
                break
            }
            val dungeon = d ?: return broken.add("no floor has a room shaped for a template", "${t.x},${t.y} ${t.doors}")
            val room = dungeon.layout.rooms.first { dungeon.plan.getValue(it).template == t }
            dungeon.start(); dungeon.open(room)
            p.properties.teleportLocation = dungeon.front(room, entry(dungeon.layout, room)); TestUtils.advanceTicks(2, false)
            val h = DungeonHand(p, dungeon, room)
            fun at() = "${t.theme} ${t.x},${t.y} doors ${t.doors.joinToString("") { it.name.take(1) }} turned ${dungeon.plan.getValue(room).turns}"
            try {
                DungeonSolvers.solve(h)
                h.tick(3)
                if (!h.puzzle.solved && h.puzzle !is SleepingGuards) throw Stuck("every step done and it is not solved; last told ${h.said().takeLast(2)}")
                doors(h, broken, "$z") { at() }
            } catch (e: Stuck) { broken.add("$z: ${e.message}", at()) }
        } catch (e: Throwable) {
            broken.add("$z: ${e.javaClass.simpleName} ${e.message?.take(100)} at ${e.stackTrace.firstOrNull { "dungeoneering" in it.className || "Dungeon" in it.className }}", "${t.theme} ${t.x},${t.y}")
        } finally { d?.let { if (p in it.players) it.leave(p, false) }; p.close() }
    }

    private fun entry(l: DungeonLayout, r: Int) = Side.values().first { l.neighbour(r, it) == l.parent[r] }

    /** Every door on from the room, and the way in again, walked to from the way in and back. */
    private fun doors(h: DungeonHand, broken: Broken, z: String, at: () -> String) {
        val d = h.d; val room = h.room; val wayIn = entry(d.layout, room)
        // a lock or obstacle of the door's own is another rule's: every door on is open here
        val on = Side.values().filter { s -> d.layout.neighbour(room, s).let { it >= 0 && it in d.layout.rooms && d.layout.parent[it] == room } }
        val home = d.front(room, wayIn)
        for (side in on) {
            val beyond = d.layout.neighbour(room, side)
            if (d.layout.doors[beyond] != Door.Open) continue
            val door = d.door(room, side) ?: run { broken.add("$z: no door stands in a doorway on", "${at()} $side"); null } ?: continue
            if (!h.cross { h.reaches(d.door(room, side) ?: door) }) { broken.add("$z: a door on can't be walked to once solved", "${at()} $side from ${h.puzzle.local(h.p.location)}; crossings ${h.puzzle.locs(*Puzzle.values().flatMap { it.locs }.toIntArray()).filter { Sweep.options(it.definition.options).isNotEmpty() }.map { "${it.name} ${Sweep.options(it.definition.options)} ${h.puzzle.local(it.location)} ${h.reaches(it)}" }}"); continue }
            try {
                h.click(d.door(room, side)!!); if (beyond !in d.map.opened) h.click(d.door(room, side)!!)
                if (beyond !in d.map.opened) { broken.add("$z: a door on does not open once solved", "${at()} $side told ${h.said()}"); continue }
                h.click(d.door(room, side)!!)
                if (d.map.roomAt(h.p.location) != beyond) { broken.add("$z: a door on does not lead on", "${at()} $side, stands in ${d.map.roomAt(h.p.location)}"); continue }
                val back = d.door(beyond, side.opposite)
                if (back == null) { broken.add("$z: no door back", "${at()} $side"); continue }
                h.click(back)
                if (d.map.roomAt(h.p.location) != room) { broken.add("$z: the door back does not lead back", "${at()} $side"); continue }
            } catch (e: Stuck) { broken.add("$z: at a door on, ${e.message}", "${at()} $side"); continue }
            val exit = d.door(room, wayIn)!!
            if (!h.cross { h.reaches(exit) }) broken.add("$z: the way in can't be walked back to from a door on", "${at()} from $side, ${h.puzzle.local(h.p.location)}")
            h.p.location = home; h.tick()
        }
    }
}
