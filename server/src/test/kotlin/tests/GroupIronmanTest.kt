package tests

import MockPlayer
import MockSession
import TestUtils
import content.interfaces.BankInterface
import content.interfaces.BankPresets
import content.interfaces.Listeners
import content.area.tutisland.TutorialMagicTutorDialogueFile
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import content.minigame.bountyhunter.CraterType
import content.system.groupironman.GroupIronman
import content.system.groupironman.GroupIronmanStore
import content.system.groupironman.GroupStorage
import core.api.getVarp
import core.game.component.Component
import core.game.global.action.PickupHandler
import core.game.interaction.InterfaceListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.IronmanMode
import core.game.node.entity.player.link.request.assist.AssistSession
import core.game.node.entity.player.link.request.trade.TradeContainer
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.nio.file.Files

/**
 * Group Iron Man: inside one group, trade, each other's drops, drops of monsters only the group damaged, and assist;
 * with anyone else (an ordinary player, a Standard ironman, another group) every Standard restriction holds. The group's
 * storage is the bank window's other side: no lock, every move one step on the game thread, each member shown it.
 */
class GroupIronmanTest {
    companion object { init {
        TestUtils.preTestSetup()
        BankInterface().defineInterfaceListeners()
        Listeners().defineInterfaceListeners()
        val dir = Files.createTempDirectory("gim").toFile()
        GroupIronman.file = { java.io.File(dir, "groups/group-ironman.json") }
    } }

    private val lumbridge = Location.create(3222, 3218, 0)

    private fun player(name: String, mode: IronmanMode = IronmanMode.GROUP) = TestUtils.getMockPlayer(name, mode).also {
        it.location = lumbridge
        it.inventory.clear(); it.bank.clear(); it.equipment.clear()
    }

    /** [members] as one group called [name], the first starting it and inviting the rest, each of whom accepts. */
    private fun group(name: String, vararg members: MockPlayer): GroupIronman.Group {
        assertNull(GroupIronman.create(members[0], name))
        for (m in members.drop(1)) {
            GroupIronman.invite(members[0], m.name)
            assertNull(GroupIronman.join(m, GroupIronman.invitesFor(m).single { it.name == name }))
        }
        return GroupIronman.of(members[0])!!
    }

    /** A groupmate, an outsider of each kind, all against [p]. */
    private fun cases(tag: String, check: (p: MockPlayer, other: MockPlayer) -> Boolean) {
        val p = player("gi-$tag-a"); val mate = player("gi-$tag-b")
        val regular = player("gi-$tag-reg", IronmanMode.NONE); val iron = player("gi-$tag-iron", IronmanMode.STANDARD)
        val rival = player("gi-$tag-riv"); val loner = player("gi-$tag-lone")
        group("$tag 1", p, mate); group("$tag 2", rival)
        try {
            assertTrue(check(p, mate), "$tag: a groupmate is refused")
            for (o in listOf(regular, iron, rival, loner)) assertFalse(check(p, o), "$tag: ${o.name} (${o.ironmanManager.mode}) is allowed")
        } finally { listOf(p, mate, regular, iron, rival, loner).forEach { it.close() } }
    }

