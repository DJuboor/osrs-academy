package tests

import TestUtils
import content.minigame.duel.DuelArenaActivity
import content.minigame.duel.DuelReqModule
import content.minigame.duel.DuelSession
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** A duel one side logs out of in its countdown, before either has hit: no winner, and each keeps their own stake. The
 *  logout is DuelArea's call, DuelSession.leave(p, 1): a MockPlayer's logout moves it out of the arena first, which ends
 *  the duel as a win. */
class DuelLogoutTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ClassScanner.definePlugins(DuelSession(null, null, false))
            ActivityManager.register(DuelArenaActivity())
        }
    }

    private fun sameTick(vararg packets: Packet) { packets.forEach { PacketProcessor.enqueue(it) }; TestUtils.advanceTicks(1, false) }
    private fun click(p: Player, iface: Int, button: Int) = Packet.IfAction(p, 155, 0, iface, button, -1)

    /** [a] and [b] in their duel's countdown, staked when [staked] (a 1,000 coins, b 500). */
    private fun countdown(a: Player, b: Player, staked: Boolean): DuelSession {
        a.location = Location.create(3366, 3271, 0); b.location = a.location
        DuelReqModule(staked).open(a, b)
        val session = a.getExtension<DuelSession>(DuelSession::class.java)
        if (staked) {
            a.inventory.add(Item(Items.COINS_995, 1000)); b.inventory.add(Item(Items.COINS_995, 500))
            session.getContainer(a).offer(a.inventory.getSlot(Item(Items.COINS_995)), 1000)
            session.getContainer(b).offer(b.inventory.getSlot(Item(Items.COINS_995)), 500)
            sameTick(click(a, 631, 102), click(b, 631, 102))
            sameTick(click(a, 626, 53), click(b, 626, 53))
        } else {
            sameTick(click(a, 637, 83), click(b, 637, 83))
            sameTick(click(a, 639, 35), click(b, 639, 35))
        }
        TestUtils.advanceTicks(2, false)
        assertEquals(0, session.fightState, "the countdown")
        fun arena(p: Player) = (0..5).any { p.zoneMonitor.isInZone("Duel Area - $it") }
        assertTrue(arena(a) && arena(b), "both in an arena: ${a.location} ${b.location}")
        return session
    }

    @Test fun aStakedDuelLeftInItsCountdownGivesEachTheirOwnStakeBack() {
        TestUtils.getMockPlayer("stake-stays").use { a -> TestUtils.getMockPlayer("stake-goes").use { b ->
            val session = countdown(a, b, staked = true)
            assertEquals(500, session.getContainer(b).getAmount(Items.COINS_995), "b's stake is staked")
            session.leave(b, 1) // b, who was challenged, logs out (DuelArea.leave on a logout)
            assertEquals(1000, a.inventory.getAmount(Items.COINS_995))
            assertEquals(500, b.inventory.getAmount(Items.COINS_995))
            assertNull(a.getExtension<DuelSession>(DuelSession::class.java))
        } }
    }

    @Test fun aFriendlyDuelLeftInItsCountdownEndsWithNoWinner() {
        TestUtils.getMockPlayer("friend-stays").use { a -> TestUtils.getMockPlayer("friend-goes").use { b ->
            val session = countdown(a, b, staked = false)
            session.leave(b, 1) // b logs out: this threw on the stakes a friendly duel has none of
            assertNull(a.getExtension<DuelSession>(DuelSession::class.java))
        } }
    }
}
