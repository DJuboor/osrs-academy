package tests

import TestUtils
import core.cache.Cache
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every font's metrics in the built cache (archive 13) are in a layout 530's client reads: Font.decode takes 257 bytes
 * (the widths and the line height) or the kerned form (768 and more). A 601 or 634 font ported whole (263 bytes) crashed
 * the client on the kinship ring's Customise; the cache tool converts them (Rs601.kt's fontMetrics).
 */
class FontMetricsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun everyFontIsOneTheClientCanDecode() {
        val fonts = Cache.getIndexes()[13]
        val bad = (0 until fonts.containersSize).mapNotNull { g ->
            val d = runCatching { fonts.getFileData(g, 0) }.getOrNull() ?: return@mapNotNull null
            if (d.size == 257 || d.size >= 768) null else "$g: ${d.size} bytes"
        }
        assertTrue(bad.isEmpty(), "fonts the client can't decode: $bad")
    }
}
