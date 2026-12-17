package content.minigame.stealingcreation

import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Stealing Creation (November 2008): two teams gather sacred clay on an arena of clay deposits, turn it into gear at
 * creation kilns and deposit it at their base for points. The ids, the rules' numbers and the point table come from
 * the 2009 wiki article; the camp's coordinates from the cache (region 12344, the Mystic's Camp north of Edgeville,
 * where the 2009-02 cache puts the minigame; the Gamers' Grotto came later in 2009).
 */
object StealingCreation {
    // dials
    const val MIN_TEAM = 2          // the real game wants five a side; two is enough for an academy world
    const val MAX_TEAM = 20         // 2009's games ran to twenty a side (the wiki gives only the minimum, five)
    const val WAIT_MINUTES = 2      // countdown once both pens hold a team
    const val GAME_MINUTES = 20
    const val PLOT_STOCK = 24       // clay a deposit yields before it is spent for the game, and per player and class:
    const val PLOT_STOCK_PER_PLAYER = 6
    /** past this many players a deposit holds no more */
    const val PLOT_STOCK_PLAYERS = 40

    /**
     * The clay a deposit of [clazz] holds in a game of [players]: 24, and six more a class for each player. The higher
     * classes have the fewest deposits and draw the most players, so they get the most: a class 5 deposit holds 324 in a
     * ten-player game (a dozen minutes of three gatherers) where a flat 24 was gone in one. The arena grows only a
     * little with the players ([StealingCreationLayout.sizeFor]), so the deposits' stock grows with them instead and
     * the clay per player holds steady: a 40-player game is fed and still fought over.
     */
    fun plotStock(clazz: Int, players: Int) = PLOT_STOCK + PLOT_STOCK_PER_PLAYER * clazz * players.coerceAtMost(PLOT_STOCK_PLAYERS)

    // the Mystic's Camp
    val WEST_PEN = ZoneBorders(3125, 3618, 3130, 3630)   // blue team waits here, inside the fence west of the stiles
    val EAST_PEN = ZoneBorders(3140, 3618, 3145, 3630)   // red team waits here, east of the stiles
    val CAMP_EXIT = Location(3134, 3633, 0)              // beside the entry portal, where a game puts you back
    val WEST_STILES = intArrayOf(Scenery.STILE_39508, Scenery.STILE_39509)
    val EAST_STILES = intArrayOf(Scenery.STILE_39510)
    const val ENTRY_PORTAL = Scenery.ENTRY_PORTAL_39515

    // NPCs
    const val HEAD_MYSTIC = NPCs.HEAD_MYSTIC_8227
    const val REWARDS_MYSTIC = NPCs.REWARDS_MYSTIC_8228
    const val BASE_MYSTIC = NPCs.MYSTIC_8234      // the one with Show-clay; spawned in each base
    val BASE_MYSTICS = intArrayOf(NPCs.MYSTIC_8229, NPCs.MYSTIC_8230, NPCs.MYSTIC_8231, NPCs.MYSTIC_8232, NPCs.MYSTIC_8233, NPCs.MYSTIC_8234, NPCs.MYSTIC_8235, NPCs.MYSTIC_8236, NPCs.MYSTIC_8237, NPCs.MYSTIC_8238)

    // arena scenery
    const val KILN = Scenery.CREATION_KILN_39546
    const val DEPOSIT_TABLE = Scenery.DEPOSIT_TABLE_39533
    const val CLAY_TABLE = Scenery.SACRED_CLAY_TABLE_39534
    const val ALTAR = Scenery.ALTAR_39547
    const val FRAGMENTS = Scenery.FRAGMENTS_CLASS_1_39548
    const val FRAGMENTS_EMPTY = Scenery.FRAGMENTS_EMPTY_39549
    /** the typed tables of a base, by the item kinds they hold */
    val ITEM_TABLES = mapOf(
        Scenery.BARRIER_TABLE_39535 to listOf(Kind.BARRIER),
        Scenery.TOOL_TABLE_39536 to listOf(Kind.PICKAXE, Kind.HATCHET, Kind.HARPOON, Kind.NET),
        Scenery.MELEE_WEAPON_TABLE_39537 to listOf(Kind.DAGGER, Kind.SCIMITAR, Kind.WARHAMMER),
        Scenery.MELEE_ARMOUR_TABLE_39538 to listOf(Kind.HELM, Kind.PLATEBODY, Kind.PLATELEGS),
        Scenery.BOW_TABLE_39539 to listOf(Kind.BOW, Kind.ARROWS),
        Scenery.RANGER_ARMOUR_TABLE_39540 to listOf(Kind.COIF, Kind.LEATHER_BODY, Kind.CHAPS),
        Scenery.MAGE_WEAPON_TABLE_39541 to listOf(Kind.STAFF, Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES),
        Scenery.MAGE_ARMOUR_TABLE_39542 to listOf(Kind.HAT, Kind.ROBE_TOP, Kind.ROBE_BOTTOM),
        Scenery.POTION_TABLE_39543 to listOf(Kind.POTION),
        Scenery.FOOD_TABLE_39544 to listOf(Kind.FOOD),
    )

