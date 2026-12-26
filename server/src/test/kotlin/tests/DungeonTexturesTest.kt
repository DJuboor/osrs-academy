package tests

import TestUtils
import core.cache.Cache
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The built cache's texture table (archive 26) holds 601's and 634's textures past 530's, each with its def (archive 9), so
 * Daemonheim's models keep their textures rather than a plain face in a near-white average (Rs601Textures.kt).
 * Every texture's HD material is one of 530's renderers (0-6): 601's own numbers run to 8, past the client's array.
 */
class DungeonTexturesTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun portedTexturesAreDefinedWithDefsAndMaterialsTheClientHas() {
        val t = Cache.getIndexes()[26].getFileData(0, 0)
        fun u8(i: Int) = t[i].toInt() and 0xff
        val n = (u8(0) shl 8) or u8(1)
        val defined = (0 until n).filter { u8(2 + it) == 1 }
        val missing = (681..909).filter { it !in defined || runCatching { Cache.getIndexes()[9].getFileData(it, 0) }.getOrNull() == null }
        assertTrue(missing.isEmpty(), "601's and 634's textures not in the table or without a def: $missing")
        val material = 2 + n + 6 * defined.size
        val bad = defined.withIndex().filter { (j, _) -> u8(material + j) > 6 }.map { it.value }
        assertTrue(bad.isEmpty(), "textures with a material 530's client lacks: $bad")
    }

    /** An opaque ported texture's alpha is how much it shines, which only HD's shiny material (1) reads: drawn plain it left
     *  holes in the Gluttonous behemoth, Dungeoneering's armour and the ores in its rocks. A cut-out or see-through one is not
     *  opaque, so what is behind it is drawn first. */
    @Test fun shinyTexturesShineAndSeeThroughOnesAreNotOpaque() {
        val t = Cache.getIndexes()[26].getFileData(0, 0)
        fun u8(i: Int) = t[i].toInt() and 0xff
        val n = (u8(0) shl 8) or u8(1)
        val defined = (0 until n).filter { u8(2 + it) == 1 }
        fun column(c: Int, id: Int) = u8(2 + n + c * defined.size + defined.indexOf(id))
        // the armour's (724, 726-733), the behemoth's (747), a wall's that 601 numbers 7 (697) and the bulwark beast's stone shot (910)
        val shiny = listOf(697, 724, 726, 727, 728, 729, 730, 731, 732, 733, 741, 746, 747, 748, 768, 772, 910)
        val plain = shiny.filter { column(1, it) != 1 || column(6, it) != 1 || column(7, it) !in 1..3 }
        assertTrue(plain.isEmpty(), "shiny textures HD would draw with holes: $plain")
        assertTrue(column(1, 679) == 0 && column(6, 679) == 0, "530's ice titan is no longer glassy")
        val opaque = listOf(698, 712, 718, 735, 813, 879).filter { column(1, it) != 0 }
        assertTrue(opaque.isEmpty(), "see-through textures marked opaque: $opaque")
    }

    /** SD draws Daemonheim's textured floors in their overlay's colour alone: Frozen's (textures 737-739) is 2010's dark
     *  slate, not 601's pale teal 0x617b7e (Rs601Textures.FLOOR_SHADE). */
    @Test fun frozenFloorsAreDarkSlateInSd() {
        val frozen = (188..219).mapNotNull { id ->
            val d = runCatching { Cache.getIndexes()[2].getFileData(4, id) }.getOrNull() ?: return@mapNotNull null
            var o = 0; var rgb = -1; var tex = -1
            while (d[o].toInt() != 0) {
                val op = d[o++].toInt() and 0xff
                when (op) {
                    1, 7, 13 -> { if (op == 1) rgb = ((d[o].toInt() and 0xff) shl 16) or ((d[o + 1].toInt() and 0xff) shl 8) or (d[o + 2].toInt() and 0xff); o += 3 }
                    2, 11, 14 -> o += 1
                    3, 9 -> { if (op == 3) tex = ((d[o].toInt() and 0xff) shl 8) or (d[o + 1].toInt() and 0xff); o += 2 }
                }
            }
            if (tex in 737..739) id to rgb else null
        }
        assertTrue(frozen.isNotEmpty(), "no overlay textured with Frozen's floor")
        val light = frozen.filter { (_, rgb) -> listOf(rgb shr 16, (rgb shr 8) and 0xff, rgb and 0xff).any { it > 100 } }
        assertTrue(light.isEmpty(), "Frozen floors lighter than 2010's: ${light.map { "${it.first}=${Integer.toHexString(it.second)}" }}")
    }

    /** Frozen's pools (template square 1_30, its room at 96,1968: tiles 2-4 by 2-6) are water, textured 669 as 601's are,
     *  not 530's overlay that draws nothing (colour 0xff00ff), which they took by colour and drew black. */
    @Test fun frozenPoolsAreWater() {
        val maps = Cache.getIndexes()[5]
        val t = maps.getCacheFile().getContainerUnpackedData(maps.getArchiveId("m1_30"))
        val over = IntArray(64 * 64)
        var p = 0
        for (z in 0 until 4) for (i in 0 until 64 * 64) while (true) {
            val op = t[p++].toInt() and 0xff
            if (op == 0) break
            if (op == 1) { p++; break }
            if (op <= 49) { val o = t[p++].toInt() and 0xff; if (z == 0) over[i] = o }
        }
        fun texture(id: Int): Int {
            val d = Cache.getIndexes()[2].getFileData(4, id)
            var o = 0
            while (d[o].toInt() != 0) when (d[o++].toInt() and 0xff) {
                3 -> return ((d[o].toInt() and 0xff) shl 8) or (d[o + 1].toInt() and 0xff)
                1, 7, 13 -> o += 3
                2, 11, 14 -> o += 1
                9 -> o += 2
            }
            return -1
        }
        val pool = (34..36).flatMap { x -> (50..54).map { y -> x to y } }
        val dry = pool.filter { (x, y) -> over[x * 64 + y].let { it == 0 || texture(it - 1) != 669 } }
        assertTrue(dry.isEmpty(), "pool tiles not water: ${dry.map { (x, y) -> "($x, $y) overlay ${over[x * 64 + y] - 1}" }}")
    }

    /** A torch wall is three of 601's models in one (wall, niche with its flame, top): only the flame's 16 faces carry
     *  label 0, which the flame's seq (2870) fades. The unlabelled wall and top took 0 too and went glassy with it. */
    @Test fun torchWallsFadeOnlyTheirFlame() {
        for (loc in listOf(64226, 64227, 64228, 64229)) {
            val m = Cache.getIndexes()[7].getFileData(core.cache.def.impl.SceneryDefinition.forId(loc).modelIds[0], 0)
            fun u8(i: Int) = m[i].toInt() and 0xff
            val f = m.size - 23
            val verts = (u8(f) shl 8) or u8(f + 1); val faces = (u8(f + 2) shl 8) or u8(f + 3)
            val labels = u8(f + 4) + verts + (if (u8(f + 5) and 1 == 1) faces else 0) + faces + (if (u8(f + 6) == 255) faces else 0)
            assertTrue(u8(f + 8) == 1, "loc $loc: its model has no face labels")
            val zero = (0 until faces).count { u8(labels + it) == 0 }
            assertTrue(zero == 16, "loc $loc: $zero faces labelled 0, the flame's own are 16")
        }
    }
}
