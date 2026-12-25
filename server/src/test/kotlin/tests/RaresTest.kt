package tests

import TestUtils
import content.clue.ClueLevel
import content.clue.ClueScrollPlugin
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.node.item.Item
import core.game.system.config.ClueRewardParser
import content.clue.TextClues
import content.system.CollectionLog
import content.event.holiday.Holiday
import platform.market.BotMarket
import platform.market.Classes
import content.system.PieceSellers
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.time.LocalDate

/** Diango's holiday items, the discontinued rares in hard caskets, the log's Holiday category and rewards, text clues, piece sellers. */
class RaresTest {
    companion object { init {
        TestUtils.preTestSetup()
        // every clue scroll, in the server's order (map, emote and coordinate clues before the text clues), so a text clue on a used scroll shows
        core.plugin.ClassScanner.definePlugin(content.clue.TreasureTrailPlugin())
    } }

    @Test
    fun diango_returns_only_what_was_earned() {
        TestUtils.getMockPlayer("rares-diango").let { p ->
            p.bank.add(Item(Items.YO_YO_4079))
            assertFalse(Items.YO_YO_4079 in Holiday.earned(p), "holding one doesn't earn it")
            assertTrue(Holiday.earn(p, Items.YO_YO_4079))
            assertEquals(emptyList<Int>(), Holiday.reclaimable(p), "held items aren't handed out again")
            p.bank.remove(Item(Items.YO_YO_4079))
            assertEquals(listOf(Items.YO_YO_4079), Holiday.reclaimable(p))
            assertTrue(Holiday.earn(p, 1419))
            assertTrue(CollectionLog.count(p, 1419) > 0)
        }
    }

    @Test
    fun a_season_gives_one_past_event_a_year_newest_first() {
        TestUtils.getMockPlayer("rares-season").let { p ->
            val oct = LocalDate.of(2026, 10, 31)
            assertNull(Holiday.seasonGift(p, Holiday.Season.CHRISTMAS, oct), "not its season")
            assertEquals(2008, Holiday.seasonGift(p, Holiday.Season.HALLOWEEN, oct)?.year)
            assertNull(Holiday.seasonGift(p, Holiday.Season.HALLOWEEN, oct.plusDays(1)), "once a year")
            assertEquals(2007, Holiday.seasonGift(p, Holiday.Season.HALLOWEEN, oct.plusYears(1))?.year)
            assertTrue(14076 in Holiday.reclaimable(p))
        }
    }

    @Test
    fun hard_caskets_discontinued_table_is_the_rares_the_bots_never_trade() {
        val table = ClueRewardParser.discontinuedTable
        assertEquals(BotMarket.DISCONTINUED, table.map { it.id }.toSet())
        assertEquals(74.0, table.sumOf { it.weight })
        assertEquals(10, ClueLevel.DISCONTINUED_IN)
        for (id in BotMarket.DISCONTINUED) {
            assertEquals(Classes.Kind.NEVER, BotMarket.cls(id, guide = 5_000_000, tradeable = true), "$id sold by bots")
            assertEquals(Classes.Kind.NEVER, BotMarket.cls(id, guide = 5_000_000, tradeable = true, buying = true), "$id bought by bots")
            assertEquals(Classes.Kind.NEVER, BotMarket.cls(id, guide = 50, tradeable = true), "$id sold by bots at a low guide")
        }
        val hard = CollectionLog.CATEGORIES.single { it.name == "Hard Treasure Trails" }.items
        assertTrue(hard.containsAll(BotMarket.DISCONTINUED))
    }

    @Test
    fun the_log_lists_the_holiday_items_and_rewards_every_hundred_slots() {
        assertEquals(Holiday.ALL.toSet(), CollectionLog.CATEGORIES.single { it.name == "Holiday" }.items.toSet())
        assertEquals(0, CollectionLog.rewardsEarned(99))
        assertEquals(2, CollectionLog.rewardsEarned(250))
        assertTrue(CollectionLog.REWARDS.none { it in CollectionLog.ITEMS })
        TestUtils.getMockPlayer("rares-log").let { p ->
            CollectionLog.ITEMS.take(100).forEach { CollectionLog.of(p)[it] = 1 }
            assertEquals(listOf(13531), CollectionLog.claimRewards(p))
            assertEquals(emptyList<Int>(), CollectionLog.claimRewards(p))
            assertTrue(p.inventory.contains(13531, 1))
        }
    }

    @Test
    fun text_clues_take_unused_scrolls_and_name_people_who_can_be_talked_to() {
        val clues = TextClues.CLUES
        assertEquals(40, clues.size)
        assertEquals(clues.size, clues.map { it.id }.toSet().size)
        for (c in clues) {
            assertTrue(ClueScrollPlugin.getClueScrolls()[c.id] is TextClues, "clue ${c.id} is not a text clue")
            assertTrue(ItemDefinition.forId(c.id).name.startsWith("Clue scroll"))
            for (npc in c.npcs) assertTrue(NPCDefinition.forId(npc).options.any { it.equals("Talk-to", true) }, "${c.person} has no Talk-to")
            assertTrue(c.question == null || c.answers.isNotEmpty())
        }
        assertEquals(8, clues.count { it.question != null })
        assertTrue(TextClues.wrap("This anagram reveals who to speak to next: A BAS").split("<br><br>").all { it.length <= 30 })
    }

    @Test
    fun piece_sellers_take_coins_above_any_exit() {
        for ((id, price) in PieceSellers.COSTUMES)
            assertTrue(ItemDefinition.forId(id).getAlchemyValue(true) < price, "${ItemDefinition.forId(id).name} alchs for its price")
        TestUtils.getMockPlayer("rares-sellers").let { p ->
            assertFalse(PieceSellers.sell(p, 3057, PieceSellers.COSTUME_PRICE))
            p.inventory.add(Item(Items.COINS_995, 30_000))
            assertTrue(PieceSellers.sell(p, 3057, PieceSellers.COSTUME_PRICE))
            assertEquals(5_000, p.inventory.getAmount(Items.COINS_995))
            assertTrue(p.inventory.contains(3057, 1))
        }
    }
}
