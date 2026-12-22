package tests

import TestUtils
import content.interfaces.PotionStore
import content.interfaces.PotionStoreSave
import core.api.getVarp
import core.game.component.Component
import core.game.node.item.Item
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The bank's potion storage (content.interfaces.PotionStore). */
class PotionStoreTest {
    companion object {
        init { TestUtils.preTestSetup() }
        const val CLICK = 155 // an IF button's op 1; ops 2 and 3 are 196 and 124, op 8 is 64
    }

    private val player = TestUtils.getMockPlayer("potionstore")
    private val bank get() = player.bank
    private val inv get() = player.inventory
    private val store get() = PotionStore.of(player)
    private val prayer = PotionStore.kind(Items.PRAYER_POTION4_2434)!!

    @BeforeEach fun beforeEach() {
        inv.clear()
        bank.clear()
        for (i in bank.tabStartSlot.indices) bank.tabStartSlot[i] = 0
        store.doses.clear(); store.favourites.clear(); store.withdrawAs.clear(); store.shown.clear(); store.vials = 0; store.deposit = false
        player.removeAttribute("/save:academy:bank-placeholders")
        player.interfaceManager.open(Component(PotionStore.BANK))
        PotionStore.opened(player)
        if (bank.isNoteItems) bank.isNoteItems = false
    }

    private fun view() = Assertions.assertTrue(PotionStore.click(player, PotionStore.TOGGLE, CLICK))
    private fun depositAll() { for (slot in 0 until 28) inv.get(slot)?.let { bank.addItem(slot, inv.getAmount(it)) } }
    private fun held(id: Int) = inv.getAmount(id)

    @Test fun potionsOfAKindPoolAsDosesWithTheirVialsAndTakeNoBankSlot() {
        view()
        inv.add(Item(Items.PRAYER_POTION4_2434), Item(Items.PRAYER_POTION3_139), Item(Items.PRAYER_POTION3_139), Item(Items.PRAYER_POTION1_143), Item(Items.SHARK_385))
        depositAll()
        Assertions.assertEquals(11, store.doses[prayer.key])
        Assertions.assertEquals(4, store.vials)
        Assertions.assertEquals(listOf(Items.SHARK_385), bank.toArray().filterNotNull().map { it.id }, "anything else banks as it did")
        Assertions.assertEquals(listOf(prayer), PotionStore.rows(store), "one row for the kind")
        Assertions.assertEquals(4, getVarp(player, PotionStore.VARP_VIALS))
    }

    @Test fun withdrawalsComeOutAsTheFullDoseAndTheLastOneHoldsWhatIsLeft() {
        store.doses[prayer.key] = 11
        store.vials = 4
        Assertions.assertEquals(2, PotionStore.withdraw(player, prayer, 2))
        Assertions.assertEquals(2, held(Items.PRAYER_POTION4_2434))
        Assertions.assertEquals(listOf(3, 2), listOf(store.doses[prayer.key], store.vials))
        Assertions.assertEquals(1, PotionStore.withdraw(player, prayer, Int.MAX_VALUE))
        Assertions.assertEquals(1, held(Items.PRAYER_POTION3_139), "three doses left: a (3)")
        Assertions.assertNull(store.doses[prayer.key])
        Assertions.assertEquals(1, store.vials, "the fourth potion's vial stays")
    }

    @Test fun aRightClickSetsTheDoseAKindComesOutAs() {
        store.doses[prayer.key] = 11
        store.vials = 20
        Assertions.assertTrue(PotionStore.click(player, PotionStore.CELL, 64)) // op 8: Doses > (2)
        Assertions.assertEquals(2, store.dose(prayer))
        Assertions.assertTrue(PotionStore.click(player, PotionStore.CELL, 124)) // op 3: Withdraw-10
        Assertions.assertEquals(5, held(Items.PRAYER_POTION2_141), "five (2)s")
        Assertions.assertEquals(1, held(Items.PRAYER_POTION1_143), "and the odd dose")
        Assertions.assertEquals(14, store.vials)
    }

