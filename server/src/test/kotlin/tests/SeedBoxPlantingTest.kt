package tests

import TestUtils
import content.skill.farming.FarmingPatch
import content.skill.farming.Plantable
import content.skill.farming.UseWithPatchHandler
import content.skill.slayer.SlayerManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.RewardItems
import content.skill.slayer.SeedBoxPlanting
import content.skill.slayer.SlayerRewards
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Planting from the seed box (content.skill.slayer.SeedBoxPlanting): the box used on a patch, and the Grand seed box's Plant. */
class SeedBoxPlantingTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            UseWithPatchHandler().defineListeners()
            SeedBoxPlanting.Listener().defineListeners()
        }
    }

    private val player = TestUtils.getMockPlayer("seedboxplanting")
    private val rewards get() = SlayerRewards.of(player)
    private val patch = FarmingPatch.S_FALADOR_ALLOTMENT_NW
    private val scenery: Scenery by lazy { PatchFinder.find(patch, Location(3055, 3307)) }

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.removeAttribute("academy:slayer-rewards")
        player.removeAttribute("/save:academy:seedbox-last-allotment")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.skills.setStaticLevel(Skills.FARMING, 99)
        player.skills.setLevel(Skills.FARMING, 99)
        patch.getPatchFor(player).clear() // raked, empty
        player.location = scenery.location.transform(-1, -1, 0) // by the patch: planting walks to it first
        player.inventory.add(Item(RewardItems.SEED_BOX))
        GearTiers.setTier(player, Gear.TOOLBELT, 2)
        rewards.tools.add(Items.SEED_DIBBER_5343) // the dibber on the toolbelt, none carried
    }

    private fun planted() = patch.getPatchFor(player).plantable

    @Test fun aBoxWithOneKindForThePatchPlantsItWithTheBeltDibber() {
        GearTiers.setTier(player, Gear.SEED_BOX, 1)
        rewards.seeds.add(Items.POTATO_SEED_5318, 5)
        rewards.seeds.add(Items.MARIGOLD_SEED_5096, 5) // a flower seed: not for an allotment
        SeedBoxPlanting.choose(player, scenery)
        TestUtils.advanceTicks(15, false)
        Assertions.assertEquals(Plantable.POTATO_SEED, planted())
        Assertions.assertEquals(2, rewards.seeds.amount(Items.POTATO_SEED_5318), "an allotment takes three")
        Assertions.assertEquals(0, player.inventory.getAmount(Items.POTATO_SEED_5318))
    }

    @Test fun aRefusedPlantingLeavesTheSeedsInTheBox() {
        GearTiers.setTier(player, Gear.SEED_BOX, 1)
        rewards.tools.remove(Items.SEED_DIBBER_5343)
        rewards.seeds.add(Items.POTATO_SEED_5318, 5)
        SeedBoxPlanting.choose(player, scenery)
        TestUtils.advanceTicks(15, false)
        Assertions.assertNull(planted())
        Assertions.assertEquals(5, rewards.seeds.amount(Items.POTATO_SEED_5318))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.POTATO_SEED_5318))
    }

    @Test fun plantNeedsTheGrandBoxAndRepeatsTheLastSeedForThatPatchType() {
        GearTiers.setTier(player, Gear.SEED_BOX, 2)
        rewards.seeds.add(Items.POTATO_SEED_5318, 6)
        rewards.seeds.add(Items.ONION_SEED_5319, 6)
        SeedBoxPlanting.plantOption(player, scenery)
        TestUtils.advanceTicks(15, false)
        Assertions.assertNull(planted(), "the large box has no Plant")
        GearTiers.setTier(player, Gear.SEED_BOX, SeedBoxPlanting.PLANT_TIER)
        SeedBoxPlanting.plant(player, scenery, Plantable.ONION_SEED) // chosen once, as the choice would
        TestUtils.advanceTicks(15, false)
        Assertions.assertEquals(Plantable.ONION_SEED, planted())
        patch.getPatchFor(player).clear()
        SeedBoxPlanting.plantOption(player, scenery) // two kinds fit; onions again, with no choice
        TestUtils.advanceTicks(15, false)
        Assertions.assertEquals(Plantable.ONION_SEED, planted())
        Assertions.assertEquals(0, rewards.seeds.amount(Items.ONION_SEED_5319))
        Assertions.assertEquals(6, rewards.seeds.amount(Items.POTATO_SEED_5318))
    }
}

/** A farming patch's scenery in the map, near [around]: the multiloc whose varbit is the patch's. */
object PatchFinder {
    fun find(patch: FarmingPatch, around: Location): Scenery =
        (around.x - 15..around.x + 15).flatMap { x -> (around.y - 15..around.y + 15).map { y -> x to y } }
            .mapNotNull { (x, y) -> RegionManager.getObject(x, y, 0) }
            .first { it.id in FarmingPatch.patchNodes && FarmingPatch.forObject(it) == patch }
}
