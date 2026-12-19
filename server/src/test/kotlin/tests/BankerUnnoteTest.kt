package tests

import TestUtils
import content.item.BankerUnnote
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

class BankerUnnoteTest {
    companion object { init { TestUtils.preTestSetup() } }
    private val player = TestUtils.getMockPlayer("unnote")

    @Test fun aNotedItemOnABankerComesBackUnnotedAsFarAsTheBackpackAllows() {
        player.inventory.clear()
        val noted = Item(Items.SHARK_385).noteChange
        player.inventory.add(Item(noted, 40))
        Assertions.assertTrue(BankerUnnote.unnote(player, player.inventory.toArray().first { it?.id == noted }!!))
        Assertions.assertEquals(27, player.inventory.getAmount(Items.SHARK_385), "27 free slots")
        Assertions.assertEquals(13, player.inventory.getAmount(noted))

        player.inventory.clear()
        player.inventory.add(Item(noted, 5))
        BankerUnnote.unnote(player, player.inventory.toArray().first { it?.id == noted }!!)
        Assertions.assertEquals(5, player.inventory.getAmount(Items.SHARK_385))
        Assertions.assertEquals(0, player.inventory.getAmount(noted))

        Assertions.assertFalse(BankerUnnote.unnote(player, Item(Items.SHARK_385)), "an unnoted item is left to the default")
    }

    @Test fun anItemUsedOnAGrandExchangeBankerWalksWhereBankDoes() {
        content.npc.BankerNPC().defineDestinationOverrides()
        val use = core.game.interaction.InteractionListeners.getOverride(core.game.interaction.IntType.NPC.ordinal, org.rs09.consts.NPCs.BANKER_6533, "use")
        Assertions.assertNotNull(use, "use on the banker walks to the banker, behind the booth")
        Assertions.assertSame(core.game.interaction.InteractionListeners.getOverride(core.game.interaction.IntType.NPC.ordinal, org.rs09.consts.NPCs.BANKER_6533, "bank"), use)
    }
}
