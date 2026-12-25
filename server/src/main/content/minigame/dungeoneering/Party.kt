package content.minigame.dungeoneering

/** What a party member brings to the choice of dungeon: their Dungeoneering level and progress. */
data class Member(val name: String, val level: Int, val progress: DungeonProgress) {
    /** The deepest floor open to them: as far as their level reaches (floor N at 2N - 1) and, unless the world's
     *  dg_floors_by_level dial is on, no deeper than the floor after the last they cleared. */
    val open: Int get() = Floors.deepest(level).let { if (platform.scaling.Scaling.dgFloorsByLevel) it else minOf(progress.unlocked, it) }
}

/**
 * A dungeon's settings as the leader picks them (the 2010 wiki's Dungeoneering page): the floor, its complexity, its
 * size, and the party size it is built for ([difficulty]: 1 to the party's size, which sets supplies, monster levels
 * and puzzles); [guide] mode shows the way to the boss on the map (Parties.guide).
 */
data class DungeonSettings(val floor: Int, val complexity: Int, val size: DungeonSize, val difficulty: Int, val hard: Boolean = false, val guide: Boolean = false)

/**
 * A party of one to five, its first member the leader. What it may pick is what every member may: a floor no deeper
 * than each member's open floors and level reach, a complexity each has opened, a size the party's count allows.
 */
class DungeonParty(leader: Member) {
    val members = mutableListOf(leader)
    val leader: Member get() = members.first()

    fun join(m: Member): Boolean = members.size < Floors.MAX_PARTY && members.none { it.name == m.name } && members.add(m)

    /** Removes [name]; the next member leads if it was the leader. */
    fun leave(name: String) { members.removeAll { it.name == name } }

    /** The deepest floor every member may enter. */
    val deepest: Int get() = members.minOf { it.open }

    /** The highest complexity every member has opened. */
    val complexity: Int get() = members.minOf { it.progress.complexity }

    /** Why floor [f] is shut to the party, naming those it is shut to ([reader] as "you"), or null if it is open. */
    fun floorShut(f: Int, reader: String? = null): String? =
        if (f in 1..deepest) null else "Floor $f is not open to ${names(reader) { it.open < f }}: the party's deepest is floor $deepest."

    /** Why complexity [c] is shut to the party, as [floorShut]. */
    fun complexityShut(c: Int, reader: String? = null): String? =
        if (c in 1..complexity) null else "Complexity $c is not open to ${names(reader) { it.progress.complexity < c }}: the party's highest is $complexity."

    private fun names(reader: String?, shut: (Member) -> Boolean): String {
        val out = members.filter(shut).map { if (it.name == reader) "you" else it.name }.sortedByDescending { it == "you" }
        return if (out.size < 2) out.joinToString() else out.dropLast(1).joinToString() + " and " + out.last()
    }

    /** Why [s] cannot be played by this party, or null if it can. */
    fun refuse(s: DungeonSettings): String? = when {
        s.floor !in 1..deepest -> floorShut(s.floor)
        s.complexity !in 1..complexity -> complexityShut(s.complexity)
        s.size !in Floors.sizes(members.size) -> "A large dungeon needs a party of three or more."
        s.difficulty !in 1..members.size -> "Difficulty ${s.difficulty} is more than the party's ${members.size}."
        else -> null
    }

    /** The settings a new party starts with: its deepest floor, highest complexity, small, its own size. */
    fun defaults() = DungeonSettings(deepest, complexity, DungeonSize.SMALL, members.size)
}
