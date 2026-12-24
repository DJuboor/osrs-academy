package tests

import TestUtils
import content.skill.summoning.BullAntNPC
import core.api.getVarp
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.interfaces.BankPreset
import content.interfaces.PresetShares
import content.interfaces.BankPresets
import content.interfaces.BankPresetsSave
import content.skill.prayer.QuickPrayers
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.MaxHood
import content.skill.slayer.RewardItems
import content.skill.slayer.SlayerRewards
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Bank presets (content.interfaces.BankPresets): saving a setup and loading it back from the bank, losing nothing. */
class BankPresetsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val player = TestUtils.getMockPlayer("bankpresets")

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.equipment.clear()
        player.bank.clear()
        player.bank.isNoteItems = false
        player.removeAttribute("academy:bank-presets")
        player.removeAttribute("academy:slayer-rewards")
        player.removeAttribute("/save:academy:bank-placeholders")
        player.familiarManager.familiar = null
        for (s in 0 until Skills.NUM_SKILLS) player.skills.setStaticLevel(s, 99)
    }

    /** Everything the player owns, by id: bank, inventory, worn, familiar, pouch. Loading must keep it the same. */
    private fun owned(): Map<Int, Int> {
        val m = HashMap<Int, Int>()
        val all = player.bank.toArray().toList() + player.inventory.toArray() + player.equipment.toArray() +
            ((player.familiarManager.familiar as? BullAntNPC)?.container?.toArray()?.toList() ?: emptyList())
        all.filterNotNull().forEach { m.merge(it.toUnnotedItem().id, it.amount, Int::plus) }
        SlayerRewards.of(player).pouch.contents.forEach { (id, n) -> m.merge(id, n, Int::plus) }
        return m.filterValues { it > 0 }
    }

    private fun preset(vararg inv: Pair<Int, Item>, worn: Map<Int, Item> = emptyMap()) = BankPreset("Test").also { p ->
        inv.forEach { (slot, item) -> p.inventory[slot] = item }
        worn.forEach { (slot, item) -> p.worn[slot] = item }
    }

    @Test fun savesWornInventoryFamiliarAndPouch() {
        player.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), 3)
        player.inventory.replace(Item(Items.SHARK_385), 5)
        player.inventory.replace(Item(RewardItems.RUNE_POUCH), 0)
        SlayerRewards.of(player).pouch.add(Items.DEATH_RUNE_560, 100)
        val p = BankPresets.save(player, "Slayer")
        assertEquals(Items.RUNE_SCIMITAR_1333, p.worn[3]?.id)
        assertEquals(Items.SHARK_385, p.inventory[5]?.id)
        assertEquals(100, p.pouch!![Items.DEATH_RUNE_560])
        assertTrue(p.familiar.isEmpty(), "no familiar: an empty familiar part")
        assertEquals(Items.RUNE_SCIMITAR_1333 + 1, p.icon, "the weapon is the default icon")
    }

    @Test fun persistsAcrossASave() {
        player.equipment.replace(Item(Items.RUNE_ARROW_892, 150), 13)
        player.inventory.replace(Item(Items.SHARK_386, 20), 27)
        BankPresets.of(player)[2] = BankPresets.save(player, "Range").also { it.icon = BankPresets.SKILL_ICON + Skills.RANGE }
        val save = JSONObject()
        BankPresetsSave().savePlayer(player, save)
        player.removeAttribute("academy:bank-presets")
        BankPresetsSave().parsePlayer(player, JSONParser().parse(save.toJSONString()) as JSONObject)
        val p = BankPresets.of(player)[2]!!
        assertNull(BankPresets.of(player)[0])
        assertEquals("Range", p.name)
        assertEquals(BankPresets.SKILL_ICON + Skills.RANGE, p.icon)
        assertEquals(150, p.worn[13]?.amount)
        assertEquals(Items.SHARK_386, p.inventory[27]?.id)
        assertEquals(20, p.inventory[27]?.amount)
        assertNull(p.pouch)
    }

    @Test fun loadsIntoExactSlotsAndDepositsTheRest() {
        player.inventory.replace(Item(Items.LOBSTER_379), 0)
        player.equipment.replace(Item(Items.RUNE_KITESHIELD_1201), 5)
        player.bank.add(Item(Items.SHARK_385, 5), Item(Items.RUNE_SCIMITAR_1333), Item(Items.RUNE_FULL_HELM_1163))
        val before = owned()
        val p = preset(3 to Item(Items.SHARK_385), 10 to Item(Items.SHARK_385),
            worn = mapOf(3 to Item(Items.RUNE_SCIMITAR_1333), 0 to Item(Items.RUNE_FULL_HELM_1163)))
        val r = BankPresets.load(player, p)
        assertEquals(Items.SHARK_385, player.inventory.get(3)?.id)
        assertEquals(Items.SHARK_385, player.inventory.get(10)?.id)
        assertEquals(2, player.inventory.itemCount())
        assertEquals(Items.RUNE_SCIMITAR_1333, player.equipment.get(3)?.id)
        assertEquals(Items.RUNE_FULL_HELM_1163, player.equipment.get(0)?.id)
        assertNull(player.equipment.get(5), "the shield isn't in the preset")
        assertEquals(1, player.bank.getAmount(Items.LOBSTER_379))
        assertEquals(1, player.bank.getAmount(Items.RUNE_KITESHIELD_1201))
        assertEquals(before, owned())
        assertEquals(listOf("Loaded Test."), r.messages("Test"))
    }

    @Test fun aShortBankFillsWhatItCanAndSaysWhatWasMissing() {
        player.bank.add(Item(Items.SHARK_385, 2), Item(Items.COINS_995, 400))
        val p = preset(0 to Item(Items.SHARK_385), 1 to Item(Items.SHARK_385), 2 to Item(Items.SHARK_385), 3 to Item(Items.COINS_995, 1000),
            worn = mapOf(3 to Item(Items.RUNE_SCIMITAR_1333)))
        val r = BankPresets.load(player, p)
        assertEquals(Items.SHARK_385, player.inventory.get(1)?.id)
        assertNull(player.inventory.get(2))
        assertEquals(400, player.inventory.get(3)?.amount, "a stack takes what there is")
        assertEquals("Loaded Test. Missing: Rune scimitar, Shark, 600 x Coins.", r.messages("Test")[0])
    }

    @Test fun aFullBankLosesNothingAndLeavesTheRestWhereItIs() {
        player.bank.add(Item(Items.SHARK_385, 3))
        var id = 4000 // none of the items below
        while (player.bank.freeSlots() > 0) {
            if (!player.bank.add(Item(id++))) break
        }
        player.inventory.replace(Item(Items.LOBSTER_379), 0)
        player.inventory.replace(Item(Items.SHARK_385), 4)
        player.equipment.replace(Item(Items.RUNE_KITESHIELD_1201), 5)
        val before = owned()
        val r = BankPresets.load(player, preset(0 to Item(Items.SHARK_385), 1 to Item(Items.SHARK_385)))
        assertEquals(before, owned(), "nothing lost or duplicated")
        assertEquals(1, player.inventory.getAmount(Items.LOBSTER_379), "the lobster stays with the player")
        assertEquals(Items.RUNE_KITESHIELD_1201, player.equipment.get(5)?.id)
        assertEquals(Items.SHARK_385, player.inventory.get(0)?.id)
        assertEquals(Items.SHARK_385, player.inventory.get(1)?.id)
        assertTrue(r.stayed >= 2)
        assertTrue(r.messages("Test").any { it.startsWith("Your bank is full") })
    }

    @Test fun withdrawsOnlyIntoFreeSpace() {
        player.bank.add(Item(Items.SHARK_385, 5))
        player.bank.add(Item(Items.LOBSTER_379, 1))
        // a full bank and an inventory of things it can't take: nowhere to withdraw to
        var id = 4000 // none of the items below
        while (player.bank.freeSlots() > 0) if (!player.bank.add(Item(id++))) break
        for (s in 0 until 28) player.inventory.replace(Item(Items.RUNE_FULL_HELM_1163), s)
        val before = owned()
        val r = BankPresets.load(player, preset(0 to Item(Items.SHARK_385)))
        assertEquals(before, owned())
        assertEquals(5, player.bank.getAmount(Items.SHARK_385))
        assertEquals(1, r.missing["Shark"])
    }

    @Test fun chargedAndDosedItemsMatchByFamily() {
        player.bank.add(Item(Items.PRAYER_POTION1_143), Item(Items.PRAYER_POTION3_139), Item(Items.AMULET_OF_GLORY2_1708))
        val p = preset(0 to Item(Items.PRAYER_POTION4_2434), 1 to Item(Items.PRAYER_POTION4_2434), 2 to Item(Items.PRAYER_POTION4_2434),
            worn = mapOf(2 to Item(Items.AMULET_OF_GLORY4_1712)))
        val r = BankPresets.load(player, p)
        assertEquals(Items.PRAYER_POTION3_139, player.inventory.get(0)?.id, "the highest dose first")
        assertEquals(Items.PRAYER_POTION1_143, player.inventory.get(1)?.id)
        assertNull(player.inventory.get(2))
        assertEquals(Items.AMULET_OF_GLORY2_1708, player.equipment.get(2)?.id)
        assertEquals(1, r.missing["Prayer potion(4)"])
    }

    @Test fun aSavedMaxCapeAndHoodLoadWhicheverVariantIsOwnedNow() {
        MaxCape.configure()
        val blue = MaxCape.COLOURS.getValue("Blue")
        for (cape in intArrayOf(blue, MaxCape.FIRE_CAPE)) {
            player.equipment.clear()
            player.bank.clear()
            player.bank.add(Item(cape), Item(cape + 1, 1, MaxHood.HELMET + 3), Item(Items.SLAYER_HELMET_CHARGED_14637))
            val p = preset(0 to Item(Items.SLAYER_HELMET_13263), worn = mapOf(EquipmentContainer.SLOT_CAPE to Item(MaxCape.CAPE), EquipmentContainer.SLOT_HAT to Item(MaxCape.HOOD)))
            val r = BankPresets.load(player, p)
            assertEquals(cape, player.equipment.get(EquipmentContainer.SLOT_CAPE)?.id, "the red cape saved, the $cape cape worn")
            assertEquals(cape + 1, player.equipment.get(EquipmentContainer.SLOT_HAT)?.id)
            assertEquals(3, MaxHood.helmet(player.equipment.get(EquipmentContainer.SLOT_HAT)), "the hood keeps its helmet")
            assertEquals(Items.SLAYER_HELMET_CHARGED_14637, player.inventory.get(0)?.id)
            assertTrue(r.missing.isEmpty(), r.missing.toString())
            BankPresets.load(player, p)
            assertEquals(cape, player.equipment.get(EquipmentContainer.SLOT_CAPE)?.id, "loading again keeps the variant worn")
            player.inventory.clear()
        }
    }

    @Test fun aSavedBarrowsPieceLoadsWhicheverDegradeStateIsOwnedTheLeastWornFirst() {
        player.bank.add(Item(Items.AHRIMS_HOOD_25_4859))
        val p = preset(worn = mapOf(EquipmentContainer.SLOT_HAT to Item(Items.AHRIMS_HOOD_100_4856)))
        val r = BankPresets.load(player, p)
        assertEquals(Items.AHRIMS_HOOD_25_4859, player.equipment.get(EquipmentContainer.SLOT_HAT)?.id)
        assertTrue(r.missing.isEmpty(), r.missing.toString())
        player.equipment.clear()
        player.bank.clear()
        player.bank.add(Item(Items.AHRIMS_HOOD_0_4860), Item(Items.AHRIMS_HOOD_25_4859), Item(Items.AHRIMS_HOOD_50_4858))
        BankPresets.load(player, p)
        assertEquals(Items.AHRIMS_HOOD_50_4858, player.equipment.get(EquipmentContainer.SLOT_HAT)?.id, "the least degraded")
    }

    @Test fun notedItemsStayNotedAndStacksTakeTheSavedAmount() {
        player.bank.add(Item(Items.SHARK_385, 50), Item(Items.RUNE_ARROW_892, 1000), Item(Items.LAW_RUNE_563, 30))
        val p = preset(5 to Item(Items.SHARK_386, 20), 6 to Item(Items.LAW_RUNE_563, 10), worn = mapOf(13 to Item(Items.RUNE_ARROW_892, 300)))
        BankPresets.load(player, p)
        assertEquals(Items.SHARK_386, player.inventory.get(5)?.id)
        assertEquals(20, player.inventory.get(5)?.amount)
        assertEquals(10, player.inventory.get(6)?.amount)
        assertEquals(300, player.equipment.get(13)?.amount)
        assertEquals(30, player.bank.getAmount(Items.SHARK_385))
        assertEquals(700, player.bank.getAmount(Items.RUNE_ARROW_892))
        assertTrue(!player.bank.isNoteItems, "the bank's note mode is as it was")
    }

    @Test fun stacksAlreadyCarriedAreToppedUpOrTrimmed() {
        player.bank.add(Item(Items.COINS_995, 1000), Item(Items.RUNE_ARROW_892, 100))
        player.inventory.replace(Item(Items.COINS_995, 50), 0)
        player.equipment.replace(Item(Items.RUNE_ARROW_892, 500), 13)
        BankPresets.load(player, preset(0 to Item(Items.COINS_995, 200), worn = mapOf(13 to Item(Items.RUNE_ARROW_892, 200))))
        assertEquals(200, player.inventory.get(0)?.amount)
        assertEquals(200, player.equipment.get(13)?.amount)
        assertEquals(850, player.bank.getAmount(Items.COINS_995))
        assertEquals(400, player.bank.getAmount(Items.RUNE_ARROW_892))
    }

    @Test fun whatCantBeWornGoesToTheInventory() {
        player.skills.setStaticLevel(Skills.ATTACK, 1)
        player.bank.add(Item(Items.ABYSSAL_WHIP_4151))
        val r = BankPresets.load(player, preset(worn = mapOf(3 to Item(Items.ABYSSAL_WHIP_4151))))
        assertNull(player.equipment.get(3))
        assertEquals(1, player.inventory.getAmount(Items.ABYSSAL_WHIP_4151))
        assertTrue(r.messages("Test")[1].startsWith("You couldn't wear: Abyssal whip"))
    }

    @Test fun placeholdersAreLeftAsForAClick() {
        player.setAttribute("/save:academy:bank-placeholders", true)
        player.bank.add(Item(Items.SHARK_385, 1), Item(Items.LOBSTER_379, 1))
        BankPresets.load(player, preset(0 to Item(Items.SHARK_385)))
        assertEquals(Items.SHARK_385, player.bank.get(0)?.id)
        assertEquals(0, player.bank.get(0)?.amount, "the withdrawn slot keeps its placeholder")
        BankPresets.load(player, preset())
        assertEquals(1, player.bank.get(0)?.amount, "and the deposit fills it")
    }

    @Test fun thePouchIsFilledFromTheBank() {
        player.inventory.replace(Item(RewardItems.RUNE_POUCH), 0)
        SlayerRewards.of(player).pouch.add(Items.NATURE_RUNE_561, 50)
        SlayerRewards.of(player).pouch.add(Items.DEATH_RUNE_560, 10)
        player.bank.add(Item(Items.DEATH_RUNE_560, 500), Item(Items.LAW_RUNE_563, 40))
        val p = preset(0 to Item(RewardItems.RUNE_POUCH))
        p.pouch = linkedMapOf(Items.DEATH_RUNE_560 to 200, Items.LAW_RUNE_563 to 100)
        val before = owned()
        val r = BankPresets.load(player, p)
        val pouch = SlayerRewards.of(player).pouch
        assertEquals(0, pouch.amount(Items.NATURE_RUNE_561), "runes not in the preset go to the bank")
        assertEquals(50, player.bank.getAmount(Items.NATURE_RUNE_561))
        assertEquals(200, pouch.amount(Items.DEATH_RUNE_560))
        assertEquals(40, pouch.amount(Items.LAW_RUNE_563))
        assertEquals(60, r.missing["Law rune"])
        assertEquals(1, player.inventory.itemCount(), "only the pouch: the runes went into it")
        assertEquals(before, owned())
    }

    @Test fun thePouchsRunesCountTowardsTheSavedAmount() {
        player.inventory.replace(Item(RewardItems.RUNE_POUCH), 0)
        SlayerRewards.of(player).pouch.add(Items.NATURE_RUNE_561, 400)
        player.bank.add(Item(Items.NATURE_RUNE_561, 600))
        val p = preset(0 to Item(RewardItems.RUNE_POUCH))
        p.pouch = linkedMapOf(Items.NATURE_RUNE_561 to 1000)
        val r = BankPresets.load(player, p)
        assertEquals(1000, SlayerRewards.of(player).pouch.amount(Items.NATURE_RUNE_561))
        assertTrue(r.missing.isEmpty(), r.missing.toString())
    }

    @Test fun theFamiliarPartNeedsABeastOfBurden() {
        player.bank.add(Item(Items.SHARK_385, 10), Item(Items.LOBSTER_379, 5))
        val p = preset()
        p.familiar += Item(Items.SHARK_385)
        p.familiar += Item(Items.SHARK_385)
        val r = BankPresets.load(player, p)
        assertTrue(r.messages("Test").contains("You have no beast of burden: its items were skipped."))
        assertEquals(10, player.bank.getAmount(Items.SHARK_385))

        val ant = BullAntNPC(player, 6867)
        player.familiarManager.familiar = ant
        ant.container.add(Item(Items.LOBSTER_379))
        val before = owned()
        val r2 = BankPresets.load(player, p)
        assertEquals(2, ant.container.getAmount(Items.SHARK_385))
        assertEquals(0, ant.container.getAmount(Items.LOBSTER_379), "what isn't in the preset is deposited")
        assertEquals(0, player.inventory.itemCount())
        assertEquals(listOf("Loaded Test."), r2.messages("Test"))
        assertEquals(before, owned())
        assertTrue(BankPresets.save(player, "Ant").familiar.size == 2)
    }

    @Test fun tabClicksSaveAndPickAnIcon() {
        player.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), 3)
        BankPresets.click(player, BankPresets.TAB + 1, 196) // an empty tab's Save current setup
        val p = BankPresets.of(player)[1]!!
        assertEquals("Preset 2", p.name)
        assertEquals(1 or (1 shl 2), getVarp(player, BankPresets.VARP_FLAGS))
        BankPresets.click(player, BankPresets.TAB + 1, 199) // Change icon
        assertEquals(2, getVarp(player, BankPresets.VARP_PICKER))
        BankPresets.click(player, BankPresets.PICK, 155, BankPresets.PICK_ITEM + Items.SHARK_385) // any named item, by the click's slot
        assertEquals(Items.SHARK_385 + 1, p.icon)
        assertEquals(p.icon, getVarp(player, BankPresets.VARP_ICON + 1))
        assertEquals(0, getVarp(player, BankPresets.VARP_PICKER))
        BankPresets.click(player, BankPresets.TAB + 1, 199)
        BankPresets.click(player, BankPresets.PICK, 155, BankPresets.PICK_SKILL + Skills.PRAYER)
        assertEquals(BankPresets.SKILL_ICON + Skills.PRAYER, p.icon)
        BankPresets.click(player, BankPresets.TAB + 1, 199)
        BankPresets.click(player, BankPresets.PICK, 155, BankPresets.PICK_BOSS + 7)
        assertEquals(BankPresets.BOSS_ICON + 7, p.icon, "the Giant Mole")
        BankPresets.click(player, BankPresets.PICK, 155, BankPresets.PICK_BOSS + BankPresets.BOSSES.size) // no such boss
        assertEquals(BankPresets.BOSS_ICON + 7, p.icon)
    }

    @Test fun aTabShowsItsPresetAndThePreviewLoadsSavesAndCancels() {
        player.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), 3)
        BankPresets.click(player, BankPresets.TAB, 196)
        BankPresets.click(player, BankPresets.TAB, 155) // the left click on a saved tab: its preview
        assertEquals(1, getVarp(player, BankPresets.VARP_PREVIEW))
        player.inventory.replace(Item(Items.SHARK_385), 4)
        BankPresets.click(player, BankPresets.PREVIEW_SAVE, 155) // Save current setup: the shown preset, kept shown
        assertEquals(Items.SHARK_385, BankPresets.of(player)[0]!!.inventory[4]?.id)
        assertEquals(1, getVarp(player, BankPresets.VARP_PREVIEW))
        BankPresets.click(player, BankPresets.PREVIEW_CANCEL, 155)
        assertEquals(0, getVarp(player, BankPresets.VARP_PREVIEW))
        BankPresets.click(player, BankPresets.TAB, 155)
        BankPresets.click(player, BankPresets.TAB, 155) // the shown tab again: back to the bank
        assertEquals(0, getVarp(player, BankPresets.VARP_PREVIEW))
    }

    @Test fun thePreviewSaysThePouchesFourthSlotAndTheFamiliarsSizeAndSwitchesToIt() {
        BankPresets.click(player, BankPresets.TAB, 196)
        BankPresets.of(player)[0]!!.familiar += Item(Items.SHARK_385)
        BankPresets.click(player, BankPresets.TAB, 155)
        var v = getVarp(player, BankPresets.VARP_PREVIEW)
        assertEquals(0, v and BankPresets.PREVIEW_ENHANCED_BIT)
        assertEquals(1, v shr BankPresets.PREVIEW_CAPACITY_SHIFT, "no beast summoned: as many cells as were saved")
        val ant = BullAntNPC(player, 6867)
        player.familiarManager.familiar = ant
        SlayerRewards.of(player).enhancedPouch = true
        BankPresets.click(player, BankPresets.PREVIEW_FAMILIAR, 155)
        BankPresets.preview(player, 0)
        v = getVarp(player, BankPresets.VARP_PREVIEW)
        assertEquals(1, v and 0xFF)
        assertTrue(v and BankPresets.PREVIEW_ENHANCED_BIT != 0)
        assertTrue(v and BankPresets.PREVIEW_FAMILIAR_BIT != 0, "the familiar stays shown")
        assertEquals(ant.container.capacity(), v shr BankPresets.PREVIEW_CAPACITY_SHIFT)
        BankPresets.click(player, BankPresets.PREVIEW_INVENTORY, 155)
        assertEquals(0, getVarp(player, BankPresets.VARP_PREVIEW) and BankPresets.PREVIEW_FAMILIAR_BIT)
    }

    @Test fun setupCodesCopySlotsWithoutMovingItemsOrOverwritingPresets() {
        val db = java.io.File.createTempFile("setups", ".db").apply { deleteOnExit() }
        val shares = PresetShares { java.sql.DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        val setup = BankPreset("Team", 123)
        setup.inventory[24] = Item(385)
        setup.worn[3] = Item(4151)
        setup.familiar.add(Item(385, 2))
        setup.pouch = linkedMapOf(560 to 70)
        player.bank.add(Item(1277))
        val before = owned()
        val slots = BankPresets.of(player)
        val code = shares.share(setup.toJson())
        assertEquals(code, shares.share(setup.toJson()), "the same setup, the same code")
        setup.inventory[24] = null
        assertNull(shares.find("invalid"))
        // another world, or this one after a restart: nothing but the database
        BankPresets.import(player, 0, PresetShares { java.sql.DriverManager.getConnection("jdbc:sqlite:${db.path}") }.find(code.lowercase()))
        val first = slots[0]!!
        assertEquals(123, first.icon)
        assertEquals(385, first.inventory[24]?.id)
        assertEquals(4151, first.worn[3]?.id)
        assertEquals(2, first.familiar.single().amount)
        assertEquals(70, first.pouch?.get(560))
        assertTrue(PresetShares.alternatives(player, first).single().contains("Bronze sword"))
        first.name = "Mine"
        BankPresets.import(player, 0, shares.find(code))
        assertEquals("Mine", slots[0]?.name)
        BankPresets.import(player, 1, shares.find(code))
        assertEquals("Team", slots[1]?.name)
        assertEquals(before, owned())
    }

    @Test fun aSetupCarriesItsQuickPrayersAndNamesItsSpellbook() {
        val p = PrayerType.values().first { it.name == "PROTECT_FROM_MAGIC" }
        player.skills.setStaticLevel(Skills.PRAYER, 50); player.skills.setLevel(Skills.PRAYER, 50)
        player.spellBookManager.setSpellBook(SpellBook.LUNAR)
        QuickPrayers.choose(player, QuickPrayers.bit(p))
        val saved = BankPreset.parse(BankPresets.save(player, "Trip").toJson())
        QuickPrayers.choose(player, 0)
        player.spellBookManager.setSpellBook(SpellBook.MODERN)
        val said = BankPresets.load(player, saved).messages("Trip")
        assertEquals(listOf(p), QuickPrayers.selected(player))
        assertTrue(said.any { it == "This setup uses the Lunar spellbook." }, "$said")
        player.skills.setStaticLevel(Skills.PRAYER, 1); player.skills.setLevel(Skills.PRAYER, 1)
        BankPresets.load(player, saved)
        assertTrue(QuickPrayers.selected(player).isEmpty(), "a prayer above the player's level was chosen")
    }
}
