package tests

import MockSession
import TestUtils
import content.interfaces.StockMarket
import content.interfaces.TradeInterfacePlugin
import content.minigame.duel.DuelReqModule
import content.minigame.duel.DuelSession
import core.auth.AuthResponse
import core.game.ge.GEDB
import core.game.ge.GrandExchangeOffer
import core.game.ge.GrandExchangeRecords
import core.game.ge.PriceIndex
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.LoginParser
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import java.io.File

/**
 * The economy's dupes and repairs: a worn item keeps its charge through the bank, a
 * trade and a stake, and the exchange and the shops take no used one; nothing is added or taken in negative amounts; the
 * exchange checks every path's offer; a collection box's coins stop at Int.MAX; a login waits for no save still writing;
 * an amount typed into a prompt moves only what is there when it is answered; a dropped client's trade hands nothing over.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class EconomyIntegrityTest {
    companion object {
        private const val DB = "economy_integrity_test.db"
        init {
            TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB)
            ClassScanner.definePlugins(TradeInterfacePlugin(), DuelSession(null, null, false))
            content.skill.farming.ToolLeprechaunInterface().defineInterfaceListeners()
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
        const val RAPIER = content.item.tier90.Tier90.RAPIER // a Drygore rapier: its charge is its wear
    }

    private fun click(p: Player, iface: Int, button: Int, slot: Int = -1) = Packet.IfAction(p, 155, 0, iface, button, slot)
    private fun sameTick(vararg packets: Packet) { packets.forEach { PacketProcessor.enqueue(it) }; TestUtils.advanceTicks(1, false) }

    private fun player(name: String): Player = TestUtils.getMockPlayer(name).also {
        it.location = Location.create(3222, 3218, 0)
        it.setAttribute("ge-records", GrandExchangeRecords(it))
        it.inventory.clear(); it.bank.clear()
    }

    private fun charges(c: core.game.container.Container, id: Int) = c.toArray().filterNotNull().filter { it.id == id }.map { it.charge }.sorted()

    @Test fun depositAllBanksOnlyTheCopiesAtTheClickedCharge() {
        val p = player("eco-bank")
        p.inventory.add(Item(RAPIER, 1, 300)); p.inventory.add(Item(RAPIER, 1, 1000))
        p.bank.addItem(p.inventory.toArray().indexOfFirst { it?.charge == 1000 }, 28) // Deposit-All on the new one
        assertEquals(listOf(300), charges(p.inventory, RAPIER), "the worn one stays in the pack")
        assertEquals(listOf(1000), charges(p.bank, RAPIER))
        p.bank.addItem(p.inventory.getSlot(Item(RAPIER)), 28)
        assertEquals(listOf(300, 1000), charges(p.bank, RAPIER), "two stacks, each at its own charge")
        // a worn one withdrawn as a note comes out unnoted: a stack of notes takes the charge of the last added
        p.bank.setNoteItems(true)
        p.bank.takeItem(p.bank.toArray().indexOfFirst { it?.charge == 300 }, 1)
        assertEquals(listOf(300), charges(p.inventory, RAPIER))
    }

    @Test fun aTradeKeepsTheWornCharge() {
        val a = player("eco-trade-a"); val b = player("eco-trade-b")
        a.inventory.add(Item(RAPIER, 1, 300)); a.inventory.add(Item(RAPIER, 1, 1000))
        TradeModule(a, b).open(a, b)
        val offered = TradeModule.getExtension(a)!!.container!!
        offered.offer(a.inventory.toArray().indexOfFirst { it?.charge == 300 }, 2)
        assertEquals(listOf(300), charges(offered, RAPIER), "only the copy at the clicked charge goes on the screen")
        offered.offer(a.inventory.getSlot(Item(RAPIER)), 1)
        offered.withdraw(offered.toArray().indexOfFirst { it?.charge == 1000 }, 1)
        assertEquals(listOf(1000), charges(a.inventory, RAPIER), "taken back at its own charge")
        sameTick(click(a, 335, 16), click(b, 335, 16))
        sameTick(click(a, 334, 20), click(b, 334, 20))
        assertEquals(listOf(300), charges(b.inventory, RAPIER))
    }

    @Test fun aStakeKeepsTheWornCharge() {
        val a = player("eco-stake-a"); val b = player("eco-stake-b")
        a.inventory.add(Item(RAPIER, 1, 300)); a.inventory.add(Item(RAPIER, 1, 1000))
        DuelReqModule(true).open(a, b)
        val stake = a.getExtension<DuelSession>(DuelSession::class.java).getContainer(a)
        stake.offer(a.inventory.toArray().indexOfFirst { it?.charge == 300 }, 2)
        assertEquals(listOf(300), charges(stake, RAPIER))
        assertEquals(listOf(1000), charges(a.inventory, RAPIER))
        stake.withdraw(stake.getSlot(Item(RAPIER)), 1)
        assertEquals(listOf(300, 1000), charges(a.inventory, RAPIER))
    }

    @Test fun theExchangeAndTheShopsTakeNoUsedItem() {
        val p = player("eco-used")
        PriceIndex.allowItem(RAPIER)
        p.inventory.add(Item(RAPIER, 1, 300))
        val sell = GrandExchangeOffer().also { it.itemID = RAPIER; it.amount = 1; it.offeredValue = 100; it.sell = true; it.player = p }
        assertNotEquals(StockMarket.OfferConfirmResult.Success, StockMarket().confirmOffer(p, sell, 0))
        assertEquals(listOf(300), charges(p.inventory, RAPIER))
        val shop = TestUtils.getMockShop("General", true, false, Item(Items.EMPTY_POT_1931, 1))
        p.setAttribute("shop-cont", shop.getContainer(p))
        assertTrue(shop.sell(p, p.inventory.getSlot(Item(RAPIER)), 1) is core.game.shops.Shop.TransactionStatus.Failure)
        assertEquals(listOf(300), charges(p.inventory, RAPIER))
    }

    @Test fun nothingIsAddedOrTakenInNegativeAmounts() {
        val p = player("eco-amounts")
        p.inventory.add(Item(Items.COINS_995, 1))
        assertFalse(p.inventory.add(Item(Items.COINS_995, -2_000_000_000)))
        assertFalse(p.inventory.remove(Item(Items.COINS_995, -5)))
        // a buy of -1 lobsters at 2b each, holding one coin
        PriceIndex.allowItem(Items.LOBSTER_379)
        val buy = GrandExchangeOffer().also { it.itemID = Items.LOBSTER_379; it.amount = -1; it.offeredValue = 2_000_000_000; it.sell = false; it.player = p }
        assertNotEquals(StockMarket.OfferConfirmResult.Success, StockMarket().confirmOffer(p, buy, 0))
        assertEquals(1, p.inventory.getAmount(Items.COINS_995))
    }

    @Test fun theConfirmRefusesAnItemOffTheExchange() {
        val p = player("eco-banned")
        p.inventory.add(Item(Items.COINS_995, 10_000))
        PriceIndex.allowItem(Items.LOBSTER_379); PriceIndex.banItem(Items.LOBSTER_379)
        try {
            val buy = GrandExchangeOffer().also { it.itemID = Items.LOBSTER_379; it.amount = 1; it.offeredValue = 100; it.sell = false; it.player = p }
            assertEquals(StockMarket.OfferConfirmResult.OfferPlacementError, StockMarket().confirmOffer(p, buy, 0))
            assertEquals(10_000, p.inventory.getAmount(Items.COINS_995))
        } finally { PriceIndex.allowItem(Items.LOBSTER_379) }
    }

    @Test fun twoOffersInOneTickTakeTwoSlots() {
        val p = player("eco-slot")
        p.inventory.add(Item(Items.COINS_995, 10_000))
        PriceIndex.allowItem(Items.LOBSTER_379)
        fun buy() = GrandExchangeOffer().also { it.itemID = Items.LOBSTER_379; it.amount = 1; it.offeredValue = 100; it.sell = false; it.player = p }
        assertEquals(StockMarket.OfferConfirmResult.Success, StockMarket().confirmOffer(p, buy(), 0))
        // the exchange's thread has not written the first yet: the slot is already taken
        assertEquals(StockMarket.OfferConfirmResult.OfferPlacementError, StockMarket().confirmOffer(p, buy(), 0))
        assertEquals(9_900, p.inventory.getAmount(Items.COINS_995))
    }

    @Test fun aCollectionBoxStackStopsAtIntMax() {
        val o = GrandExchangeOffer()
        o.addWithdrawItem(Items.COINS_995, Int.MAX_VALUE - 10)
        o.addWithdrawItem(Items.COINS_995, 100)
        assertEquals(Int.MAX_VALUE, o.withdraw[0]!!.amount)
        assertEquals(90, o.withdraw[1]!!.amount, "the rest on the box's other slot")
    }

    @Test fun dumpingBanksOnlyWhatCameOut() {
        val p = player("eco-dump")
        val stuck = object : core.game.container.Container(28) { override fun remove(item: Item): Boolean = false }
        stuck.add(Item(Items.LOBSTER_379, 1))
        assertEquals(0, core.api.dumpContainer(p, stuck))
        assertEquals(0, p.bank.getAmount(Items.LOBSTER_379))
    }

    @Test fun aLoginWaitsForNoSaveStillWriting() {
        val responses = ArrayList<Any>()
        val p = TestUtils.getMockPlayer("eco-saving")
        p.details.session = object : MockSession() {
            override fun write(context: Any, instant: Boolean) { if (context is AuthResponse) responses.add(context); super.write(context, instant) }
        }
        // the logout's save is still on the writer for 6 s, past the login's 5 s wait
        val pending = Repository.disconnectionQueue.pendingSaves
        pending.add(p.details.username)
        val writer = Thread { Thread.sleep(6_000); pending.remove(p.details.username) }.also { it.start() }
        LoginParser(p.details).initialize(p, false)
        assertEquals(listOf<Any>(AuthResponse.AlreadyOnline), responses)
        assertNull(Repository.getPlayerByName(p.details.username))
        writer.join()
    }

    /** A save that does not parse (and has no backup) refuses the login once and goes no further: no login step runs
     *  on the unread player, so nothing of its empty state reaches the world or the save. */
    @Test fun aLoginWhoseSaveDoesNotParseStopsThere() {
        val responses = ArrayList<Any>()
        val p = TestUtils.getMockPlayer("eco-badsave")
        p.details.session = object : MockSession() {
            override fun write(context: Any, instant: Boolean) { if (context is AuthResponse) responses.add(context); super.write(context, instant) }
        }
        val save = File(core.ServerConstants.PLAYER_SAVE_PATH + p.name + ".json")
        save.parentFile.mkdirs()
        save.writeText("{\"core_data\": ")
        val waiting = platform.accounts.LoginBudget.waiting()
        try {
            LoginParser(p.details).initialize(p, false)
            TestUtils.advanceTicks(3, false)
            assertEquals(listOf<Any>(AuthResponse.ErrorLoadingProfile), responses)
            assertEquals(waiting, platform.accounts.LoginBudget.waiting(), "no login step queued")
        } finally { save.delete() }
    }

    @Test fun aLootingBagDroppedJustBeforeAPvpDeathStillDropsItsLoot() {
        val victim = player("eco-bag-v"); val killer = player("eco-bag-k")
        content.system.Collectors.of(victim).loot.add(Item(Items.COINS_995, 5_000))
        content.skill.slayer.GearTiers.dropped(victim, content.system.LootingBag.IDS[0]) // put down a tick before dying
        content.system.LootingBag.onDeath(victim, killer)
        assertTrue(content.system.Collectors.of(victim).loot.isEmpty, "the loot went to the floor for the killer")
    }

    /** The tool leprechaun's Withdraw-X takes what is stored when the amount is typed: a Withdraw-All clicked while the
     *  prompt is open leaves nothing for it to take again. */
    @Test fun aToolLeprechaunsWithdrawXTakesOnlyWhatIsStillStored() {
        val p = player("eco-lep")
        core.api.setVarbit(p, 1441, 10) // ten buckets stored
        core.api.openInterface(p, 125)
        sameTick(Packet.IfAction(p, 199, 0, 125, 39, -1)) // Withdraw-X: the prompt
        sameTick(Packet.IfAction(p, 124, 0, 125, 39, -1)) // Withdraw-All while it is open
        sameTick(Packet.InputPromptResponse(p, 10))
        assertEquals(10, p.inventory.getAmount(Items.BUCKET_1925))
        assertEquals(0, core.api.getVarbit(p, 1441))
    }

    /** One side's client drops with a trade on its second screen: each keeps their own offer, nothing more. */
    @Test fun aTradeLeftByADroppedClientGivesEachTheirOwnOfferBack() {
        val a = player("eco-tradedrop-a"); val b = player("eco-tradedrop-b")
        a.inventory.add(Item(Items.COINS_995, 1000)); b.inventory.add(Item(Items.LOBSTER_379, 5))
        TradeModule(a, b).open(a, b)
        TradeModule.getExtension(a)!!.container!!.offer(a.inventory.getSlot(Item(Items.COINS_995)), 1000)
        TradeModule.getExtension(b)!!.container!!.offer(b.inventory.getSlot(Item(Items.LOBSTER_379)), 5)
        sameTick(click(a, 335, 16), click(b, 335, 16))
        assertEquals(1, TradeModule.getExtension(a)!!.stage, "the second screen")
        sameTick(click(b, 334, 20)) // b accepts the second screen, then a's client drops
        try {
            Repository.disconnectionQueue.add(a)
            TestUtils.advanceTicks(4, false)
            assertNull(Repository.getPlayerByName(a.name), "a is gone")
            assertEquals(1000, a.inventory.getAmount(Items.COINS_995)); assertEquals(0, a.inventory.getAmount(Items.LOBSTER_379))
            assertEquals(5, b.inventory.getAmount(Items.LOBSTER_379)); assertEquals(0, b.inventory.getAmount(Items.COINS_995))
            assertNull(TradeModule.getExtension(b), "b's trade is closed")
        } finally { Repository.disconnectionQueue.remove(a.name) }
    }

    /** Managing Miscellania's coffers take and give only what is there, whatever amount is typed. */
    @Test fun theCoffersMoveOnlyWhatIsThereWhateverIsTyped() {
        val p = player("eco-coffer")
        val kingdom = content.quest.throneofmiscellania.MiscKingdom
        fun coffer() = kingdom.coffer(p)
        fun answer(v: Any) = sameTick(Packet.InputPromptResponse(p, v))
        p.inventory.add(Item(Items.COINS_995, 1000))
        for (typed in listOf<Any>(-5, 0, "-5", "0")) { kingdom.deposit(p); answer(typed) }
        assertEquals(0, coffer()); assertEquals(1000, p.inventory.getAmount(Items.COINS_995))
        kingdom.deposit(p); answer(Int.MAX_VALUE)
        assertEquals(1000, coffer(), "what was carried"); assertEquals(0, p.inventory.getAmount(Items.COINS_995))
        for (typed in listOf<Any>(-5, 0, "-1000")) { kingdom.withdraw(p); answer(typed) }
        assertEquals(1000, coffer())
        p.inventory.add(Item(Items.COINS_995, Int.MAX_VALUE - 10))
        kingdom.withdraw(p); answer(Int.MAX_VALUE)
        assertEquals(Int.MAX_VALUE, p.inventory.getAmount(Items.COINS_995), "a full stack")
        assertEquals(990, coffer(), "the rest stays in the coffers")
    }
}
