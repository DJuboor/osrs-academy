package content.interfaces.banksort

/**
 * An item as a plan sees it: facts only, nothing of the player's. [BankFacts] makes them from real items.
 *
 * [kind]: what it is, one of [KINDS]. [set]: what it stands with: an armour set ("Dharok", "Void", "Slayer", "cosmetic"), or for gear of
 * no set "weapons", "offhand", "shared", "bolts", "arrows"; a herb, a gem, a skill for the rest. [slot]: where it is worn (0 head,
 * 1 cape, 2 neck, 3 weapon, 4 body, 5 shield, 7 legs, 9 hands, 10 feet, 12 ring, 13 ammunition), -1 nowhere. [order]: its place among its
 * own kind, the best first. [melee], [ranged], [magic]: how much it adds to each style, for what is worn with all of them
 * (kind "every"). [owned] false: an outline of a piece the player never had.
 */
class Piece(
    val id: Int, val name: String, val amount: Int, val kind: String, val set: String, val slot: Int = -1, val level: Int = 0,
    val price: Int = 0, val order: Double = 0.0, val melee: Int = 0, val ranged: Int = 0, val magic: Int = 0, val owned: Boolean = true
) {
    companion object {
        val KINDS = listOf("money", "pouch", "tele", "tools", "capes", "melee", "ranged", "magic", "every", "runes", "food", "potions", "herbs", "seconds",
            "seeds", "metal", "gems", "wood", "raw", "bones", "charms", "quest", "junk", "other")
    }
}

/** A tab of a setup. [key]: its own number, never given to another tab. [icon]: an item's id, 0 for the tab's number. */
class Tab(val key: Int, var icon: Int = 0, val groups: MutableList<String> = ArrayList())

/** A setup's tabs in order, and the groups that have none, in order. */
class Tabs(val tabs: MutableList<Tab> = ArrayList(), val free: MutableList<String> = ArrayList())

/**
 * How a player wants their bank sorted. [style]: 0 Combat, 1 Skills, 2 Gear, 3 Value. [auto]: [autoTabs] are made for them, else [ownTabs] are
 * the bank's own, with the groups they were given. [layout]: a group's chosen layout, absent for its first. [turned]: groups in the other
 * order. [gold]: whether melee, ranged and magic lead with a gold line. [moved]: items sent to a group other than their own, or to a tab
 * itself ("@" and its key). [pins]: items moved by hand: the first group of the run of groups they lie in, to the item, to its cell there.
 * [laid]: whether the player made or moved Auto tabs' tabs themselves: else they are made anew for what the bank holds at each sort.
 */
class Setup(
    var style: Int = 0, var auto: Boolean = true, var missing: Boolean = false, var edited: Boolean = false,
    val autoTabs: Tabs = Tabs(), val ownTabs: Tabs = Tabs(), val layout: MutableMap<String, Int> = HashMap(), val turned: MutableSet<String> = HashSet(),
    val gold: MutableMap<String, Boolean> = hashMapOf("melee" to true, "ranged" to true, "magic" to true),
    val moved: MutableMap<Int, String> = HashMap(), val pins: MutableMap<String, MutableMap<Int, Int>> = HashMap(), var laid: Boolean = false
) {
    val tabs get() = if (auto) autoTabs else ownTabs
}

/**
 * One cell. [copy]: its item is really in another cell. [edge]: 'g' a gold row, 'a' a gold block's left column, 'b' its right one.
 * [run] and [at]: the run of groups it was laid out in, by its first group, and its place there: what a pin names.
 */
class Cell(val piece: Piece?, val group: String, val copy: Boolean = false, val edge: Char? = null, val run: String = group, val at: Int = 0)

/** Groups that run on after each other, ten cells to a row, from a row of their own. */
class Block(val groups: List<String>, val cells: List<Cell>)

/** What one tab holds; [tab] null: the untabbed items. */
class Section(val tab: Tab?, val blocks: List<Block>)

/**
 * Where Sort puts everything: from the items and the setup alone. A bank is a list of groups ([ALL], or [BANDS] of the Value style), each
 * with its layouts; a tab's groups run on after each other, and one laid out in columns starts a row of its own ([Block]).
 *
 * Neighbouring gear groups are one run, laid out together: a gold line for each style that leads with one (the strongest owned for
 * each slot), then its sets, then what is loose. A piece that is strongest for several styles stands in the first; the others show a copy.
 */
object BankPlan {
    /** A group: its name, the layouts it can take (each a picture and a name), whether its order can be turned round, and an item that stands for it. */
    class Group(val key: String, val name: String, val layouts: List<Pair<String, String>>, val turns: Boolean = false, val icon: Int = 0)

    const val COMBAT = 0
    const val SKILLS = 1
    const val GEAR = 2
    const val VALUE = 3

    /** What [groupOf] says, before a tab's key, of a piece that belongs to a tab itself. "@0" is the untabbed items. */
    const val TAB = "@"

    /** The groups a style has, in the list's order. */
    fun groups(style: Int): List<Group> = kinds(style).map { it.group }

