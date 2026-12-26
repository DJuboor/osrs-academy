package platform.bots.minigames.daemonheim

import content.minigame.dungeoneering.*
import core.api.amountInInventory
import core.api.getWorldTicks
import core.api.inInventory
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.daemonheim.DungeonWays.level

/**
 * How a companion works Daemonheim's puzzle rooms: from the room as it stands, the next thing to do, by the clicks, levels,
 * tools and rolls a player has. A puzzle of several trades is shared: each companion does the parts it has the level for and
 * hands on what the next part needs. One of a single trade, or of wits alone, takes one companion. What only an answer hidden
 * in the room would tell is found out as a player finds it out: the grooves are investigated, the inscription and the riddle
 * read first.
 */
internal object PuzzleHands {
    /** What a companion does next. */
    sealed class Move
    class Click(val on: Node, val option: String? = null) : Move()
    class Use(val item: Int, val on: Node) : Move()
    class Walk(val to: Location) : Move()
    /** Something with no click of its own (a menu's choice), done beside [at]. */
    class Act(val at: Node, val run: () -> Unit) : Move()
    class Give(val item: Int, val to: Player) : Move()
    /** Standing by; [soon] with an eye on every tick. */
    class Wait(val soon: Boolean = false) : Move()
    /** A move [DungeonWays] or the puzzle has already made. */
    object Made : Move()

    // ---- who can ----

    /** The trades [z] takes. */
    private fun trades(z: PuzzleRoom): List<Int> = when (z) {
        is SleepingGuards -> listOf(Skills.THIEVING)
        is CrystalPuzzle -> listOf(Skills.MAGIC)
        is FishingFerret -> listOf(Skills.FISHING, Skills.COOKING, Skills.RANGE)
        is ColouredRecess -> listOf(Skills.STRENGTH, Skills.HERBLORE)
        is ThreeStatueWeapon, is TenStatueWeapon -> listOf(Skills.MINING, Skills.CRAFTING)
        is LodestonePower, is AgilityMaze -> listOf(Skills.AGILITY)
        is HunterFerret -> listOf(Skills.HUNTER)
        is MagicalConstruct -> listOf(Skills.CRAFTING, Skills.RUNECRAFTING, Skills.MAGIC)
        is GrappleTightrope -> listOf(Skills.SMITHING, Skills.CRAFTING, Skills.RANGE)
        is WinchBridge -> listOf(Skills.SMITHING, Skills.CRAFTING, Skills.RANGE, Skills.STRENGTH)
        is Pondskaters -> listOf(Skills.FISHING)
        is UnhappyGhost -> listOf(Skills.CONSTRUCTION, Skills.THIEVING, Skills.PRAYER)
        is PlankBridge -> listOf(Skills.AGILITY, Skills.CONSTRUCTION)
        is StatueBridge -> listOf(Skills.MINING, Skills.CONSTRUCTION)
        is KeystoneBridge -> listOf(Skills.MINING, Skills.CRAFTING, Skills.CONSTRUCTION)
        is Hoardstalker -> listOf(Skills.THIEVING)
        is FlowerRoots -> listOf(Skills.WOODCUTTING, Skills.FARMING)
        is Poltergeist -> listOf(Skills.HERBLORE, Skills.PRAYER, Skills.FIREMAKING, Skills.THIEVING)
        else -> emptyList()
    }

    /** Puzzles one companion does from end to end: the far side of a gap, or a ferret to keep an eye on. */
    private fun alone(z: PuzzleRoom) = z is PlankBridge || z is FishingFerret || z is FlowerRoots

    /** The things [z] takes that a companion may not have, and how many. */
    private fun kit(z: PuzzleRoom): List<Pair<String, Int>> = when (z) {
        is Pondskaters -> listOf("Fly fishing rod" to 1)
        is FishingFerret -> listOf("Fly fishing rod" to 1, "Feather" to 1)
        is GrappleTightrope, is WinchBridge, is PlankBridge, is KeystoneBridge, is ThreeStatueWeapon, is TenStatueWeapon -> listOf("Hammer" to 1)
        is Poltergeist -> listOf("Tinderbox" to 1)
        else -> emptyList()
    }

    /** What [p] has yet to get from the start room for [z]. */
    fun wants(p: Player, z: PuzzleRoom): List<Pair<Int, Int>> = kit(z).map { (name, n) -> Supplies.byName.getValue(name) to n }
        .filter { (id, n) -> amountInInventory(p, id) < n }.map { (id, n) -> id to if (Item(id).definition.isStackable) FEATHERS else n }
    private const val FEATHERS = 40

    private fun cutter(z: PuzzleRoom, skill: Int) = when {
        skill == Skills.MINING -> GatherTool.PICKAXE
        skill == Skills.WOODCUTTING && z is FlowerRoots -> GatherTool.HATCHET
        else -> null
    }
    /** Whether [p] can do [z]'s part in [skill]: its level, and a pickaxe or hatchet it can use. */
    private fun can(p: Player, z: PuzzleRoom, skill: Int) = level(p, z, skill) && cutter(z, skill)?.let { it.best(p) != null } != false

