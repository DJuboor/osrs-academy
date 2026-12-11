package content.quest

import core.game.node.entity.player.link.QuestData
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuestDataTests {
    @Test fun dragonSlayerFlagsMatchNamesBuiltAtRuntime() {
        val q = QuestData()
        val name = StringBuilder("memo").append("rized").toString() // not interned, as a name read from JSON is
        q.setDragonSlayerAttribute(name, true)
        assertTrue(q.getDragonSlayerAttribute("memorized"))
        assertFalse(q.getDragonSlayerAttribute("poured"))
    }
}