    /**
     * [style] as it comes, for a bank holding [pieces]: tabs of ten items or more; [was]: a setup whose own tabs it keeps, with whether
     * Auto tabs and Missing are on. The same tab of a style always has the same key.
     */
    fun style(style: Int, pieces: List<Piece>, was: Setup? = null): Setup {
        val look = STYLES[style]
        val all = look.tabs.flatMap { it.second.words() } + look.free.words()
        val own = if (was != null && (was.style == VALUE) == (style == VALUE)) was.ownTabs.tabs.map { Tab(it.key, it.icon, it.groups.toMutableList()) } else emptyList()
        val taken = own.map { it.key }
        val tabs = look.tabs.mapIndexed { i, (icon, groups) ->
            Tab(generateSequence(style * 10 + i + 1) { it + 40 }.first { it !in taken }, icon, groups.words().toMutableList())
        }
        val setup = Setup(style, was?.auto ?: true, was?.missing ?: false, autoTabs = Tabs(tabs.toMutableList(), look.free.words().toMutableList()),
            ownTabs = Tabs(own.toMutableList(), all.filter { group -> own.none { group in it.groups } }.toMutableList()))
        if (style == GEAR) for (group in GOLD) setup.layout[group] = 1
        joinSmall(setup, pieces)
        return setup
    }

    /** A tab that would hold fewer than ten items joins the next, or the last one the tab before it; the larger gives its key and icon. */
    private fun joinSmall(setup: Setup, pieces: List<Piece>) {
        val auto = setup.autoTabs
        val planner = Planner(pieces, Setup(setup.style, autoTabs = auto, layout = setup.layout))
        fun size(tab: Tab) = tab.groups.sumOf { planner.owned(it) }
        val made = ArrayList<Tab>()
        var small: Tab? = null
        for (tab in auto.tabs) {
            val before = small
            val joined = (if (before != null && size(before) > size(tab)) before else tab).let { Tab(it.key, it.icon, (before?.groups.orEmpty() + tab.groups).toMutableList()) }
            if (size(joined) < 10) small = joined else { made.add(joined); small = null }
        }
        small?.let { made.lastOrNull()?.groups?.addAll(it.groups) }
        if (made.size < 2) auto.free.addAll(0, auto.tabs.flatMap { it.groups })
        auto.tabs.clear()
        if (made.size >= 2) auto.tabs.addAll(made)
    }

    /** The group [piece] is sorted with; "@" and a tab's key for one that belongs to a tab itself. */
    fun groupOf(piece: Piece, setup: Setup, pieces: List<Piece>): String = Planner(pieces, setup).home(piece)

    /** [groupOf] each of [pieces]. */
    fun homes(pieces: List<Piece>, setup: Setup): Map<Piece, String> = Planner(pieces, setup).let { planner -> pieces.associateWith(planner::home) }

    /**
     * Every tab's cells, then the untabbed items'. Each owned piece is in exactly one cell that is not a copy. [now]: the key of the
     * tab a piece is in at present (0 none), where it stays when Auto tabs is off and its group has no tab. A group split that way is laid
     * out in each of its tabs on its own. Its gold line leads it where most of it is, with a copy of what lies in another tab; the other
     * tabs' parts lead with what they hold of it.
     */
    fun plan(pieces: List<Piece>, setup: Setup, now: (Piece) -> Int = { 0 }): List<Section> {
        val planner = Planner(pieces, setup, now)
        return (setup.tabs.tabs + null).map { Section(it, planner.Part(it).blocks()) }
    }

    // ---- the groups and their layouts

    /** A place in a layout: [piece], or null for an empty one that [edge] or [kept] holds open. [set]: "offhand" for a piece left alone of its set. */
    private class Spot(val piece: Piece?, val group: String, val set: String = piece?.set.orEmpty(), val copy: Boolean = false, val edge: Char? = null,
        val kept: Boolean = false)

    /** A layout: its picture and name, whether its groups line up in columns and so start a row, and how it arranges (pieces, turned round, the column it starts in). */
    private class Layout(val picture: String, val name: String, val rows: Boolean = false, val arrange: (List<Spot>, Boolean, Int) -> List<Spot?>)

    private class Kind(val group: Group, val holds: Set<String>, val layouts: List<Layout>)

    private class Style(val tabs: List<Pair<Int, String>>, val free: String)

    private fun String.words() = split(' ').filter { it.isNotEmpty() }

    private val GEAR_GROUPS = listOf("melee", "ranged", "magic", "void", "slayer")
    private val GOLD = listOf("melee", "ranged", "magic")
    /** Sets with a group of their own: a gold line never takes from them. */
    private val OWN_GROUP = mapOf("Void" to "void", "Slayer" to "slayer")
    /** Gear of no set: single pieces, which fill what the sets leave. */
    private val LOOSE = setOf("shared", "offhand", "weapons", "bolts", "arrows")

    /** The loose sets of ranged that stand together, with what they fire. */
    private val AMMO = setOf("weapons", "bolts", "arrows")

    /** The slots of a gold line, in order: helm, body, legs, boots, gloves, cape, amulet, ring, weapon, shield (ranged: ammunition). */
    private val GOLD_SLOTS = listOf(0, 4, 7, 10, 9, 1, 2, 12, 3, 5)
    private val BY_SLOT = listOf(0, 4, 7, 5, 3, 10, 9, 1, 2, 12, 13)
    private val DOWN_A_COLUMN = listOf(0, 4, 7, 10, 9, 5, 3, 1, 2, 12, 13)

