package tests

import TestUtils
import content.item.tier90.Tier90
import core.ServerConstants
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import platform.market.BotMarket
import platform.market.TotemGuide
import java.io.File

/** The Barrows totem's old guide becomes 35,000 once, where the host has it (ServerConstants.AUTHENTIC_BARROWS_TOTEMS). */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class TotemGuideTest {
    companion object {
        private const val DB = "totem_guide_test.db"
        private const val GE = "totem_guide_ge/"
        private var was: String? = null
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB); File(GE).deleteRecursively(); was = ServerConstants.GRAND_EXCHANGE_DATA_PATH; ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE }
        @AfterAll @JvmStatic fun cleanup() {
            ServerConstants.AUTHENTIC_BARROWS_TOTEMS = false; ServerConstants.GRAND_EXCHANGE_DATA_PATH = was
            listOf("", "-shm", "-wal").forEach { File(DB + it).delete() }; File(GE).deleteRecursively()
        }
    }

    private fun guide(value: Int) = GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = $value, total_value = ${value * 1000L}, unique_trades = 1000 WHERE item_id = ${Tier90.TOTEM}") }

    @Test fun theOldGuideIsSetOnceAndTradeMovesItFromThere() {
        PriceIndex.allowItem(Tier90.TOTEM); guide(500_000)
        ServerConstants.AUTHENTIC_BARROWS_TOTEMS = false
        TotemGuide.reset(); assertEquals(500_000, PriceIndex.getValue(Tier90.TOTEM), "off, as it is")
        ServerConstants.AUTHENTIC_BARROWS_TOTEMS = true
        TotemGuide.reset(); assertEquals(35_000, PriceIndex.getValue(Tier90.TOTEM))
        assertEquals(28_000, BotMarket.bid(Tier90.TOTEM))
        guide(61_000)
        TotemGuide.reset(); assertEquals(61_000, PriceIndex.getValue(Tier90.TOTEM), "the next start leaves it")
    }
}