    @Test fun aWithdrawalNeedsAVialAndRoom() {
        store.doses[prayer.key] = 40
        Assertions.assertEquals(0, PotionStore.withdraw(player, prayer, 5), "no vials")
        store.vials = 2
        Assertions.assertEquals(2, PotionStore.withdraw(player, prayer, 5), "a potion a vial")
        store.vials = 50
        Assertions.assertEquals(8, PotionStore.withdraw(player, prayer, Int.MAX_VALUE), "what 26 free slots... less the two held, and 32 doses, allow")
        bank.isNoteItems = true
        store.doses[prayer.key] = 400
        inv.clear()
        Assertions.assertEquals(42, PotionStore.withdraw(player, prayer, 42))
        Assertions.assertEquals(42, inv.getAmount(Item(Items.PRAYER_POTION4_2434).noteChange), "as notes while the bank withdraws notes")
    }

    @Test fun depositsGoToTheStoreOnlyWithTheViewOpenOrTheSettingOn() {
        inv.add(Item(Items.PRAYER_POTION4_2434))
        depositAll()
        Assertions.assertEquals(1, bank.getAmount(Items.PRAYER_POTION4_2434), "view closed, setting off: the bank's tabs, as before")
        Assertions.assertTrue(PotionStore.click(player, PotionStore.TOGGLE, 124)) // op 3: Deposit potions here
        Assertions.assertEquals(true, store.deposit)
        inv.add(Item(Items.PRAYER_POTION2_141), Item(PotionStore.VIAL))
        core.api.dumpContainer(player, inv)
        Assertions.assertEquals(2, store.doses[prayer.key])
        Assertions.assertEquals(1, bank.getAmount(PotionStore.VIAL), "an empty vial only with the view open")
        val notes = Item(Items.PRAYER_POTION4_2434).noteChange
        inv.add(Item(notes, 10))
        depositAll()
        Assertions.assertEquals(42, store.doses[prayer.key], "noted potions too")
        Assertions.assertEquals(11, store.vials)
    }

    /** A player's report: "I deposited potions into the bank, they didn't go into the potion storage bit". */
    @Test fun aPersonsPotionsGoToTheStoreUntilTheySayOtherwiseAndAnAgentsToItsBank() {
        fun deposit(p: core.game.node.entity.player.Player, id: Int) { p.inventory.add(Item(id)); p.bank.addItem(p.inventory.getSlot(Item(id)), 1) }
        TestUtils.getMockPlayer("potionperson").use { person ->
            person.interfaceManager.open(Component(PotionStore.BANK))
            PotionStore.opened(person)
            Assertions.assertNotEquals(0, getVarp(person, PotionStore.VARP_STATE) and PotionStore.DEPOSIT, "the client shows the choice on")
            deposit(person, Items.PRAYER_POTION4_2434)
            Assertions.assertEquals(4, PotionStore.of(person).doses[prayer.key], "the view closed, nothing chosen: the store")
            Assertions.assertEquals(0, person.bank.getAmount(Items.PRAYER_POTION4_2434))
            Assertions.assertTrue(PotionStore.click(person, PotionStore.TOGGLE, 124)) // op 3: Deposit potions here, off
            deposit(person, Items.PRAYER_POTION4_2434)
            Assertions.assertEquals(1, person.bank.getAmount(Items.PRAYER_POTION4_2434), "switched off: the bank's tabs")
            val save = JSONObject()
            PotionStoreSave().savePlayer(person, save)
            TestUtils.getMockPlayer("potionperson2").use { again ->
                PotionStoreSave().parsePlayer(again, org.json.simple.JSONValue.parse(save.toJSONString()) as JSONObject)
                Assertions.assertEquals(false, PotionStore.of(again).deposit, "off is saved")
            }
        }
        TestUtils.getMockPlayer("potionagent").use { agent ->
            agent.details.session = platform.agent.AgentSession("potionagent")
            deposit(agent, Items.PRAYER_POTION4_2434)
            Assertions.assertEquals(1, agent.bank.getAmount(Items.PRAYER_POTION4_2434), "the agent layer's bank tools read the bank's slots")
            Assertions.assertTrue(PotionStore.of(agent).doses.isEmpty())
            val save = JSONObject()
            PotionStoreSave().savePlayer(agent, save)
            Assertions.assertFalse(save.containsKey("academyPotionStore"), "an agent login's default is no choice to save: the person's own login keeps theirs")
        }
    }