    /** What leads a ranged gold line, with the ammunition it fires: the rest of ranged's weapons and ammunition stand with the ammunition. */
    private val LAUNCHERS = mapOf("zaryte crossbow" to Regex(" bolts"), "chaotic crossbow" to Regex("^(?!.*dragon bolts).* bolts"), "toxic blowpipe" to null,
        "rune crossbow" to Regex("^(?!.*dragon bolts).* bolts"))
    /** Prayer gear leads a gold line only where nothing stronger is owned. */
    private val PRAYER = setOf("Proselyte", "Initiate")

    private val order = compareBy<Spot> { it.piece!!.order }
    private fun rank(slots: List<Int>, spot: Spot) = slots.indexOf(spot.piece!!.slot)
    /** Helm, body, legs, and then the rest of a set. */
    private fun part(spot: Spot) = when (spot.piece!!.slot) { 0 -> 0; 4 -> 1; 7 -> 2; else -> 3 }

    private fun flow(spots: List<Spot>, turned: Boolean): List<Spot> = spots.sortedWith(order).let { if (turned) it.reversed() else it }

    private class Sets(val whole: List<List<Spot>>, val weapons: List<Spot>, val shared: List<Spot>)

    /** Gear by set: the general ones before Void and Slayer gear, the larger before pairs and single pieces, best first. */
    private fun sets(spots: List<Spot>, turned: Boolean): Sets {
        val (loose, worn) = spots.sortedWith(order).partition { it.set in LOOSE }
        val whole = worn.groupBy { it.set }.values.toList().let { if (turned) it.reversed() else it }
        fun loose(vararg sets: String) = sets.flatMap { set -> loose.filter { it.set == set } }
        return Sets(whole.sortedWith(compareBy({ it[0].set in OWN_GROUP }, { it.size <= 3 })), loose("offhand", "weapons", "bolts", "arrows"), loose("shared"))
    }

    /** Whole sets, never split over two rows: what is left of a row takes the next set that fits, then loose pieces. A set of more than ten takes rows of its own. */
    private fun across(spots: List<Spot>, turned: Boolean, at: Int): List<Spot?> {
        val sets = sets(spots, turned)
        val left = sets.whole.map { set -> set.sortedBy(::part) }.toMutableList()
        val loose = ArrayDeque(sets.shared + sets.weapons)
        val out = ArrayList<Spot?>()
        while (left.isNotEmpty()) {
            val room = 10 - (at + out.size) % 10
            val next = left.indexOfFirst { it.size <= room || room == 10 }
            if (next >= 0) out.addAll(left.removeAt(next)) else out.add(loose.removeFirstOrNull())
        }
        return out + loose
    }

    private val ACROSS = Layout("row", "Sets across", true, ::across)
    private val DOWN = Layout("col", "Sets down", true) { spots, _, _ -> spots } // columns() lays it out
    private val SLOTS = Layout("slot", "By slot") { spots, turned, _ ->
        spots.sortedWith(compareBy<Spot> { rank(BY_SLOT, it) }.thenBy { if (turned) it.piece!!.level else -it.piece!!.level }.then(order))
    }
    private val WORN = listOf(ACROSS, DOWN, SLOTS)

    private fun simple(picture: String, name: String, arrange: (List<Spot>) -> List<Spot>) = Layout(picture, name) { spots, _, _ -> arrange(spots) }
    private fun flow(picture: String, name: String) = Layout(picture, name) { spots, turned, _ -> flow(spots, turned) }
    private fun sorted(picture: String, name: String, by: (Piece) -> Int) = simple(picture, name) { it.sortedWith(compareBy<Spot> { s -> by(s.piece!!) }.then(order)) }
    private val MOST = simple("size", "Most first") { spots -> spots.sortedByDescending { it.piece!!.amount } }

    /** Pairs in columns, ten to a row: [first] of each over the other; [fill] takes the places the pairs leave open. */
    private fun over(pairs: List<List<Spot>>, fill: ArrayDeque<Spot>, first: (Piece) -> Boolean): List<Spot?> = pairs.chunked(10).flatMap { ten ->
        listOf(true, false).flatMap { top ->
            val row = ten.map<List<Spot>, Spot?> { pair -> pair.find { first(it.piece!!) == top } }.toMutableList()
            while (row.size < 10 && fill.isNotEmpty()) row.add(fill.removeFirst())
            while (row.size < 10 && top) row.add(null)
            row
        }
    } + fill

    private fun cape(piece: Piece) = piece.name.contains("cape", true)
    private fun full(piece: Piece) = piece.name.endsWith("(4)")
    private fun grimy(piece: Piece) = piece.name.startsWith("Grimy")
    private fun uncut(piece: Piece) = piece.name.startsWith("Uncut")
    private fun bar(piece: Piece) = piece.name.endsWith("bar")

    private fun ammunition(spot: Spot): Int = spot.piece!!.name.lowercase().let {
        when {
            "crossbow" in it -> 0
            "bolt" in it -> 1
            BOW.containsMatchIn(it) -> 2
            "arrow" in it -> 3
            else -> 4
        }
    }
    private val BOW = Regex("bow\\b|seercull")
    private val WEAPONS_FIRST = listOf(0, 3, 0, 2, 1)