    /** Whether [p] has a part in [z] that the companions on hand, [team], can do between them, or it alone. */
    fun able(p: Player, z: PuzzleRoom, team: List<Player>): Boolean {
        when (z) {
            is ToxinMaze -> return !z.solved || !z.opened && (z.expired() || z.party().all { it.isArtificial })
            is PortalMaze -> return minOf(z.pads.size, z.dungeon.players.size) <= team.size + z.party().count { !it.isArtificial }
            is IcyPadPuzzle, is SeekerSentinel, is ColouredBookcases, is SlidingStatues, is SuspiciousGrooves, is SlidingTiles, is ColouredFerrets -> return true
            is Hoardstalker -> if (!z.told && p.skills.getLevel(Skills.SUMMONING) <= 0) return false
            else -> if (trades(z).isEmpty()) return false
        }
        val all = trades(z)
        val masters = team.filter { q -> all.all { can(q, z, it) } }
        return if (masters.isNotEmpty() || alone(z)) p in masters else all.any { can(p, z, it) } && all.all { s -> team.any { can(it, z, s) } }
    }

    /** How many companions [z] keeps busy, [p] one of them. */
    fun hands(p: Player, z: PuzzleRoom): Int = when (z) {
        is PortalMaze -> z.pads.size
        is LodestonePower, is ToxinMaze -> 1
        else -> if (trades(z).all { can(p, z, it) }) 1 else 3
    }

    /** Moves before a companion gives [z] up for a while. */
    fun patience(z: PuzzleRoom): Int = when (z) {
        is ColouredFerrets -> 600
        is CrystalPuzzle -> 500
        is ColouredRecess, is FishingFerret, is SlidingStatues, is LodestonePower, is AgilityMaze, is FlowerRoots, is TenStatueWeapon, is HunterFerret, is Pondskaters -> 250
        else -> 120
    }

    // ---- the work ----

    /** [bot]'s next step at [z]: false when there is nothing for it to do here. */
    fun work(bot: MinigameBot, z: PuzzleRoom): Boolean {
        val d = z.dungeon; val p = bot.player
        val move = next(bot, z) ?: return false
        bot.closeInterfaces()
        when (move) {
            is Click -> if (move.on is Item && move.on !is core.game.node.item.GroundItem) click(bot, move.on, move.option) else DungeonWays.reach(bot, d, z.room, move.on) { click(bot, move.on, move.option) }
            is Use -> if (move.on is Item) DungeonWays.join(bot, move.item, move.on.id) else DungeonWays.reach(bot, d, z.room, move.on) { bot.useItemOn(move.item, move.on) }
            is Walk -> DungeonWays.go(bot, d, z.room, move.to)
            is Act -> if (bot.near(move.at.location, 1)) move.run() else DungeonWays.reach(bot, d, z.room, move.at) { bot.reachThen(move.at, move.run) }
            is Give -> if (bot.near(move.to.location, 1)) hand(p, move.to, move.item) else DungeonWays.go(bot, d, z.room, move.to.location)
            is Wait -> bot.task = "standing by a puzzle"
            Made -> {}
        }
        if ((move as? Wait)?.soon == true) bot.nextAct = getWorldTicks() + 1 else bot.acted(LOOK.random())
        return true
    }
    /** Ticks a companion looks at a puzzle between two moves, over its own reaction (ours). */
    val LOOK = 1..4

    private fun click(bot: MinigameBot, on: Node, option: String?) {
        if (on is core.game.node.item.GroundItem) { bot.pickUp(on); return }
        val o = option ?: (on as? Scenery)?.definition?.options?.firstOrNull { it != null && it != "null" }?.lowercase() ?: return
        bot.interact(on, o)
    }

    private fun hand(p: Player, to: Player, item: Int) {
        if (to.inventory.freeSlots() > 0 && p.inventory.remove(Item(item))) to.inventory.add(Item(item))
    }

    /** What [bot] carries that [z] gives once, laid down where it stands for whoever goes on with the room. */
    fun layDown(p: Player, z: PuzzleRoom) {
        if (z.solved || z.dungeon.map.roomAt(p.location) != z.room) return
        for (id in z.once) while (inInventory(p, id) && p.inventory.remove(Item(id))) DungeonDrops.place(id, 1, p.location)
    }

