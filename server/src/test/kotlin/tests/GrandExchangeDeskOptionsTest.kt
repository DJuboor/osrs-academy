package tests

import TestUtils
import content.area.varrock.GrandExchangePlugin
import core.cache.def.impl.SceneryDefinition
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * The cache edits in server/tools/cache: the Grand Exchange desk's left click is Bank, with Exchange next to it, and
 * before the exchange clerks it is another desk whose left click is Exchange.
 */
class GrandExchangeDeskOptionsTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun deskSaysBankThenExchange() {
        val options = SceneryDefinition.forId(28089).options.toList()
        Assertions.assertEquals("Bank", options[0], "desk: $options")
        Assertions.assertEquals("Exchange", options[1], "desk: $options")
        Assertions.assertTrue("Use" !in options, "desk: $options")
    }

    /** The clerks stand at 3164-3165, 3488 and 3491 behind the south and north sides; the bankers at 3163 and 3166, 3489-3490 behind the west and east. */
    @Test fun theDesksBeforeTheClerksOpenTheExchangeAndTheBankersTheBank() {
        GrandExchangePlugin().newInstance(null)
        val player = TestUtils.getMockPlayer("gedesk")
        fun desk(x: Int, y: Int) = RegionManager.getObject(x, y, 0) ?: throw AssertionError("no desk at $x, $y")
        for (y in listOf(3487, 3492)) for (x in 3163..3166) {
            val desk = desk(x, y)
            val options = desk.definition.options.toList()
            Assertions.assertEquals("Exchange", options.firstOrNull { it != null }, "the clerks' desk at $x, $y: ${desk.id} ${desk.type} $options")
            Assertions.assertTrue("Bank" !in options, "the clerks' desk at $x, $y: $options")
            Assertions.assertEquals(listOf("Collect", "History", "Sets"), options.drop(1).filterNotNull(), "what the clerks do")
            player.interfaceManager.close()
            Assertions.assertTrue(desk.definition.handlers["option:exchange"] is GrandExchangePlugin)
            (desk.definition.handlers["option:exchange"] as GrandExchangePlugin).handle(player, desk, "exchange")
            Assertions.assertFalse(player.bank.isOpen, "no bank from the clerks' side")
            Assertions.assertNotNull(player.interfaceManager.opened, "the Exchange opened")
        }
        for (x in listOf(3162, 3167)) for (y in 3488..3491) {
            val options = desk(x, y).definition.options.toList()
            Assertions.assertEquals("Bank", options.firstOrNull { it != null }, "the bankers' desk at $x, $y: $options")
        }
    }
}