    private val HOODS = Layout("over", "Hoods over capes", true) { spots, _, _ -> over(spots.sortedWith(order).groupBy { it.set }.values.toList(), ArrayDeque()) { !cape(it) } }

    private fun herbs(spots: List<Spot>) = spots.sortedWith(order).partition { it.piece!!.kind == "herbs" }.let { (herbs, rest) -> herbs.groupBy { it.set }.values.toList() to rest }
    private val GRIMY_OVER = Layout("over", "Clean under grimy", true) { spots, _, _ -> herbs(spots).let { (herbs, rest) -> over(herbs, ArrayDeque(rest), ::grimy) } }
    private val HERB_PAIRS = simple("pair", "In pairs") { spots -> herbs(spots).let { (herbs, rest) -> herbs.flatten() + rest } }
    private val BY_POTION = simple("trip", "By potion") { spots ->
        val (herbs, rest) = herbs(spots)
        herbs.flatMap { herb -> herb + rest.filter { it.set == herb[0].set } } + rest.filter { part -> herbs.none { it[0].set == part.set } }
    }

    private val RUNE_LEVELS = "Air Mind Water Mist Earth Dust Mud Fire Smoke Steam Body Lava Cosmic Chaos Astral Nature Law Death Blood Soul".words()

    private fun kind(key: String, name: String, icon: Int, holds: String, layouts: List<Layout> = listOf(flow("flow", "")), turns: Boolean = false) =
        Kind(Group(key, name, layouts.map { it.picture to it.name }, turns, icon), holds.words().toSet(), layouts)

    private val ALL = listOf(
        kind("carry", "Coins, pouches, teleports", 8013, "money pouch tele"),
        kind("tools", "Tools", 2347, "tools"),
        kind("capes", "Skillcapes", 9749, "capes", listOf(HOODS, sorted("slot", "Capes, then hoods") { if (cape(it)) 0 else 1 })),
        kind("melee", "Melee", 4716, "melee", WORN, true),
        kind("ranged", "Ranged", 3749, "", WORN, true),
        kind("magic", "Magic", 4708, "magic", WORN, true),
        kind("void", "Void", 11665, "", listOf(ACROSS)),
        kind("slayer", "Slayer gear", 16552, "", listOf(ACROSS)),
        kind("ammo", "Bows and ammo", 9185, "", listOf( // the strongest ammunition first, so its order is the other way round
            Layout("trip", "With its weapon") { spots, turned, _ -> flow(spots, !turned).sortedBy(::ammunition) },
            Layout("row", "Weapons, then ammo") { spots, turned, _ -> flow(spots, !turned).sortedBy { WEAPONS_FIRST[ammunition(it)] } }), true),
        kind("runes", "Runes", 560, "runes", listOf(flow("row", "By family"), simple("flow", "By level") { spots -> spots.sortedBy { RUNE_LEVELS.indexOf(it.piece!!.name.substringBefore(' ')) } }, MOST)),
        kind("food", "Food", 385, "food", listOf(flow("flow", "Heals most"), MOST), true),
        kind("potions", "Potions", 2434, "potions", listOf(flow("trip", "Doses together"), sorted("size", "Full ones first") { if (full(it)) 0 else 1 })),
        kind("herbs", "Herbs and secondaries", 207, "herbs seconds", listOf(GRIMY_OVER, HERB_PAIRS, BY_POTION)),
        kind("seeds", "Seeds", 5295, "seeds"),
        kind("metal", "Ores and bars", 2359, "metal", listOf(Layout("pair", "Ore beside bar") { spots, _, _ -> flow(spots, false).groupBy { it.set }.values.flatten() },
            sorted("slot", "Ores, then bars") { if (bar(it)) 1 else 0 }), true),
        kind("gems", "Gems", 1601, "gems", listOf(sorted("slot", "Cut, then uncut") { if (uncut(it)) 1 else 0 }, flow("pair", "In pairs"))),
        kind("wood", "Logs, planks, crafting", 1515, "wood"),
        kind("raw", "Raw food", 383, "raw"),
        kind("bones", "Bones", 536, "bones"),
        kind("charms", "Summoning", 12160, "charms"),
        kind("outfits", "Outfits", 1038, ""),
        kind("quest", "Quests and clues", 2574, "quest"),
        kind("junk", "Junk", 1925, "junk"),
        kind("other", "Everything else", 592, ""))

    /** The Value style's groups: a piece's own price, from this much up. */
    private val BANDS = listOf("v0" to 1_000_000, "v1" to 100_000, "v2" to 10_000, "v3" to 1_000, "v4" to 1, "v5" to 0)
    private val BY_VALUE = listOf(simple("flow", "Worth most each") { spots -> spots.sortedByDescending { it.piece!!.price } },
        simple("size", "Worth most in all") { spots -> spots.sortedByDescending { it.piece!!.price.toLong() * it.piece.amount } })
    private val VALUES = listOf(
        kind("v0", "Over 1m each", 1038, "", BY_VALUE), kind("v1", "100k to 1m", 4151, "", BY_VALUE), kind("v2", "10k to 100k", 5295, "", BY_VALUE),
        kind("v3", "1k to 10k", 385, "", BY_VALUE), kind("v4", "Under 1k", 1925, "", BY_VALUE), kind("v5", "No price", 989, "", BY_VALUE))