    private fun next(bot: MinigameBot, z: PuzzleRoom): Move? = Hand(bot, z).run {
        when (z) {
            is IcyPadPuzzle -> ice(z)
            is SeekerSentinel -> sneak(z)
            is SleepingGuards -> guards(z)
            is ColouredBookcases -> books(z)
            is PortalMaze -> portals(z)
            is ToxinMaze -> toxin(z)
            is CrystalPuzzle -> crystal(z)
            is SlidingStatues -> statues(z)
            is SuspiciousGrooves -> grooves(z)
            is FishingFerret -> ferret(z)
            is SlidingTiles -> z.walk.lastOrNull()?.let { z.slots[it] }?.let { Click(it, "move") }
            is ColouredRecess -> recess(z)
            is ThreeStatueWeapon -> weapons(listOf(z.statues[z.unarmed] to z.unarmed)) { n, _ -> z.arm(p, n) }
            is TenStatueWeapon -> weapons((0 until 5).filter { z.given[it] < 0 }.map { z.unarmed[it] to StoneWeapons.beats(z.weapons[it]) }) { n, w -> z.arm(p, z.unarmed.indexOf(n), w) }
            is LodestonePower -> (Dg.obj(LodestonePower.CRYSTAL)).let { c -> if (has(c)) loc(LodestonePower.LODESTONE)?.let { Click(it, "unlock") } else take(c) }
            is AgilityMaze -> traps(z)
            is HunterFerret -> hunt(z)
            is MagicalConstruct -> construct(z)
            is GrappleTightrope -> hook { loc(GrappleTightrope.CHASM)?.let { Click(it, "grapple") } }
            is WinchBridge -> if (z.hooked) (if (can(Skills.STRENGTH)) loc(WinchBridge.WINCH)?.let { Click(it, "operate") } else Wait()) else hook { loc(WinchBridge.BRIDGE)?.let { Click(it, "grapple") } }
            is Pondskaters -> skaters(z)
            is UnhappyGhost -> tomb()
            is PlankBridge -> if (amountInInventory(p, Dg.obj634(PlankBridge.PLANK)) >= PlankBridge.PLANKS) loc(PlankBridge.BRIDGE)?.let { Click(it, "repair") } else loc(PlankBridge.CRATE)?.let { Click(it) }
            is StatueBridge -> statueBridge(z)
            is KeystoneBridge -> chain(Dg.obj634(KeystoneBridge.KEYSTONE) to Skills.CONSTRUCTION, { loc(KeystoneBridge.BRIDGE)?.let { Click(it) } }) {
                chain(Dg.obj634(KeystoneBridge.ROCK_OBJ) to Skills.CRAFTING, { Click(pack(Dg.obj634(KeystoneBridge.ROCK_OBJ))!!, "carve") }) { gather(Skills.MINING, KeystoneBridge.ROCK) }
            }
            is Hoardstalker -> hoard(z)
            is FlowerRoots -> flowers(z)
            is Poltergeist -> tombHerbs(z)
            is ColouredFerrets -> herd(z)
            else -> null
        }
    }

    private const val ASKED = "dg:asked"
    private const val HID = "dg:hid"

    /** One companion at one puzzle: what it holds, sees and can do. */
    private class Hand(val bot: MinigameBot, val z: PuzzleRoom) {
        val p: Player = bot.player
        /** The companions at this puzzle in the room, in party order. */
        val team: List<Player> = z.dungeon.players.filter { q -> q.isArtificial && z.dungeon.map.roomAt(q.location) == z.room &&
            (q === p || DaemonheimBots.bots.firstOrNull { it.player === q }?.let { DungeonExplorer.goal(it) }?.let { it.kind == DungeonExplorer.Kind.PUZZLE && it.room == z.room } == true) }
        val ground by lazy { DungeonWays.area(z.dungeon, z.room, p.location) }

        fun has(id: Int) = inInventory(p, id)
        fun pack(id: Int): Item? = p.inventory.toArray().firstOrNull { it != null && it.id == id }
        fun held(id: Int) = team.sumOf { amountInInventory(it, id) }
        fun can(skill: Int) = can(p, z, skill)
        /** The one of the team whose part [skill] is: the first who can. */
        fun master(skill: Int): Player? = team.firstOrNull { can(it, z, skill) }
        fun here(): Pair<Int, Int>? = z.local(p.location)
        fun tile(t: Pair<Int, Int>) = z.tile(t.first, t.second)

        /** The nearest of the room's locs of [ids] that can be clicked, one that can be walked up to before the rest. */
        fun loc(vararg ids: Int): Scenery? = z.locs(*ids).filter { it.isRenderable }.sortedBy { it.location.getDistance(p.location) }.let { all -> all.firstOrNull(::reached) ?: all.firstOrNull() }
        fun reached(n: Node) = core.game.world.map.path.Pathfinder.find(p.location, n).let { it.isSuccessful && !it.isMoveNear }
        fun lying(id: Int) = GroundItemManager.getItems().filter { it.id == id && it.isActive && !it.isRemoved && z.dungeon.map.roomAt(it.location) == z.room }.minByOrNull { it.location.getDistance(p.location) }
        fun take(id: Int): Move? = lying(id)?.let { Click(it) } ?: Wait().takeIf { held(id) > 0 }

        /** [thing]'s id and the trade it is worked by: with it in the pack, [use] it or hand it to one who can; else [make] it, unless one of the team has it. */
        fun chain(thing: Pair<Int, Int>, use: () -> Move?, make: () -> Move?): Move? {
            val (id, skill) = thing
            if (has(id)) return if (can(skill)) use() else master(skill)?.let { Give(id, it) } ?: Wait()
            lying(id)?.let { return Click(it) }
            return if (held(id) > 0) Wait() else make()
        }
        /** A thing taken from the room's own [ids], by one of the team at a time. */
        fun gather(skill: Int, vararg ids: Int): Move? = if (master(skill) === p) loc(*ids)?.let { Click(it) } else Wait()

