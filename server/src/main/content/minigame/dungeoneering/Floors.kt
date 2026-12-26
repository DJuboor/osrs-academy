package content.minigame.dungeoneering

import core.game.node.entity.skill.Skills
import kotlin.math.roundToInt

/** A dungeon's size: its grid and the party it allows (README: the 2010 wiki's Dungeoneering page). */
enum class DungeonSize(val width: Int, val height: Int, val minParty: Int) {
    SMALL(4, 4, 1), MEDIUM(4, 8, 1), LARGE(8, 8, 3);
}

/** A Daemonheim boss: its theme and the floors it guards (README: the 2010 wiki's Dungeoneering/Bosses). */
enum class Boss(val theme: Theme, val firstFloor: Int, val lastFloor: Int, val alsoFrom: Int = -1) {
    GLUTTONOUS_BEHEMOTH(Theme.FROZEN, 1, 11), ASTEA_FROSTWEB(Theme.FROZEN, 1, 11), ICY_BONES(Theme.FROZEN, 1, 11),
    LUMINESCENT_ICEFIEND(Theme.FROZEN, 3, 11), PLANE_FREEZER_LAKHRAHNAZ(Theme.FROZEN, 6, 11), TOKASH_THE_BLOODCHILLER(Theme.FROZEN, 9, 11),
    DIVINE_SKINWEAVER(Theme.ABANDONED, 12, 17, 30), HOBGOBLIN_GEOMANCER(Theme.ABANDONED, 12, 17, 30), BULWARK_BEAST(Theme.ABANDONED, 12, 17, 30),
    UNHOLY_CURSEBEARER(Theme.ABANDONED, 15, 17, 30), SHADOW_FORGER_IHLAKHIZAN(Theme.ABANDONED, 30, 35), BALLAK_THE_PUMMELLER(Theme.ABANDONED, 33, 35),
    RAMMERNAUT(Theme.FURNISHED, 18, 29), STOMP(Theme.FURNISHED, 18, 29), HARLAKK_THE_RIFTSPLITTER(Theme.FURNISHED, 18, 29),
    LEXICUS_RUNEWRIGHT(Theme.FURNISHED, 20, 29), SAGITTARE(Theme.FURNISHED, 23, 29), NIGHT_GAZER_KHIGHORAHK(Theme.FURNISHED, 26, 29),
    SKELETAL_TRIO(Theme.OCCULT, 36, 47), RUNEBOUND_BEHEMOTH(Theme.OCCULT, 36, 47), GRAVECREEPER(Theme.OCCULT, 36, 47),
    NECROLORD(Theme.OCCULT, 39, 47), FLESH_SPOILER_HAASGHENAHK(Theme.OCCULT, 42, 47), YKLAGOR_THE_THUNDEROUS(Theme.OCCULT, 45, 47),
    BLINK(Theme.WARPED, 48, 60), WARPED_GULEGA(Theme.WARPED, 48, 60), DREADNAUT(Theme.WARPED, 48, 60),
    HOPE_DEVOURER(Theme.WARPED, 51, 60), WORLD_GORGER_SHUKARHAZH(Theme.WARPED, 54, 60), KALGER_THE_WARMONGER(Theme.WARPED, 57, 60);

    /** Whether this boss can guard [floor]: within its floors, or from [alsoFrom] to Abandoned 2's last (35). */
    fun guards(floor: Int) = floor in firstFloor..lastFloor || (alsoFrom > 0 && floor in alsoFrom..35)
}

/**
 * Daemonheim's floors as the 2010-2011 wiki gives them (README): 60 floors over five themes, Abandoned twice; floor N
 * asks Dungeoneering 2N - 1; six complexities, each with an XP penalty; tokens at one per 10 XP gained; up to four
 * bound items by level.
 */
object Floors {
    const val LAST = 60
    const val MAX_PARTY = 5

    fun theme(floor: Int): Theme = when (floor) {
        in 1..11 -> Theme.FROZEN
        in 12..17 -> Theme.ABANDONED
        in 18..29 -> Theme.FURNISHED
        in 30..35 -> Theme.ABANDONED
        in 36..47 -> Theme.OCCULT
        in 48..LAST -> Theme.WARPED
        else -> throw IllegalArgumentException("floor $floor")
    }

    /** Dungeoneering level a floor asks: 2N - 1. */
    fun level(floor: Int): Int = 2 * floor - 1

    /** The deepest floor [level] reaches. */
    fun deepest(level: Int): Int = ((level + 1) / 2).coerceIn(1, LAST)

    /** The deepest floor every member reaches: a party's own limit. */
    fun deepest(levels: List<Int>): Int = levels.minOf { deepest(it) }

