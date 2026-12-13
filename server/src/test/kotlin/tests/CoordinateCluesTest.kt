package tests

import TestUtils
import content.clue.ClueScrollPlugin
import content.clue.CoordinateCluePlugin
import content.clue.CoordinateClueScroll
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import kotlin.math.roundToInt

/** A coordinate clue is dug on the tile its sextant reading names: the observatory's origin, 32 tiles a degree. */
class CoordinateCluesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (ClueScrollPlugin.getClueScrolls().values.none { it is CoordinateClueScroll }) CoordinateCluePlugin().newInstance(null)
        }
        private val READING = Regex("""(\d+) degrees (\d+) minutes (north|south)<br>(\d+) degrees (\d+) minutes (east|west)""")
    }

    @Test fun everyClueIsDugWhereItsReadingSays() {
        val clues = ClueScrollPlugin.getClueScrolls().values.filterIsInstance<CoordinateClueScroll>().distinct()
        Assertions.assertTrue(clues.size >= 50, "the coordinate clues load: ${clues.size}")
        val wrong = clues.mapNotNull { c ->
            val (yd, ym, ns, xd, xm, ew) = READING.find(c.clue)!!.destructured
            val dy = (yd.toInt() * 60 + ym.toInt()) * 32 / 60.0
            val dx = (xd.toInt() * 60 + xm.toInt()) * 32 / 60.0
            val x = (2440 + if (ew == "east") dx else -dx).roundToInt()
            val y = (3161 + if (ns == "north") dy else -dy).roundToInt()
            if (c.location!!.x != x || c.location!!.y != y) "${c.name} at ${c.location!!.x},${c.location!!.y}, read as $x,$y" else null
        }
        Assertions.assertTrue(wrong.isEmpty(), "dug off their reading: $wrong")
    }
}
