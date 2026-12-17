package content.minigame.dungeoneering

import core.ServerConstants
import java.io.File

/**
 * Dungeoneering's ids, named as 601 numbers them (the cache tool's Rs601.kt ports them): an npc and an obj keep 601's
 * id shifted by a fixed amount, a loc, seq or spot is looked up in data/dungeoneering/, which the cache tool writes; so
 * is an npc or obj only build 634 has.
 */
object Dg {
    fun npc(id601: Int): Int = id601 + 289
    fun obj(id601: Int): Int = id601 + 1400

    /** 601's tools and the overworld's twin a toolbelt holds, which counts as the floor's (Supplies.beltCovers). */
    val BELT = mapOf(17883 to 2347, 17754 to 946, 17446 to 1733, 17447 to 1734, 17444 to 1755, 17678 to 590, 17794 to 309)
    /** [p] carries 601's tool [tool601], or holds its twin on their toolbelt (the inventory's check asks the belt). */
    fun hasTool(p: core.game.node.entity.player.Player, tool601: Int): Boolean = core.api.inInventory(p, obj(tool601))

    /**
     * The puzzle npcs 601 draws once per theme: each family's Frozen id and the step to the next theme's look. 601 has
     * three looks of each, in its release order (Frozen, Abandoned, Furnished: the sliding statues in fours, the rest in
     * threes); Occult's and Warped's come with 634. Occult's sliding, follow-the-leader and broken statues are 634's
     * with Furnished's models, so Occult takes Furnished's ids for them ([OCCULT_AS_FURNISHED]); its monolith is 634's
     * own ([OCCULT_634]); its stone weapon statues, whose order in 634 isn't told, stay Frozen's, as Warped's do.
     * Warped's sliding statues and monolith are its own ([WARPED_634]); its follow-the-leader and broken statues are
     * Occult's (Furnished's models).
     */
    private val THEMED_NPCS: Map<Int, Int> = ((10942..10945) + (10954..10957)).associateWith { 4 } +
        listOf(10966, 10969, 10972, 10975, 10978, 11036, 11039, 11042, 11045, 11048, 11051).associateWith { 1 }
    private val OCCULT_AS_FURNISHED = (10942..10945) + (10954..10957) + listOf(10966, 10969, 10972)
    private val OCCULT_634 = mapOf(10975 to 12175, 10978 to 12176)
    private val WARPED_634 = ((10942..10945).zip(12952..12955) + (10954..10957).zip(12956..12959)).toMap() + mapOf(10975 to 12971, 10978 to 12972)
    /** 601's npc [id601] (Frozen's) in [theme]'s look, as ours. */
    fun npc(id601: Int, theme: Theme): Int {
        if (theme == Theme.OCCULT) OCCULT_634[id601]?.let { return npc634(it) }
        if (theme == Theme.WARPED) WARPED_634[id601]?.let { return npc634(it) }
        val look = when {
            theme.ordinal <= 2 -> theme.ordinal
            theme >= Theme.OCCULT && id601 in OCCULT_AS_FURNISHED -> 2
            else -> 0
        }
        return npc(id601 + (THEMED_NPCS[id601] ?: 0) * look)
    }
    /** Every theme's npc for [ids601] (Frozen's), as ours: what a listener answers to. */
    fun npcs(ids601: Iterable<Int>): IntArray = ids601.flatMap { id -> Theme.values().map { npc(id, it) } }.distinct().toIntArray()
    /** The dungeons' own objs (601's 15707-18329): what a floor gives, taken back when you leave. */
    val DUNGEON_OBJS: IntRange = obj(15707)..obj(18329)

    val locs: Map<Int, Int> by lazy { load(File(ServerConstants.DATA_PATH, "dungeoneering/locs.txt")) }
    /** 601's loc [id601] as ours: every loc a floor places is ported, so one missing is a bug. */
    fun loc(id601: Int): Int = locs[id601] ?: error("601 loc $id601 is not ported (Rs601.kt)")
    /**
     * 601's id of our loc [id], or null for a loc not Dungeoneering's; another theme's loc answers as its Frozen twin
     * (themes.txt), so what Frozen's code compares holds on every theme.
     */
    fun loc601(id: Int): Int? = back[id]?.let { frozen[it] ?: VARIANTS.entries.firstOrNull { e -> e.value == it }?.key ?: it }

