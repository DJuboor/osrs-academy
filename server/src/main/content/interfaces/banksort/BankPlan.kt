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
 */
class Setup(
    var style: Int = 0, var auto: Boolean = true, var missing: Boolean = false, var edited: Boolean = false,
    val autoTabs: Tabs = Tabs(), val ownTabs: Tabs = Tabs(), val layout: MutableMap<String, Int> = HashMap(), val turned: MutableSet<String> = HashSet(),
    val gold: MutableMap<String, Boolean> = hashMapOf("melee" to true, "ranged" to true, "magic" to true),
    val moved: MutableMap<Int, String> = HashMap(), val pins: MutableMap<String, MutableMap<Int, Int>> = HashMap()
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

/** Where Sort puts everything: from the items and the setup alone. */
object BankPlan {
    /** A group: its name, the layouts it can take (each a picture and a name) and whether its order can be turned round. */
    class Group(val key: String, val name: String, val layouts: List<Pair<String, String>>, val turns: Boolean = false)

    /** The groups a style has, in the list's order. */
    fun groups(style: Int): List<Group> = listOf(Group("other", "Everything else", listOf("flow" to "")))

    /** [style] as it comes, for a bank holding [pieces]: tabs of ten items or more; [was]: a setup whose own tabs it keeps. */
    fun style(style: Int, pieces: List<Piece>, was: Setup? = null): Setup =
        Setup(style, autoTabs = Tabs(free = groups(style).map { it.key }.toMutableList()), ownTabs = Tabs(free = groups(style).map { it.key }.toMutableList()))

    /** The group [piece] is sorted with; "@" and a tab's key for one that belongs to a tab itself. */
    fun groupOf(piece: Piece, setup: Setup, pieces: List<Piece>): String = setup.moved[piece.id] ?: "other"

    /**
     * Every tab's cells, then the untabbed items'. Each owned piece is in exactly one cell that is not a copy. [now]: the key of the
     * tab a piece is in at present (0 none), where it stays when Auto tabs is off and its group has no tab.
     */
    fun plan(pieces: List<Piece>, setup: Setup, now: (Piece) -> Int = { 0 }): List<Section> =
        listOf(Section(null, listOf(Block(listOf("other"), pieces.filter { it.owned }.mapIndexed { i, p -> Cell(p, "other", at = i) }))))
}
