package content

import TestUtils
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import core.game.interaction.InteractionListener
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners

class ListenerTests : InteractionListener {
    init {TestUtils.preTestSetup()}
    // academy: a second registration for the same id and option is logged ("[academy] LISTENER COLLISION") and skipped; the first
    // owner keeps the option (a throw there stopped the world loading when two quests shared an NPC)
    @Test fun doubleDefinedListenerKeepsTheFirstOwner() {
        var first = false; var second = false
        on(0, IntType.ITEM, "touch") { _, _ -> first = true; return@on true}
        on(0, IntType.ITEM, "touch") { _, _ -> second = true; return@on true}
        InteractionListeners.get(0, IntType.ITEM.ordinal, "touch")!!.invoke(TestUtils.getMockPlayer("listener-first"), Item(0))
        Assertions.assertTrue(first && !second)
    }

    @Test fun doubleDefinedUseWithKeepsTheFirstOwner() {
        var first = false; var second = false
        onUseWith(IntType.SCENERY, 0, 1) { _, _, _ -> first = true; return@onUseWith true}
        onUseWith(IntType.SCENERY, 0, 1) { _, _, _ -> second = true; return@onUseWith true}
        InteractionListeners.get(0, 1, IntType.SCENERY.ordinal)!!.invoke(TestUtils.getMockPlayer("listener-usewith"), Item(0), Item(1))
        Assertions.assertTrue(first && !second)
    }

    @Test fun conflictingCatchallShouldThrowIllegalStateException() {
        on(IntType.ITEM, "boop"){ _, _ -> return@on true}
        Assertions.assertThrows(IllegalStateException::class.java) {
            on(IntType.ITEM, "boop") { _, _ -> return@on true}
        }
    }

    @Test fun specificListenerShouldOverrideCatchallListener() {
        var specificRan = false
        var catchAllRan = false
        on(IntType.ITEM, "zap") { _, _ -> catchAllRan = true; return@on true}
        on(1, IntType.ITEM, "zap") { _, _ -> specificRan = true; return@on true}

        InteractionListeners.run(1, IntType.ITEM, "zap", TestUtils.getMockPlayer("bilbots"), Item(1))

        Assertions.assertEquals(false, catchAllRan)
        Assertions.assertEquals(true, specificRan)
    }

    override fun defineListeners() {}
}