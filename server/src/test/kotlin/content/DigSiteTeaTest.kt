package content

import TestUtils
import content.data.consumables.Consumables
import content.quest.holygrail.HolyGrail
import content.quest.thedigsite.PanningGuideCannotPanDialogueFile
import content.quest.thedigsite.PanningGuideDialogueFile
import content.quest.thedigsite.TheDigSite
import content.quest.thedigsite.TheDigSiteListeners
import content.skill.thieving.Stall
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.io.File

/** The Dig Site's panning guide takes any cup of tea a player can come by: the cup of tea, the withdrawn one, nettle tea. */
class DigSiteTeaTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            TheDigSiteListeners().defineListeners()
        }
    }

    private val teas = listOf(Items.CUP_OF_TEA_712, Items.CUP_OF_TEA_1978, Items.NETTLE_TEA_4239, Items.CUP_OF_TEA_4242)
    private fun mayPan(p: Player) = getAttribute(p, TheDigSite.attributePanningGuideTea, false)

    @Test fun any_tea_used_on_him_is_taken() {
        for (tea in teas) TestUtils.getMockPlayer("digtea-use$tea").use { p ->
            p.inventory.add(Item(tea))
            val guide = NPC.create(NPCs.PANNING_GUIDE_620, p.location.transform(1, 0, 0)).also { it.init() }
            assertTrue(InteractionListeners.run(p.inventory[0], guide, IntType.NPC, p), "tea $tea")
            TestUtils.advanceTicks(5, false)
            guide.clear()
            assertFalse(inInventory(p, tea), "tea $tea")
            assertTrue(mayPan(p), "tea $tea")
        }
    }

    @Test fun any_tea_carried_is_offered_when_talking() {
        val talks = listOf<Pair<() -> DialogueFile, IntArray>>(
            { PanningGuideDialogueFile() } to IntArray(12),
            { PanningGuideCannotPanDialogueFile() } to intArrayOf(0, 0, 0, 3, 0, 0, 0, 0, 0, 0, 0, 0))
        for ((n, talk) in talks.withIndex()) for (tea in teas) TestUtils.getMockPlayer("digtea-talk$n-$tea").use { p ->
            p.inventory.add(Item(tea)); p.inventory.add(Item(Items.NETTLE_TEA_4239))
            openDialogue(p, talk.first(), NPC(NPCs.PANNING_GUIDE_620, p.location))
            for (b in talk.second) { if (p.dialogueInterpreter.dialogue == null) break; p.dialogueInterpreter.handle(0, b); TestUtils.advanceTicks(2, false) }
            assertTrue(mayPan(p), "talk $n, tea $tea")
            assertEquals(listOf(Items.NETTLE_TEA_4239), p.inventory.toArray().filterNotNull().map { it.id }, "one tea is taken, the nettle tea last: talk $n, tea $tea")
        }
    }

    @Test fun without_tea_he_asks_for_it() {
        TestUtils.getMockPlayer("digtea-none").use { p ->
            openDialogue(p, PanningGuideDialogueFile(), NPC(NPCs.PANNING_GUIDE_620, p.location))
            repeat(12) { if (p.dialogueInterpreter.dialogue != null) { p.dialogueInterpreter.handle(0, 0); TestUtils.advanceTicks(2, false) } }
            assertFalse(mayPan(p))
        }
    }

    @Test fun he_grumbles_at_nettle_tea_only() {
        for (tea in teas) assertEquals(tea == Items.NETTLE_TEA_4239 || tea == Items.CUP_OF_TEA_4242, TheDigSite.panningGuideThanks(tea).startsWith("Urg!"), "tea $tea")
    }

    /** The cup the exchange trades is the one the world gives out, and both cups are drunk. */
    @Test fun the_worlds_cup_is_the_exchanges() {
        assertEquals(listOf(Items.CUP_OF_TEA_1978), Stall.TEA_STALL.rewards.map { it.id })
        assertEquals(Items.CUP_OF_TEA_1978, HolyGrail.TEA)
        for (f in listOf("shops", "ground_spawns")) {
            val text = File("data/configs/$f.json").readText()
            assertFalse(Regex("\\{712,|\"item_id\": \"712\"").containsMatchIn(text), f)
        }
        for (cup in listOf(Items.CUP_OF_TEA_1978, Items.CUP_OF_TEA_712)) assertEquals(Items.EMPTY_CUP_1980, Consumables.getConsumableById(cup).consumable.ids[1])
    }
}