    /** XP kept at each complexity (1-6): penalties of 50, 45, 40, 35 and 30%, none at 6. */
    private val KEPT = intArrayOf(50, 55, 60, 65, 70, 100)
    fun complexityKept(complexity: Int): Double = KEPT[complexity - 1] / 100.0

    /**
     * The x of the start-room templates a floor of [complexity] uses: the start rooms "expand or contract according to
     * the complexity" (Rooms page, 2010-07), and 601's squares hold four columns of them: x 64 bare (complexity 1-2),
     * 80 with the furnace, anvils and Runecrafting altar (3), 96 adding the spinning wheel (4), 112 adding the Summoning
     * obelisk and water trough (5-6).
     */
    fun startColumn(complexity: Int) = 64 + 16 * (complexity - 2).coerceIn(0, 3)

    /** Skill doors appear from complexity 5 (main page, 2010-09). */
    fun skillDoors(complexity: Int) = complexity >= 5

    /** Sizes a party of [size] may pick: large needs three or more. */
    fun sizes(party: Int): List<DungeonSize> = DungeonSize.values().filter { party >= it.minParty }

    /** The bosses that can guard [floor]. */
    fun bosses(floor: Int): List<Boss> = Boss.values().filter { it.theme == theme(floor) && it.guards(floor) }

    /**
     * What each floor is worth in a small dungeon of complexity 1, before the end screen's gains and losses. Floors 1 to 35
     * are what a player wrote down floor by floor (Talk:Dungeoneering/Prestige, April and July 2011: rooms, kills and time
     * made no difference); 36 to 60 carry on their growth, 6.5% a floor falling to 4.7%, through the two prestiges the
     * same table holds (42 and 44) and an end screen of July 2011 (floor 37).
     */
    private val WORTH = intArrayOf(
        101, 123, 144, 166, 188, 210, 232, 254, 277, 299, 322, 345, 367, 390, 413,
        436, 460, 483, 510, 538, 575, 627, 681, 738, 799, 863, 930, 1000, 1074, 1152,
        1230, 1316, 1405, 1499, 1597, 1701, 1809, 1922, 2039, 2161, 2288, 2419, 2554, 2693, 2839,
        2991, 3150, 3316, 3489, 3669, 3856, 4051, 4254, 4465, 4684, 4912, 5148, 5393, 5647, 5911)
    /**
     * A size's worth at complexity 6, by complexity 1's small: small from the end screens of spring 2010 (floor 19: 1,903),
     * medium from those of July 2011 (floor 37: 11,734 with some rooms shut), large from the wiki's "about 200K" for
     * prestige 60, floor 60 with five players (2010-12), and "40k-50k" for floors 30 to 35 (2010-06).
     */
    private val SIZE_WORTH = doubleArrayOf(3.73, 7.2, 21.8)
    /** A complexity's share of complexity 6's worth: 1's is known (small, 1 in 3.73), those between are ours, in even steps. */
    private fun complexityWorth(complexity: Int): Double = (1 + 2.73 * (complexity.coerceIn(1, 6) - 1) / 5) / 3.73
    /** What a prestige above the floor loses for each floor between them (the same table: 42's 2,427 shows as 2,189 on floor 1). */
    private const val PRESTIGE_GAP = 0.0024

    /**
     * A floor's worth with every room open (the end screen's "Floor XP"), as in 2010 and 2011: Jagex at least doubled what
     * a lone player gets on 13 November 2012, so later numbers are no guide.
     */
    fun floorXp(floor: Int, size: DungeonSize, opened: Double = 1.0, complexity: Int = 6): Double =
        if (floor <= 0) 0.0 else WORTH[minOf(floor, WORTH.size) - 1] * SIZE_WORTH[size.ordinal] * complexityWorth(complexity) * opened

    /** The end screen's "Prestige XP": the floor the prestige names, a little less the further it is above [floor]. */
    fun prestigeXp(prestige: Int, floor: Int, size: DungeonSize, opened: Double = 1.0, complexity: Int = 6): Double =
        floorXp(prestige, size, opened, complexity) * (1 - PRESTIGE_GAP * maxOf(0, prestige - floor))

    /** A floor's gains and losses as the end screen's own clientscripts hold them (634's 3267 and 3273 to 3275): medium and large. */
    private val SIZE = doubleArrayOf(0.0, 0.0792, 0.1583)
    /** Every bonus room opened. */
    private const val BONUS_ROOMS = 0.1267
    /** The most the level mod gives, which Jagex's world sent and no script holds. */
    private const val LEVEL_MOD = 0.10
    /** By party size, then by the difficulty set, 1 up to the party's size. */
    private val DIFFICULTY = arrayOf(
        doubleArrayOf(0.0), doubleArrayOf(-0.076, 0.0507), doubleArrayOf(-0.152, 0.019, 0.095),
        doubleArrayOf(-0.228, -0.076, 0.0633, 0.1457), doubleArrayOf(-0.304, -0.1267, 0.038, 0.114, 0.19))
    private const val GUIDE_KEPT = 0.9
    /** A tenth a death, for six at most. */
    private fun deathsKept(deaths: Int) = 1 - 0.1 * deaths.coerceIn(0, 6)