    // team capes (the cache's two "Cape" items of the minigame)
    const val BLUE_CAPE = Items.CAPE_14387
    const val RED_CAPE = Items.CAPE_14389

    // reward shop
    const val PROTO_TOOL = Items.PROTO_TOOL_14106
    const val VOLATILE_TOOL = Items.VOLATILE_CLAY_TOOL_14098
    val SACRED_TOOL_FORMS = intArrayOf(Items.SACRED_CLAY_PICKAXE_14107, Items.SACRED_CLAY_HATCHET_14108, Items.SACRED_CLAY_HARPOON_14109, Items.SACRED_CLAY_BUTTERFLY_NET_14110, Items.SACRED_CLAY_FLETCHING_KNIFE_14111, Items.SACRED_CLAY_HAMMER_14112, Items.SACRED_CLAY_NEEDLE_14113)
    val VOLATILE_TOOL_FORMS = intArrayOf(Items.VOLATILE_CLAY_PICKAXE_14099, Items.VOLATILE_CLAY_HATCHET_14100, Items.VOLATILE_CLAY_HARPOON_14101, Items.VOLATILE_CLAY_BUTTERFLY_NET_14102, Items.VOLATILE_CLAY_FLETCHING_KNIFE_14103, Items.VOLATILE_CLAY_HAMMER_14104, Items.VOLATILE_CLAY_NEEDLE_14105)
    /** reward item -> its price in reward points (the 2009 shop) */
    val SHOP = linkedMapOf(
        PROTO_TOOL to 20, VOLATILE_TOOL to 20,
        Items.SACRED_CLAY_HELM_14096 to 24, Items.SACRED_CLAY_PLATEBODY_14094 to 30, Items.SACRED_CLAY_PLATELEGS_14095 to 28, Items.SACRED_CLAY_SCIMITAR_14097 to 26,
        Items.SACRED_CLAY_HAT_14116 to 24, Items.SACRED_CLAY_ROBE_TOP_14114 to 30, Items.SACRED_CLAY_ROBE_BOTTOM_14115 to 28, Items.SACRED_CLAY_STAFF_14117 to 26,
        Items.SACRED_CLAY_COIF_14120 to 24, Items.SACRED_CLAY_BODY_14118 to 30, Items.SACRED_CLAY_CHAPS_14119 to 28, Items.SACRED_CLAY_BOW_14121 to 26,
    )
    const val REWARD_POINTS = "/save:sc:reward-points"
    /** set while a player is in a game, saved: a login that finds it with no game running strips them and puts them in the camp */
    const val IN_ARENA = "/save:sc:in-arena"

    /** The items that exist only in the arena: clay and all it makes (14122-14431: tools, weapons, armour, food, potions, barriers, pouches, scrolls, the team capes) and its runes. The reward shop's items (14094-14121) are kept. */
    fun isArenaItem(id: Int) = id in 14122..14431 || id == Items.ELEMENTAL_RUNE_12850 || id == Items.CATALYTIC_RUNE_12851

    /** Takes every arena item off [player]: carried, worn, and in a beast of burden. */
    fun stripArenaItems(player: Player) {
        val containers = listOfNotNull(player.inventory, player.equipment, (player.familiarManager.familiar as? content.skill.summoning.BurdenBeast)?.container)
        for (c in containers) for (item in c.toArray()) if (item != null && isArenaItem(item.id)) c.remove(item)
    }

    /** a bot's own kit while it plays (not saved: a bot never is): its worn and carried items by slot, from [storeOwnItems] */
    const val OWN_KIT = "sc:own-kit"

