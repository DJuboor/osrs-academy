package tests

import MockPlayer
import MockSession
import TestUtils
import content.interfaces.BankDepositBoxInterface
import content.interfaces.BankInterface
import content.interfaces.PotionStore
import content.system.groupironman.GroupIronman
import content.system.groupironman.GroupStorage
import core.api.getVarp
import core.api.setAttribute
import core.api.toggleBankAccount
import core.game.component.Component
import core.game.interaction.InterfaceListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.info.login.LoginConfiguration
import core.game.node.entity.player.link.BankPinManager
import core.game.node.entity.player.link.IronmanMode
import core.game.node.item.Item
import core.game.world.GameWorld
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import platform.agent.Economy
import platform.agent.ToolError
import java.nio.ByteBuffer
import java.nio.file.Files

/** The client's copy of the bank (container 95), which its Bank Memory reads: right from the login on, with the bank closed too. */
class BankSentTest {
    companion object { init {
        TestUtils.preTestSetup()
        BankInterface().defineInterfaceListeners()
        BankDepositBoxInterface().defineInterfaceListeners()
        val dir = Files.createTempDirectory("banksent").toFile()
        GroupIronman.file = { java.io.File(dir, "groups/group-ironman.json") }
    } }

    /** The bank as a client that has read every packet so far holds it, id to amount, without empty slots; null before it was sent whole. */
    private fun held(p: MockPlayer): List<Pair<Int, Int>>? {
        PacketWriteQueue.flush()
        var slots: Array<Pair<Int, Int>?>? = null
        for (packet in (p.details.session as MockSession).receivedPackets) {
            if (packet.opcode != WHOLE && packet.opcode != PART) continue
            val b = ByteBuffer.wrap(packet.payload)
            b.int
            if (b.short.toInt() != BANK) continue
            if (packet.opcode == WHOLE) {
                slots = Array(b.short.toInt() and 0xFFFF) {
                    var amount = (128 - b.get()) and 0xFF
                    if (amount == 255) amount = b.int
                    val id = (b.short.toInt() and 0xFFFF) - 1
                    if (id < 0) null else id to amount
                }
            } else while (b.hasRemaining()) {
                var slot = b.get().toInt() and 0xFF
                if (slot >= 128) slot = (slot shl 8 or (b.get().toInt() and 0xFF)) - 32768
                val id = (b.short.toInt() and 0xFFFF) - 1
                var item: Pair<Int, Int>? = null
                if (id >= 0) {
                    var amount = b.get().toInt() and 0xFF
                    if (amount == 255) amount = b.int
                    item = id to amount
                }
                slots?.set(slot, item)
            }
        }
        return slots?.filterNotNull()
    }

    /** A packet that tells of the bank's items (the interface's hash, then the container's id). */
    private fun ofBank(packet: MockSession.Packet) = (packet.opcode == WHOLE || packet.opcode == PART) && ByteBuffer.wrap(packet.payload).getShort(4).toInt() == BANK

    private fun bank(p: MockPlayer) = p.bank.toArray().filterNotNull().map { it.id to it.amount }

    private fun player(name: String, mode: IronmanMode = IronmanMode.NONE) = TestUtils.getMockPlayer(name, mode).also {
        it.inventory.clear(); it.bankPrimary.clear(); it.bankSecondary.clear()
        PacketWriteQueue.flush(); (it.details.session as MockSession).clear()
    }

    @Test fun theLoginSendsTheBankAndEveryChangeToAClosedBankFollows() {
        val p = player("bs-login")
        p.bankPrimary.add(Item(Items.COINS_995, 1000), false)
        p.bankPrimary.add(Item(Items.LOBSTER_379, 5), false)
        assertNull(held(p), "nothing sent yet")
        LoginConfiguration.config(p)
        assertEquals(listOf(Items.COINS_995 to 1000, Items.LOBSTER_379 to 5), held(p))
        assertFalse(p.bank.isOpen)
        p.bank.add(Item(Items.LOBSTER_379, 2))
        p.bank.add(Item(Items.ABYSSAL_WHIP_4151, 1))
        p.bank.remove(Item(Items.COINS_995, 999))
        assertEquals(bank(p), held(p))
        assertEquals(listOf(Items.COINS_995 to 1, Items.LOBSTER_379 to 7, Items.ABYSSAL_WHIP_4151 to 1), held(p))
    }

    @Test fun aDepositBoxsDepositsFollow() {
        val p = player("bs-box")
        p.bankPrimary.add(Item(Items.LOBSTER_379, 5), false)
        LoginConfiguration.config(p)
        p.inventory.add(Item(Items.COINS_995, 200), Item(Items.LOBSTER_380, 7), Item(Items.ABYSSAL_WHIP_4151))
        p.bank.openDepositBox()
        val box = Component(Components.BANK_DEPOSIT_BOX_11)
        fun deposit(slot: Int, opcode: Int) {
            assertTrue(InterfaceListeners.run(p, box, opcode, 11, slot, p.inventory.get(slot).id))
            TestUtils.advanceTicks(2, false)
        }
        deposit(0, 199) // Deposit-All
        assertEquals(mapOf(Items.LOBSTER_379 to 5, Items.COINS_995 to 200), held(p)!!.toMap())
        deposit(1, 199)
        deposit(2, 155) // Deposit-1
        assertEquals(mapOf(Items.LOBSTER_379 to 12, Items.COINS_995 to 200, Items.ABYSSAL_WHIP_4151 to 1), held(p)!!.toMap())
        assertEquals(bank(p), held(p))
        assertFalse(p.bank.isOpen)
    }

