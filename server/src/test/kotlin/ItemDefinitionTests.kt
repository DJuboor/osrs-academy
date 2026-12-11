package core.cache

import TestUtils
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import kotlin.math.roundToInt

class ItemDefinitionTests {
    companion object {
        init {TestUtils.preTestSetup()}
    }

    @Test fun itemHighAlchIs60PercentValueRandomItem1() {
        val natureRune = Item(Items.NATURE_RUNE_561)
        Assertions.assertEquals((natureRune.definition.cost * 0.6).roundToInt(), natureRune.definition.getAlchemyValue(true))
    }

    @Test fun itemHighAlchIs60PercentValueRandomItem2() {
        val tuna = Item(Items.TUNA_361)
        Assertions.assertEquals((tuna.definition.cost * 0.6).roundToInt(), tuna.definition.getAlchemyValue(true))
    }

    @Test fun itemHighAlchIs60PercentValueRandomItem3() {
        val bass = Item(Items.BASS_365)
        Assertions.assertEquals((bass.definition.cost * 0.6).roundToInt(), bass.definition.getAlchemyValue(true))
    }

    @Test fun itemHighAlchIs60PercentValueRandomItem4() {
        val goldBar = Item(Items.GOLD_BAR_2357)
        Assertions.assertEquals((goldBar.definition.cost * 0.6).roundToInt(), goldBar.definition.getAlchemyValue(true))
    }

    @Test fun itemLowAlchIs40PercentValueRandomItem1() {
        val natureRune = Item(Items.NATURE_RUNE_561)
        Assertions.assertEquals((natureRune.definition.cost * 0.4).roundToInt(), natureRune.definition.getAlchemyValue(false), natureRune.name)
    }

    @Test fun itemLowAlchIs40PercentValueRandomItem2() {
        val tuna = Item(Items.TUNA_361)
        Assertions.assertEquals((tuna.definition.cost * 0.4).roundToInt(), tuna.definition.getAlchemyValue(false), tuna.name)
    }

    @Test fun itemLowAlchIs40PercentValueRandomItem3() {
        val bass = Item(Items.BASS_365)
        Assertions.assertEquals((bass.definition.cost * 0.4).roundToInt(), bass.definition.getAlchemyValue(false), bass.name)
    }

    @Test fun itemLowAlchIs40PercentValueRandomItem4() {
        val goldBar = Item(Items.GOLD_BAR_2357)
        Assertions.assertEquals((goldBar.definition.cost * 0.4).roundToInt(), goldBar.definition.getAlchemyValue(false), goldBar.name)
    }

    /** A ported obj's stack looks (opcodes 100-109) kept the source's ids and drew whatever obj of ours had them
     *  (a stack of nine Novite arrows showed a head, an id with no definition). A stack look is an obj the cache defines,
     *  unnamed or of its parent's name (530's broad arrows are plural), with no stack looks of its own. */
    @Test fun everyStackLookIsItsOwnObj() {
        val objs = core.cache.Cache.getIndexes()[19]
        val bad = core.cache.def.impl.ItemDefinition.getDefinitions().entries.flatMap { (id, def) ->
            (def.stackIds ?: IntArray(0)).filter { it != 0 }.mapNotNull { c ->
                val look = core.cache.def.impl.ItemDefinition.forId(c)
                val defined = objs.getFileData(c ushr 8, c and 0xff) != null
                if (defined && (look.name == "null" || look.name.startsWith(def.name)) && look.stackIds == null && c != id) null
                else "$id ${def.name}: $c ${if (defined) look.name else "undefined"}"
            }
        }
        Assertions.assertEquals(emptyList<String>(), bad, "${bad.size} stack looks are other objs")
    }
}
