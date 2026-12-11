package tests

import TestUtils
import content.interfaces.TradeInterfacePlugin
import content.minigame.duel.DuelReqModule
import content.minigame.duel.DuelSession
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.item.Item
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * Two players acting in the same tick: the tick takes their clicks one after another, so each race is
 * the two orders. An offer never changes under an acceptance, and a stake or an offer moves once or not at all.
 */
class TradeDuelRaceTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ClassScanner.definePlugins(TradeInterfacePlugin(), DuelSession(null, null, false))
        }
        const val COINS = Items.COINS_995
    }

    private fun click(p: Player, iface: Int, button: Int, slot: Int = -1) = Packet.IfAction(p, 155, 0, iface, button, slot)
    private fun sameTick(vararg packets: Packet) { packets.forEach { PacketProcessor.enqueue(it) }; TestUtils.advanceTicks(1, false) }

    private fun pair(name: String, body: (Player, Player) -> Unit) {
        TestUtils.getMockPlayer("$name-a").use { a -> TestUtils.getMockPlayer("$name-b").use { b ->
            a.location = Location.create(3222, 3218, 0); b.location = a.location
            a.inventory.add(Item(COINS, 1000))
            body(a, b)
        } }
    }

    /** A trade open with a's 1,000 coins offered; on the second screen when [second]. */
    private fun trade(a: Player, b: Player, second: Boolean) {
        TradeModule(a, b).open(a, b)
        TradeModule.getExtension(a)!!.container!!.offer(a.inventory.getSlot(Item(COINS)), 1000)
        if (second) sameTick(click(a, 335, 16), click(b, 335, 16))
    }

    @Test fun anOfferTakenBackInTheTickItIsAcceptedHoldsTheTrade() {
        pair("trade-shrink") { a, b ->
            trade(a, b, false)
            sameTick(click(b, 335, 16))
            // a takes a coin back, then accepts, as b's acceptance of the full offer waits
            sameTick(click(a, 335, 30, 0), click(a, 335, 16))
            assertEquals(0, TradeModule.getExtension(a)!!.stage, "still the first screen")
            assertFalse(TradeModule.getExtension(b)!!.isAccepted, "b's acceptance was of the offer before the change")
            assertEquals(999, TradeModule.getExtension(a)!!.container!!.getAmount(COINS))
        }
    }

    @Test fun anOfferCannotChangeOnceBothHaveAcceptedIt() {
        pair("trade-late") { a, b ->
            trade(a, b, false)
            sameTick(click(b, 335, 16))
            // the other order: a accepts, and its take-back arrives after the second screen is up
            sameTick(click(a, 335, 16), click(a, 335, 30, 0))
            assertEquals(1, TradeModule.getExtension(a)!!.stage)
            assertEquals(1000, TradeModule.getExtension(a)!!.container!!.getAmount(COINS), "what the second screen lists is what is traded")
            assertEquals(0, a.inventory.getAmount(COINS))
        }
    }

    @Test fun aTradeBothAcceptTwiceInOneTickGoesThroughOnce() {
        pair("trade-twice") { a, b ->
            trade(a, b, true)
            sameTick(click(a, 334, 20), click(b, 334, 20), click(a, 334, 20), click(b, 334, 20))
            assertEquals(1000, b.inventory.getAmount(COINS))
            assertEquals(0, a.inventory.getAmount(COINS))
            assertNull(TradeModule.getExtension(a)); assertNull(TradeModule.getExtension(b))
        }
    }

    @Test fun aTradeDeclinedInTheTickItIsAcceptedReturnsTheOffer() {
        for (declineFirst in listOf(true, false)) pair("trade-decline-$declineFirst") { a, b ->
            trade(a, b, true)
            if (declineFirst) sameTick(click(b, 334, 21), click(a, 334, 20)) else sameTick(click(a, 334, 20), click(b, 334, 21))
            assertEquals(1000, a.inventory.getAmount(COINS), "back with its owner, once")
            assertEquals(0, b.inventory.getAmount(COINS))
            assertNull(TradeModule.getExtension(a)); assertNull(TradeModule.getExtension(b))
        }
    }

    /** A staked duel's first screen with a's 1,000 coins staked. */
    private fun duel(a: Player, b: Player): DuelSession {
        DuelReqModule(true).open(a, b)
        val session = a.getExtension<DuelSession>(DuelSession::class.java)
        session.getContainer(a).offer(a.inventory.getSlot(Item(COINS)), 1000)
        return session
    }

    @Test fun aStakeTakenBackInTheTickItIsAcceptedHoldsTheDuel() {
        pair("duel-shrink") { a, b ->
            val session = duel(a, b)
            sameTick(click(b, 631, 102))
            sameTick(click(a, 631, 103, 0), click(a, 631, 102))
            assertEquals(1, session.acceptState, "one acceptance, a's own, of the new stake")
            assertFalse(b.getAttribute("duel:accepted", false), "b's acceptance was of the stake before the change")
            assertEquals(631, b.interfaceManager.opened?.id)
            assertEquals(999, session.getContainer(a).getAmount(COINS))
        }
    }

    @Test fun aStakeCannotChangeOnceBothHaveAcceptedIt() {
        pair("duel-late") { a, b ->
            val session = duel(a, b)
            sameTick(click(b, 631, 102))
            sameTick(click(a, 631, 102), click(a, 631, 103, 0))
            assertEquals(4, session.acceptState, "the confirmation screen")
            assertEquals(1000, session.getContainer(a).getAmount(COINS), "what the confirmation lists is what is fought for")
            assertEquals(0, a.inventory.getAmount(COINS))
        }
    }

    @Test fun aDuelDeclinedInTheTickItIsConfirmedReturnsTheStakeOnce() {
        pair("duel-decline") { a, b ->
            duel(a, b)
            sameTick(click(a, 631, 102), click(b, 631, 102))
            sameTick(click(a, 626, 53))
            // b closes the confirmation, then its own confirming click arrives
            sameTick(Packet.CloseIface(b), click(b, 626, 53), click(a, 626, 53))
            assertEquals(1000, a.inventory.getAmount(COINS), "back with its owner, once")
            assertEquals(0, b.inventory.getAmount(COINS))
            assertNull(a.getExtension<DuelSession>(DuelSession::class.java)); assertNull(b.getExtension<DuelSession>(DuelSession::class.java))
        }
    }
}