        // ---- wits ----

        fun ice(z: IcyPadPuzzle): Move? {
            val left = z.pads.filterIndexed { k, _ -> !z.down[k] }
            return if (DungeonWays.slide(bot, z) { stops -> stops.firstOrNull { it in left } } == DungeonWays.Going.NO_WAY) null else Made // the nearest: they come by the slides they take
        }

        /** Past the sentinel to a far door's alcove: out of this one only while no spawn looks along the first of the way. */
        fun sneak(z: SeekerSentinel): Move? {
            val far = z.dungeon.plan.getValue(z.room).template.doors.filter { it != Side.SOUTH }.flatMap { SeekerSentinel.ALCOVES.getValue(it) }.map(::tile)
            val to = far.filter { it in ground }.minByOrNull { it.getDistance(p.location) } ?: return null
            if (!z.hidden(p)) return Walk(to)
            if (p.skills.lifepoints * 2 < p.skills.maximumLifepoints) return Wait()
            val at = here() ?: return null
            val near = z.spawns.any { s -> !s.subdued && z.local(s.npc.location)?.let { maxOf(Math.abs(it.first - at.first), Math.abs(it.second - at.second)) <= SeekerSentinel.SIGHT + 2 } == true }
            // the four walk evenly round, so one may always be near: after a while it takes its chance, as a player would
            val since = (bot.memory[HID] as? Pair<*, *>)?.takeIf { it.first === z }?.second as? Int ?: getWorldTicks().also { bot.memory[HID] = z to it }
            if (near && getWorldTicks() - since < 50) return Wait(soon = true)
            bot.memory.remove(HID)
            return Walk(to)
        }

        fun guards(z: SleepingGuards): Move? {
            val key = Dg.obj(SleepingGuards.KEY); val d = z.dungeon
            if (has(key)) {
                val (side, _) = Side.values().map { it to d.layout.neighbour(z.room, it) }.firstOrNull { (_, r) -> r >= 0 && r in d.layout.rooms && d.layout.parent[r] == z.room } ?: return null
                val front = d.front(z.room, side)
                if (!DungeonWays.there(bot, d, z.room, front, 1)) return Walk(front)
                val door = d.door(z.room, side) ?: return null
                return Click(door, door.definition.options.firstOrNull { it != null && it.lowercase() in DungeonListeners.DOOR_OPTIONS }?.lowercase() ?: return null)
            }
            lying(key)?.let { return Click(it) }
            if (z.awake || held(key) > 0) return Wait()
            return z.guards.filter { it.hasKey && reached(it.npc) }.minByOrNull { it.npc.location.getDistance(p.location) }?.let { Click(it.npc, "take-key") }
        }

        fun books(z: ColouredBookcases): Move? {
            fun home(b: List<Int>, c: Int) = z.colour[b[c]] == c
            fun swap(b: List<Int>, k: Int) = b.indices.map { c -> if (home(b, c)) b[c] else when (b[c]) { k -> k + 1; k + 1 -> k; else -> b[c] } }
            val start = z.book.toList(); val by = hashMapOf<List<Int>, Pair<List<Int>, Int>?>(start to null)
            val end = search(start, { b -> (0..3).all { home(b, it) } }) { b -> (0..2).mapNotNull { k -> swap(b, k).takeIf { it !in by }?.also { by[it] = b to k } } } ?: return null
            // the first throw of the fewest, and every case not in it turned from its neighbours
            val throws = generateSequence(by[end]) { by[it.first] }.toList().lastOrNull()?.second ?: -1
            val want = BooleanArray(4) { if (it == throws) true else if (it == throws + 1 && throws >= 0) false else it > throws }
            val k = (0..3).filter { z.north[it] != want[it] }.minByOrNull { if (it == throws || it == throws + 1) 1 else 0 } ?: return Wait()
            return z.locs(*ColouredBookcases.ROTATING.toIntArray()).firstOrNull { z.local(it.location) == z.cases[k] }?.let { Click(it, "rotate") }
        }

        fun portals(z: PortalMaze): Move? {
            val cell = here()?.let { (x, y) -> z.cell(x, y) } ?: return null
            if (cell != PortalMaze.CENTRE) {
                val next = z.portals.filter { cell in it.sides || cell == PortalMaze.ENTRY && -1 in it.sides || cell == -1 && PortalMaze.ENTRY in it.sides }.minByOrNull { z.hops(it.to) ?: 99 } ?: return null
                return z.locs(PortalMaze.OUTER, PortalMaze.INNER).firstOrNull { z.local(it.location) == next.at }?.let { Click(it, "enter") }
            }
            val pads = z.pads.map(::tile)
            if (p.location in pads) return Wait()
            val taken = z.party().filter { it !== p }.map { it.location }
            return pads.firstOrNull { it !in taken }?.let { Walk(it) } ?: Wait()
        }

