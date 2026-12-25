package core.game.dialogue

import core.cache.Cache

/**
 * The title of the options chatbox (interfaces 228, 230, 232, 234) and the swords on either side of it. Each interface
 * has two pairs: the near one, 337 wide with a sword of 57 at each end, and a hidden one 476 wide for a longer title.
 */
object OptionTitle {
    private const val FONT_METRICS = 13
    private const val FONT = 497
    private const val BETWEEN_NEAR_SWORDS = 337 - 2 * 57
    private val TAG = Regex("<[^>]*>")

    /** The title font's advance of each character, after its format byte. */
    private val advance: ByteArray by lazy { Cache.getIndexes()[FONT_METRICS].getFileData(FONT, 0) }

    fun width(title: String): Int = title.replace(TAG, "").sumOf { c -> if (c.code < 256) advance[1 + c.code].toInt() and 0xff else 0 }

    @JvmStatic fun wide(title: String): Boolean = width(title) > BETWEEN_NEAR_SWORDS
}