    private fun kinds(style: Int) = if (style == VALUE) VALUES else ALL
    private val byKey = (ALL + VALUES).associateBy { it.group.key }
    private val byContent = ALL.flatMap { kind -> kind.holds.map { it to kind.group.key } }.toMap()

    /** Each style's tabs (an icon and its groups) and what it leaves without one. */
    private val STYLES = listOf(
        Style(listOf(8013 to "carry potions food", 4716 to "melee void slayer", 9185 to "ranged ammo", 560 to "runes magic", 207 to "herbs seeds",
            1275 to "tools metal gems wood raw", 536 to "bones charms", 2574 to "capes outfits quest"), "junk other"),
        Style(listOf(8013 to "carry capes tools", 4716 to "melee ranged magic void slayer ammo", 561 to "runes", 385 to "food raw potions", 207 to "herbs seeds",
            2359 to "metal gems", 1515 to "wood", 536 to "bones charms"), "outfits quest junk other"),
        Style(listOf(4716 to "melee ranged magic void slayer ammo runes", 385 to "potions food carry", 207 to "herbs seeds", 1275 to "tools metal gems wood raw",
            536 to "bones charms", 2574 to "capes outfits quest", 1925 to "junk other"), ""),
        Style(listOf(1038 to "v0", 4151 to "v1", 5295 to "v2", 385 to "v3", 1925 to "v4"), "v5"))

    // ---- one bank, one setup

    /** What a plan works out once: each piece's group, the gold lines and the tab each piece goes to. */
    private class Planner(pieces: List<Piece>, val setup: Setup, val now: (Piece) -> Int = { 0 }) {
        private val shown = pieces.filter { it.owned || setup.missing }
        private val owned = pieces.filter { it.owned }
        private val tabs = setup.tabs
        /** Every group in the order the bank has them: who is asked first for a piece that is best for several. */
        private val groups = tabs.tabs.flatMap { it.groups } + tabs.free
        private val tabOfGroup = tabs.tabs.flatMap { tab -> tab.groups.map { it to tab.key } }.toMap()
        private val keys = tabs.tabs.map { it.key }.toSet() + 0
        private val known = kinds(setup.style).map { it.group.key }.toSet()

        /** The group or the tab [piece] was sent to by hand, if there is one still. */
        private fun moved(piece: Piece): String? = setup.moved[piece.id]?.takeIf { it in known || it.startsWith(TAB) && it.substring(1).toIntOrNull() in keys }

        private fun layoutOf(group: String) = byKey.getValue(group).layouts.let { it.getOrNull(setup.layout[group] ?: 0) ?: it[0] }
        private fun starred(group: String) = group in GOLD && setup.gold[group] == true && (setup.layout[group] ?: 0) < 2

        /** The launcher that leads ranged's gold line, and the best owned of what it fires. */
        private val leaders: Set<Int> by lazy {
            val ranged = owned.filter { it.kind == "ranged" && moved(it) == null }.sortedBy { it.order }
            val weapon = ranged.firstOrNull { it.set == "weapons" && it.name.lowercase() in LAUNCHERS }
            val fires = weapon?.let { LAUNCHERS.getValue(it.name.lowercase()) }
            val ammunition = if (fires == null) null else ranged.lastOrNull { it.slot == 13 && fires.containsMatchIn(it.name.lowercase()) } // ordered from the weakest
            if (starred("ranged")) setOfNotNull(weapon?.id, ammunition?.id) else emptySet()
        }

        /** Worn junk that is the strongest there is for its slot: gear, for who owns no better. */
        private val firstGear: Set<Int> by lazy {
            val worn = owned.filter { it.kind == "melee" || it.kind == "every" }.map { it.slot }.toSet()
            owned.filter { it.kind == "junk" && it.slot in GOLD_SLOTS && it.slot !in worn && it.slot != 12 }.groupBy { it.slot }.values
                .map { same -> same.maxWith(compareBy<Piece> { it.level }.thenBy { it.melee }.thenBy { it.order }).id }.toSet()
        }

        /** A piece's group by what it is, whatever gold line it leads. */
        private fun base(piece: Piece): String = moved(piece) ?: when {
            piece.set in OWN_GROUP -> OWN_GROUP.getValue(piece.set)
            piece.set == "cosmetic" -> "outfits"
            piece.kind == "every" -> if (piece.set == "Max") "capes" else "melee"
            piece.kind == "ranged" -> if (piece.set in AMMO && piece.id !in leaders) "ammo" else "ranged"
            piece.kind == "junk" && piece.id in firstGear -> "melee"
            else -> byContent[piece.kind] ?: "other"
        }

        /** The strongest worn with [style]: for each of [GOLD_SLOTS] the best piece owned, or null. */
        private val best: Map<String, List<Piece?>> by lazy { GOLD.filter { it in groups && starred(it) }.associateWith(::strongest) }

