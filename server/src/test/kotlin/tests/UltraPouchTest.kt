package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.skill.runecrafting.AbyssalNPC
import content.skill.runecrafting.Altar
import content.skill.runecrafting.RuneCraftPulse
import content.skill.runecrafting.UltraPouch
import core.cache.def.impl.ItemDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Ultra pouch (content.skill.runecrafting.UltraPouch): 10,000 essence, noted and bank fills, its drop after the giant pouch. */
class UltraPouchTest {
    companion object { init { TestUtils.preTestSetup(); UltraPouch.Listener().defineListeners() } }

    private val player = TestUtils.getMockPlayer("ultrapouch")
    private val pure = Items.PURE_ESSENCE_7936
    private val rune = Items.RUNE_ESSENCE_1436
    private val pureNote = Items.PURE_ESSENCE_7937

    /** Apply [conf], then the test config's preset again. */
    private fun <T> with(conf: String, block: () -> T): T =
        try { Preset.apply(Toml().read(conf)); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    private fun <T> preset(name: String, block: () -> T) = with("[world]\npreset = \"$name\"", block)

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.bank.clear()
        for (key in listOf("rc:ultra-pouch:essence", "rc:ultra-pouch:amount", "rc:giant-pouch-dropped")) player.removeAttribute(key)
        player.skills.setStaticLevel(Skills.RUNECRAFTING, 99)
    }

    @Test fun theCacheHasItAsTheGiantPouchRecoloured() {
        val def = ItemDefinition.forId(UltraPouch.ID)
        val giant = ItemDefinition.forId(Items.GIANT_POUCH_5514)
        assertEquals("Ultra pouch", def.name)
        assertEquals(listOf("Fill", "Empty", "Check", "Empty (noted)", "Drop"), def.options.toList())
        assertEquals(giant.interfaceModelId, def.interfaceModelId)
        assertEquals(listOf(7223, 6430, 7467, 6798), def.originalModelColors.map { it.toInt() and 0xffff })
        assertEquals(listOf(49847, 49822, 49835, 49806), def.modifiedModelColors.map { it.toInt() and 0xffff })
        for (option in listOf("fill", "empty", "empty (noted)", "check")) assertNotNull(InteractionListeners.get(UltraPouch.ID, IntType.ITEM.ordinal, option), option)
        assertEquals(false, def.isTradeable)
    }

    @Test fun fillTakesUnnotedThenNotedEssenceUpToTenThousand() {
        player.inventory.add(Item(pure, 20), Item(pureNote, 15_000))
        assertEquals(10_000, UltraPouch.fill(player))
        assertEquals(0, player.inventory.getAmount(pure))
        assertEquals(5_020, player.inventory.getAmount(pureNote))
        assertEquals(0, UltraPouch.fill(player), "full")
        assertEquals("Your ultra pouch holds 10,000 pure essence, with space for 0 more.", UltraPouch.describe(player))
        // one kind at a time: rune essence doesn't go in with pure
        assertEquals(10_000, UltraPouch.empty(player, noted = true))
        player.inventory.clear()
        player.inventory.add(Item(pure, 3))
        UltraPouch.fill(player)
        player.inventory.add(Item(rune, 5))
        assertEquals(0, UltraPouch.fill(player))
        assertEquals(3, UltraPouch.amount(player))
    }

    @Test fun emptyFillsTheFreeSlotsAndEmptyNotedGivesTheRestAsOneNote() {
        player.inventory.add(Item(Items.RUNE_ESSENCE_1437, 500))
        assertEquals(500, UltraPouch.fill(player))
        assertEquals(rune, UltraPouch.essence(player))
        assertEquals(28, UltraPouch.empty(player))
        assertEquals(28, player.inventory.getAmount(rune))
        assertEquals(0, UltraPouch.empty(player), "no free slot")
        assertEquals(0, UltraPouch.empty(player, noted = true), "no slot for the note either")
        player.inventory.remove(Item(rune, 1))
        assertEquals(472, UltraPouch.empty(player, noted = true))
        assertEquals(472, player.inventory.getAmount(Items.RUNE_ESSENCE_1437))
        assertEquals("Your ultra pouch is empty. It holds up to 10,000 essence of one kind.", UltraPouch.describe(player))
    }

    @Test fun belowTheGiantPouchsLevelItDoesNotFill() {
        player.skills.setStaticLevel(Skills.RUNECRAFTING, 74)
        player.inventory.add(Item(pure, 10))
        assertEquals(0, UltraPouch.fill(player))
        assertEquals(10, player.inventory.getAmount(pure))
    }

    @Test fun atABankFillTakesFromTheBankAndEmptyBanksItAll() {
        player.bank.add(Item(pure, 12_000))
        assertEquals(10_000, UltraPouch.fillFromBank(player))
        assertEquals(2_000, player.bank.getAmount(pure))
        assertEquals(10_000, UltraPouch.amount(player))
        assertEquals(10_000, UltraPouch.emptyToBank(player))
        assertEquals(12_000, player.bank.getAmount(pure))
        assertEquals(0, UltraPouch.amount(player))
    }

    @Test fun whatItHoldsSurvivesALogout() {
        player.inventory.add(Item(pureNote, 1_234))
        UltraPouch.fill(player)
        player.relog()
        assertEquals(1_234, UltraPouch.amount(player))
        assertEquals(pure, UltraPouch.essence(player))
    }

    @Test fun aRunecraftingTripEmptiesItIntoTheBackpackAtTheAltar() {
        player.inventory.add(Item(pureNote, 10_000))
        UltraPouch.fill(player)
        player.inventory.clear()
        repeat(2) { trip ->
            UltraPouch.empty(player)
            val pulse = RuneCraftPulse(player, null, Altar.AIR, false, null)
            assertTrue(pulse.checkRequirements())
            pulse.reward()
            assertEquals(0, player.inventory.getAmount(pure), "trip $trip: every essence bound")
        }
        assertEquals(10_000 - 28 - 27, UltraPouch.amount(player), "28 essence, then 27 beside the air runes")
        assertTrue(player.inventory.getAmount(Items.AIR_RUNE_556) >= 55)
    }

    @Test fun itDropsAfterAGiantPouchHasDroppedAndOnlyWithTheDialOn() {
        // the giant pouch drops first, and is recorded
        player.bank.add(Item(Items.SMALL_POUCH_5509), Item(Items.MEDIUM_POUCH_5510), Item(Items.LARGE_POUCH_5512))
        assertEquals(Items.GIANT_POUCH_5514, preset("express") { AbyssalNPC.pouchFor(player) }?.id)
        player.bank.add(Item(Items.GIANT_POUCH_5514))
        // then the ultra pouch, on Express alone
        assertEquals(UltraPouch.ID, preset("express") { AbyssalNPC.pouchFor(player) }?.id)
        for (p in listOf("authentic", "classic", "research")) assertNull(preset(p) { AbyssalNPC.pouchFor(player) }, p)
        // one at a time
        player.inventory.add(Item(UltraPouch.ID))
        assertNull(preset("express") { AbyssalNPC.pouchFor(player) })
        // a giant pouch bought from Wizard Korvak is not a drop
        player.inventory.clear()
        player.removeAttribute(UltraPouch.GIANT_DROPPED.removePrefix("/save:"))
        assertNull(preset("express") { AbyssalNPC.pouchFor(player) })
    }
}