    /**
     * Puts away everything of [player]'s own (not the arena's) before a pen or the arena: a person's goes to their bank,
     * as the camp's chest would take it; a bot's is held for it ([OWN_KIT]) and put back on after the game
     * ([restoreOwnKit]). Every way in calls this, so no outside gear is ever seen in the arena. True if it took anything.
     */
    fun storeOwnItems(player: Player): Boolean {
        val own = { i: core.game.node.item.Item? -> i != null && !isArenaItem(i.id) }
        val worn = player.equipment.toArray().map { if (own(it)) it!!.copy() else null }
        val carried = player.inventory.toArray().map { if (own(it)) it!!.copy() else null }
        if (worn.none { it != null } && carried.none { it != null }) return false
        if (player.isArtificial) player.setAttribute(OWN_KIT, heldWith(player, worn, carried))
        var kept = false
        for ((c, items) in listOf(player.equipment to worn, player.inventory to carried)) for ((slot, item) in items.withIndex()) {
            if (item == null) continue
            // a person's item leaves their pack only once the bank has taken it: with a full bank it stays put
            if (!player.isArtificial && !player.bank.add(item)) { kept = true; continue }
            c.replace(null, slot)
        }
        player.appearance.sync()
        if (!player.isArtificial) core.api.sendMessage(player, if (kept) "Your bank is too full to take everything you carry; empty some space before the game."
            else "Nothing may be taken into the game: your belongings have gone to your bank.")
        return true
    }

    /**
     * A bot's kit held so far with [worn] and [carried] added (a second store, the stile's then the pen's, must not lose the
     * first): a worn item keeps its slot unless one is held there, and the rest go into the carried list's free slots.
     */
    private fun heldWith(player: Player, worn: List<core.game.node.item.Item?>, carried: List<core.game.node.item.Item?>): Pair<List<core.game.node.item.Item?>, List<core.game.node.item.Item?>> {
        val (heldWorn, heldCarried) = player.getAttribute<Pair<List<core.game.node.item.Item?>, List<core.game.node.item.Item?>>>(OWN_KIT, null) ?: return worn to carried
        val newWorn = heldWorn.toMutableList()
        val newCarried = heldCarried.toMutableList()
        val spill = mutableListOf<core.game.node.item.Item>()
        for ((slot, item) in worn.withIndex()) if (item != null) { if (newWorn[slot] == null) newWorn[slot] = item else spill.add(item) }
        for (item in spill + carried.filterNotNull()) newCarried.indexOf(null).let { if (it >= 0) newCarried[it] = item else newCarried.add(item) }
        return newWorn to newCarried
    }

    /** Puts a bot's own kit back on once it is out of the arena (see [storeOwnItems]); false if it had none held. */
    fun restoreOwnKit(player: Player): Boolean {
        val (worn, carried) = player.getAttribute<Pair<List<core.game.node.item.Item?>, List<core.game.node.item.Item?>>>(OWN_KIT, null) ?: return false
        player.removeAttribute(OWN_KIT)
        for ((slot, item) in worn.withIndex()) if (item != null) player.equipment.replace(item, slot)
        for ((slot, item) in carried.withIndex()) if (item != null) { if (slot < player.inventory.capacity()) player.inventory.replace(item, slot) else core.api.addItemOrDrop(player, item.id, item.amount) }
        player.appearance.sync()
        return true
    }

    // points (the article's table)
    const val GATHER_POINTS = 15
    const val PROCESS_POINTS = 15
    const val DEPOSIT_CLAY_POINTS = 15
    const val DEPOSIT_ITEM_POINTS = 30
    const val DAMAGE_POINTS = 5

    /** The skill-level a class asks for: 1, 20, 40, 60, 80. */
    /** [cycles] of the client's at the source game's 600 ms tick, for forceMove: a crossing takes the game's ticks on a
     *  world of any clock, as forceMove counts cycles in the world's own tick. */
    fun cycles(cycles: Int) = kotlin.math.ceil(cycles * core.tools.tick / 600.0).toInt()
    fun levelFor(clazz: Int) = if (clazz <= 1) 1 else 20 * (clazz - 1)

    /** Reward points for a game's score: none at zero and under, one per thousand to 19,999, then the article's bands up to 26. */
    fun rewardPoints(score: Int): Int = when {
        score <= 0 -> 0
        score < 20_000 -> score / 1000
        score < 22_000 -> 20
        score < 26_000 -> 21
        score < 34_000 -> 22
        score < 50_000 -> 23
        score < 82_000 -> 24
        score < 146_000 -> 25
        else -> 26
    }

