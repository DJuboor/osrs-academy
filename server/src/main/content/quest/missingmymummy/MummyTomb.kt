package content.quest.missingmymummy

import content.quest.missingmymummy.MissingMyMummy.Companion as Q
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The mastaba's tomb level, 575's square 5963, as the player's own copy: the floor puzzle laid afresh on each visit,
 * the burial chamber as far as the player has restored it, the jars and the mummy not yet found, the shrine of
 * Tumeken with its sconces and shadows, and the Pharaoh Queen once she is three quarters whole.
 */
object MummyTomb {
    const val SQUARE = 5963
    private const val SRC_X = 1472
    private const val SRC_Y = 4800
    private const val ATTR_RUN = "mummy:tomb"
    private const val ATTR_NOTED = "/save:mummy:noted"   // bits: colours stepped on (0-3), traps sprung (4-7)
    private const val LOGOUT = "mummy-tomb"

    private fun at(x: Int, y: Int) = Location.create(x, y, 0)

    val ARRIVE = at(1491, 4851)
    val STAIRS_UP_AT = at(1491, 4853)
    val HOLE_AT = at(1527, 4831)
    val HOLE_ARRIVE = at(1526, 4831)
    /** The floor puzzle: twelve by twelve, crossed from the north (y 4837) to the burial chamber (y 4824). */
    val PUZZLE = ZoneBorders(1486, 4825, 1497, 4836)
    val SARCOPHAGUS_AT = at(1490, 4812)
    val SHELVES_AT = at(1484, 4813)
    val CHAIR_AT = at(1489, 4814)
    val TABLE_AT = at(1489, 4812)
    val JUG_AT = at(1495, 4813)
    val POT_AT = at(1495, 4814)
    val STATUE_BASE_AT = at(1495, 4812)
    val STATUES_AT = mapOf(60121 to at(1488, 4817), 60122 to at(1487, 4809), 60123 to at(1490, 4809), 60124 to at(1495, 4817), 60126 to at(1493, 4809))
    val IMAGE_AT = at(1515, 4812)
    /** The sconces in the order they must be lit: south, north, west, east (Magic 20, 25, 30, 35). */
    val SCONCES = listOf(at(1515, 4808), at(1515, 4816), at(1511, 4812), at(1519, 4812))
    val SHADOW_AT = at(1515, 4810)
    val QUEEN_AT = at(1492, 4811)
    /** The three jars and the handless mummy, down the west and east passages. */
    val FINDS = listOf(MummyIds.CANOPIC_JARS[1] to at(1488, 4846), MummyIds.CANOPIC_JARS[2] to at(1512, 4848),
        MummyIds.CANOPIC_JARS[3] to at(1520, 4851), MummyIds.MUMMY_NO_HAND to at(1481, 4850))
    val SCARABS = listOf(at(1484, 4848), at(1516, 4845), at(1522, 4840))

    /** Puzzle colours, in the tiles' and blocks' id order. Stepping on one raises the [raises] colour. */
    enum class Colour { BLUE, RED, GREEN, YELLOW;
        val tile get() = MummyIds.TILE_BLUE + ordinal
        val block get() = MummyIds.BLOCK_BLUE + ordinal
        val raises get() = values()[(ordinal + 1) % 4]
        val word get() = name.lowercase()
        /** From this colour onto [to] springs a trap: green to red, red to blue, blue to yellow, yellow to green. */
        fun trap(to: Colour) = (this == GREEN && to == RED) || (this == RED && to == BLUE) || (this == BLUE && to == YELLOW) || (this == YELLOW && to == GREEN)
    }