    private fun said(p: MockPlayer): List<String> = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }

    /** The items the last full send of the bank grid (762's inventory 95) showed [p], as id to amount. */
    private fun grid(p: MockPlayer): List<Pair<Int, Int>>? {
        PacketWriteQueue.flush()
        val b = (p.details.session as MockSession).getPacketsWithOpcode(105).lastOrNull { it.size > 6 && ((it[4].toInt() and 0xFF) shl 8 or (it[5].toInt() and 0xFF)) == 95 } ?: return null
        val n = (b[6].toInt() and 0xFF) shl 8 or (b[7].toInt() and 0xFF)
        var at = 8
        val out = ArrayList<Pair<Int, Int>>()
        repeat(n) {
            var amount = 128 - (b[at++].toInt() and 0xFF) and 0xFF // putS
            if (amount == 255) { amount = java.nio.ByteBuffer.wrap(b, at, 4).int; at += 4 }
            val id = ((b[at].toInt() and 0xFF) shl 8 or (b[at + 1].toInt() and 0xFF)) - 1; at += 2
            if (id >= 0) out += id to amount
        }
        return out
    }

    private fun click(p: MockPlayer, button: Int, opcode: Int = 155, slot: Int = -1, item: Int = -1) =
        InterfaceListeners.run(p, Component(Components.BANK_V2_MAIN_762), opcode, button, slot, item)

    private fun groupSide(p: MockPlayer) {
        p.bank.open()
        click(p, GroupStorage.CHIP)
        assertTrue(GroupStorage.shown(p))
    }

    // ---- each restriction's call site: a groupmate allowed, an outsider refused ----

    @Test fun tradeIsOnlyWithinTheGroup() = cases("trade") { p, o ->
        TradeModule.extend(p, o)
        val container = TradeModule.getExtension(p)!!.container!!
        TradeContainer::class.java.getDeclaredMethod("tradeable", Item::class.java).apply { isAccessible = true }.invoke(container, Item(Items.LOBSTER_379)) as Boolean
    }

    @Test fun aDropIsOnlyAGroupmatesToTake() = cases("pickup") { p, o ->
        PickupHandler.canTake(p, GroundItem(Item(Items.LOBSTER_379), lumbridge, o), 1)
    }

    @Test fun assistIsOnlyWithinTheGroup() = cases("assist") { p, o ->
        p.removeExtension(AssistSession::class.java)
        AssistSession().open(p, o)
        p.getExtension<AssistSession?>(AssistSession::class.java) != null
    }

    @Test fun aMonsterDropsOnlyWhenTheGroupAloneDamagedIt() = cases("drops") { p, o ->
        val chicken = NPC(NPCs.CHICKEN_41, lumbridge).also { it.init() }
        try {
            chicken.impactHandler.playerImpactLog[p.details.uid] = 3
            chicken.impactHandler.playerImpactLog[o.details.uid] = 1
            val before = GroundItemManager.getItems().count { it.id == Items.BONES_526 }
            chicken.handleDrops(p, p)
            GroundItemManager.getItems().count { it.id == Items.BONES_526 } > before
        } finally { chicken.clear() }
    }

    @Test fun theStandardRestrictionsHoldForAGroupsMember() {
        val p = player("gi-std-a"); val mate = player("gi-std-b")
        group("std", p, mate)
        p.use {
            assertTrue(p.ironmanManager.checkRestriction(), "the Grand Exchange, Bounty Hunter and staking ask this")
            assertFalse(CraterType.LOW_LEVEL.canEnter(p), "Bounty Hunter's craters")
            assertFalse(p.settings.isAcceptAid, "accept aid stays off")
            assertTrue(p.ironmanManager.isIronman, "the Duel Arena refuses an ironman's stake")
            assertFalse(p.ironmanManager.checkRestriction(IronmanMode.ULTIMATE), "the bank is a Group Iron Man's")
            assertFalse(p.ironmanManager.canStepDownTo(IronmanMode.NONE), "a member stays in the group")
        }
        mate.close()
    }

    // ---- the group's storage ----

    @Test fun theTabSwitchesTheWindowAndShowsOnlyForAMember() {
        val p = player("gs-tab-a"); val loner = player("gs-tab-reg", IronmanMode.NONE)
        group("tabs", p)
        p.use {
            p.bank.open()
            assertEquals(1, getVarp(p, GroupStorage.VARP), "the chip shows for a member")
            click(p, GroupStorage.CHIP)
            assertTrue(GroupStorage.shown(p)); assertEquals(3, getVarp(p, GroupStorage.VARP))
            click(p, GroupStorage.CHIP)
            assertFalse(GroupStorage.shown(p), "back to the own bank"); assertEquals(1, getVarp(p, GroupStorage.VARP))
            click(p, GroupStorage.CHIP)
            p.interfaceManager.close()
            assertFalse(GroupStorage.shown(p), "closing the window ends the group side")
            p.bank.open()
            assertFalse(GroupStorage.shown(p), "the window opens on the own bank")
        }
        loner.use {
            it.bank.open()
            assertEquals(0, getVarp(it, GroupStorage.VARP), "no chip for anyone else")
            click(it, GroupStorage.CHIP)
            assertFalse(GroupStorage.shown(it))
        }
    }

    @Test fun presetsAreRefusedOnTheGroupSide() {
        val p = player("gs-pre-a")
        group("presets", p)
        p.use {
            groupSide(p)
            InterfaceListeners.run(p, Component(Components.BANK_V2_MAIN_762), 155, BankPresets.TAB, -1, -1) // an empty tab's left click saves one
            assertNull(BankPresets.of(p)[0], "a preset was saved from the group side")
            assertTrue(said(p).any { "your own bank" in it })
            click(p, GroupStorage.CHIP)
            InterfaceListeners.run(p, Component(Components.BANK_V2_MAIN_762), 155, BankPresets.TAB, -1, -1)
            assertNotNull(BankPresets.of(p)[0], "the same click on the own side")
        }
    }

    @Test fun depositInventoryAndWornGoIntoTheGroupsStorage() {
        val p = player("gs-dep-a"); val mate = player("gs-dep-b")
        val g = group("deposits", p, mate)
        p.use {
            p.inventory.add(Item(Items.LOBSTER_379, 3), Item(Items.COINS_995, 500))
            p.equipment.replace(Item(Items.BRONZE_SWORD_1277), 3)
            groupSide(p)
            click(p, 109) // Deposit inventory
            click(p, 110) // Deposit worn items
            assertEquals(3, g.storage.getAmount(Items.LOBSTER_379)); assertEquals(500, g.storage.getAmount(Items.COINS_995))
            assertEquals(1, g.storage.getAmount(Items.BRONZE_SWORD_1277))
            assertTrue(p.inventory.isEmpty && p.equipment.isEmpty)
            assertEquals(0, p.bank.itemCount(), "nothing went to the own bank")
        }
        mate.close()
    }

    @Test fun twoMembersTakingTheLastItemInOneTickGetOneBetweenThem() {
        val a = player("gs-race-a"); val b = player("gs-race-b")
        val g = group("race", a, b)
        g.storage.add(Item(Items.RUNE_SCIMITAR_1333))
        groupSide(a); groupSide(b)
        GroupStorage.withdraw(a, 0, Items.RUNE_SCIMITAR_1333, 1)
        GroupStorage.withdraw(b, 0, Items.RUNE_SCIMITAR_1333, 1)
        assertEquals(1, a.inventory.getAmount(Items.RUNE_SCIMITAR_1333) + b.inventory.getAmount(Items.RUNE_SCIMITAR_1333) + g.storage.getAmount(Items.RUNE_SCIMITAR_1333))
        assertEquals(1, a.inventory.getAmount(Items.RUNE_SCIMITAR_1333), "the first click takes it")
        assertTrue(said(b).any { "That item is gone." in it })
        // a stack: the second gets what is left
        g.storage.add(Item(Items.COINS_995, 100))
        GroupStorage.withdraw(a, 0, Items.COINS_995, 70)
        GroupStorage.withdraw(b, 0, Items.COINS_995, 70)
        assertEquals(70 to 30, a.inventory.getAmount(Items.COINS_995) to b.inventory.getAmount(Items.COINS_995))
        a.close(); b.close()
    }

    @Test fun everyMemberShowingTheGroupSideSeesAMove() {
        val a = player("gs-view-a"); val b = player("gs-view-b"); val c = player("gs-view-c")
        group("views", a, b, c)
        groupSide(a); groupSide(b); c.bank.open() // c on the own side
        PacketWriteQueue.flush(); (c.details.session as MockSession).clear() // c's own bank as it opened
        a.inventory.add(Item(Items.LOBSTER_379, 2))
        GroupStorage.deposit(a, 0, 2)
        assertEquals(listOf(Items.LOBSTER_379 to 2), grid(a))
        assertEquals(listOf(Items.LOBSTER_379 to 2), grid(b), "the other member's view")
        assertNull(grid(c), "a member on the own bank is sent no group storage")
        GroupStorage.withdraw(b, 0, Items.LOBSTER_379, 2)
        assertEquals(emptyList<Pair<Int, Int>>(), grid(a))
        a.close(); b.close(); c.close()
    }

    @Test fun storageTakesOnlyTradeableItems() {
        val p = player("gs-untr-a")
        val g = group("untradeable", p)
        p.use {
            p.inventory.add(Item(Items.FIRE_CAPE_6570))
            groupSide(p)
            GroupStorage.deposit(p, 0, 1)
            assertEquals(0, g.storage.itemCount())
            assertEquals(1, p.inventory.getAmount(Items.FIRE_CAPE_6570))
        }
    }

    @Test fun storageSurvivesASaveAndLoadWithNothingLostOrDoubled() {
        val p = player("gs-save-a"); val mate = player("gs-save-b")
        val g = group("saved", p, mate)
        p.inventory.add(Item(Items.COINS_995, 1000), Item(Items.LOBSTER_379, 5))
        groupSide(p)
        GroupStorage.deposit(p, 0, 400)
        GroupStorage.deposit(p, 1, 5)
        GroupIronman.invite(p, "gs-save-c")
        val text = GroupIronman.render()
        // a restart: the groups read back from what was written
        GroupIronman.clear()
        GroupIronman.load(text)
        val back = GroupIronman.of(p)!!
        assertEquals(listOf("gs-save-a", "gs-save-b"), back.members)
        assertEquals(setOf("gs-save-c"), back.invites)
        assertEquals(400, back.storage.getAmount(Items.COINS_995)); assertEquals(5, back.storage.getAmount(Items.LOBSTER_379))
        assertEquals(1000, back.storage.getAmount(Items.COINS_995) + p.inventory.getAmount(Items.COINS_995), "coins neither lost nor doubled")
        assertTrue(GroupIronman.same(p, mate))
        // and through the file: the old world's last write at shutdown, then the new world's read once it holds the world
        GroupIronmanStore().save()
        GroupIronman.clear(); GroupIronmanStore().parse()
        assertEquals(400, GroupIronman.of(p)!!.storage.getAmount(Items.COINS_995))
        assertFalse(g === GroupIronman.of(p), "a fresh group read back")
        p.close(); mate.close()
    }

    /** The Magic Tutor's dialogue at [label], as the ironman choice reaches it. */
    private fun tutor(p: MockPlayer, label: String) {
        p.flagTutComplete(false)
        setAttribute(p, "tutorial:stage", 71)
        val d = TutorialMagicTutorDialogueFile()
        DialogueLabeller.open(p, d, NPC(NPCs.MAGIC_INSTRUCTOR_946, p.location))
        d.jumpTo = d.labelStageMap[label]
        d.handle(0, 0)
    }

    @Test fun formingAGroupAtTheMagicTutor() {
        val a = player("gi-form-a", IronmanMode.NONE); val b = player("gi-form-b", IronmanMode.NONE)
        assertNull(GroupIronman.create(a, "Formers")) // Start a new group, with the name typed
        assertEquals(IronmanMode.GROUP, a.ironmanManager.mode)
        tutor(b, "group:join0")
        assertEquals(IronmanMode.NONE, b.ironmanManager.mode, "no invitation, no group")
        assertEquals("You invite gi-form-b to Formers. They accept with the Magic Tutor, before they leave Tutorial Island.", GroupIronman.invite(a, "gi-form-b"))
        assertNotNull(GroupIronman.create(b, "formers"), "a group's name is the world's once, whatever its case")
        tutor(b, "group:join0") // Accept an invitation: Formers
        assertEquals(IronmanMode.GROUP, b.ironmanManager.mode)
        assertTrue(GroupIronman.same(a, b))
        tutor(b, "STANDARD") // another mode before leaving the island
        assertEquals(IronmanMode.STANDARD, b.ironmanManager.mode)
        assertFalse(GroupIronman.same(a, b))
        assertEquals(listOf("gi-form-a"), GroupIronman.of(a)!!.members)
        // so many names are invited at a time, the latest
        repeat(GroupIronman.MAX_INVITES + 5) { assertTrue(GroupIronman.invite(a, "gi-form-$it").startsWith("You invite")) }
        assertEquals((5 until GroupIronman.MAX_INVITES + 5).map { "gi-form-$it" }, GroupIronman.of(a)!!.invites.toList())
        a.close(); b.close()
    }
}