    fun difficulty(party: Int, difficulty: Int): Double = DIFFICULTY[party.coerceIn(1, 5) - 1].let { it[difficulty.coerceIn(1, it.size) - 1] }

    /**
     * The end screen's sum, as its clientscripts work it out: base XP is the average of the floor's and the prestige's (none
     * for a floor done since the last reset), times 1 plus size, bonus rooms, difficulty and the level mod (up to 10%, full
     * at three quarters of the monsters in opened rooms killed: "the full 10% can be obtained without killing all"), and
     * that times what complexity, guide mode and deaths each leave. A floor left early pays a half of its base for the rooms
     * opened, none under half of them (Rooms page, 2010-07).
     */
    fun xp(r: FloorResult): Int = breakdown(r).xp

    /** [xp] line by line, as the end screen shows it. */
    fun breakdown(r: FloorResult): FloorXp {
        val floor = floorXp(r.floor, r.size, r.opened, r.complexity)
        val prestige = prestigeXp(if (r.repeat) 0 else r.prestige, r.floor, r.size, r.opened, r.complexity)
        val base = (floor + prestige) / 2
        val x = FloorXp(r, floor.toInt(), prestige.toInt(), base.toInt(), SIZE[r.size.ordinal], BONUS_ROOMS * r.bonusOpened,
            difficulty(r.partySize, r.difficulty), LEVEL_MOD * minOf(1.0, r.killed / 0.75),
            complexityKept(r.complexity), if (r.guide) GUIDE_KEPT else 1.0, deathsKept(r.deaths), 0)
        val xp = if (r.finished) base * x.modifier else if (r.opened < 0.5) 0.0 else base / 2
        return x.copy(xp = xp.toInt(), tokens = tokens(xp.toInt()))
    }

    /** Tokens for [xp] Dungeoneering XP gained: one per 10, rounded down. */
    fun tokens(xp: Int): Int = xp / 10

    /**
     * [x] as a world pays it with its dg_xp dial at [xpDial] and dg_tokens at [tokenDial]: the floor's worth, the
     * prestige's, their average and the total x [xpDial], so the end screen's lines still add up; the tokens 2010's (a
     * tenth of the XP before the dial) x [tokenDial].
     */
    fun paid(x: FloorXp, xpDial: Double, tokenDial: Double): FloorXp = x.copy(
        floor = (x.floor * xpDial).roundToInt(), prestige = (x.prestige * xpDial).roundToInt(), base = (x.base * xpDial).roundToInt(),
        xp = (x.xp * xpDial).roundToInt(), tokens = (x.tokens * tokenDial).roundToInt())

    /** Bound items worn on a floor at Dungeoneering [level] (the 2013 wiki, from 13 November 2012): 1, 2 from 20, 3 from 50, 4 from 90, 5 at 120. */
    fun binds(level: Int): Int = when { level >= 120 -> 5; level >= 90 -> 4; level >= 50 -> 3; level >= 20 -> 2; else -> 1 }

    /** Prayer points a dungeon's altars give back in total: Prayer level times 1, 2 or 3 by size. */
    fun prayerCap(prayer: Int, size: DungeonSize): Int = prayer * (size.ordinal + 1)

    /**
     * Which skills each theme has skill doors for: the door locs its floors place (Rs601.kt's FROZEN_LOCS and THEMED_LOCS).
     * The members' doors (Agility's, Thieving's, Summoning's, Herblore's, Farming's, Construction's) have no Frozen look in
     * the cache; Abandoned on has all fifteen.
     */
    private val FROZEN_DOORS = listOf(Skills.RUNECRAFTING, Skills.STRENGTH, Skills.MINING, Skills.FIREMAKING, Skills.MAGIC, Skills.PRAYER,
        Skills.WOODCUTTING, Skills.SMITHING, Skills.CRAFTING)
    val DOOR_SKILLS: Map<Theme, List<Int>> = mapOf(
        Theme.FROZEN to FROZEN_DOORS,
        Theme.ABANDONED to ALL_DOORS, Theme.FURNISHED to ALL_DOORS, Theme.OCCULT to ALL_DOORS, Theme.WARPED to ALL_DOORS,
    )
    private val ALL_DOORS get() = FROZEN_DOORS + listOf(Skills.AGILITY, Skills.THIEVING, Skills.SUMMONING, Skills.HERBLORE, Skills.FARMING, Skills.CONSTRUCTION)