        private fun strongest(style: String): List<Piece?> {
            val all = owned.filter { it.set !in OWN_GROUP && (base(it) == style || it.kind == "every" && moved(it) == null) }.sortedBy { it.order }
            fun adds(piece: Piece) = when (style) { "melee" -> piece.melee; "ranged" -> piece.ranged; else -> piece.magic }
            return GOLD_SLOTS.map { place ->
                val slot = if (style == "ranged" && place == 5) 13 else place
                val (every, own) = all.filter { it.slot == slot }.partition { it.kind == "every" }
                val able = if (place == 3 || place == 5) own.filter { it.set in LOOSE }.ifEmpty { own } else own
                val first = able.firstOrNull { it.set !in PRAYER || able.none { other -> other.set !in PRAYER && other.level > it.level } }
                val shared = if (place == 0) null else every.maxByOrNull(::adds) // the first of equals, in order
                if (shared != null && (first == null || adds(shared) >= adds(first))) shared else first
            }
        }

        /** The first style a piece is strongest for: where it stands, the others showing a copy. */
        private val owner: Map<Int, String> by lazy {
            val m = HashMap<Int, String>()
            for (style in groups) best[style]?.forEach { if (it != null) m.putIfAbsent(it.id, style) }
            m
        }

        private val homes = HashMap<Piece, String>()
        fun home(piece: Piece): String = homes.getOrPut(piece) {
            if (setup.style == VALUE) moved(piece) ?: BANDS.first { piece.price >= it.second }.first
            else moved(piece) ?: owner[piece.id] ?: base(piece)
        }

        fun owned(group: String) = owned.count { home(it) == group }

        /** The key of the tab [piece] goes to, 0 for the untabbed items. */
        private fun tabOf(piece: Piece): Int = places.getOrPut(piece) {
            val group = home(piece)
            when {
                group.startsWith(TAB) -> group.substring(1).toInt()
                group in tabOfGroup -> tabOfGroup.getValue(group)
                setup.auto -> 0
                piece.owned -> now(piece).takeIf { it in keys } ?: 0
                else -> owned.filter { it.kind == piece.kind && it.set == piece.set }.most() ?: mainTab(group) // an outline: with the rest of its set
            }
        }
        private val places = HashMap<Piece, Int>()

        private fun List<Piece>.most(): Int? = groupingBy(::tabOf).eachCount().maxByOrNull { it.value }?.key

        /** The tab that holds most of [group]. */
        private fun mainTab(group: String): Int = tabOfGroup[group] ?: mains.getOrPut(group) { owned.filter { home(it) == group }.most() ?: 0 }
        private val mains = HashMap<String, Int>()

        private val byTab: Map<Int, Map<String, List<Piece>>> by lazy { shown.groupBy(::tabOf).mapValues { (_, here) -> here.groupBy(::home) } }

