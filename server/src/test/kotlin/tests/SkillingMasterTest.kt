package tests

import MockSession
import TestUtils
import content.skill.slayer.SlayerManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.skill.GatherersOutfit
import content.skill.Kind
import content.skill.SkillingItems
import content.skill.SkillingTasks
import content.skill.Target
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.Points
import content.skill.slayer.SlayerRewardsInterface as W
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The Skilling master's tasks, points and rewards (content.skill). */
class SkillingMasterTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
    }

    private val player = TestUtils.getMockPlayer("skillingmaster")
    private val state get() = SkillingTasks.of(player)

    @BeforeEach fun beforeEach() {
        player.removeAttribute("academy:skilling")
        player.removeAttribute("academy:slayer-rewards")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.inventory.clear()
        player.equipment.clear()
        for (skill in Kind.values().map { it.skill }.distinct()) player.skills.setStaticLevel(skill, 1)
    }

    @Test fun assignsOnlyTargetsWithinLevelWeightedTowardsIt() {
        player.skills.setStaticLevel(Skills.MINING, 40)
        repeat(300) {
            state.amount = 0
            Assertions.assertEquals(SkillingTasks.Assignment.ASSIGNED, SkillingTasks.newTask(player))
            val t = state.task!!
            Assertions.assertTrue(t.level <= SkillingTasks.level(player, t), "$t at level ${SkillingTasks.level(player, t)}")
            Assertions.assertNull(t.quest, "no quest target without its quest: $t")
            Assertions.assertTrue(state.amount > 0)
        }
        Assertions.assertEquals(SkillingTasks.Assignment.STILL_GATHERING, SkillingTasks.newTask(player))
        Assertions.assertTrue(SkillingTasks.weight(player, Target.GOLD_ORE) > SkillingTasks.weight(player, Target.COPPER_ORE), "near its level weighs more")
    }

    @Test fun progressCountsOnlyItsOwnGathers() {
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 10
        SkillingTasks.gathered(player, Kind.MINE, Target.IRON_ORE.ids[0], 3)
        Assertions.assertEquals(7, state.amount)
        SkillingTasks.gathered(player, Kind.MINE, Target.COAL.ids[0], 3)
        SkillingTasks.gathered(player, Kind.CRAFT, Target.IRON_ORE.ids[0], 3)
        Assertions.assertEquals(7, state.amount, "another ore, or the same id from another skill")
        Assertions.assertEquals("Mine 7 iron ore", SkillingTasks.describe(player))
    }

    @Test fun completionPaysPointsWithSlayersStreakShape() {
        Assertions.assertEquals(listOf(10, 50, 150, 250, 500, 10), listOf(1, 10, 50, 100, 1000, 11).map { SkillingTasks.points(it) })
        val dial = platform.scaling.Scaling.slayerPoints
        fun paid(n: Int) = if (dial > 1) (n * dial).toInt() else n
        state.streak = 9
        SkillingTasks.assign(player, Target.LOGS)
        state.amount = 2
        SkillingTasks.gathered(player, Kind.CUT, Target.LOGS.ids[0], 2)
        Assertions.assertNull(SkillingTasks.describe(player), "done")
        Assertions.assertEquals(10 to 1, state.streak to state.completed)
        Assertions.assertEquals(paid(50), state.points, "the 10th in a row")
    }

    @Test fun cancellingKeepsTheStreak() {
        state.streak = 12
        SkillingTasks.assign(player, Target.LOGS)
        content.skill.SkillingBoard.cancel(player)
        Assertions.assertNull(state.active, "the task is gone")
        Assertions.assertEquals(12, state.streak, "the streak stays, as Slayer's")
    }

    @Test fun completionSendsSlayersMessages() {
        state.points = 40
        SkillingTasks.assign(player, Target.LOGS)
        state.amount = 1
        val session = player.details.session as MockSession
        session.receivedPackets.clear()
        SkillingTasks.gathered(player, Kind.CUT, Target.LOGS.ids[0], 1)
        core.net.packet.PacketWriteQueue.flush()
        val text = session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
        val paid = SkillingTasks.points(1).let { if (platform.scaling.Scaling.slayerPoints > 1) (it * platform.scaling.Scaling.slayerPoints).toInt() else it }
        Assertions.assertTrue("Skilling task done: 1 in a row, +$paid points (${String.format("%,d", 40 + paid)} total)." in text, text)
        Assertions.assertTrue("1 skilling tasks done. Return to the Skilling master." in text, text)
    }

    @Test fun rewardsWindowCancelsAndBlocksSkillingTasks() {
        state.points = 200
        SkillingTasks.assign(player, Target.IRON_ORE)
        W.openSkilling(player)
        Assertions.assertEquals(W.SKILLING, core.api.getVarp(player, W.VARP) and W.SKILLING)
        W.click(player, W.OP1, W.CANCEL)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertNull(state.active)
        Assertions.assertEquals(170, state.points)

        SkillingTasks.assign(player, Target.IRON_ORE)
        W.click(player, W.OP1, W.BLOCK)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertEquals(listOf(Target.IRON_ORE), state.blocked)
        Assertions.assertEquals(70, state.points)
        Assertions.assertFalse(SkillingTasks.canAssign(player, Target.IRON_ORE))
        Assertions.assertEquals(0, SlayerManager.getInstance(player).slayerPoints, "Slayer's points untouched")
    }

    @Test fun blockSkillBlocksEveryTaskOfTheSkillInOneSlotAndSaves() {
        state.points = 300
        player.skills.setStaticLevel(Skills.MINING, 40)
        player.skills.setStaticLevel(Skills.WOODCUTTING, 40)
        SkillingTasks.assign(player, Target.IRON_ORE)
        W.openSkilling(player)
        W.click(player, W.OP1, W.BLOCK_SKILL)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertNull(state.active)
        Assertions.assertEquals(300 - W.BLOCK_SKILL_PRICE, state.points)
        Assertions.assertEquals(250, W.BLOCK_SKILL_PRICE, "Express's price")
        Assertions.assertTrue(Target.values().filter { it.kind.skill == Skills.MINING }.none { SkillingTasks.canAssign(player, it) })
        Assertions.assertTrue(SkillingTasks.canAssign(player, Target.values().first { it.kind.skill == Skills.WOODCUTTING && it.level == 1 }))
        Assertions.assertEquals(listOf("every Mining task"), content.skill.SkillingBoard.blocked(player), "one block slot")
        repeat(50) { state.amount = 0; SkillingTasks.newTask(player); Assertions.assertNotEquals(Skills.MINING, state.task?.kind?.skill) }

        val save = org.json.simple.JSONObject()
        content.skill.SkillingSave().savePlayer(player, save)
        player.removeAttribute("academy:skilling")
        content.skill.SkillingSave().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as org.json.simple.JSONObject)
        Assertions.assertEquals(setOf(Skills.MINING), state.blockedSkills, "kept over a login")
        W.click(player, W.OP1, W.BLOCKED)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertTrue(state.blockedSkills.isEmpty())

        W.open(player) // the Slayer master's window has no Block skill
        SlayerManager.getInstance(player).slayerPoints = 300
        W.click(player, W.OP1, W.BLOCK_SKILL)
        Assertions.assertNull(player.getAttribute<Any?>("academy:slayer-rewards-confirm", null))
    }

    /** The Buy tab sells the outfit for skilling points: Buy-1 on the item, or on its picture (where an AI reading the
     *  window's components finds it). */
    @Test fun theBuyTabSellsTheGatherersOutfit() {
        state.points = 670
        W.openSkilling(player)
        W.click(player, W.OP1, W.TAB + W.BUY_TAB)
        W.click(player, W.OP2, W.BUY + 1) // Gatherer's hat, 150
        Assertions.assertEquals(1, player.inventory.getAmount(content.skill.SkillingItems.HAT))
        Assertions.assertEquals(520, state.points)
        W.click(player, W.OP2, W.BUY_ICON + 4) // Gatherer's boots, 100, by its picture
        Assertions.assertEquals(1, player.inventory.getAmount(content.skill.SkillingItems.BOOTS))
        Assertions.assertEquals(420, state.points)
    }

    @Test fun taskStorageIsRefundedOnceAtLogin() {
        state.points = 100
        val json = org.json.simple.JSONObject()
        json["academySkilling"] = org.json.simple.parser.JSONParser().parse(
            """{"points":"100","unlocks":["TASK_STORAGE"],"stored":"IRON_ORE","storedAmount":"30"}""")
        content.skill.SkillingSave().parsePlayer(player, json)
        val session = player.details.session as MockSession
        session.receivedPackets.clear()
        content.skill.slayer.TaskStorageRefund.refund(player)
        core.net.packet.PacketWriteQueue.flush()
        val text = session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
        Assertions.assertTrue("Task storage was removed; 500 skilling points refunded." in text, text)
        Assertions.assertTrue("Your stored task, ${Target.IRON_ORE.noun}, is now your task." in text, text)
        Assertions.assertEquals(600, state.points)
        Assertions.assertEquals(Target.IRON_ORE to 30, state.active to state.amount)
        Assertions.assertTrue(state.unlocks.isEmpty())
        val save = org.json.simple.JSONObject()
        content.skill.SkillingSave().savePlayer(player, save)
        val saved = save["academySkilling"] as org.json.simple.JSONObject
        Assertions.assertNull(saved["stored"])
        Assertions.assertEquals(true, saved["storageRefunded"])
        state.unlocks.add("TASK_STORAGE")
        content.skill.slayer.TaskStorageRefund.refund(player)
        Assertions.assertEquals(600, state.points, "once")
    }

    @Test fun aTierBoughtWithSkillingPointsIsSlayersTier() {
        state.points = Gear.TOOLBELT.tiers[0].cost
        Assertions.assertEquals("You unlock the toolbelt.", GearTiers.unlock(player, Gear.TOOLBELT, Points.SKILLING))
        Assertions.assertEquals(0, state.points)
        Assertions.assertEquals(1, GearTiers.tier(player, Gear.TOOLBELT))
        SlayerManager.getInstance(player).slayerPoints = Gear.TOOLBELT.tiers[1].cost
        GearTiers.unlock(player, Gear.TOOLBELT, Points.SLAYER)
        Assertions.assertEquals(2, GearTiers.tier(player, Gear.TOOLBELT), "the next tier follows on, bought with Slayer points")
        Assertions.assertEquals("", GearTiers.unlock(player, Gear.TOOLBELT, Points.SKILLING), "no skilling points left")
    }

    @Test fun gatherersOutfitAddsItsShareOfGatheringXp() {
        player.equipment.replace(Item(SkillingItems.HAT), core.api.EquipmentSlot.HEAD.ordinal)
        Assertions.assertEquals(4.0, GatherersOutfit.bonus(player, Skills.MINING, 1000.0), 1e-9)
        Assertions.assertEquals(0.0, GatherersOutfit.bonus(player, Skills.COOKING, 1000.0), "not a gathering skill")
        player.equipment.replace(Item(SkillingItems.TOP), core.api.EquipmentSlot.CHEST.ordinal)
        player.equipment.replace(Item(SkillingItems.LEGS), core.api.EquipmentSlot.LEGS.ordinal)
        Assertions.assertEquals(18.0, GatherersOutfit.bonus(player, Skills.FISHING, 1000.0), 1e-9)
        player.equipment.replace(Item(SkillingItems.BOOTS), core.api.EquipmentSlot.FEET.ordinal)
        Assertions.assertEquals(25.0, GatherersOutfit.bonus(player, Skills.HUNTER, 1000.0), 1e-9, "the full set")
    }
}
