package content.minigame.dungeoneering

import core.api.*
import core.game.interaction.Clocks
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import kotlin.random.Random

/**
 * What a floor's rooms grow and hold, each in ten tiers (tier t's level 1, then 10t): rocks of ore, trees of branches,
 * textiles (Farming), fishing spots and thieves' chests. Levels and XP are the 2010 wiki's (Dungeoneering/Mining,
 * Woodcutting, Fishing, Farming 2010-04; Thieving 2010-04-17). [loc601] is tier 0's loc, the next tier [step] on, a
 * spent one the next id ([spentStep], where it has one); [product601] is tier 0's obj, the next tier two on.
 */
enum class Resource(val skill: Int, val loc601: Int, val step: Int, val product601: Int, val from: Int, val xp: List<Double>) {
    ORE(Skills.MINING, 49806, 2, 17630, 3, listOf(15.0, 27.5, 41.0, 56.5, 71.0, 85.0, 100.5, 117.0, 131.5, 148.0)),
    TREE(Skills.WOODCUTTING, 49745, 2, 17682, 2, listOf(35.0, 60.0, 85.0, 115.0, 145.0, 175.0, 210.0, 245.0, 285.0, 330.0)),
    TEXTILE(Skills.FARMING, 49866, 2, 17448, 4, listOf(6.1, 9.2, 12.8, 17.4, 23.5, 31.6, 42.2, 55.8, 72.9, 94.0)),
    FISH(Skills.FISHING, 49923, 1, 17797, 2, listOf(9.0, 27.0, 45.0, 63.0, 81.0, 99.0, 117.0, 135.0, 153.0, 171.0)),
    /** One loc for all ten tiers: a chest's tier is kept by [Resources]. */
    CHEST(Skills.THIEVING, 49345, 0, -1, 5, listOf(25.5, 57.0, 115.0, 209.0, 331.5, 485.0, 661.5, 876.0, 1118.5, 1410.5));

    fun level(tier: Int) = if (tier == 0) 1 else 10 * tier
    fun loc(tier: Int, theme: Theme = Theme.FROZEN) = Dg.loc(loc601 + step * tier, theme)
    fun product(tier: Int) = Dg.obj(product601 + 2 * tier)
    /** The loc a spent one becomes: a rock, tree or textile's spent state (its id + 1), a fishing spot's water again. */
    fun spent(tier: Int, theme: Int = 0) = if (this == FISH) Dg.loc(WATER, theme) else Dg.loc(loc601 + step * tier + 1, theme)

    companion object {
        const val WATER = 49922
        const val OPEN_CHEST = 49348

        /** Our loc [id] as a resource and its tier, or null. */
        fun of(id: Int): Pair<Resource, Int>? {
            val l = Dg.loc601(id) ?: return null
            for (r in values()) {
                val t = if (r.step == 0) (if (l == r.loc601) 0 else -1) else (l - r.loc601).takeIf { it >= 0 && it % r.step == 0 }?.div(r.step) ?: -1
                if (t in 0..9) return r to t
            }
            return null
        }
    }
}

/**
 * A Dungeoneering gathering tool, by tier (0-10, Novite to Primal; the Mining and Woodcutting pages, 2010-04): the level
 * each needs in its skill, and its seq (601's, each holding its own tool).
 */
enum class GatherTool(val skill: Int, val first601: Int, val seq601: Int) {
    PICKAXE(Skills.MINING, 16295, 13074), HATCHET(Skills.WOODCUTTING, 16361, 13118);

    fun level(tier: Int) = when (tier) { 0 -> 1; 10 -> 99; else -> 10 * tier }

    /** The best tier of this tool [p] carries or wields and can use, or null. */
    fun best(p: Player): Int? = (10 downTo 0).firstOrNull { t ->
        getStatLevel(p, skill) >= level(t) && (inInventory(p, Dg.obj(first601 + 2 * t)) || inEquipment(p, Dg.obj(first601 + 2 * t)))
    }
}

/**
 * A floor's resources in play. As each normal room is built, it rolls each kind at 1 in 3 from the complexity that
 * brings its skill (the Complexity page, 2010-04), at a random tier the party's best level can work, against a wall away from the doorways, and puts a
 * fishing spot on one of the room's water tiles from complexity 2 (a fan server's DungeonManager.setResources: the
 * chances, the walls, the tiers). Nothing grows back: a rock gives out at 1 in 5 an ore, a tree at 1 in 8 a log (ours,
 * as the overworld's), a fishing spot after "about 12 catches" (the wiki; ours 10 to 14), a textile after 3 to 6 picks
 * (the fan server's).
 */