        /** What [tab] holds (null: the untabbed items). */
        inner class Part(val tab: Tab?) {
            private val key = tab?.key ?: 0
            private val here = byTab[key].orEmpty()
            private val given = tab?.groups ?: tabs.free
            /** Every group that can be here; those the tab was not given only show when they hold something. */
            private val list = if (tab == null || setup.auto) given else given + tabs.free
            private val groups = list.filter { it in given || it in here }

            private fun items(group: String) = here[group].orEmpty()

            /** [group]'s layout. Void and Slayer gear follow the style they stand behind, so that a run of gear is one picture. */
            private fun layout(group: String): Layout {
                if (group !in OWN_GROUP.values) return layoutOf(group)
                val behind = list.subList(0, list.indexOf(group)).takeLastWhile { it in GEAR_GROUPS }.lastOrNull { it in GOLD } ?: return ACROSS
                return layoutOf(behind).takeIf { it !== SLOTS } ?: ACROSS
            }

            /** The first of the neighbouring gear groups [group] is laid out with: what a pin in that run is kept under. */
            private fun runOf(group: String) = if (group !in GEAR_GROUPS) group else
                list.subList(0, list.indexOf(group) + 1).takeLastWhile { it in GEAR_GROUPS }.first()

            fun blocks(): List<Block> {
                val blocks = ArrayList<MutableList<String>>()
                for (group in groups) {
                    val runsOn = blocks.isNotEmpty() && (!layout(group).rows || group in GEAR_GROUPS && blocks.last().last() in GEAR_GROUPS)
                    if (runsOn) blocks.last().add(group) else blocks.add(mutableListOf(group))
                }
                val own = TAB + key
                if (own in here) blocks.lastOrNull()?.add(own) ?: blocks.add(mutableListOf(own))
                return blocks.map { Block(it, cells(it)) }
            }

            /** A block's cells. A group that runs on also fills the gaps the ones before it left. */
            private fun cells(groups: List<String>): List<Cell> {
                val out = ArrayList<Cell>()
                val kept = HashSet<Int>()
                var i = 0
                while (i < groups.size) {
                    if (groups[i] in GEAR_GROUPS) {
                        val run = groups.drop(i).takeWhile { it in GEAR_GROUPS }
                        i += run.size
                        val name = runOf(run[0])
                        gear(run, name).forEachIndexed { at, spot ->
                            if (spot?.kept == true) kept.add(out.size)
                            out.add(Cell(spot?.piece, spot?.group ?: run[0], spot?.copy == true, spot?.edge, name, at))
                        }
                        continue
                    }
                    val group = groups[i++]
                    val end = out.size
                    var gap = 0
                    plain(group).forEachIndexed { at, spot ->
                        val cell = Cell(spot?.piece, group, spot?.copy == true, null, group, at)
                        if (spot != null) while (gap < end && (out[gap].piece != null || out[gap].edge != null || gap in kept)) gap++
                        if (spot != null && gap < end) out[gap] = cell else out.add(cell)
                    }
                }
                while (out.isNotEmpty() && out.last().piece == null) out.removeAt(out.size - 1)
                return out
            }

            /** What [layout] makes of [spots]; what it has no place for (a second cape of one skill) follows. */
            private fun arrange(group: String, layout: Layout, spots: List<Spot>, at: Int = 0): List<Spot?> {
                val placed = layout.arrange(spots, group in setup.turned, at)
                return if (placed.count { it != null } == spots.size) placed else placed + (spots - placed.filterNotNull().toSet()).sortedWith(BankPlan.order)
            }

            /** The pieces moved by hand to a cell of [run] go there, and what stood there takes their place. */
            private fun pinned(spots: MutableList<Spot?>, run: String): MutableList<Spot?> {
                for ((id, to) in setup.pins[run].orEmpty().toSortedMap()) {
                    val from = spots.indexOfFirst { it != null && it.piece?.id == id && !it.copy }
                    if (from < 0 || to < 0) continue
                    while (spots.size <= to) spots.add(null)
                    spots[from] = spots.set(to, spots[from])
                }
                return spots
            }

            /** A group that is not gear. */
            private fun plain(group: String): List<Spot?> {
                val spots = items(group).map { Spot(it, group) }.toMutableList()
                if (group == "capes" && spots.any { it.set == "Max" && !cape(it.piece!!) }) { // worn with everything it stands in a gold line: here beside its hood
                    shown.filter { it.kind == "every" && it.set == "Max" && cape(it) && home(it) != group }.mapTo(spots) { Spot(it, group, copy = true) }
                }
                if (group.startsWith(TAB)) return pinned(flow(spots, false).toMutableList(), group)
                val out = pinned(arrange(group, layout(group), spots).toMutableList(), group)
                while (out.isNotEmpty() && out.last() == null) out.removeAt(out.size - 1)
                return out
            }

            // ---- gear

            private fun gear(run: List<String>, name: String): List<Spot?> {
                val out = ArrayList<Spot?>()
                var i = 0
                while (i < run.size) {
                    val down = layout(run[i]) === DOWN
                    val same = run.drop(i).takeWhile { (layout(it) === DOWN) == down }
                    i += same.size
                    if (down) {
                        while (out.size % 10 != 0) out.add(null)
                        out.addAll(columns(same))
                    } else rows(same, out)
                }
                return pinned(out, name)
            }

            private fun main(group: String) = mainTab(group) == key
            private fun leads(group: String) = starred(group) && (main(group) || best.getValue(group).any { it != null && real(it, group) })
            private fun real(piece: Piece, group: String) = home(piece) == group && tabOf(piece) == key

            /** A style's gold line, ten places, each with its [edge]; a copy for what stands elsewhere. Where only a part of the style is, just what is here. */
            private fun gold(group: String, edge: Char): List<Spot> = best.getValue(group).map { piece ->
                if (piece == null || !main(group) && !real(piece, group)) Spot(null, group, edge = edge)
                else Spot(piece, group, copy = !real(piece, group), edge = edge)
            }
            /** Missing outlines what a gold line lacks; elsewhere, and in a part of a style, it closes up. */
            private fun outlined(group: String) = setup.missing && main(group)

            /** What a style's gold line leaves. One piece left of a set stands with the loose ones, and a set in gold is not outlined again. */
            private fun rest(group: String): List<Spot> {
                val items = items(group)
                if (!starred(group)) return items.map { Spot(it, group) }
                val gold = best.getValue(group).filterNotNull().toSet()
                val left = items.filter { it !in gold }
                val size = left.groupingBy { it.set }.eachCount()
                return left.mapNotNull {
                    val alone = size.getValue(it.set) < 2
                    if (!it.owned && alone) null else Spot(it, group, if (it.owned && alone && it.set !in LOOSE) "offhand" else it.set)
                }
            }

            /** The gold lines one under the other, and then each group's own layout. */
            private fun rows(run: List<String>, out: MutableList<Spot?>) {
                val rest = run.associateWithTo(HashMap(), ::rest)
                for (group in run) if (leads(group)) {
                    var line = gold(group, 'g')
                    val empty = line.count { it.piece == null }
                    if (!outlined(group) && empty > 0) {
                        val loose = rest.getValue(group).filter { it.set in LOOSE && it.piece!!.owned }
                        if (main(group) && loose.size >= empty) { // loose pieces fill the row
                            val fill = ArrayDeque(loose.takeLast(empty))
                            rest[group] = rest.getValue(group) - fill.toSet()
                            line = line.map { if (it.piece == null) fill.removeFirst() else it }
                        } else line = line.filter { it.piece != null }
                    }
                    if (line.size == 10) while (out.size % 10 != 0) out.add(null)
                    out.addAll(line)
                }
                // Void and Slayer gear have no loose pieces to end a row with: behind a style they stand between its sets and its loose ones
                var i = 0
                while (i < run.size) {
                    val group = run[i++]
                    var spots = rest.getValue(group)
                    while (layout(group) === ACROSS && i < run.size && run[i] in OWN_GROUP.values && layout(run[i]) === ACROSS) spots = spots + rest.getValue(run[i++])
                    out.addAll(arrange(group, layout(group), spots, out.size % 10))
                }
            }

            /**
             * Sets down: all of it stands in columns. The gold blocks, two columns each; a column a set; and then the loose pieces, each column filled
             * from the top. A loose piece also fills a gap under a set, its own set's weapon before any other.
             */
            private fun columns(run: List<String>): List<Spot?> {
                class Stack(val group: String, val set: String?, val columns: List<List<Spot?>>)
                val out = ArrayList<Spot?>()
                val loose = ArrayList<Spot>()
                val general = ArrayList<Stack>()
                val own = ArrayList<Stack>()
                for (group in run) {
                    val sets = sets(rest(group), group in setup.turned)
                    for (set in sets.whole) column(set).chunked(10).forEach { (if (set[0].set in OWN_GROUP) own else general).add(Stack(group, set[0].set, it)) }
                    loose += sets.weapons + sets.shared
                }
                val gold = run.filter(::leads).map { group ->
                    val line = gold(group, 'a')
                    val empty = line.count { it.piece == null }
                    val blocks = GOLD_BLOCK.mapIndexed { side, places ->
                        places.map { line[it].run { Spot(piece, group, copy = copy, edge = if (side == 0) 'a' else 'b') } }
                    }
                    Stack(group, null, when {
                        outlined(group) -> blocks
                        main(group) && loose.size >= empty -> blocks.map { block -> block.map { if (it.piece == null) null else it } }
                        else -> blocks.map { block -> block.filter { it.piece != null } }
                    })
                }
                val left = (gold + general + own).toMutableList()

                /** The loose piece for a gap in a column of [group]: [set]'s own weapon, then the style's next weapon, then anything of it, then anything. */
                fun fill(group: String, set: String?): Spot? {
                    if (loose.isEmpty()) return null
                    var i = if (set == null) -1 else loose.indexOfFirst { it.group == group && it.piece!!.name.substringBefore(' ') == set }
                    if (i < 0) i = loose.indexOfFirst { it.group == group && it.piece!!.slot == 3 }
                    if (i < 0) i = loose.indexOfFirst { it.group == group }
                    return loose.removeAt(maxOf(i, 0))
                }

                while (left.isNotEmpty()) {
                    val band = ArrayList<Pair<Stack, List<Spot?>>>() // the columns that share these rows
                    var i = 0
                    while (i < left.size && band.size < 10) {
                        if (band.size + left[i].columns.size <= 10) left.removeAt(i).let { stack -> stack.columns.mapTo(band) { stack to it } } else i++
                    }
                    val height = band.maxOf { it.second.size }
                    val at = out.size
                    repeat(height * 10) { out.add(null) }
                    band.forEachIndexed { x, (_, column) -> column.forEachIndexed { y, spot -> out[at + y * 10 + x] = spot } }
                    band.forEachIndexed { x, (stack, _) ->
                        for (y in 0 until height) if (out[at + y * 10 + x] == null) {
                            out[at + y * 10 + x] = fill(stack.group, stack.set) ?: if (stack.set == null) Spot(null, stack.group, kept = true) else null
                        }
                    }
                    if (left.isEmpty()) for (x in band.size until 10) for (y in 0 until height) out[at + y * 10 + x] = loose.removeFirstOrNull()
                }
                while (loose.isNotEmpty()) {
                    val count = minOf(loose.size, 50)
                    val height = (count + 9) / 10
                    val full = count - (height - 1) * 10 // so many columns reach the last row
                    val at = out.size
                    repeat(height * 10) { out.add(null) }
                    for (x in 0 until 10) for (y in 0 until if (x < full) height else height - 1) out[at + y * 10 + x] = loose.removeAt(0)
                }
                return out
            }
        }

        /** The two columns of a gold block: helm, body, legs, boots, gloves; weapon, shield, cape, amulet, ring. */
        private val GOLD_BLOCK = listOf(listOf(0, 1, 2, 3, 4), listOf(8, 9, 5, 6, 7))

        /**
         * A set as columns of five: helm, body and legs keep their rows across the sets, boots and gloves (or its weapon) under them; a
         * second helm starts a second column.
         */
        private fun column(set: List<Spot>): List<List<Spot?>> {
            val pieces = set.sortedWith(compareBy<Spot> { rank(DOWN_A_COLUMN, it) }.then(BankPlan.order))
            if (pieces.none { it.piece!!.slot == 4 || it.piece.slot == 7 }) return pieces.chunked(5)
            val first = arrayOfNulls<Spot>(5)
            val more = ArrayList<Spot>()
            for (spot in pieces) {
                val row = part(spot).takeIf { it < 3 } ?: if (first[3] == null) 3 else 4
                if (first[row] == null) first[row] = spot else more.add(spot)
            }
            return listOf(first.toList().dropLastWhile { it == null }) + more.chunked(5)
        }
    }
}
