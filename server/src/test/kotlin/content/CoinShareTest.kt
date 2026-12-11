package content

import TestUtils
import content.system.CoinShare
import core.api.getVarbit
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.drop.NPCDropTables
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import platform.market.BotMarket
import platform.market.CoinFlow
import platform.scaling.Preset
import com.moandjiezana.toml.Toml
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.io.File

/** CoinShare (content.system.CoinShare): a LootShare drop sold at the bots' bid, its coins split by each member's part in the fight. */
class CoinShareTest {
    companion object {
        private const val DB = "coinshare_test.db"
        private val AT: Location = Location.create(3222, 3218, 0)
        private const val DROP = Items.DRAGON_MED_HELM_1149
        init {
            TestUtils.preTestSetup()
            File(DB).delete(); GEDB.init(DB)
            PriceIndex.allowItem(DROP)
            GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = 100000 WHERE item_id = $DROP") }
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
    }

    private val made = ArrayList<Player>()

    @AfterEach fun after() {
        made.forEach { (it as AutoCloseable).close() }
        GroundItemManager.getItems().filter { it.location == AT }.forEach { GroundItemManager.destroy(it) }
    }

    /** A LootSharer in [clan] at the drop's tile. */
    private fun member(name: String, clan: ClanRepository, bot: Boolean = false) = TestUtils.getMockPlayer(name, isBot = bot).also {
        made.add(it)
        it.location = AT
        it.communication.clan = clan
        clan.enter(it)
        it.communication.isLootShare = true
    }

    /** [owner]'s channel with LootShare open to anyone, and CoinShare as [coinShare]. */
    private fun clan(owner: String, coinShare: Boolean = true) = ClanRepository(owner).also {
        it.name = owner; it.lootRequirement = ClanRank.NONE; it.isCoinShare = coinShare
        ClanRepository.getClans()[owner] = it
    }

    private fun monster() = NPC(NPCs.GREATER_DEMON_83, AT).also { it.properties.isMultiZone = true }

    private fun hit(npc: NPC, by: Player, damage: Int) { npc.impactHandler.playerImpactLog[by.details.uid] = damage }

    private fun drop(npc: NPC, killer: Player, item: Item = Item(DROP)) = NPCDropTables(npc.definition).createDrop(item, killer, npc, AT)

    /** A member's share: on the floor where the drop fell, for them (an inventory never holds it). */
    private fun coinsFor(p: Player) = p.inventory.getAmount(Items.COINS_995) +
        GroundItemManager.getItems().filter { it.id == Items.COINS_995 && it.location == p.location && !it.isRemoved && it.droppedBy(p) }.sumOf { it.amount }

    /** LootShare gave the item as an item: in a member's inventory, or on the floor. */
    private fun lootShared(id: Int, vararg to: Player) = to.any { it.inventory.contains(id, 1) } || itemOnFloor(id)

    private fun itemOnFloor(id: Int) = GroundItemManager.getItems().any { it.id == id && it.location == AT && !it.isRemoved }

    /** What the bots pay for one [DROP], less the GE tax. */
    private fun price(): Long = BotMarket.bid(DROP).let { it.toLong() - CoinFlow.geTax(it, 1) }

    @Test fun soloKillSellsTheDropForTheWholePrice() {
        val c = clan("cs_solo")
        val a = member("cs_solo", c)
        val npc = monster(); hit(npc, a, 120)
        assertTrue(BotMarket.bid(DROP) >= CoinShare.MIN_PRICE, "the drop is worth CoinSharing")
        drop(npc, a)
        assertEquals(price(), coinsFor(a).toLong())
        assertFalse(itemOnFloor(DROP), "sold, not dropped")
    }

    @Test fun aShareLandsOnTheGroundForItsMember() {
        val c = clan("cs_full")
        val a = member("cs_full", c); val b = member("cs_full_b", c)
        for (slot in 0 until 28) b.inventory.add(Item(Items.BRONZE_DAGGER_1205))
        val npc = monster(); hit(npc, a, 50); hit(npc, b, 50)
        drop(npc, a)
        assertEquals(0, a.inventory.getAmount(Items.COINS_995) + b.inventory.getAmount(Items.COINS_995), "never into an inventory")
        assertTrue(coinsFor(a) > 0 && coinsFor(b) > 0, "each share on the ground where the drop fell, for its member")
    }

    @Test fun unequalDamageSplitsByShare() {
        val c = clan("cs_pair")
        val a = member("cs_pair", c); val b = member("cs_pair_b", c)
        val npc = monster(); hit(npc, a, 75); hit(npc, b, 25)
        drop(npc, b) // whoever the drop is for, the split follows the damage
        val total = price()
        assertEquals((total * 0.25).toLong(), coinsFor(b).toLong())
        assertEquals(total - (total * 0.25).toLong(), coinsFor(a).toLong())
    }

    @Test fun aCarriedPlayerGetsNothingAndTheBotThatTankedIsPaid() {
        val c = clan("cs_carry")
        val person = member("cs_carry", c); val bot = member("cs_carry_bot", c, bot = true)
        val npc = monster(); hit(npc, bot, 97); hit(npc, person, 3)
        bot.impactHandler.handleImpact(npc, 4, CombatStyle.MELEE) // the bot tanks too
        assertEquals(4, npc.impactHandler.dealtToPlayers[bot.details.uid], "tanking is recorded")
        assertEquals(97 + CoinShare.TANKED * 4, CoinShare.weight(npc, bot))
        drop(npc, person)
        assertEquals(0, coinsFor(person), "3 of 102 is under ${CoinShare.MIN_PART}")
        assertEquals(price(), coinsFor(bot).toLong())
        // a lighter carry still pays the carried in proportion
        assertEquals(mapOf("p" to 200L, "bot" to 800L), CoinShare.split(1000, mapOf("p" to 20.0, "bot" to 80.0)))
    }

    @Test fun coinShareOffLeavesTheDropToLootShare() {
        val c = clan("cs_off", coinShare = false)
        val a = member("cs_off", c); val b = member("cs_off_b", c)
        val npc = monster(); hit(npc, a, 50); hit(npc, b, 50)
        drop(npc, a)
        assertTrue(lootShared(DROP, a, b), "LootShared as an item")
        assertEquals(0, coinsFor(a) + coinsFor(b))
    }

    @Test fun anItemWithNoPriceIsLootShared() {
        val c = clan("cs_noprice")
        val a = member("cs_noprice", c)
        val npc = monster(); hit(npc, a, 50)
        PriceIndex.banItem(Items.DRAGON_SQ_SHIELD_1187) // not on the exchange: the bots pay nothing for it
        assertEquals(0, BotMarket.bid(Items.DRAGON_SQ_SHIELD_1187))
        drop(npc, a, Item(Items.DRAGON_SQ_SHIELD_1187))
        assertTrue(lootShared(Items.DRAGON_SQ_SHIELD_1187, a))
        assertEquals(0, coinsFor(a))
    }

    @Test fun onAuthenticThePriceIs2009sLowestGePrice() {
        Preset.apply(Toml().read("[world]\npreset = \"authentic\"")) // its bots buy nothing (ge_bot_bid 0)
        try {
            assertEquals(0, BotMarket.bid(DROP))
            val c = clan("cs_authentic")
            val a = member("cs_authentic", c); val b = member("cs_authentic_b", c)
            val npc = monster(); hit(npc, a, 75); hit(npc, b, 25)
            drop(npc, a)
            assertEquals(95_000, BotMarket.coinSharePrice(DROP), "95% of the 100,000 guide")
            assertEquals(23_750, coinsFor(b))
            assertEquals(71_250, coinsFor(a))
            assertFalse(itemOnFloor(DROP))
        } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    }

    @Test fun theOwnerTogglesItOnceTheChannelHasLootShare() {
        val owner = TestUtils.getMockPlayer("cs_owner").also { made.add(it) }
        val c = ClanRepository(owner.name).also { it.name = "cs"; ClanRepository.getClans()[owner.name] = it }
        CoinShare.toggle(owner, c)
        assertFalse(c.isCoinShare, "refused while nobody may LootShare")
        c.lootRequirement = ClanRank.NONE
        c.enter(owner)
        CoinShare.toggle(owner, c)
        assertTrue(c.isCoinShare)
        assertEquals(1, getVarbit(owner, CoinShare.VARBIT_SETUP))
        assertEquals(1, getVarbit(owner, CoinShare.VARBIT_CHANNEL))
        assertTrue(owner.communication.clanReqString.endsWith(",1"), "saved with the channel's settings")
        owner.communication.toggleLootshare(owner) // LootShare's own state leaves CoinShare's bits alone
        assertEquals(1, getVarbit(owner, CoinShare.VARBIT_CHANNEL))
        CoinShare.toggle(owner, c)
        assertFalse(c.isCoinShare)
        assertEquals(0, getVarbit(owner, CoinShare.VARBIT_SETUP))
    }
}