    @Test fun storeTheBanksPotionsMovesThemInAndLeavesTheBankWhole() {
        bank.add(Item(Items.COINS_995, 5), Item(Items.SUPER_RESTORE4_3024, 3), Item(Items.SHARK_385, 2), Item(Items.SUPER_RESTORE2_3028, 1), Item(Items.GUAM_POTIONUNF_91, 7))
        for (t in 2..10) bank.tabStartSlot[t] = 3 // tab 1: coins, super restore(4), shark; the rest outside tabs
        Assertions.assertTrue(PotionStore.click(player, PotionStore.TOGGLE, 196)) // op 2
        val restore = PotionStore.kind(Items.SUPER_RESTORE4_3024)!!
        Assertions.assertEquals(14, store.doses[restore.key])
        Assertions.assertEquals(7, store.doses[Items.GUAM_POTIONUNF_91], "an unfinished potion is one dose")
        Assertions.assertEquals(11, store.vials)
        Assertions.assertEquals(listOf(Items.COINS_995, Items.SHARK_385), (0 until 2).map { bank.get(it)?.id })
        Assertions.assertEquals(2, bank.itemCount())
        Assertions.assertEquals(2, bank.getItemsInTab(1))
        Assertions.assertFalse(bank.tidy(), "its tab one shorter, nothing left to put right")
    }

    @Test fun selectingEvenTheCurrentTabClosesTheStoreAndLeavesFullDoseCounts() {
        content.interfaces.BankInterface().defineInterfaceListeners()
        store.doses[prayer.key] = 11
        view()
        Assertions.assertTrue(getVarp(player, PotionStore.VARP_STATE) and PotionStore.OPEN != 0)
        PotionStore.click(player, PotionStore.HEART, CLICK)
        core.game.interaction.InterfaceListeners.run(player, Component(PotionStore.BANK), 155, 41, -1, -1)
        Assertions.assertEquals(0, getVarp(player, PotionStore.VARP_STATE) and PotionStore.OPEN)
        Assertions.assertTrue(prayer.key in store.shown)
        val entry = PotionStore.view(player, bank.toArray()).filterNotNull().single()
        Assertions.assertEquals(prayer.key, entry.id)
        Assertions.assertEquals(2, entry.amount)
        Assertions.assertEquals(11, store.doses[prayer.key])
    }

    @Test fun favouritesLeadTheRowsAndThereAreEight() {
        val kinds = PotionStore.KINDS.filter { !it.unfinished }.take(9)
        kinds.forEach { store.doses[it.key] = 4 }
        val byName = kinds.sortedBy { it.name.lowercase() }
        Assertions.assertEquals(byName, PotionStore.rows(store))
        Assertions.assertTrue(PotionStore.click(player, PotionStore.HEART + 3, CLICK))
        Assertions.assertEquals(listOf(byName[3]) + (byName - byName[3]), PotionStore.rows(store), "listed first, and there only")
        Assertions.assertTrue(PotionStore.click(player, PotionStore.HEART, CLICK))
        Assertions.assertTrue(store.favourites.isEmpty(), "its heart again takes it out")
        store.favourites.addAll(kinds.take(8).map { it.key })
        PotionStore.click(player, PotionStore.HEART + 8, CLICK)
        Assertions.assertEquals(8, store.favourites.size, "a ninth is refused")
    }

    @Test fun vialsGoInWithTheViewOpenAndComeOut() {
        view()
        inv.add(Item(PotionStore.VIAL, 1), Item(PotionStore.VIAL, 1), Item(PotionStore.VIAL, 1))
        depositAll()
        Assertions.assertEquals(3, store.vials)
        Assertions.assertTrue(PotionStore.click(player, PotionStore.VIALS, 196)) // op 2: Withdraw-5
        Assertions.assertEquals(3, held(PotionStore.VIAL))
        Assertions.assertEquals(0, store.vials)
    }

    @Test fun aPresetTakesAPotionFromTheStoreAtItsOwnDose() {
        store.doses[prayer.key] = 9
        store.vials = 9
        Assertions.assertEquals(2, PotionStore.withdrawExact(player, Items.PRAYER_POTION3_139, 2))
        Assertions.assertEquals(2, held(Items.PRAYER_POTION3_139))
        Assertions.assertEquals(listOf(3, 7), listOf(store.doses[prayer.key], store.vials))
        Assertions.assertEquals(0, PotionStore.withdrawExact(player, Items.PRAYER_POTION4_2434, 1), "not four doses left")
        Assertions.assertEquals(0, PotionStore.withdrawExact(player, Items.SHARK_385, 1))
    }