    /** Everything the kiln makes, and the clay itself. Ids run by class; `first` is class 1 and `step` the id gap. */
    enum class Kind(val label: String, val skill: Int, val first: Int, val step: Int = 2, val perClay: Int = 1, val stackable: Boolean = false) {
        CLAY("Sacred clay", -1, Items.SACRED_CLAY_CLASS_1_14182),
        PICKAXE("Pickaxe", Skills.SMITHING, Items.PICKAXE_CLASS_1_14122),
        HATCHET("Hatchet", Skills.SMITHING, Items.HATCHET_CLASS_1_14132),
        HARPOON("Harpoon", Skills.CRAFTING, Items.HARPOON_CLASS_1_14142),
        NET("Butterfly net", Skills.CRAFTING, Items.BUTTERFLY_NET_CLASS_1_14152),
        FOOD("Food", Skills.COOKING, Items.FOOD_CLASS_1_14162),
        BARRIER("Barrier", Skills.CONSTRUCTION, Items.BARRIER_CLASS_1_14172),
        BOW("Bow", Skills.FLETCHING, Items.BOW_CLASS_1_14192),
        ARROWS("Arrows", Skills.FLETCHING, Items.ARROWS_CLASS_1_14202, step = 1, perClay = 15, stackable = true),
        SCIMITAR("Scimitar", Skills.SMITHING, Items.SCIMITAR_CLASS_1_14287),
        DAGGER("Dagger", Skills.SMITHING, Items.DAGGER_CLASS_1_14297),
        WARHAMMER("Warhammer", Skills.SMITHING, Items.WARHAMMER_CLASS_1_14307),
        ROBE_TOP("Robe top", Skills.CRAFTING, Items.ROBE_TOP_CLASS_1_14317),
        ROBE_BOTTOM("Robe bottom", Skills.CRAFTING, Items.ROBE_BOTTOM_CLASS_1_14327),
        HAT("Hat", Skills.CRAFTING, Items.HAT_CLASS_1_14337),
        PLATEBODY("Platebody", Skills.SMITHING, Items.PLATEBODY_CLASS_1_14347),
        PLATELEGS("Platelegs", Skills.SMITHING, Items.PLATELEGS_CLASS_1_14357),
        HELM("Helm", Skills.SMITHING, Items.HELM_CLASS_1_14367),
        STAFF("Staff", Skills.CRAFTING, Items.STAFF_CLASS_1_14377),
        LEATHER_BODY("Leather body", Skills.CRAFTING, Items.LEATHER_BODY_CLASS_1_14391),
        CHAPS("Chaps", Skills.CRAFTING, Items.CHAPS_CLASS_1_14401),
        COIF("Coif", Skills.CRAFTING, Items.COIF_CLASS_1_14411),
        /** the Fist of Guthix runes: elemental for air, water, earth and fire, catalytic for the rest; a class-n clay makes 15n */
        ELEMENTAL_RUNES("Elemental", Skills.RUNECRAFTING, Items.ELEMENTAL_RUNE_12850, step = 0, perClay = 15, stackable = true),
        CATALYTIC_RUNES("Catalytic", Skills.RUNECRAFTING, Items.CATALYTIC_RUNE_12851, step = 0, perClay = 15, stackable = true),
        /** one potion per clay; the class is the dose count, so class n is the (n)-dose id */
        POTION("Potion", Skills.HERBLORE, Items.PRAYER_POTION1_14215, step = -2),
        /** a clay familiar of the class (Summoning, by the points left: the 2009 article) */
        POUCH("Pouch", Skills.SUMMONING, 14422),
        /** the clay deposit scroll, one id for every class; a class-n clay makes n */
        SCROLL("Scroll", Skills.SUMMONING, 14421, step = 0, perClay = 1, stackable = true);

        /** How many one clay of [clazz] makes: runes come 15 a class, everything else [perClay]. */
        fun made(clazz: Int): Int = if (step == 0) perClay * clazz else perClay
        /** The item of this kind at [clazz]. */
        fun item(clazz: Int): Int = first + step * (clazz - 1)
        /** The class of [id] if it is this kind, else 0. */
        fun classOf(id: Int): Int {
            if (step == 0) return if (id == first) 1 else 0
            val d = id - first
            if (d % step != 0) return 0
            val c = d / step + 1
            return if (c in 1..5) c else 0
        }
        companion object {
            val GATHER_TOOLS = listOf(PICKAXE, HATCHET, HARPOON, NET)
            fun of(id: Int): Pair<Kind, Int>? {
                for (k in values()) { val c = k.classOf(id); if (c > 0) return k to c }
                return null
            }
        }
    }

