package tests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The cache tool's id pins (server/tools/cache/ids, one file per porter run): each run skips only the ids its own file
 * pins, so two runs given overlapping ranges write two seqs to one id and the later wins. So the Sneakerpeeper's
 * seqs (12700-12711) once overwrote the Polypore Dungeoneering's: the polypore staff cast the pet's anim on a player, and the
 * gap leap another; the Daemonheim familiars' 13588 overwrote a surge's.
 */
class PortIdPinsTest {
    @Test fun noTwoRunsPinOneId() {
        val owners = sortedMapOf<String, MutableList<String>>()
        for (f in File("tools/cache/ids").listFiles { f -> f.name.endsWith(".txt") }!!.sorted()) for (l in f.readLines()) {
            if (l.isBlank() || l.startsWith("#")) continue
            val (kind, build, src, ours) = l.trim().split(' ')
            owners.getOrPut("$kind $ours") { mutableListOf() } += "${f.name} ($build's $src)"
        }
        assertEquals(emptyMap<String, List<String>>(), owners.filterValues { it.size > 1 }, "ids two porter runs both pin")
    }
}