    @Test fun theKindsAreFourDosePotionsMixesAndUnfinishedPotions() {
        Assertions.assertEquals(4, prayer.full)
        Assertions.assertEquals(Items.PRAYER_POTION1_143, prayer.item(1))
        Assertions.assertEquals(2, PotionStore.kind(11465)!!.full, "a barbarian mix has two doses") // Prayer mix(2)
        Assertions.assertEquals(1, PotionStore.kind(Items.GUAM_POTIONUNF_91)!!.full)
        Assertions.assertEquals(4, PotionStore.kind(content.skill.herblore.Overload.IDS[2])!!.full)
        Assertions.assertNull(PotionStore.kind(14207), "Stealing Creation's potions stay in their game")
        Assertions.assertNull(PotionStore.kind(Items.SHARK_385))
        Assertions.assertEquals(prayer, PotionStore.kind(Item(Items.PRAYER_POTION2_141).noteChange), "a note is its potion")
    }

    private val antipoison = PotionStore.kind(Items.SUPER_ANTIPOISON3_181)!!

    /** OSRS's rule: the storage withdraws the dose of the first potion stored until every dose is out. */
    @Test fun theFirstPotionStoredSetsTheDoseUntilTheKindRunsOut() {
        view()
        inv.add(Item(Items.SUPER_ANTIPOISON3_181), Item(Items.SUPER_ANTIPOISON4_2448))
        depositAll()
        Assertions.assertEquals(7, store.doses[antipoison.key])
        Assertions.assertEquals(3, store.dose(antipoison), "a (3) went in first")
        store.vials = 3 // seven doses are three potions at (3)
        PotionStore.withdraw(player, antipoison, Int.MAX_VALUE)
        Assertions.assertEquals(listOf(2, 1), listOf(held(Items.SUPER_ANTIPOISON3_181), held(Items.SUPER_ANTIPOISON1_185)))
        inv.clear()
        store.vials = 0
        bank.add(Item(Items.SUPER_ANTIPOISON2_183, 2), Item(Items.SHARK_385), Item(Items.SUPER_ANTIPOISON4_2448))
        PotionStore.storeBank(player)
        Assertions.assertEquals(listOf(8, 3), listOf(store.doses[antipoison.key], store.vials))
        Assertions.assertEquals(2, store.dose(antipoison), "the bank's first, once the kind had run out")
        PotionStore.click(player, PotionStore.CELL, 9) // op 10: Doses > (4)
        bank.add(Item(Items.SUPER_ANTIPOISON1_185))
        PotionStore.storeBank(player)
        Assertions.assertEquals(4, store.dose(antipoison), "the player's pick stays while there are doses")
    }

    @Test fun whatGoesInIsOsrsListWithGuthixRestAndOverloads() {
        for (id in listOf(Items.COMPOST_POTION2_6474, Items.GUTHIX_BALANCE4_7660, Items.SERUM_207_1_3414, Items.WEAPON_POISON_187, Items.WEAPON_POISON_PLUS_PLUS_5940,
            4417, content.skill.herblore.Overload.IDS[0])) Assertions.assertNotNull(PotionStore.accepts(id), "$id")
        for (id in listOf(4840, 9019, 5936, 5939, 5942, 5951)) {
            Assertions.assertNull(PotionStore.accepts(id), "$id")
            Assertions.assertNotNull(PotionStore.kind(id), "$id still comes out")
        }
        Assertions.assertTrue(PotionStore.KINDS.size <= PotionStore.CELLS, "a row for every kind")
        store.doses[Items.ANTIPOISON_PLUSUNF_5942] = 2 // stored before it was kept out
        store.vials = 2
        view()
        inv.add(Item(Items.ANTIPOISON_PLUSUNF_5942))
        depositAll()
        Assertions.assertEquals(1, bank.getAmount(Items.ANTIPOISON_PLUSUNF_5942), "one more goes to the bank")
        Assertions.assertTrue(PotionStore.click(player, PotionStore.CELL, 168)) // op 6: Withdraw-All
        Assertions.assertEquals(2, held(Items.ANTIPOISON_PLUSUNF_5942))
        Assertions.assertTrue(PotionStore.rows(store).isEmpty())
    }

