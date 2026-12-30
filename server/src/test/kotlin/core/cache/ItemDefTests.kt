package core.cache

import TestUtils
import core.api.itemDefinition
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import java.io.File

class ItemDefTests {
    val knownGood = HashMap<Int,Int>()
    init {
        TestUtils.preTestSetup()
    }

    @Test fun itemDefsShouldHaveExpectedValues() {
        File(TestUtils.loadFile("530_cache_item_values_from_client.csv")).useLines { lines ->
            lines.forEach {
                val toks = it.split(",")
                knownGood[toks[0].toIntOrNull() ?: return@forEach] = toks[toks.size - 1].toInt()
            }
        }
        for ((id, expectedValue) in knownGood) {
            val def = itemDefinition(id)
            Assertions.assertEquals(expectedValue, def.value, "Value of ${def.name} (${def.isUnnoted}) does not match known good values!")
        }
    }

    @Test fun veracsFlailIsTwoHanded() {
        // "a 2-handed weapon despite being wielded in only one hand" (the RuneScape wiki, November 2009; Jagex's item data of 2012; OSRS): no shield beside it, whatever its state
        for (id in listOf(4755, 4982, 4983, 4984, 4985, 4986))
            Assertions.assertTrue(itemDefinition(id).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false), "${itemDefinition(id).name} ($id)")
    }
}