    class Run(val base: Location) {
        val grid = Array(12) { arrayOfNulls<Colour>(12) }
        var raised: Colour? = null
        var last: Colour? = null
        var shadow: NPC? = null
        var queen: NPC? = null
        val npcs = ArrayList<NPC>()
        val finds = ArrayList<GroundItem>()
        fun local(x: Int, y: Int): Location = base.transform(x - SRC_X, y - SRC_Y, 0)
        fun local(src: Location): Location = local(src.x, src.y)
        fun source(loc: Location): Location = Location.create(loc.x - base.x + SRC_X, loc.y - base.y + SRC_Y, loc.z)
        fun colourAt(src: Location): Colour? = if (PUZZLE.insideBorder(src)) grid[src.x - PUZZLE.southWestX][src.y - PUZZLE.southWestY] else null
    }

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)

    private var zoneConfigured = false

    // ---- in and out ----

    fun enter(player: Player, at: Location = ARRIVE) {
        end(player)
        val region = DynamicRegion.create(SQUARE)
        if (!zoneConfigured) { ZoneBuilder.configure(TombZone); zoneConfigured = true }
        TombZone.registerRegion(region.id)
        val run = Run(region.baseLocation)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> end(p); p.location = MummyIds.BELOW_STAIRS_DOWN }
        layPuzzle(run)
        dress(player, run)
        teleport(player, run.local(at))
    }

    fun end(player: Player) {
        val run = current(player) ?: return
        removeAttribute(player, ATTR_RUN)
        clearLogoutListener(player, LOGOUT)
        run.npcs.forEach { if (it.isActive) it.clear() }
        run.finds.forEach { if (it.isActive) GroundItemManager.destroy(it) }
    }

    fun upStairs(player: Player) {
        end(player)
        teleport(player, MummyIds.BELOW_STAIRS_DOWN)
    }

    fun intoPit(player: Player) {
        end(player)
        teleport(player, MummyIds.PIT_ARRIVE)
    }

    // ---- the floor puzzle ----

    /**
     * A fresh floor: one safe pairing (blue with green, or red with yellow) runs unbroken from the north edge to the
     * south, wandering sideways now and then; every other tile is any colour.
     */
    fun newGrid(rng: java.util.Random = java.util.Random()): Array<Array<Colour>> {
        val safe = if (rng.nextBoolean()) listOf(Colour.BLUE, Colour.GREEN) else listOf(Colour.RED, Colour.YELLOW)
        val grid = Array(12) { Array(12) { Colour.values()[rng.nextInt(4)] } }
        var x = rng.nextInt(12)
        for (y in 11 downTo 0) {
            grid[x][y] = safe[rng.nextInt(2)]
            if (y > 0 && rng.nextInt(3) == 0) {
                val nx = (x + if (rng.nextBoolean()) 1 else -1).coerceIn(0, 11)
                grid[nx][y] = safe[rng.nextInt(2)]
                x = nx
            }
        }
        return grid
    }

    fun layPuzzle(run: Run) {
        val grid = newGrid()
        for (gx in 0 until 12) for (gy in 0 until 12) run.grid[gx][gy] = grid[gx][gy]
        for (gx in 0 until 12) for (gy in 0 until 12) {
            val src = at(PUZZLE.southWestX + gx, PUZZLE.southWestY + gy)
            getScenery(run.local(src))?.let { removeScenery(it) }
            addScenery(run.grid[gx][gy]!!.tile, run.local(src), 2, 22)
        }
    }

    /** The player has stepped onto [src] in the puzzle (or off it, [colour] null). */
    fun step(player: Player, run: Run, src: Location) {
        val colour = run.colourAt(src)
        if (colour == null) { raise(run, null); run.last = null; return }
        player.walkingQueue.reset()
        sendMessage(player, "The stones wobble and you come to a halt.")
        val noted = getAttribute(player, ATTR_NOTED, 0)
        val prev = run.last
        if (prev != null && prev.trap(colour)) {
            impact(player, RandomFunction.random(15, 26), ImpactHandler.HitsplatType.NORMAL)
            val bit = 1 shl (4 + prev.ordinal)
            if (noted and bit == 0) {
                sendMessage(player, "You note that stepping from a ${prev.word} to a ${colour.word} stone causes traps to trigger.")
                setAttribute(player, ATTR_NOTED, getAttribute(player, ATTR_NOTED, 0) or bit)
            }
        }
        if (getAttribute(player, ATTR_NOTED, 0) and (1 shl colour.ordinal) == 0) {
            sendMessage(player, "You note that stepping to a ${colour.word} stone causes ${colour.raises.word} tiles to become temporarily impassable.")
            setAttribute(player, ATTR_NOTED, getAttribute(player, ATTR_NOTED, 0) or (1 shl colour.ordinal))
        }
        run.last = colour
        raise(run, colour.raises)
    }

    /** Lowers the raised blocks and raises [colour]'s tiles (null lowers them all). */
    private fun raise(run: Run, colour: Colour?) {
        if (run.raised == colour) return
        for (gx in 0 until 12) for (gy in 0 until 12) {
            val c = run.grid[gx][gy]!!
            if (c != run.raised && c != colour) continue
            val tile = run.local(PUZZLE.southWestX + gx, PUZZLE.southWestY + gy)
            getScenery(tile)?.let { removeScenery(it) }
            if (c == colour) addScenery(c.block, tile, 2, 10) else addScenery(c.tile, tile, 2, 22)
        }
        run.raised = colour
    }

    // ---- the chamber as restored ----

    private fun swap(run: Run, src: Location, id: Int) {
        val old = getScenery(run.local(src))
        val rot = old?.rotation ?: 0
        val type = old?.type ?: 10
        if (old != null) removeScenery(old)
        addScenery(id, run.local(src), rot, type)
    }

    fun dress(player: Player, run: Run) {
        val body = Q.has(player, Q.BODY); val hand = Q.has(player, Q.HAND)
        swap(run, SARCOPHAGUS_AT, when { body && hand -> MummyIds.SARCOPHAGUS_FULL; body -> MummyIds.SARCOPHAGUS_BODY; hand -> MummyIds.SARCOPHAGUS_HAND; else -> MummyIds.SARCOPHAGUS_EMPTY })
        val jars = Q.count(player, Q.JAR, 4)
        swap(run, SHELVES_AT, if (jars == 4) MummyIds.SHELVES_FULL else MummyIds.SHELVES_EMPTY + jars)
        val furniture = Q.has(player, Q.FURNITURE)
        swap(run, CHAIR_AT, if (furniture) MummyIds.REGAL_CHAIR else MummyIds.BROKEN_CHAIR)
        swap(run, TABLE_AT, if (furniture) MummyIds.REGAL_TABLE else MummyIds.BROKEN_TABLE)
        swap(run, JUG_AT, if (Q.has(player, Q.WINE)) MummyIds.SPICED_WINE else MummyIds.BROKEN_JUG)
        swap(run, POT_AT, if (Q.has(player, Q.GRAIN)) MummyIds.POT_OF_GRAIN else MummyIds.BROKEN_POT)
        swap(run, STATUE_BASE_AT, when (Q.count(player, Q.USHABTI, 3)) { 0 -> MummyIds.STATUE_BASE; 1 -> MummyIds.STATUE_ROUGH; 2 -> MummyIds.STATUE_BETTER; else -> MummyIds.USHABTI })
        val restored = restoredStatues(player)
        for ((broken, src) in STATUES_AT) if (broken in restored) swap(run, src, MummyIds.BROKEN_STATUES[broken]!!)
        val lit = Q.count(player, Q.SHADOW, 5) - 1
        SCONCES.forEachIndexed { i, src -> swap(run, src, if (i < lit) MummyIds.SCONCE_LIT else MummyIds.SCONCE) }
        swap(run, IMAGE_AT, if (lit >= 4) MummyIds.TUMEKENS_IMAGE_FLAMING else MummyIds.TUMEKENS_IMAGE)
        if (Q.count(player, Q.SHADOW, 5) == 0) summonShadow(player, run, 0)
        // the finds still in the passages
        for ((id, src) in FINDS) if (!found(player, id)) run.finds += GroundItemManager.create(Item(id), run.local(src), player)
        for ((i, src) in SCARABS.withIndex()) run.npcs += spawn(if (i % 2 == 0) MummyIds.SMALL_SCARAB else MummyIds.SMALL_SCARAB_2, run.local(src), player, walks = true)
        queen(player, run)
    }

    /** A find the player has, or has already put in its place, is not laid out again. */
    private fun found(player: Player, id: Int): Boolean = when (id) {
        MummyIds.MUMMY_NO_HAND -> Q.has(player, Q.BODY) || hasAnItem(player, id).exists() || hasAnItem(player, MummyIds.SENLITENS_MUMMY).exists()
        else -> Q.has(player, Q.JAR + MummyIds.CANOPIC_JARS.indexOf(id)) || hasAnItem(player, id).exists()
    }

    private fun spawn(id: Int, at: Location, owner: Player, walks: Boolean = false): NPC {
        val npc = NPC.create(id, at)
        npc.isRespawn = false
        npc.isWalks = walks
        npc.isNeverWalks = !walks
        npc.init()
        setAttribute(npc, MummyCombat.ATTR_OWNER, owner)
        return npc
    }

    /** Each shadow defeated gathers her presence by the sarcophagus: faint after the first, whole after the fifth. */
    fun queen(player: Player, run: Run) {
        val n = Q.count(player, Q.SHADOW, 5)
        if (n == 0) return
        val id = MummyIds.PHARAOH_QUEEN + (5 - n)
        val q = run.queen
        if (q != null && q.isActive) { if (q.id != id) q.transform(id); return }
        run.queen = spawn(id, run.local(QUEEN_AT), player).also { run.npcs += it }
    }

    // ---- body and body double ----

    fun fillSarcophagus(player: Player, item: Int) {
        val run = current(player) ?: return
        when (item) {
            MummyIds.SENLITENS_MUMMY -> {
                if (Q.has(player, Q.BODY) && Q.has(player, Q.HAND)) return
                if (!removeItem(player, item)) return
                animate(player, 832)
                sendMessage(player, "You place the full corpse in the sarcophagus.")
                setAttribute(player, Q.ATTR_PARTS, Q.parts(player) or (1 shl Q.HAND))
                Q.restore(player, Q.BODY, "body")
            }
            MummyIds.MUMMY_NO_HAND -> { if (!removeItem(player, item)) return; animate(player, 832); Q.restore(player, Q.BODY, "body") }
            MummyIds.MUMMY_HAND -> { if (!removeItem(player, item)) return; animate(player, 832); Q.restore(player, Q.HAND, "body") }
            else -> { sendMessage(player, "Nothing interesting happens."); return }
        }
        dress(player, run)
    }

    fun placeJar(player: Player) {
        val run = current(player) ?: return
        val i = MummyIds.CANOPIC_JARS.indices.firstOrNull { inInventory(player, MummyIds.CANOPIC_JARS[it]) && !Q.has(player, Q.JAR + it) }
        if (i == null) { sendMessage(player, "You have no canopic jar to place here."); return }
        removeItem(player, MummyIds.CANOPIC_JARS[i])
        animate(player, 832)
        sendMessage(player, "You place a jar on the shelf.")
        Q.restore(player, Q.JAR + i, "body")
        swap(run, SHELVES_AT, Q.count(player, Q.JAR, 4).let { if (it == 4) MummyIds.SHELVES_FULL else MummyIds.SHELVES_EMPTY + it })
    }

    fun repairFurniture(player: Player) {
        val run = current(player) ?: return
        if (Q.has(player, Q.FURNITURE)) return
        if (!inInventory(player, Items.HAMMER_2347) || !(inInventory(player, Items.SAW_8794) || inInventory(player, Items.CRYSTAL_SAW_9625))) {
            sendMessage(player, "You need a hammer and a saw to repair the furniture."); return
        }
        if (getStatLevel(player, Skills.CONSTRUCTION) < 35) { sendMessage(player, "You need level 35 Construction to repair the furniture."); return }
        animate(player, 898)
        rewardXP(player, Skills.CONSTRUCTION, 2100.0)
        Q.restore(player, Q.FURNITURE, "body double", " You gain 2100 Construction experience.")
        swap(run, CHAIR_AT, MummyIds.REGAL_CHAIR); swap(run, TABLE_AT, MummyIds.REGAL_TABLE)
    }

    fun replaceWine(player: Player) {
        val run = current(player) ?: return
        if (Q.has(player, Q.WINE)) return
        if (!removeItem(player, MummyIds.SPICED_WINE_ITEM)) { sendMessage(player, "The jug needs replacing with some spiced wine."); return }
        animate(player, 832)
        Q.restore(player, Q.WINE, "body double")
        swap(run, JUG_AT, MummyIds.SPICED_WINE)
    }

    fun replaceGrain(player: Player) {
        val run = current(player) ?: return
        if (Q.has(player, Q.GRAIN)) return
        if (!removeItem(player, MummyIds.POT_OF_GRAIN_ITEM)) { sendMessage(player, "The pot needs replacing with a pot of grain."); return }
        animate(player, 832)
        rewardXP(player, Skills.COOKING, 2100.0)
        Q.restore(player, Q.GRAIN, "body double", " You gain 2100 Cooking experience.")
        swap(run, POT_AT, MummyIds.POT_OF_GRAIN)
    }

    /** The ushabti: made from willow logs once the queen can be seen, then carved twice. */
    fun statue(player: Player) {
        val run = current(player) ?: return
        val done = Q.count(player, Q.USHABTI, 3)
        if (done == 3) return
        if (!inInventory(player, Items.KNIFE_946) || (done == 0 && !inInventory(player, Items.WILLOW_LOGS_1519)) || getStatLevel(player, Skills.CRAFTING) < 15) {
            sendDialogue(player, "I will need level 15 Crafting, willow logs and a knife to start carving a statue here."); return
        }
        if (Q.count(player, Q.SHADOW, 5) < 5 && done == 0) {
            sendDialogue(player, "I have the right tools, but I need some sort of idea what the Pharaoh Queen looks like before I can model a statue upon her."); return
        }
        lock(player, 3)
        animate(player, 1248)
        when (done) {
            0 -> {
                removeItem(player, Items.WILLOW_LOGS_1519)
                sendMessage(player, "You carve a rough likeness of the Pharaoh Queen from the logs and place it on the base.")
                rewardXP(player, Skills.CRAFTING, 450.0)
                Q.restore(player, Q.USHABTI, "body double", " You gain 450 Crafting experience.")
                swap(run, STATUE_BASE_AT, MummyIds.STATUE_ROUGH)
            }
            1 -> {
                sendMessage(player, "You improve the statue using your Crafting skill.")
                rewardXP(player, Skills.CRAFTING, 900.0)
                Q.restore(player, Q.USHABTI + 1, "body double", " You gain 900 Crafting experience.")
                swap(run, STATUE_BASE_AT, MummyIds.STATUE_BETTER)
            }
            else -> {
                sendMessage(player, "You improve the statue using your Crafting skill, it is now an excellent likeness.")
                rewardXP(player, Skills.CRAFTING, 2000.0)
                Q.restore(player, Q.USHABTI + 2, "body double", " You gain 2000 Crafting experience.")
                swap(run, STATUE_BASE_AT, MummyIds.USHABTI)
            }
        }
    }

    // ---- spirit ----

    private const val ATTR_STATUES = "/save:mummy:statues"
    private val SPIRIT_XP = intArrayOf(200, 300, 1000, 2000, 3000)
    private val SPIRIT_COST = intArrayOf(5, 10, 15, 20, 20)
    fun restoredStatues(player: Player): Set<Int> {
        val bits = getAttribute(player, ATTR_STATUES, 0)
        return MummyIds.BROKEN_STATUES.keys.filterIndexed { i, _ -> bits and (1 shl i) != 0 }.toSet()
    }

    /** Prayer at a broken statue restores it to its deity: a draining of prayer, and Prayer experience. */
    fun prayAtBroken(player: Player, statue: Int) {
        val run = current(player) ?: return
        val i = MummyIds.BROKEN_STATUES.keys.indexOf(statue)
        if (i < 0 || statue in restoredStatues(player)) return
        val n = Q.count(player, Q.STATUE, 5)
        val cost = SPIRIT_COST[n]
        if (player.skills.prayerPoints < cost) { sendMessage(player, "You need more prayer points to restore this statue."); return }
        lock(player, 3)
        animate(player, 645)
        player.skills.decrementPrayerPoints(cost.toDouble())
        setAttribute(player, ATTR_STATUES, getAttribute(player, ATTR_STATUES, 0) or (1 shl i))
        rewardXP(player, Skills.PRAYER, SPIRIT_XP[n].toDouble())
        Q.restore(player, Q.STATUE + n, "spirit", " You gain ${SPIRIT_XP[n]} Prayer experience.")
        swap(run, STATUES_AT[statue]!!, MummyIds.BROKEN_STATUES[statue]!!)
    }

    /** The restored statues and Tumeken's pyramid: prayer restored once every statue is, and Amascut's boost after. */
    fun prayAtAltar(player: Player, altar: Int) {
        if (Q.count(player, Q.STATUE, 5) < 5) { sendMessage(player, "You cannot recharge your prayer here until every statue is restored."); return }
        animate(player, 645)
        val max = getStatLevel(player, Skills.PRAYER)
        if (altar == MummyIds.AMASCUT && Q.stage(player) >= Q.COMPLETE) {
            val now = player.skills.prayerPoints.toInt()
            val boost = (max + 4 - now).coerceAtLeast(0)
            if (boost == 0) { sendMessage(player, "Amascut has nothing more to give you."); return }
            player.skills.prayerPoints = (max + 4).toDouble()
            impact(player, (boost * 3).coerceAtMost(player.skills.lifepoints - 1).coerceAtLeast(0), ImpactHandler.HitsplatType.NORMAL)
            sendMessage(player, "Amascut fills you with power, taking life in return.")
            return
        }
        player.skills.prayerPoints = max.toDouble()
        sendMessage(player, "You recharge your Prayer points.")
    }

    // ---- shadow ----

    private val SCONCE_MAGIC = intArrayOf(20, 25, 30, 35)

    fun summonShadow(player: Player, run: Run, n: Int) {
        run.shadow?.let { if (it.isActive) it.clear() }
        val npc = spawn(MummyIds.SHADOWS[n], run.local(SHADOW_AT), player, walks = true)
        run.shadow = npc
        run.npcs += npc
        npc.attack(player)
    }

    fun lightSconce(player: Player, sconce: Scenery) {
        val run = current(player) ?: return
        val i = SCONCES.indexOf(run.source(sconce.location))
        if (i < 0) return
        val killed = Q.count(player, Q.SHADOW, 5)
        if (i != killed - 1) { sendMessage(player, "This brazier remains resolutely unlit. Perhaps another needs to be enchanted first?"); return }
        if (getStatLevel(player, Skills.MAGIC) < SCONCE_MAGIC[i]) { sendMessage(player, "You need level ${SCONCE_MAGIC[i]} Magic to ignite this brazier."); return }
        if (!removeItem(player, Item(Items.FIRE_RUNE_554, 5))) { sendMessage(player, "You need five fire runes to ignite this brazier."); return }
        visualize(player, 711, 99)
        sendMessage(player, "You concentrate the power of five fire runes into the brazier, igniting it using your Magic skill.")
        swap(run, SCONCES[i], MummyIds.SCONCE_LIT)
        summonShadow(player, run, i + 1)
    }

    private val SHADOW_XP = intArrayOf(300, 600, 900, 1200, 2000)
    private val SHADOW_TAIL = arrayOf(
        "feel a presence appear in the direction of the sarcophagus.",
        "feel a strengthening presence in the direction of the sarcophagus.",
        "the presence towards the sarcophagus feels more regal.",
        "an ancient lament in your mind draws your attention to the sarcophagus.",
        "know that the Pharaoh Queen wishes to talk with you by her sarcophagus.",
    )

    fun shadowFell(player: Player, npc: NPC) {
        val n = MummyIds.SHADOWS.indexOf(npc.id)
        if (n < 0 || Q.has(player, Q.SHADOW + n)) return
        rewardXP(player, Skills.MAGIC, SHADOW_XP[n].toDouble())
        Q.restore(player, Q.SHADOW + n, "shadow", " You gain ${SHADOW_XP[n]} Magic experience and ${SHADOW_TAIL[n]}")
        if (n == 4) current(player)?.let { swap(it, IMAGE_AT, MummyIds.TUMEKENS_IMAGE_FLAMING) }
    }

    /** The tomb level, every copy: leaving it by any road ends the visit; each step on the puzzle is weighed. */
    object TombZone : MapZone("mastaba tomb", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (!logout) runTask(player, 1) { if (current(player) === run && player.location.regionId != run.base.regionId) end(player) }
            return true
        }

        override fun move(e: Entity, from: Location, to: Location): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            val src = run.source(to)
            if (run.colourAt(src) != null || run.colourAt(run.source(from)) != null) step(player, run, src)
            return true
        }
    }
}