    /**
     * What a tool kind gathers from, with the skill it uses, the cache's animation of its class-1 clay tool (the
     * classes follow in order, each holding its own clay tool) and the bare-handed animation.
     */
    enum class Plot(val tool: Kind, val skill: Int, val clayAnim: Int, val bareAnim: Int, val verb: String, val fullIds: IntArray, val emptyIds: IntArray) {
        ROCK(Kind.PICKAXE, Skills.MINING, 10608, 827, "mine", intArrayOf(Scenery.ROCK_CLASS_2_39550, Scenery.ROCK_CLASS_3_39551, Scenery.ROCK_CLASS_4_39552, Scenery.ROCK_CLASS_5_39553, Scenery.ROCK_CLASS_2_39554, Scenery.ROCK_CLASS_3_39555, Scenery.ROCK_CLASS_4_39556, Scenery.ROCK_CLASS_5_39557), intArrayOf(Scenery.ROCK_EMPTY_39558, Scenery.ROCK_EMPTY_39559, Scenery.ROCK_EMPTY_39560, Scenery.ROCK_EMPTY_39561)),
        POOL(Kind.HARPOON, Skills.FISHING, 10613, 827, "harpoon", intArrayOf(Scenery.POOL_CLASS_2_39565, Scenery.POOL_CLASS_3_39564, Scenery.POOL_CLASS_4_39563, Scenery.POOL_CLASS_5_39562, Scenery.POOL_CLASS_2_39569, Scenery.POOL_CLASS_3_39568, Scenery.POOL_CLASS_4_39567, Scenery.POOL_CLASS_5_39566), intArrayOf(Scenery.POOL_EMPTY_39570, Scenery.POOL_EMPTY_39571, Scenery.POOL_EMPTY_39572, Scenery.POOL_EMPTY_39573)),
        SWARM(Kind.NET, Skills.HUNTER, 10618, 827, "catch", intArrayOf(Scenery.SWARM_CLASS_2_39577, Scenery.SWARM_CLASS_3_39576, Scenery.SWARM_CLASS_4_39575, Scenery.SWARM_CLASS_5_39574, Scenery.SWARM_CLASS_2_39581, Scenery.SWARM_CLASS_3_39580, Scenery.SWARM_CLASS_4_39579, Scenery.SWARM_CLASS_5_39578), intArrayOf(Scenery.SWARM_EMPTY_39582, Scenery.SWARM_EMPTY_39583, Scenery.SWARM_EMPTY_39584, Scenery.SWARM_EMPTY_39585)),
        TREE(Kind.HATCHET, Skills.WOODCUTTING, 10603, 827, "chop", intArrayOf(Scenery.TREE_CLASS_2_39589, Scenery.TREE_CLASS_3_39588, Scenery.TREE_CLASS_4_39587, Scenery.TREE_CLASS_5_39586, Scenery.TREE_CLASS_2_39593, Scenery.TREE_CLASS_3_39592, Scenery.TREE_CLASS_4_39591, Scenery.TREE_CLASS_5_39590), intArrayOf(Scenery.TREE_EMPTY_39594, Scenery.TREE_EMPTY_39595, Scenery.TREE_EMPTY_39596, Scenery.TREE_EMPTY_39597));

        /** The gathering animation with a clay tool of [toolClass] (0: bare hands). */
        fun animation(toolClass: Int) = if (toolClass == 0) bareAnim else clayAnim + toolClass - 1
        /** The clay class of a deposit object, or 0. The first four ids are classes 2..5, so are the second four. */
        fun classOf(id: Int): Int { val i = fullIds.indexOf(id); return if (i < 0) 0 else i % 4 + 2 }
        /** The spent form of a deposit object. */
        fun emptyOf(id: Int): Int = emptyIds[(fullIds.indexOf(id) % 4)]

        companion object {
            fun of(id: Int): Plot? = values().firstOrNull { id in it.fullIds }
            val ALL_FULL = values().flatMap { it.fullIds.toList() }.toIntArray() + FRAGMENTS
        }
    }

    /** The clay class of a deposit object: 1 for the fragments, its class for a rock, tree, pool or swarm, else 0. */
    fun depositClass(id: Int): Int = if (id == FRAGMENTS) 1 else Plot.of(id)?.classOf(id) ?: 0

    /** The clay class the player's wielded or carried tool of [kind] has (the best one), or 0. */
    fun toolClass(player: Player, kind: Kind): Int {
        var best = 0
        for (c in 5 downTo 1) {
            val id = kind.item(c)
            if (player.equipment.containsItem(core.game.node.item.Item(id)) || player.inventory.containsItem(core.game.node.item.Item(id))) { best = c; break }
        }
        return best
    }
}