class Resources(val d: Dungeon) {
    private val rnd = Random(d.seed xor 0x7e50)
    /** A chest's tier, and what a fishing spot or textile has left, by its tile. */
    val tiers = HashMap<Location, Int>()
    val left = HashMap<Location, Int>()

    /** A tier, of those [skill]'s best level in the party reaches (ours: no source says what a floor holds for whom). */
    private fun tier(skill: Int) = rnd.nextInt((d.players.maxOf { getStatLevel(it, skill) } / 10).coerceIn(0, 9) + 1)

    fun place(room: Int) {
        if (d.layout.role[room] != RoomRole.NORMAL) return
        val c = d.settings.complexity
        val base = d.map.roomBase(room)
        if (c >= Resource.CHEST.from && rnd.nextInt(3) == 0) wall(base, chest = true)?.let { (l, side) ->
            SceneryBuilder.add(Scenery(Resource.CHEST.loc(0, d.theme), l, 10, (side + 3) and 3)); tiers[l] = tier(Skills.THIEVING)
        }
        if (c >= Resource.TEXTILE.from && rnd.nextInt(3) == 0) wall(base)?.let { (l, side) ->
            SceneryBuilder.add(Scenery(Resource.TEXTILE.loc(tier(Skills.FARMING), d.theme), l, 10, side)); left[l] = rnd.nextInt(3, 7)
        }
        if (c >= Resource.ORE.from && rnd.nextInt(3) == 0) wall(base)?.let { (l, side) -> SceneryBuilder.add(Scenery(Resource.ORE.loc(tier(Skills.MINING), d.theme), l, 10, side)) }
        if (c >= Resource.TREE.from && rnd.nextInt(3) == 0) wall(base)?.let { (l, side) ->
            // a tree grows out of the wall behind the free tile
            SceneryBuilder.add(Scenery(Resource.TREE.loc(tier(Skills.WOODCUTTING), d.theme), l.transform(-INWARD[side].first, -INWARD[side].second, 0), 10, side))
        }
        if (c >= Resource.FISH.from) water(base).takeIf { it.isNotEmpty() }?.let { spots ->
            val w = spots[rnd.nextInt(spots.size)]
            SceneryBuilder.replace(w, w.transform(Resource.FISH.loc(tier(Skills.FISHING), d.theme)))
            left[w.location] = rnd.nextInt(10, 15)
        }
        // a mastyx for Hunter, from complexity 4 (Hunting)
        if (c >= HUNTER_FROM && rnd.nextInt(3) == 0) {
            // every tile it stands on free: it is three tiles a side
            val size = core.cache.def.impl.NPCDefinition.forId(Dg.npc(Hunting.MASTYX)).size
            val l = (0 until 30).map { base.transform(rnd.nextInt(3, 13), rnd.nextInt(3, 13), 0) }
                .firstOrNull { sw -> d.stands(room, sw, size) && (0 until size).all { dx -> (0 until size).all { dy -> free(sw.transform(dx, dy, 0)) } } }
            if (l != null) d.stand(room, l, size)
            if (l != null) Mastyx(Dg.npc(Hunting.MASTYX + tier(Skills.HUNTER)), l).init()
        }
    }

    /**
     * A free tile along one of the room's walls (one tile in from it, as the fan server's WALL_BASE_X_Y: side 0 east,
     * 1 south, 2 west, 3 north), clear of the doorways (tiles 6-9), and the side, or null after 300 tries.
     */
    private fun wall(base: Location, chest: Boolean = false): Pair<Location, Int>? {
        repeat(300) {
            val side = rnd.nextInt(4)
            val along = rnd.nextInt(1, 15)
            if (along in 6..9) return@repeat
            val (x, y) = when (side) { 0 -> 14 to along; 1 -> along to 1; 2 -> 1 to along; else -> along to 14 }
            val l = base.transform(x, y, 0)
            if (!free(l)) return@repeat
            // a chest is opened from the tile in front of it
            if (chest && !free(l.transform(INWARD[side].first, INWARD[side].second, 0))) return@repeat
            return l to side
        }
        return null
    }

    private fun free(l: Location) = RegionManager.getClippingFlag(l) == 0 && RegionManager.getObject(l) == null