        /** The switch, a person there given the first go; then the chest in the middle, theirs to race for while there is time. */
        fun toxin(z: ToxinMaze): Move? {
            if (z.pulledAt >= 0) return loc(ToxinMaze.CHEST)?.let { Click(it, "open") }
            val since = bot.memory[ASKED] as? Pair<*, *>
            if (z.party().any { !it.isArtificial }) {
                if (since?.first !== z) { bot.memory[ASKED] = z to getWorldTicks(); return Wait() }
                if (getWorldTicks() - since.second as Int <= LEAVE) return Wait()
            }
            return loc(ToxinMaze.SWITCH)?.let { Click(it, "pull") }
        }

        /** Each colour's light in turn: onto its pad as it comes to the large crystal, and off again if that was not the moment. */
        fun crystal(z: CrystalPuzzle): Move? {
            val taken = z.party().filter { it !== p }.map { it.location }
            for (c in 0 until 4) if (!z.active[c]) { if (master(Skills.MAGIC) === p) return loc(CrystalPuzzle.LODESTONE_OFF[c])?.let { Click(it, "power-up") } }
            val c = (0 until 4).firstOrNull { !z.held[it] && z.active[it] && tile(CrystalPuzzle.PLATE[it]) !in taken } ?: return Wait()
            val pad = CrystalPuzzle.PLATE[c]; val step = CrystalPuzzle.STEP[c]
            val by = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).filter { it != step }.map { (dx, dy) -> tile(pad.first + dx to pad.second + dy) }.filter { it in ground }
            if (p.location !in by) return by.minByOrNull { it.getDistance(p.location) }?.let { Walk(it) }
            val left = Math.abs(CrystalPuzzle.CENTRE.first - z.light[c].first) + Math.abs(CrystalPuzzle.CENTRE.second - z.light[c].second)
            if (left != 0) return Wait(soon = true)
            bot.walkTo(tile(pad))
            return Made
        }

        fun statues(z: SlidingStatues): Move? {
            for (first in listOf(0, 2)) {
                val sq = SlidingStatues.MOVABLE[first / 2]
                fun inside(t: Pair<Int, Int>) = t.first in sq.first until sq.first + 5 && t.second in sq.second until sq.second + 5
                val goal = listOf(first, first + 1).map { z.fixed[it].first to z.fixed[it].second - 7 }; val start = listOf(z.movable[first], z.movable[first + 1])
                if (start == goal) continue
                val by = hashMapOf<List<Pair<Int, Int>>, Triple<List<Pair<Int, Int>>, Int, Pair<Int, Int>>?>(start to null)
                search(start, { it == goal }) { at ->
                    (0..1).flatMap { k -> SIDES.mapNotNull { (dx, dy) ->
                        val me = at[k]; val to = me.first + dx to me.second + dy; val stand = me.first - dx to me.second - dy
                        if (!inside(to) || to == at[1 - k] || stand == at[1 - k] || stand.first !in 1..14 || stand.second !in 1..14) return@mapNotNull null
                        (if (k == 0) listOf(to, at[1]) else listOf(at[0], to)).takeIf { it !in by }?.also { by[it] = Triple(at, k, dx to dy) }
                    } }
                } ?: return null
                val (_, k, dir) = generateSequence(by[goal]) { by[it.first] }.last()
                val (x, y) = z.movable[first + k]
                val stand = tile(x - dir.first to y - dir.second)
                return if (p.location == stand) Click(z.npcs[4 + first + k], "push") else Walk(stand)
            }
            return null
        }

        /** Each row's sets are investigated until one is known safe, then stepped onto; one without the option is tried on foot. */
        fun grooves(z: SuspiciousGrooves): Move? {
            val y = here()?.second ?: return null
            val r = (0 until 3).firstOrNull { 3 + 2 * it > y } ?: return null
            val known = (0 until 4).associateWith { z.told[r to it] }
            val c = known.entries.firstOrNull { it.value == true }?.key ?: known.filterValues { it == null }.keys.minByOrNull { Math.abs(6 + it - (here()!!.first)) } ?: return null
            val stand = tile(6 + c to 2 + 2 * r)
            if (p.location != stand) return Walk(stand)
            val s = loc(SuspiciousGrooves.GROOVES[4 * r + c]) ?: return null
            val sure = known[c] == true || known.values.count { it == false } == 3
            val look = s.definition.options.any { it.equals("investigate", true) }
            return Click(s, if (sure || !look) "step-onto" else "investigate")
        }

        fun herd(z: ColouredFerrets): Move? {
            val best = (0 until 5).filter { !z.home[it] }.mapNotNull { k ->
                val others = z.at.filterIndexed { i, _ -> i != k }
                val free = { t: Pair<Int, Int> -> z.free(t) && t !in others }
                val by = hashMapOf<Pair<Int, Int>, Pair<Pair<Int, Int>, Pair<Int, Int>>?>(z.at[k] to null)
                val end = search(z.at[k], { it == z.plates[k] }) { at ->
                    (-2..2).flatMap { dx -> (-2..2).mapNotNull { dy ->
                        val from = at.first + dx to at.second + dy
                        if (from == at || !free(from) || tile(from) !in ground) return@mapNotNull null
                        val run = ColouredFerrets.path(at, from, 2, free = free)
                        val to = if (z.plates[k] in run) z.plates[k] else run.lastOrNull() ?: return@mapNotNull null
                        to.takeIf { it !in by }?.also { by[it] = at to from }
                    } }
                } ?: return@mapNotNull null
                val steps = generateSequence(by[end]) { by[it.first] }.toList()
                steps.size to (steps.lastOrNull()?.second ?: return@mapNotNull null)
            }.minByOrNull { (n, from) -> n * 20 + tile(from).getDistance(p.location) } ?: return z.ferrets[(0 until 5).filter { !z.home[it] }.randomOrNull() ?: return null].let { Click(it, "scare") }
            val stand = tile(best.second)
            return if (p.location == stand) Wait(soon = true) else Walk(stand)
        }