    /**
     * Frozen's locs that some template rooms hold as another of 634's in place of their theme's twin (Occult's second
     * row of puzzle rooms: the statue places, the keystone bridge's mining rock, the winch room's anvil; Warped's second rune-covered door and last groove), answering as Frozen's as twins do.
     */
    private val VARIANTS = mapOf(49628 to 54007, 49631 to 54008, 54182 to 54185, 54257 to 54260, 49540 to 35281, 49412 to 33921)
    private val back: Map<Int, Int> by lazy { locs.entries.associate { it.value to it.key } }

    /**
     * Each theme's twin of a Frozen loc (data/dungeoneering/themes.txt, the cache tool writes it: Frozen's 601 id, the
     * theme, the theme's 601 id); a loc not in it is the same on every theme. The members' skill doors, which Frozen
     * lacks, are named by Abandoned's id.
     */
    private val themes: List<Map<Int, Int>> by lazy {
        val f = File(ServerConstants.DATA_PATH, "dungeoneering/themes.txt")
        val rows = if (!f.exists()) emptyList() else f.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { l -> l.split(' ').map { it.toInt() } }
        List(Theme.values().size) { t -> rows.filter { it[1] == t }.associate { it[0] to it[2] } }
    }
    private val frozen: Map<Int, Int> by lazy { themes.flatMap { m -> m.entries.map { it.value to it.key } }.toMap() }
    private val themeOf601: Map<Int, Int> by lazy { themes.withIndex().flatMap { (t, m) -> m.values.map { it to t } }.toMap() }

    /** 601's loc [id601] (Frozen's) in [theme]'s look, as ours. */
    fun loc(id601: Int, theme: Int): Int = loc(themes.getOrNull(theme)?.get(id601) ?: id601)
    fun loc(id601: Int, theme: Theme): Int = loc(id601, theme.ordinal)
    /** The theme our loc [id] is drawn for (Frozen for one every theme shares). */
    fun themeOf(id: Int): Int = back[id]?.let { themeOf601[it] } ?: 0
    /** 601's loc [id601] in the look of our loc [like]'s theme: what a loc becomes when it changes state. */
    fun like(like: Int, id601: Int): Int = loc(id601, themeOf(like))
    /** Every theme's loc for [ids601] (Frozen's), as ours: what a listener answers to. */
    fun locs(vararg ids601: Int): IntArray = locs(ids601.toList())
    fun locs(ids601: Iterable<Int>): IntArray =
        ids601.flatMap { id -> themes.indices.map { loc(id, it) } + listOfNotNull(VARIANTS[id]).map { loc(it) } }.distinct().toIntArray()

    private val seqs: Map<Int, Int> by lazy { load(File(ServerConstants.DATA_PATH, "dungeoneering/seqs.txt")) }
    private val spots: Map<Int, Int> by lazy { load(File(ServerConstants.DATA_PATH, "dungeoneering/spots.txt")) }
    /** 601's seq and spot [id601] as ours (data/dungeoneering/seqs.txt and spots.txt, as locs). */
    fun seq(id601: Int): Int = seqs[id601] ?: error("601 seq $id601 is not ported (Rs601.kt)")
    fun spot(id601: Int): Int = spots[id601] ?: error("601 spot $id601 is not ported (Rs601.kt)")

    private val npcs634: Map<Int, Int> by lazy { load(File(ServerConstants.DATA_PATH, "dungeoneering/npcs634.txt")) }
    private val objs634: Map<Int, Int> by lazy { load(File(ServerConstants.DATA_PATH, "dungeoneering/objs634.txt")) }
    /** An npc or obj only build 634 has, by 634's id, as ours (data/dungeoneering/npcs634.txt and objs634.txt). */
    fun npc634(id634: Int): Int = npcs634[id634] ?: error("634 npc $id634 is not ported (Rs601.kt)")
    /** Ours of those of [ids634] that are ported. */
    fun ported634(ids634: IntRange): List<Int> = ids634.mapNotNull { npcs634[it] }
    /** 634's id of our npc [id], or null for one not 634's own. */
    fun id634(id: Int): Int? = npcsBack634[id]
    private val npcsBack634: Map<Int, Int> by lazy { npcs634.entries.associate { it.value to it.key } }
    fun obj634(id634: Int): Int = objs634[id634] ?: error("634 obj $id634 is not ported (Rs601.kt)")

    fun load(f: File): Map<Int, Int> = if (!f.exists()) emptyMap() else f.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        .associate { line -> line.split(' ').let { it[0].toInt() to it[1].toInt() } }
}