    @Test fun theStoreIsSavedAndLoaded() {
        store.doses[prayer.key] = 123
        store.vials = 45
        store.favourites.add(prayer.key)
        store.withdrawAs[prayer.key] = 3
        store.deposit = true
        val save = JSONObject()
        PotionStoreSave().savePlayer(player, save)
        TestUtils.getMockPlayer("potionstore2").use { other ->
            PotionStoreSave().parsePlayer(other, org.json.simple.JSONValue.parse(save.toJSONString()) as JSONObject)
            val loaded = PotionStore.of(other)
            Assertions.assertEquals(listOf(123, 45, 3), listOf(loaded.doses[prayer.key], loaded.vials, loaded.dose(prayer)))
            Assertions.assertEquals(setOf(prayer.key), loaded.favourites)
            Assertions.assertEquals(true, loaded.deposit)
        }
    }

    // ---- Show in bank: one linked slot in the bank for a kind ----

    private val show = 196 // the heart's op 2: Show in bank / Hide from bank
    private fun linkedSlot() = (0 until bank.capacity()).single { bank.get(it)?.id == prayer.key }
    /** The slot's amount as the client is sent it. */
    private fun shownCount() = PotionStore.view(player, bank.toArray())[linkedSlot()]!!.amount
    private fun showPrayer() {
        store.favourites.add(prayer.key) // its row first, so its heart is HEART + 0
        Assertions.assertTrue(PotionStore.click(player, PotionStore.HEART, show))
    }

    @Test fun aShownKindHasOneBankSlotCountingWholeFullDosePotions() {
        store.doses[prayer.key] = 4 + 3 + 3 + 2 // 12 doses: three (4)s
        store.vials = 4
        bank.add(Item(Items.SHARK_385, 5))
        showPrayer()
        Assertions.assertEquals(setOf(prayer.key), store.shown)
        Assertions.assertEquals(0, bank.get(linkedSlot())!!.amount, "no real item: nothing for the bank's own code to count or take")
        Assertions.assertEquals(3, shownCount())
        store.doses[prayer.key] = 15
        Assertions.assertEquals(3, shownCount(), "whole potions only, no remainder")
        store.doses[prayer.key] = 3
        Assertions.assertEquals(0, shownCount(), "under a full dose: 0, as a placeholder, and the slot stays")
        Assertions.assertEquals(listOf(prayer.key, Items.SHARK_385), bank.toArray().filterNotNull().map { it.id }, "a new item's place: the new tab")
        Assertions.assertEquals(0, bank.getAmount(prayer.key))
        Assertions.assertEquals(5 * core.cache.def.impl.ItemDefinition.forId(Items.SHARK_385).value, bank.wealth, "the bank's value leaves it out")
    }

    @Test fun depositsOfAShownKindGoToTheStoreAndRaiseItsCount() {
        store.deposit = false // the setting off: a shown kind still goes to the store
        showPrayer()
        inv.add(Item(Items.PRAYER_POTION2_141), Item(Items.PRAYER_POTION2_141), Item(Items.PRAYER_POTION3_139), Item(Items.PRAYER_POTION4_2434))
        depositAll()
        Assertions.assertEquals(11, store.doses[prayer.key])
        Assertions.assertEquals(2, shownCount(), "2 + 2 + 3 + 4 doses: two full potions")
        bank.deposit(Item(Items.PRAYER_POTION1_143, 1), true) // a preset's or a collector's way in
        bank.add(Item(Items.PRAYER_POTION4_2434, 2)) // and the bank's plain add
        Assertions.assertEquals(20, store.doses[prayer.key])
        Assertions.assertEquals(5, shownCount())
        Assertions.assertEquals(1, bank.itemCount(), "the linked slot only")
        Assertions.assertEquals(0, bank.get(linkedSlot())!!.amount)
    }