        /** Breadth first from [start] to where [done]; [on] gives each step's new ends once. */
        fun <T> search(start: T, done: (T) -> Boolean, on: (T) -> List<T>): T? {
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) { val at = queue.removeFirst(); if (done(at)) return at; queue += on(at) }
            return null
        }

        // ---- trades ----

        fun ferret(z: FishingFerret): Move? {
            if (z.fish.isNotEmpty() || z.ferret.walkingQueue.isMoving) return Wait()
            val vile = Dg.obj(FishingFerret.VILE_FISH); val raw = Dg.obj(FishingFerret.RAW_VILE_FISH)
            if (!has(vile)) return if (has(raw)) loc(FishingFerret.FIRE)?.let { Use(raw, it) } else loc(FishingFerret.SPOT)?.let { Click(it, "fish") }
            val by = hashMapOf<Pair<Int, Int>, Pair<Int, Int>?>(z.at to null)
            search(z.at, { it == z.plate }) { a -> (-1..1).flatMap { dx -> (-1..1).mapNotNull { dy -> (a.first + dx to a.second + dy).takeIf { it in z.island && it !in z.holes && it !in by }?.also { by[it] = a } } } } ?: return null
            // as far along the way as it runs straight, as the ferret does: on the diagonal and then along
            val way = generateSequence(z.plate) { by[it] }.toList().dropLast(1)
            val to = way.firstOrNull { t -> straight(z.at, t).none { it in z.holes || it !in z.island } } ?: way.last()
            val s = tile(to).let { l -> listOf(FishingFerret.TILE, FishingFerret.PLATE).firstNotNullOfOrNull { RegionManager.getObject(l.x, l.y, l.z, z.loc(it)) } } ?: return null
            bot.useItemOn(vile, s) // thrown from where it stands
            return Made
        }
        private fun straight(a: Pair<Int, Int>, b: Pair<Int, Int>) = generateSequence(a) { (x, y) -> if (x to y == b) null else x + Integer.signum(b.first - x) to y + Integer.signum(b.second - y) }.toList()

        fun recess(z: ColouredRecess): Move? {
            val at = z.blocks.map { z.local(it.location) ?: return Wait() }
            // the blocks coloured already go to their colours' recesses; the rest stay on the one they are on, or take what is left
            val want = IntArray(4) { z.colour[it] }
            for (b in 0 until 4) if (want[b] < 0) ColouredRecess.RECESSES.indexOf(at[b]).let { if (it >= 0 && it !in want) want[b] = it }
            for (b in 0 until 4) if (want[b] < 0) want[b] = (0 until 4).first { it !in want }
            if (can(Skills.HERBLORE)) {
                val plain = (0 until 4).filter { z.colour[it] < 0 }
                plain.firstOrNull { has(Dg.obj634(ColouredRecess.VIALS[want[it]])) }?.let { return Use(Dg.obj634(ColouredRecess.VIALS[want[it]]), z.blocks[it]) }
                // coloured once every block is home: until then which goes where may change
                if ((0 until 4).all { at[it] == ColouredRecess.RECESSES[want[it]] } && master(Skills.HERBLORE) === p)
                    plain.firstOrNull()?.let { b -> return loc(ColouredRecess.SHELVES)?.let { Act(it) { z.takeVial(p, want[b]) } } }
            }
            if (master(Skills.STRENGTH) !== p) return Wait()
            for (b in 0 until 4) {
                val goal = ColouredRecess.RECESSES[want[b]]; val n = z.blocks[b]
                if (at[b] == goal) continue
                fun shut(t: Pair<Int, Int>) = tile(t).let { it != n.location && RegionManager.isClipped(it) }
                val by = hashMapOf<Pair<Int, Int>, Triple<Pair<Int, Int>, Pair<Int, Int>, Boolean>?>(at[b] to null)
                search(at[b], { it == goal }) { a -> SIDES.flatMap { (dx, dy) -> listOf(true, false).mapNotNull { push ->
                    val stand = a.first - dx to a.second - dy
                    val to = if (push) a.first + dx to a.second + dy else stand
                    val after = if (push) a else a.first - 2 * dx to a.second - 2 * dy
                    if (to.first !in 4..11 || to.second !in 4..11 || shut(stand) || shut(to) || shut(after)) null else to.takeIf { it !in by }?.also { by[it] = Triple(a, stand, push) }
                } } } ?: continue
                val (_, stand, push) = generateSequence(by[goal]) { by[it.first] }.last()
                return if (p.location == tile(stand)) Click(n, if (push) "push" else "pull") else Walk(tile(stand))
            }
            return Wait()
        }

        /** Each of [unarmed] and the weapon it is to have: the wall mined, the block carved, the statue armed by [arm]. */
        fun weapons(unarmed: List<Pair<NPC, Int>>, arm: (NPC, Int) -> Unit): Move? {
            val block = Dg.obj(StoneWeapons.BLOCK); val chisel = Dg.obj(StoneWeapons.CHISEL)
            unarmed.firstOrNull { (_, w) -> has(Dg.obj(StoneWeapons.WEAPONS[w])) }?.let { (n, w) -> return Act(n) { arm(n, w) } }
            val spare = StoneWeapons.WEAPONS.map { held(Dg.obj(it)) }.toIntArray()
            val left = unarmed.map { it.second }.filter { w -> if (spare[w] > 0) { spare[w]--; false } else true }
            val w = left.firstOrNull() ?: return Wait()
            if (can(Skills.CRAFTING) && master(Skills.CRAFTING) === p && !has(chisel)) return take(chisel)
            return chain(block to Skills.CRAFTING, { if (has(chisel)) { StoneWeapons.carve(p, w); Made } else master(Skills.CRAFTING)?.let { Give(block, it) } }) { gather(Skills.MINING, StoneWeapons.WALL) }
        }

        fun traps(z: AgilityMaze): Move? {
            val passed = z.passed[p].orEmpty()
            if (AgilityMaze.GROOVES !in passed) return loc(AgilityMaze.GROOVES)?.let { Click(it, "step-onto") }
            fun next(on: Set<Location>) = AgilityMaze.TRAPS.filter { it !in passed }.flatMap { t -> z.locs(t).flatMap { DungeonWays.into(it, on) } }
            // the blades can be walked through, so their own tiles are ground: off them first, then in again
            val (into, from) = next(ground).ifEmpty { null }?.random() ?: run {
                val hop = DungeonWays.first(p, z.dungeon, z.room, ground) { next(it).isNotEmpty() } ?: return null
                if (hop.stand != null && p.location != hop.stand) bot.walkTo(hop.stand) else hop.take(bot)
                return Made
            }
            bot.walkTo(if (p.location == from) into else from)
            return Made
        }

        fun hunt(z: HunterFerret): Move? {
            z.locs(HunterFerret.SPRUNG).firstOrNull()?.let { return Click(it) }
            val trap = Dg.obj(HunterFerret.TRAP_OBJ); val logs = Dg.obj(HunterFerret.LOGS)
            if (has(trap)) return if (RegionManager.getObject(p.location.x, p.location.y, p.location.z, type = 10) == null) Click(pack(trap)!!, "lay") else Walk(tile(z.at))
            if (Dg.hasTool(p, Crafts.KNIFE) && z.locs(HunterFerret.TRAP).size < 3) {
                if (has(logs)) return Click(pack(logs)!!, "make-trap")
                if (can(p, z, Skills.WOODCUTTING) && GatherTool.HATCHET.best(p) != null) loc(HunterFerret.BRANCHES)?.let { return Click(it) }
            }
            return Click(z.ferret, "catch")
        }

        fun construct(z: MagicalConstruct): Move? {
            if (z.repaired) return if (can(Skills.MAGIC)) Click(z.construct, "charge") else Wait()
            val chisel = Dg.obj(StoneWeapons.CHISEL); val lump = Dg.obj(MagicalConstruct.LUMP); val made = Dg.obj(MagicalConstruct.UNIMBUED + z.part); val part = Dg.obj(MagicalConstruct.IMBUED[z.part])
            if (has(part)) return Click(z.construct, "repair")
            return chain(made to Skills.RUNECRAFTING, { Click(pack(made)!!, "imbue") }) {
                if (held(part) > 0 || master(Skills.CRAFTING) !== p) Wait()
                else if (!has(chisel)) take(chisel)
                else if (has(lump)) { z.carve(p, z.part); Made }
                else loc(MagicalConstruct.CRATE)?.let { Click(it) }
            }
        }

        /** The climbing hook: its head and its rope, each by who has the trade, tied together by who will [fire] it. */
        fun hook(fire: () -> Move?): Move? {
            val broken = Dg.obj634(HookRoom.BROKEN_HEAD); val head = Dg.obj634(HookRoom.HEAD); val corn = Dg.obj634(HookRoom.MEATCORN); val rope = Dg.obj634(HookRoom.ROPE); val hook = Dg.obj634(HookRoom.HOOK)
            val archer = master(Skills.RANGE) ?: return Wait()
            for (part in listOf(hook, head, rope)) if (has(part) && archer !== p) return Give(part, archer)
            if (has(hook)) return fire()
            if (held(hook) > 0) return Wait()
            if (has(head) && has(rope)) return Use(head, pack(rope)!!)
            if (master(Skills.SMITHING) === p && held(head) == 0) return if (has(broken)) loc(HookRoom.ANVIL)?.let { Click(it) } else loc(HookRoom.HEADS, HookRoom.CRATE, HookRoom.CRATE2)?.let { Click(it) }
            if (master(Skills.CRAFTING) === p && held(rope) == 0) return if (has(corn)) loc(HookRoom.WHEEL)?.let { Use(corn, it) } else loc(HookRoom.STASH, HookRoom.STASH_WINCH)?.let { Click(it) }
            return Wait()
        }

        /** The key's skater, from the ledge it swims nearest. */
        fun skaters(z: Pondskaters): Move? {
            val key = z.skaters.firstOrNull() ?: return null
            if (p.location.getDistance(key.location) <= Pondskaters.CATCH_RANGE) { bot.interact(key, "catch"); return Made } // from where it stands
            val to = ground.minByOrNull { it.getDistance(key.location) * 100 + it.getDistance(p.location) } ?: return null
            return if (p.location == to || z.gathered) Wait(soon = true) else Walk(to)
        }

        fun tomb(): Move? {
            val ring = Dg.obj634(UnhappyGhost.RING)
            if (has(ring)) loc(UnhappyGhost.BOX)?.let { return Click(it) }
            lying(ring)?.let { return Click(it) }
            if (can(Skills.CONSTRUCTION)) loc(UnhappyGhost.POT, UnhappyGhost.PILLAR)?.let { return Click(it) }
            if (can(Skills.THIEVING)) loc(UnhappyGhost.COFFIN)?.let { return Click(it) }
            if (can(Skills.PRAYER)) loc(UnhappyGhost.COFFIN_OPEN)?.let { return Click(it) }
            return Wait()
        }

        fun statueBridge(z: StatueBridge): Move? {
            val n = z.statue ?: return chain(Dg.obj634(StatueBridge.LUMP) to Skills.CONSTRUCTION, { loc(StatueBridge.BROKEN)?.let { Click(it) } }) { gather(Skills.MINING, StatueBridge.ROCK) }
            val at = z.local(n.location) ?: return Wait()
            val plate = z.locs(StatueBridge.PLATE).mapNotNull { z.local(it.location) }.firstOrNull { Math.abs(it.first - at.first) + Math.abs(it.second - at.second) == 1 } ?: return null
            if (team.first() !== p) return Wait()
            val stand = tile(2 * at.first - plate.first to 2 * at.second - plate.second)
            return if (p.location == stand) Click(n, "push") else Walk(stand)
        }

        fun hoard(z: Hoardstalker): Move? {
            if (!z.told) return Click(z.stalker, "talk-to")
            z.riddle.objs.map { Dg.obj(it) }.firstOrNull(::has)?.let { return Use(it, z.stalker) }
            lying(Dg.obj(z.riddle.objs[0]))?.let { return Click(it) }
            return (z.barrel?.let { b -> z.locs(Hoardstalker.FOOD_BARREL).firstOrNull { z.local(it.location) == b } } ?: loc(Hoardstalker.CHEST))?.let { Click(it) }
        }

        fun flowers(z: FlowerRoots): Move? {
            fun at(l: Location) = core.api.getScenery(l)?.takeIf { s -> s.definition.options.any { it != null && it != "null" } }
            at(z.big.at)?.takeIf(::reached)?.let { return Click(it) }
            // the small ones of the big one's colour, once they have turned to it
            return z.plants.filter { it.kind != 0 && it.colour == z.big.colour }.mapNotNull { at(it.at) }.filter(::reached).minByOrNull { it.location.getDistance(p.location) }?.let { Click(it) } ?: Wait(soon = true)
        }

        fun tombHerbs(z: Poltergeist): Move? {
            val herb = Dg.obj634(z.herb.obj); val blessed = Dg.obj634(Poltergeist.CONSECRATED)
            if (z.lit == 4) return if (can(Skills.THIEVING)) loc(Poltergeist.SARCOPHAGUS)?.let { Click(it, "open") } else Wait()
            if (can(Skills.FIREMAKING)) loc(Poltergeist.CENSER_FULL)?.let { return Click(it, "light") }
            if (has(blessed)) return loc(Poltergeist.CENSER)?.let { Use(blessed, it) }
            if (has(herb)) return if (can(Skills.PRAYER)) Click(pack(herb)!!, "consecrate") else master(Skills.PRAYER)?.let { Give(herb, it) }
            (lying(herb) ?: lying(blessed))?.let { return Click(it) }
            if (master(Skills.HERBLORE) !== p || held(herb) + held(blessed) + z.locs(Poltergeist.CENSER_FULL).size + z.lit >= Poltergeist.HERBS_IN_PATCH) return Wait()
            if ((bot.memory[ASKED] as? Pair<*, *>)?.first !== z) {
                val tomb = loc(Poltergeist.SARCOPHAGUS) ?: return null
                return Act(tomb) { bot.memory[ASKED] = z to getWorldTicks(); z.read(p) }
            }
            return loc(Poltergeist.PATCH)?.let { Act(it) { z.take(p, z.herb) } }
        }
    }

    private val SIDES = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    /** Ticks a person in the toxin maze has its switch to themselves (ours). */
    private const val LEAVE = 50
}
