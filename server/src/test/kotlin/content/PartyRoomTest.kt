package content

import TestUtils
import content.area.falador.BalloonManager
import content.area.falador.PartyChest
import content.area.falador.PartyRoomPlugin
import core.ServerStore
import core.game.node.item.Item
import core.game.world.GameWorld
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

class PartyRoomTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val waiting get() = PartyRoomPlugin.getChestQueue()
    private val hanging get() = PartyRoomPlugin.getPartyChest()
    @AfterEach fun emptied() { waiting.clear(); hanging.clear() }

    @Test fun theKnightsDanceEnds() {
        val before = GameWorld.Pulser.currentPulses.size
        PartyRoomPlugin::class.java.getDeclaredMethod("commenceDance").apply { isAccessible = true }.invoke(PartyRoomPlugin())
        TestUtils.advanceTicks(3, false)
        assertEquals(before + 1, GameWorld.Pulser.currentPulses.size, "dancing")
        TestUtils.advanceTicks(27, false)
        assertEquals(before, GameWorld.Pulser.currentPulses.size)
    }

    @Test fun theBalloonsWaitByWhatTheChestIsWorth() {
        waiting.add(Item(Items.COINS_995, 60_000)) // 50,000 to 150,000: a hundred ticks
        val balloons = BalloonManager(); balloons.start()
        TestUtils.advanceTicks(95, false)
        assertTrue(balloons.isCountingDown)
        assertEquals(60_000 to 0, waiting.getAmount(Items.COINS_995) to hanging.getAmount(Items.COINS_995))
        TestUtils.advanceTicks(10, false)
        assertFalse(balloons.isCountingDown)
        assertEquals(0 to 60_000, waiting.getAmount(Items.COINS_995) to hanging.getAmount(Items.COINS_995))
    }

    @Test fun aChestWorthMoreThanAnIntHoldsWaitsTheLongest() {
        waiting.add(Item(Items.COINS_995, 2_000_000_000)); hanging.add(Item(Items.COINS_995, 2_000_000_000))
        assertEquals(1000, BalloonManager().dropDelay)
        hanging.clear(); waiting.add(Item(Items.ABYSSAL_WHIP_4151, 100))
        assertEquals(1000, BalloonManager().dropDelay)
    }

    @Test fun whatHasNoRoomInTheBalloonsWaitsForTheNextDrop() {
        repeat(200) { hanging.add(Item(Items.BRONZE_SWORD_1277)) }
        repeat(30) { waiting.add(Item(Items.IRON_SWORD_1279)) }
        BalloonManager().start()
        TestUtils.advanceTicks(15, false)
        assertEquals(15 to 15, hanging.getAmount(Items.IRON_SWORD_1279) to waiting.getAmount(Items.IRON_SWORD_1279))
    }

    @Test fun theChestIsThereAfterARestartAndNotTwiceAfterACrash() {
        waiting.add(Item(Items.ABYSSAL_WHIP_4151)); hanging.add(Item(Items.COINS_995, 500))
        PartyChest().save()
        assertTrue(waiting.isEmpty && hanging.isEmpty)
        PartyChest().parse()
        assertEquals(1 to 500, waiting.getAmount(Items.ABYSSAL_WHIP_4151) to hanging.getAmount(Items.COINS_995))
        assertFalse(ServerStore.fileMap.containsKey("party-chest"))
    }
}
