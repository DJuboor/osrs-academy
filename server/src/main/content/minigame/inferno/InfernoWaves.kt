package content.minigame.inferno

/**
 * The Inferno's 69 waves (OSRS wiki, Inferno: its wave table). Every wave to 66 has three Jal-Nibs, but for the four
 * "nibbler waves" (3, 8, 17 and 34), which are six Jal-Nibs alone. The rest follows one pattern: each new monster comes
 * on top of every combination of the weaker ones before it.
 * - Waves 1-2: one, then two Jal-MejRah (bats).
 * - Waves 4-7: a Jal-Ak (blob), alone, with one bat, with two, then two blobs.
 * - Waves 9-16: a Jal-ImKot (melee) with each of the eight combinations below it (none, a bat, two bats, a blob, a blob
 *   and a bat, a blob and two bats, two blobs, a second melee).
 * - Waves 18-33: a Jal-Xil (ranger) with each of the fifteen combinations of bats, blobs and melees, then two rangers.
 * - Waves 35-65: a Jal-Zek (mager) with each of the thirty-one combinations of everything weaker (wave 50 is a mager and
 *   a ranger); wave 66 is two magers.
 * - Wave 67: JalTok-Jad. Wave 68: three Jads. Wave 69: TzKal-Zuk.
 */
object InfernoWaves {
    enum class Kind { NIB, BAT, BLOB, MELEE, RANGER, MAGER, JAD, ZUK }

    const val LAST = 69
    const val ZUK_WAVE = 69
    val NIBBLER_WAVES = setOf(3, 8, 17, 34)

    /** The combinations of bats, blobs and melees, weakest first: what each new monster is added on top of. */
    private val LOWER: List<List<Kind>> = listOf(
        emptyList(),
        listOf(Kind.BAT), listOf(Kind.BAT, Kind.BAT),
        listOf(Kind.BLOB), listOf(Kind.BLOB, Kind.BAT), listOf(Kind.BLOB, Kind.BAT, Kind.BAT), listOf(Kind.BLOB, Kind.BLOB),
        listOf(Kind.MELEE), listOf(Kind.MELEE, Kind.BAT), listOf(Kind.MELEE, Kind.BAT, Kind.BAT), listOf(Kind.MELEE, Kind.BLOB),
        listOf(Kind.MELEE, Kind.BLOB, Kind.BAT), listOf(Kind.MELEE, Kind.BLOB, Kind.BAT, Kind.BAT), listOf(Kind.MELEE, Kind.BLOB, Kind.BLOB),
        listOf(Kind.MELEE, Kind.MELEE),
    )

    /** Everything a ranger can come with: the lower combinations, then a second ranger on each, then two more rangers. */
    private val UNDER_MAGER: List<List<Kind>> = LOWER + LOWER.map { listOf(Kind.RANGER) + it } + listOf(listOf(Kind.RANGER, Kind.RANGER))

    /** The monsters of [wave] (1-69), strongest first, Jal-Nibs last. */
    fun monsters(wave: Int): List<Kind> {
        require(wave in 1..LAST) { "wave $wave" }
        if (wave in NIBBLER_WAVES) return List(6) { Kind.NIB }
        val main: List<Kind> = when (wave) {
            in 1..2 -> LOWER[wave]
            in 4..7 -> LOWER[wave - 1]
            in 9..16 -> LOWER[wave - 2]
            in 18..32 -> listOf(Kind.RANGER) + LOWER[wave - 18]
            33 -> listOf(Kind.RANGER, Kind.RANGER)
            in 35..65 -> listOf(Kind.MAGER) + UNDER_MAGER[wave - 35]
            66 -> listOf(Kind.MAGER, Kind.MAGER)
            67 -> return listOf(Kind.JAD)
            68 -> return listOf(Kind.JAD, Kind.JAD, Kind.JAD)
            else -> return listOf(Kind.ZUK)
        }
        return main.sortedByDescending { it.ordinal } + List(3) { Kind.NIB }
    }

    /**
     * The Tokkul for a run that ended on [wave] (reached, not cleared), or with TzKal-Zuk killed: OSRS's sum over the waves cleared, which the wiki
     * gives only as its maximum of 16,440. Its Fight Cave formula (2 + 4 + ... per wave, content.area.tzhaar) gives 4,830
     * for 69 waves, so the Inferno's is taken as three times that, 14,490 for the waves, plus a flat 1,950 for TzKal-Zuk:
     * 16,440 in all. Guessed past the maximum (no source gives the per-wave sum).
     */
    fun tokkul(wave: Int, killedZuk: Boolean = false): Int {
        val cleared = if (killedZuk) LAST else (wave - 1).coerceIn(0, LAST - 1)
        return 3 * cleared * (cleared + 1) + if (killedZuk) 16_440 - 3 * LAST * (LAST + 1) else 0
    }
}