    /** The room's water tiles that a player can stand beside. */
    private fun water(base: Location): List<Scenery> = (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y ->
        val l = base.transform(x, y, 0)
        RegionManager.getObject(l.x, l.y, 0, d.loc(Resource.WATER))?.takeIf { w ->
            listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0).any { (dx, dy) -> RegionManager.getClippingFlag(l.transform(dx, dy, 0)) == 0 }
        }
    } }

    /** One more taken from the fishing spot or textile at [l]: true if that was its last. */
    fun take(l: Location): Boolean {
        val n = (left[l] ?: 1) - 1
        left[l] = n
        return n <= 0
    }

    companion object {
        /** The step into the room from a wall of each side. */
        val INWARD = listOf(-1 to 0, 0 to 1, 1 to 0, 0 to -1)
        const val HUNTER_FROM = 4
        fun of(p: Player): Resources? = Dungeon.of(p)?.resources
    }
}

/**
 * Mining, woodcutting, fishing and picking textiles in a floor's rooms, and its thieves' chests. A swing every four
 * ticks (a cast every five, a pick every two) succeeds at a chance of ours, from 30% at the level rising 1.5% a level
 * above and 5% a tool tier (the wiki gives none); a fly fishing rod takes a feather a catch, as the overworld's.
 */
class ResourceListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        val gatherable = Resource.values().filter { it != Resource.CHEST }.flatMap { r -> (0..9).map { r.loc601 + r.step * it } }.let { Dg.locs(it) }
        defineInteraction(IntType.SCENERY, gatherable, "mine", "chop", "fish", "pick", persistent = true, allowedDistance = 1, handler = ::gather)

        // the toxin maze's chest is the same loc: a puzzle room's is the puzzle's (Puzzles.kt), any other a thief's
        on(Dg.locs(Resource.CHEST.loc601), IntType.SCENERY, "open") { player, node ->
            val puzzle = Dungeon.of(player)?.puzzleAt(node.location)
            if (puzzle != null) puzzle.use(player, node as Scenery, "open") else openChest(player, node as Scenery)
            true
        }
        on(Dg.locs(Resource.OPEN_CHEST), IntType.SCENERY, "search") { player, _ -> sendMessage(player, "You already looted this chest."); true }
    }

    private fun gather(p: Player, node: Node, state: Int): Boolean {
        val s = node as Scenery
        val (kind, tier) = Resource.of(s.id) ?: return clearScripts(p)
        val res = Resources.of(p) ?: return clearScripts(p)
        if (!finishedMoving(p)) return restartScript(p)
        val tool = when (kind) { Resource.ORE -> GatherTool.PICKAXE.best(p); Resource.TREE -> GatherTool.HATCHET.best(p); else -> 0 }
        if (state == 0) {
            if (!ready(p, kind, tier, tool)) return clearScripts(p)
            sendMessage(p, when (kind) {
                Resource.ORE -> "You swing your pickaxe at the rock."; Resource.TREE -> "You swing your hatchet at the tree."
                Resource.FISH -> "You cast out your line..."; else -> "You reach out to pick some ${itemDefinition(kind.product(tier)).name.lowercase()}."
            })
        }
        if (!clockReady(p, Clocks.SKILLING)) return keepRunning(p)
        if (!ready(p, kind, tier, tool)) return clearScripts(p)
        animate(p, when (kind) {
            Resource.ORE -> Dg.seq(GatherTool.PICKAXE.seq601 + tool!!); Resource.TREE -> Dg.seq(GatherTool.HATCHET.seq601 + tool!!)
            Resource.FISH -> FLY_FISHING; else -> PICK
        })
        delayClock(p, Clocks.SKILLING, when (kind) { Resource.FISH -> 5; Resource.TEXTILE -> 2; else -> 4 })
        if (Random.nextDouble() >= chance(getDynLevel(p, kind.skill), kind.level(tier), tool ?: 0)) return keepRunning(p)
        if (kind == Resource.FISH) removeItem(p, FEATHER)
        val product = kind.product(tier)
        addItem(p, product)
        DaemonheimTasks.gathered(p, product)
        if (KinshipClasses.roll(p, KinshipClasses.Kin.GATHERER)) addItem(p, product) // the gatherer's extra, without XP
        SharedXp.reward(p, kind.skill, kind.xp[tier], kind.level(tier))
        sendMessage(p, "You ${when (kind) { Resource.ORE -> "mine"; Resource.TREE -> "cut"; Resource.FISH -> "catch"; else -> "pick" }} some ${itemDefinition(product).name.lowercase()}.")
        val spent = when (kind) {
            Resource.ORE -> Random.nextInt(5) == 0
            Resource.TREE -> Random.nextInt(8) == 0
            else -> res.take(s.location)
        }
        if (spent) {
            SceneryBuilder.replace(s, s.transform(kind.spent(tier, Dg.themeOf(s.id))))
            sendMessage(p, "You have depleted this resource.")
            animate(p, -1)
            return clearScripts(p)
        }
        return keepRunning(p)
    }

    /** [p] has the level, the tool and the room to take another of [kind] at [tier]; tells them what is missing if not. */
    private fun ready(p: Player, kind: Resource, tier: Int, tool: Int?): Boolean {
        val name = Skills.SKILL_NAME[kind.skill].lowercase()
        when {
            getDynLevel(p, kind.skill) < kind.level(tier) -> sendMessage(p, "You need a $name level of ${kind.level(tier)} to do that.")
            kind == Resource.ORE && tool == null -> sendMessage(p, "You need a pickaxe you can use to mine this rock.")
            kind == Resource.TREE && tool == null -> sendMessage(p, "You need a hatchet you can use to chop this tree.")
            kind == Resource.FISH && !inInventory(p, ROD) -> sendMessage(p, "You need a fly fishing rod to fish here.")
            kind == Resource.FISH && !inInventory(p, FEATHER) -> sendMessage(p, "You need feathers to fish here.")
            freeSlots(p) == 0 ->sendMessage(p, "Not enough space in your inventory.")
            else -> return true
        }
        return false
    }

    /**
     * A thieves' chest: its tier's Thieving level opens it for the tier's XP and loot, once. The loot is the fan
     * server's (the wiki lists none): up to (tier + 1) x 10,000 coins; at 1 in 2 some charms, 1 in 3 a grimy herb, 1 in 4
     * arrows of the next tier, 1 in 5 a weapon of it.
     */
    fun openChest(p: Player, s: Scenery) {
        val res = Resources.of(p) ?: return
        val tier = res.tiers[s.location] ?: return
        val level = Resource.CHEST.level(tier)
        if (getDynLevel(p, Skills.THIEVING) < level) { sendMessage(p, "You need a thieving level of $level to open this chest."); return }
        res.tiers.remove(s.location)
        DaemonheimTasks.chest(p, level)
        animate(p, OPEN)
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, Resource.OPEN_CHEST)))
        addItemOrDrop(p, Smuggler.COINS, Random.nextInt(1, (tier + 1) * 10_000 + 1))
        if (Random.nextInt(2) == 0) addItemOrDrop(p, Dg.obj(CHARMS + Random.nextInt(4)), Random.nextInt(1, 6))
        if (Random.nextInt(3) == 0) addItemOrDrop(p, Dg.obj(GRIMY_HERBS + 2 * tier.coerceAtMost(8)), Random.nextInt(1, 3))
        val next = (tier + 1).coerceAtMost(9)
        if (Random.nextInt(4) == 0) Supplies.byName["${Supplies.METALS[next]} arrows"]?.let { addItemOrDrop(p, it, Random.nextInt(1, 101)) }
        if (Random.nextInt(5) == 0) Supplies.byName["${Supplies.METALS[next]} ${WEAPONS.random()}"]?.let { addItemOrDrop(p, it) }
        SharedXp.reward(p, Skills.THIEVING, Resource.CHEST.xp[tier], level)
        sendMessage(p, "You open the chest and take what's inside.")
    }

    companion object {
        val ROD = Dg.obj(17794)
        val FEATHER = Dg.obj(17796)
        const val FLY_FISHING = 622
        const val PICK = 827
        const val OPEN = 536
        /** 601's gold, green, crimson and blue charms; its grimy sagewort, the herbs going on two at a time. */
        const val CHARMS = 18017
        const val GRIMY_HERBS = 17494
        val WEAPONS = listOf("dagger", "rapier", "longsword", "battleaxe", "warhammer", "spear", "maul", "2h sword")

        /** A swing's chance: 30% at the level, 1.5% more a level above it and 5% a tool tier, at most certain. */
        fun chance(level: Int, needed: Int, tool: Int): Double = ((level - needed) * 1.5 + 30 + 5 * tool).coerceIn(10.0, 100.0) / 100
    }
}
