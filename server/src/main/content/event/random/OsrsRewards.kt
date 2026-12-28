package content.event.random

import content.clue.TreasureTrailManager
import core.ServerConstants
import core.api.*
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * What the random events pay in OSRS today (the wiki's page of each event), on a world with
 * ServerConstants.OSRS_RANDOM_REWARDS; off, they pay as they did. What the 2009 game has no item for is left out: the
 * beekeeper's outfit and the stale baguette.
 */
object OsrsRewards {
    @JvmStatic
    val on: Boolean get() = ServerConstants.OSRS_RANDOM_REWARDS

    private fun one(id: Int, weight: Double) = WeightedItem(id, 1, 1, weight)
    private fun coins(n: Int, weight: Double) = WeightedItem(Items.COINS_995, n, n, weight)

    private fun gems() = arrayOf(
        one(Items.UNCUT_SAPPHIRE_1623, 32.0), one(Items.UNCUT_EMERALD_1621, 16.0), one(Items.UNCUT_RUBY_1619, 8.0),
        one(Items.UNCUT_DIAMOND_1617, 2.0), one(Items.COSMIC_TALISMAN_1454, 4.0),
        one(Items.TOOTH_HALF_OF_A_KEY_985, 1.0), one(Items.LOOP_HALF_OF_A_KEY_987, 1.0)
    )

    /** The certers', Rick Turpentine's and the Mysterious Old Man's present, out of 150. */
    val GIFT: WeightBasedTable = WeightBasedTable.create(
        coins(80, 10.0), coins(160, 10.0), coins(240, 6.0), coins(320, 10.0), coins(480, 10.0), coins(640, 10.0),
        one(Items.KEBAB_1971, 16.0), one(Items.SPINACH_ROLL_1969, 14.0), *gems()
    )

    /** The pillory's, out of 120; the Surprise Exam's too, for a player who has a book of knowledge already. */
    val PILLORY: WeightBasedTable = WeightBasedTable.create(
        coins(20, 10.0), coins(40, 10.0), coins(80, 6.0), coins(160, 10.0), coins(320, 10.0), coins(640, 10.0), *gems()
    )

    /** Prison Pete's on a members' world, out of 5,656; the gems and herbs are noted. */
    val PRISON_PETE: WeightBasedTable = WeightBasedTable.create(
        one(Items.LAMP_2528, 1194.0),
        WeightedItem(1620, 4, 4, 580.0), // uncut ruby
        WeightedItem(1618, 3, 3, 631.0), // uncut diamond
        WeightedItem(Items.MITHRIL_ARROWTIPS_42, 45, 50, 49.0),
        WeightedItem(Items.UGTHANKI_KEBAB_1883, 2, 2, 65.0),
        WeightedItem(Items.CHAOS_RUNE_562, 19, 25, 569.0),
        WeightedItem(Items.LAW_RUNE_563, 7, 10, 555.0),
        WeightedItem(3050, 6, 6, 1225.0), // grimy toadflax
        WeightedItem(3052, 4, 4, 792.0) // grimy snapdragon
    )

    val PINBALL: WeightBasedTable = WeightBasedTable.create(
        WeightedItem(Items.SAPPHIRE_1608, 5, 5, 3.0), WeightedItem(Items.EMERALD_1606, 5, 5, 3.0),
        WeightedItem(Items.RUBY_1604, 5, 5, 3.0), WeightedItem(Items.DIAMOND_1602, 2, 2, 1.0)
    )

    val ARNAV: WeightBasedTable = WeightBasedTable.create(
        coins(125, 1.0), one(Items.GOLD_RING_1635, 1.0), one(Items.GOLD_NECKLACE_1654, 1.0), one(Items.GOLD_BAR_2357, 1.0)
    )

    /** The Quiz Master's mystery box on a members' world, out of 15: one of twelve items, a clue scroll or the rare drop table. */
    private val QUIZ: WeightBasedTable = WeightBasedTable.create(
        one(Items.LAMP_2528, 1.0), one(Items.CABBAGE_1965, 1.0), one(Items.DIAMOND_1601, 1.0), one(Items.BUCKET_1925, 1.0),
        one(Items.FLIER_956, 1.0), one(Items.OLD_BOOT_685, 1.0), one(Items.BODY_RUNE_559, 1.0), one(Items.ONION_1957, 1.0),
        one(Items.MITHRIL_SCIMITAR_1329, 1.0), one(Items.CASKET_405, 1.0), one(Items.STEEL_PLATEBODY_1119, 1.0),
        WeightedItem(Items.NATURE_RUNE_561, 20, 20, 1.0)
    ).insertEasyClue(1.0).insertMediumClue(0.6).insertHardClue(0.4).insertRDTRoll(1.0)

    /** The table an event rolls: OSRS's present in place of the certers' and the strange box's, and any other as it is. */
    fun table(old: WeightBasedTable?): WeightBasedTable? =
        if (on && old != null && (old === RandomEvents.CERTER.loot || old === StrangeBox.LOOT)) GIFT else old

    /** The mystery box's prize: null when it is empty, as for a clue of a level the player has one of. */
    fun quiz(player: Player): Item? {
        val prize = QUIZ.roll(player).firstOrNull() ?: return null
        val level = content.clue.ClueScrollPlugin.getClueScrolls()[prize.id]?.level ?: return prize
        return if (TreasureTrailManager.getInstance(player).hasClue(level)) null else prize
    }

    /** What an event gives a player who has its whole outfit: OSRS a lamp, 500 coins before. Returns its words for the player. */
    fun outfitComplete(player: Player): String {
        if (on) { addItemOrDrop(player, Items.LAMP_2528); return "a lamp" }
        platform.market.CoinFlow.pay(player, "random_events", 500)
        return "500 coins"
    }

    /** The Evil Chicken's feathers: the player's combat level and up to 86 more, and 30 with a ring of wealth on. */
    fun feathers(player: Player): Int =
        player.properties.currentCombatLevel + RandomFunction.random(0, 87) + if (inEquipment(player, Items.RING_OF_WEALTH_2572)) 30 else 0
}