    @Test fun aPinHidesTheBankUntilItIsEntered() {
        val settings = GameWorld.settings!!; val dev = settings.isDevMode
        settings.isDevMode = false // a dev world asks for no PIN
        try {
            val p = player("bs-pin")
            p.bankPrimary.add(Item(Items.COINS_995, 1000), false)
            p.bankPinManager.setPin("4826")
            p.bankPinManager.setStatus(BankPinManager.PinStatus.ACTIVE)
            LoginConfiguration.config(p)
            p.bank.add(Item(Items.LOBSTER_379, 2)) // a deposit box's
            p.bank.refresh()
            val prayer = PotionStore.kind(Items.PRAYER_POTION4_2434)!!
            PotionStore.of(p).shown.add(prayer.key)
            PotionStore.refresh(p)
            PacketWriteQueue.flush()
            assertFalse((p.details.session as MockSession).receivedPackets.any { ofBank(it) }, "nothing of the bank, whole or in part")
            // nor is it told to the player's AI, nor the exchange open to it
            val clerk = NPC.create(NPCs.GRAND_EXCHANGE_CLERK_6528, p.location.transform(1, 0, 0)).also { it.init() }
            assertNull(Economy.bankView(p)["items"])
            assertTrue("PIN" in assertThrows(ToolError::class.java) { Economy.collect(p, null) }.message!!)
            p.bankPinManager.openType(0) // asked for by something other than the bank, which stays closed
            fun enter(pin: String) {
                val digits = BankPinManager::class.java.getDeclaredField("digits").apply { isAccessible = true }
                for (c in pin) p.bankPinManager.updateTempPin((digits.get(p.bankPinManager) as List<*>).indexOf(c - '0'))
            }
            enter("1111")
            assertFalse(p.bankPinManager.isUnlocked)
            PacketWriteQueue.flush()
            assertFalse((p.details.session as MockSession).receivedPackets.any { ofBank(it) }, "nor after a wrong one")
            p.bankPinManager.openType(0)
            enter("4826")
            assertTrue(p.bankPinManager.isUnlocked)
            assertEquals(2, (Economy.bankView(p)["items"] as List<*>).size)
            assertEquals(emptyList<String>(), Economy.collect(p, null))
            clerk.clear()
            assertFalse(p.bank.isOpen)
            assertEquals(bank(p), held(p))
            p.bank.add(Item(Items.LOBSTER_379, 3))
            assertEquals(mapOf(Items.COINS_995 to 1000, Items.LOBSTER_379 to 5), held(p)!!.toMap())
        } finally { settings.isDevMode = dev }
    }

    @Test fun theAccountInUseIsTheOneTheClientHolds() {
        val p = player("bs-second")
        p.bankPrimary.add(Item(Items.COINS_995, 10), false)
        p.bankSecondary.add(Item(Items.LOBSTER_379, 3), false)
        setAttribute(p, "UnlockedSecondaryBank", true)
        p.bank.send()
        toggleBankAccount(p)
        assertEquals(listOf(Items.LOBSTER_379 to 3), held(p))
        p.bankPrimary.add(Item(Items.COINS_995, 5)) // a gift into the account not in use
        assertEquals(listOf(Items.LOBSTER_379 to 3), held(p))
        toggleBankAccount(p)
        assertEquals(listOf(Items.COINS_995 to 15), held(p))
    }

    @Test fun closingTheBankOnTheGroupSideGivesTheClientTheOwnBankBack() {
        val p = player("bs-group", IronmanMode.GROUP); val mate = player("bs-group-b", IronmanMode.GROUP)
        assertNull(GroupIronman.create(p, "bs"))
        GroupIronman.invite(p, mate.name)
        assertNull(GroupIronman.join(mate, GroupIronman.invitesFor(mate).single()))
        val g = GroupIronman.of(p)!!
        g.storage.add(Item(Items.LOBSTER_379, 9), false)
        p.bank.add(Item(Items.COINS_995, 10), false)
        p.bank.open()
        InterfaceListeners.run(p, Component(Components.BANK_V2_MAIN_762), 155, GroupStorage.CHIP, -1, -1)
        assertEquals(listOf(Items.LOBSTER_379 to 9), held(p))
        assertEquals(3, getVarp(p, GroupStorage.VARP))
        p.interfaceManager.close()
        assertEquals(1, getVarp(p, GroupStorage.VARP), "the client's word for whose items container 95 holds")
        assertEquals(listOf(Items.COINS_995 to 10), held(p))
    }

    @Test fun aLinkedPotionsCountFollowsWithTheBankClosed() {
        val p = player("bs-potion")
        val prayer = PotionStore.kind(Items.PRAYER_POTION4_2434)!!
        p.bank.add(Item(Items.PRAYER_POTION4_2434, 2), false)
        p.interfaceManager.open(Component(PotionStore.BANK))
        PotionStore.show(p, prayer, true)
        p.interfaceManager.close()
        p.bank.send()
        assertEquals(listOf(Items.PRAYER_POTION4_2434 to 2), held(p))
        assertFalse(p.bank.isOpen)
        assertTrue(PotionStore.store(p, Item(Items.PRAYER_POTION4_2434, 3)))
        assertEquals(listOf(Items.PRAYER_POTION4_2434 to 5), held(p))
    }
}

private const val WHOLE = 105
private const val PART = 22
private const val BANK = 95