    /**
     * The rules a floor's layout is made to. The wiki gives the grid and that rooms are "usually fewer" than its cells,
     * grow with complexity, and hold one to three locked doors; the counts are ours: rooms fill 70% of the grid at
     * complexity 1, 5% more a complexity (95% at 6); a quarter of the links are key doors, a fifth guardian doors, and
     * from complexity 5 a sixth skill doors; puzzle rooms one from complexity 3, a sixth of the rooms at 6 ("far more
     * common"). A skill door asks for a level within 20 of the party's best in that skill (bonus rooms "may have any
     * level requirement"; the generator keeps them off the way to the boss and the keys).
     */
    fun rules(s: DungeonSettings, best: (Int) -> Int): LayoutRules {
        val cells = s.size.width * s.size.height
        val rooms = (cells * (0.65 + 0.05 * s.complexity)).toInt().coerceIn(3, cells)
        // "At Complexity 5, all of the skills are available" (Complexity page): Summoning's door too
        val skills = if (skillDoors(s.complexity)) DOOR_SKILLS[theme(s.floor)].orEmpty() else emptyList()
        return LayoutRules(s.size.width, s.size.height, rooms, keyDoors = rooms / 4, guardianDoors = rooms / 5,
            skillDoors = if (skills.isEmpty()) 0 else rooms / 6,
            puzzles = when { s.complexity >= 6 -> rooms / 6; s.complexity >= 3 -> 1; else -> 0 },
            skills = skills, skillLevel = if (s.hard) { _, rnd -> 90 + rnd.nextInt(10) } // hard mode's: 90 or more, whoever comes (2013)
                else { skill, rnd -> (best(skill) - 20 + rnd.nextInt(41)).coerceIn(1, 99) })
    }
}

/**
 * What one player's floor came to, for [Floors.xp]: [opened] the share of rooms opened, [bonusOpened] of the rooms off
 * the way to the boss, [killed] of the monsters in opened rooms; [repeat] the floor was done since the last reset.
 */
data class FloorResult(
    val floor: Int, val prestige: Int, val repeat: Boolean, val size: DungeonSize, val complexity: Int, val difficulty: Int,
    val partySize: Int, val opened: Double, val bonusOpened: Double, val killed: Double, val deaths: Int, val finished: Boolean,
    val guide: Boolean = false,
)

/**
 * One player's floor XP as the end screen lays it out: floor and prestige XP averaged into the base, then [size],
 * [bonusRooms], [difficulty] and [levelMod] added to a whole, and the share each of the last three leaves of that.
 */
data class FloorXp(
    val result: FloorResult, val floor: Int, val prestige: Int, val base: Int, val size: Double, val bonusRooms: Double,
    val difficulty: Double, val levelMod: Double, val complexityKept: Double, val guideKept: Double, val deathsKept: Double,
    val xp: Int, val tokens: Int = Floors.tokens(xp),
) {
    val modifier: Double get() = (1 + size + bonusRooms + difficulty + levelMod) * complexityKept * guideKept * deathsKept
}

/**
 * A player's standing in Daemonheim (the 2010 wiki's Floors, Complexity and Prestige pages):
 *  - [unlocked]: the deepest floor open to them. Clearing the deepest one opens the next if their level reaches it
 *    (one of 38 who clears floor 19, then reaches 39, clears 19 again).
 *  - [complexity]: the highest complexity open. Clearing a floor at it opens the next; from 5 to 6 only with a
 *    Summoning pouch made in that dungeon.
 *  - prestige: the unique floors done since the last reset ([done]), or the count before it ([previous]) if higher. A
 *    floor done again before a reset adds nothing; a reset moves the current count to the previous one.
 * [done] is a bit per floor (bit N - 1 for floor N), so it saves as one Long.
 */
class DungeonProgress(var done: Long = 0L, var previous: Int = 0, var unlocked: Int = 1, var complexity: Int = 1) {
    val current: Int get() = java.lang.Long.bitCount(done)
    val prestige: Int get() = maxOf(current, previous)

    fun isDone(floor: Int) = done and (1L shl (floor - 1)) != 0L

    /** Records a cleared [floor] at [complexity] by a player of Dungeoneering [level]; true if the floor was new since the last reset. */
    fun complete(floor: Int, complexity: Int, level: Int, madePouch: Boolean = false): Boolean {
        val new = !isDone(floor)
        done = done or (1L shl (floor - 1))
        if (floor == unlocked && floor < Floors.LAST && level >= Floors.level(floor + 1)) unlocked = floor + 1
        if (complexity == this.complexity && complexity < 6 && (complexity < 5 || madePouch)) this.complexity++
        return new
    }

    fun reset() { previous = current; done = 0L }
}
