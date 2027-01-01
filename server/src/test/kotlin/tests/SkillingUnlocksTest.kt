package tests

import TestUtils
import content.data.tables.BirdNest
import content.skill.agility.GnomeStrongholdCourse
import content.skill.farming.FarmingPatch
import content.skill.farming.Plantable
import content.skill.slayer.SlayerManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.skill.BirdsEye
import content.skill.Kind
import content.skill.SkillingExtend
import content.skill.SkillingPerks
import content.skill.SkillingTasks
import content.skill.SkillingUnlock
import content.skill.Target
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.RewardItems
import content.skill.slayer.SlayerRewards
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import kotlin.math.roundToInt

/** The Skilling master's second set of rewards (content.skill.SkillingPerks): one test each. */
class SkillingUnlocksTest {
    companion object {
        init { TestUtils.preTestSetup() }
        private val player = TestUtils.getMockPlayer("skillingunlocks")

        /** Out of the world when done: a mock player left in it holds the later tests' packets, and the suite's heap is tight. */
        @AfterAll @JvmStatic fun close() = player.close()
    }

    private val state get() = SkillingTasks.of(player)

    @BeforeEach fun beforeEach() {
        player.removeAttribute("academy:skilling")
        player.removeAttribute("academy:slayer-rewards")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.inventory.clear()
        for (skill in Kind.values().map { it.skill }.distinct()) player.skills.setStaticLevel(skill, 1)
    }

    private fun unlock(name: String) { state.unlocks.add(name) }

    @Test fun birdsEyeRoutesANest() {
        unlock(SkillingUnlock.BIRDS_EYE.name)
        SkillingTasks.assign(player, Target.LOGS)
        Assertions.assertFalse(BirdsEye.caught(player, Items.OAK_LOGS_1521), "off-task logs: the nest falls as before")
        SkillingTasks.gathered(player, Kind.CUT, Items.LOGS_1511, 1)
        Assertions.assertTrue(BirdsEye.caught(player, Items.LOGS_1511))
        val nests = BirdNest.values().map { it.nest.id }
        Assertions.assertEquals(1, player.inventory.toArray().filterNotNull().count { it.id in nests }, "into the inventory")

        player.inventory.clear()
        player.inventory.add(Item(RewardItems.SEED_BOX))
        GearTiers.setTier(player, Gear.SEED_BOX, 3)
        BirdsEye.route(player, BirdNest.SEED)
        Assertions.assertEquals(1, SlayerRewards.of(player).seeds.contents.values.sum(), "the seed into the carried box")
        Assertions.assertEquals(1, player.inventory.getAmount(Items.BIRDS_NEST_5075), "the empty nest kept")
    }

    @Test fun greenThumbBlocksDisease() {
        val patch = FarmingPatch.S_FALADOR_ALLOTMENT_NW.getPatchFor(player)
        fun plantAndForceDisease(): Boolean {
            patch.clear()
            patch.plant(Plantable.POTATO_SEED)
            patch.currentGrowthStage = 1
            patch.isWatered = false
            patch.diseaseMod = -1 // the cheat's: the next growth always diseases an unprotected crop
            patch.update()
            return patch.isDiseased
        }
        SkillingTasks.assign(player, Target.POTATOES)
        Assertions.assertTrue(plantAndForceDisease(), "without the unlock")
        unlock(SkillingUnlock.GREEN_THUMB.name)
        Assertions.assertFalse(plantAndForceDisease(), "planted on a Farming task")
        state.amount = 0
        Assertions.assertFalse(plantAndForceDisease(), "planted with no task on: Green thumb protects every crop once bought")
        try {
            core.ServerConstants.GREEN_THUMB_ON_TASK = true
            Assertions.assertTrue(plantAndForceDisease(), "with no task on, where it is for tasks only")
            SkillingTasks.assign(player, Target.IRON_ORE)
            Assertions.assertTrue(plantAndForceDisease(), "on another skill's task")
            SkillingTasks.assign(player, Target.POTATOES)
            Assertions.assertFalse(plantAndForceDisease(), "planted on a Farming task")
            Assertions.assertTrue("Farming task" in SkillingUnlock.GREEN_THUMB.text && "Farming task" in SkillingUnlock.GREEN_THUMB.cell, "the rewards window says so")
        } finally {
            core.ServerConstants.GREEN_THUMB_ON_TASK = false
        }
    }

    @Test fun broaderHorizonsAssignsAndCountsAnAgilityLap() {
        Assertions.assertFalse(SkillingTasks.canAssign(player, Target.GNOME_LAPS), "waits for the unlock")
        unlock(SkillingUnlock.BROADER_HORIZONS.name)
        Assertions.assertEquals(Target.GNOME_LAPS, SkillingTasks.pick(player, Skills.AGILITY))
        SkillingTasks.assign(player, Target.GNOME_LAPS)
        val before = state.amount
        val course = GnomeStrongholdCourse(player)
        for (i in 0 until 7) course.flag(i) // the last obstacle finishes the lap
        Assertions.assertEquals(before - 1, state.amount)
    }

    @Test fun richVeinsGatesRunite() {
        player.skills.setStaticLevel(Skills.MINING, 99)
        Assertions.assertFalse(SkillingTasks.canAssign(player, Target.RUNITE_ORE))
        Assertions.assertTrue(SkillingTasks.canAssign(player, Target.ADAMANTITE_ORE))
        unlock(SkillingUnlock.RICH_VEINS.name)
        Assertions.assertTrue(SkillingTasks.canAssign(player, Target.RUNITE_ORE))
    }

    @Test fun pickASkillChargesAndAssignsInTheChosenSkill() {
        player.skills.setStaticLevel(Skills.MINING, 40)
        player.skills.setStaticLevel(Skills.WOODCUTTING, 40)
        state.points = 100
        Assertions.assertTrue(Skills.WOODCUTTING in SkillingPerks.pickable(player))
        SkillingPerks.pickSkill(player, Skills.WOODCUTTING)
        Assertions.assertEquals(Kind.CUT, state.active?.kind)
        Assertions.assertEquals(100 - SkillingPerks.PICK_SKILL_PRICE, state.points)
        SkillingPerks.pickSkill(player, Skills.MINING)
        Assertions.assertEquals(Kind.CUT, state.active?.kind, "not while on a task")
        Assertions.assertEquals(100 - SkillingPerks.PICK_SKILL_PRICE, state.points, "and not charged")
    }

    @Test fun anExtendLengthensAndPaysMore() {
        unlock(SkillingExtend.MORE_WOODCUTTING.name)
        val r = SkillingTasks.range(Target.LOGS, 1)
        val shortest = (platform.scaling.Scaling.count(r.first) * SkillingPerks.EXTEND_FACTOR).roundToInt()
        val longest = platform.scaling.Scaling.count(r.last)
        val amounts = (1..200).map { SkillingTasks.assign(player, Target.LOGS); state.amount }
        Assertions.assertTrue(amounts.all { it >= shortest }, "${amounts.min()} vs $shortest")
        Assertions.assertTrue(amounts.any { it > longest }, "longer than any unextended task")

        state.amount = 1
        SkillingTasks.gathered(player, Kind.CUT, Items.LOGS_1511, 1)
        val dial = platform.scaling.Scaling.slayerPoints
        val base = (SkillingTasks.points(1, 1) * SkillingPerks.EXTEND_FACTOR).roundToInt()
        Assertions.assertEquals(if (dial > 1) (base * dial).toInt() else base, state.points)
    }
}