    @Test fun theLinkedSlotWithdrawsFullDosePotionsFromTheStore() {
        store.doses[prayer.key] = 4 * 7 + 2
        store.vials = 8
        showPrayer()
        val slot = linkedSlot()
        Assertions.assertTrue(PotionStore.bankClick(player, slot, 155)) // Withdraw-1
        Assertions.assertEquals(1, held(Items.PRAYER_POTION4_2434))
        Assertions.assertTrue(PotionStore.bankClick(player, slot, 196)) // Withdraw-5
        Assertions.assertEquals(6, held(Items.PRAYER_POTION4_2434))
        Assertions.assertEquals(listOf(6, 2), listOf(store.doses[prayer.key], store.vials))
        Assertions.assertTrue(PotionStore.bankClick(player, slot, 168)) // Withdraw-All: the one full potion left
        Assertions.assertEquals(7, held(Items.PRAYER_POTION4_2434))
        Assertions.assertEquals(listOf(2, 1), listOf(store.doses[prayer.key], store.vials), "the odd doses stay in the store")
        Assertions.assertEquals(0, shownCount())
        Assertions.assertEquals(slot, linkedSlot(), "and the slot stays")
        store.doses[prayer.key] = 40
        store.vials = 10
        bank.isNoteItems = true
        Assertions.assertTrue(PotionStore.bankClick(player, slot, 124)) // Withdraw-10
        Assertions.assertEquals(10, inv.getAmount(Item(Items.PRAYER_POTION4_2434).noteChange), "notes while the bank withdraws notes")
        Assertions.assertEquals(listOf(0, 0), listOf(store.doses[prayer.key] ?: 0, store.vials))
    }

    @Test fun showingTakesTheKindsBankStacksInAtTheirPlaceAndHidingRemovesTheSlot() {
        bank.add(Item(Items.SHARK_385, 1), Item(Items.PRAYER_POTION3_139, 2), Item(Items.COINS_995, 9), Item(Items.PRAYER_POTION4_2434, 3))
        for (t in 2..10) bank.tabStartSlot[t] = 4 // all four in tab 1
        showPrayer()
        Assertions.assertEquals(listOf(Items.SHARK_385, Items.COINS_995, prayer.key), bank.toArray().filterNotNull().map { it.id }, "where its full-dose potion stood")
        Assertions.assertEquals(3, bank.getItemsInTab(1))
        Assertions.assertEquals(18, store.doses[prayer.key])
        Assertions.assertEquals(4, shownCount())
        Assertions.assertEquals(0, bank.releasePlaceholders(), "Release all placeholders keeps it")
        Assertions.assertTrue(PotionStore.click(player, PotionStore.HEART, show)) // Hide from bank
        Assertions.assertTrue(store.shown.isEmpty())
        Assertions.assertEquals(listOf(Items.SHARK_385, Items.COINS_995), bank.toArray().filterNotNull().map { it.id })
        Assertions.assertEquals(2, bank.getItemsInTab(1))
        inv.add(Item(Items.PRAYER_POTION4_2434))
        depositAll()
        Assertions.assertEquals(1, bank.getAmount(Items.PRAYER_POTION4_2434), "unshown, the setting off: the bank's tabs again")
    }

    @Test fun theLinkedSlotSurvivesASortAndALogout() {
        bank.add(Item(Items.SHARK_385, 1), Item(Items.COINS_995, 9))
        for (t in 2..10) bank.tabStartSlot[t] = 2
        bank.tabIndex = 1
        store.doses[prayer.key] = 8
        store.vials = 2
        showPrayer()
        Assertions.assertEquals(3, bank.getItemsInTab(1), "into the tab being viewed")
        content.interfaces.BankSort.sort(player, 0, 3)
        val real = TestUtils.getMockPlayer("potionsort").let { p ->
            p.bank.add(Item(Items.SHARK_385, 1), Item(Items.COINS_995, 9), Item(Items.PRAYER_POTION4_2434, 2))
            content.interfaces.BankSort.sort(p, 0, 3)
            p.bank.toArray().filterNotNull().map { it.id }.also { p.close() }
        }
        Assertions.assertEquals(real, bank.toArray().filterNotNull().map { it.id }, "where a prayer potion sorts")
        Assertions.assertEquals(2, shownCount())
        val save = JSONObject()
        PotionStoreSave().savePlayer(player, save)
        TestUtils.getMockPlayer("potionstore3").use { other ->
            PotionStoreSave().parsePlayer(other, org.json.simple.JSONValue.parse(save.toJSONString()) as JSONObject)
            Assertions.assertEquals(setOf(prayer.key), PotionStore.of(other).shown)
        }
    }
}
