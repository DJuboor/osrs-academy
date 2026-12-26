package tests

import TestUtils
import content.area.phas.BoneGrinderListener
import content.skill.hunter.HunterManager
import content.skill.hunter.TrapWrapper
import content.skill.hunter.Traps
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Where the extremes' and super prayer's secondaries come from that no other content shows: grenwall spikes (Hunter)
 *  and wyvern bonemeal (the Ectofuntus's bone grinder). The rest (herbs, mud runes, the supers) are 530's own. */
class ExtremeInputsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            BoneGrinderListener().defineListeners()
        }
    }

    @Test fun aGrenwallTakesPawyaMeatAndGivesEighteenToTwentyOneSpikes() = TestUtils.getMockPlayer("grenwall").use { p ->
        p.skills.setStaticLevel(Skills.HUNTER, 77)
        p.location = Location.create(2263, 3256, 0)
        HunterManager().login(p)
        val node = Traps.BOX_TRAP.nodes.single { 7010 in it.npcIds }
        val grenwall = NPC(7010, Location.create(2264, 3256, 0)).also { it.isWalks = false; it.init() }
        try {
            fun trap(bait: Int?) = TrapWrapper(p, Traps.BOX_TRAP, Scenery(19187, p.location, 10, 0)).also { w ->
                if (bait != null) { p.inventory.add(Item(bait)); w.bait(Item(bait)) }
            }
            assertFalse(node.canCatch(trap(null), grenwall), "unbaited")
            assertFalse(node.canCatch(trap(Items.BANANA_1963), grenwall), "another bait")
            assertTrue(node.canCatch(trap(Items.RAW_PAWYA_MEAT_12535), grenwall))
            assertEquals(1100.0, node.experience)
            val spikes = (1..50).map { node.rewards.single().also { r -> assertEquals(Items.GRENWALL_SPIKES_12539, r.id) }.amount }.toSet()
            assertEquals((18..21).toSet(), spikes)
        } finally {
            grenwall.clear()
        }
    }

    @Test fun wyvernBonesUsedOnTheLoaderGrindIntoTheirBonemeal() = TestUtils.getMockPlayer("bonemeal").use { p ->
        p.location = Location.create(3660, 3524, 1)
        p.inventory.add(Item(Items.WYVERN_BONES_6812), Item(Items.EMPTY_POT_1931))
        val loader = RegionManager.getObject(Location.create(3660, 3525, 1))!!
        assertTrue(InteractionListeners.run(p.inventory.getItem(Item(Items.WYVERN_BONES_6812)), loader, IntType.SCENERY, p))
        repeat(60) { if (p.inventory.getAmount(Items.BONEMEAL_4267) == 0) TestUtils.advanceTicks(1, false) }
        assertEquals(0, p.inventory.getAmount(Items.WYVERN_BONES_6812))
        assertEquals(1, p.inventory.getAmount(Items.BONEMEAL_4267), "the bonemeal super prayer takes")
    }
}
