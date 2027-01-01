package tests

import MockSession
import TestUtils
import content.skill.slayer.SlayerManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.skill.GatherersOutfit
import content.skill.Kind
import content.skill.SkillingGem
import content.skill.SkillingGuide
import content.skill.SkillingItems
import content.skill.SkillingMaster
import content.skill.SkillingTaskVarps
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

    private fun topTiers(test: () -> Unit) {
        core.ServerConstants.SKILLING_TOP_TIERS = true
        try { test() } finally { core.ServerConstants.SKILLING_TOP_TIERS = false }
    }

    /** With the host's switch he gives each skill as often, from its three highest tiers, and seldom repeats himself. */
    @Test fun givesTheTopTiersWithoutRunsOfASkillOrATaskWithTheHostsSwitch() = topTiers {
        for (skill in Kind.values().map { it.skill }.distinct()) player.skills.setStaticLevel(skill, 99)
        val tiers = Target.values().filter { SkillingTasks.canAssign(player, it) }.groupBy { it.kind.skill }
            .mapValues { (_, t) -> t.map { it.level }.distinct().sortedDescending() }
        val given = List(20_000) { state.amount = 0; SkillingTasks.newTask(player); state.task!! }
        val share = given.groupingBy { tiers[it.kind.skill]!!.indexOf(it.level) }.eachCount().toSortedMap().mapValues { it.value / 20_000.0 }
        Assertions.assertEquals(setOf(0, 1, 2), share.keys, "a skill's three highest tiers only")
        for ((tier, about) in listOf(0.5, 0.3, 0.2).withIndex()) Assertions.assertEquals(about, share[tier]!!, 0.04, "tier $tier of $share")
        for ((skill, n) in given.groupingBy { it.kind.skill }.eachCount()) Assertions.assertEquals(1.0 / tiers.size, n / 20_000.0, 0.02, Skills.SKILL_NAME[skill])
        val skills = given.map { it.kind.skill }
        Assertions.assertTrue(skills.zipWithNext().count { (a, b) -> a == b } < 20_000 * 0.05, "a skill twice in a row is rare")
        Assertions.assertTrue(skills.windowed(3).none { it.distinct().size == 1 }, "and never three times")
        Assertions.assertTrue(given.zipWithNext().none { (a, b) -> a == b }, "never the same task again at once")
        for ((_, own) in given.groupBy { it.kind.skill }) Assertions.assertTrue(own.windowed(3).none { it.distinct().size == 1 }, "nor three times running in its skill")
    }

    /** The skill a player pays for comes however often it is chosen, and leaves the master's own choice of skills alone. */
    @Test fun aSkillPaidForIsNotHeldBackWithTheHostsSwitch() = topTiers {
        for (skill in Kind.values().map { it.skill }.distinct()) player.skills.setStaticLevel(skill, 99)
        state.points = 1000
        state.recentSkills.addAll(listOf(Skills.FISHING, Skills.FISHING))
        val chosen = List(20) { state.amount = 0; content.skill.SkillingPerks.pickSkill(player, Skills.FISHING); state.active!! }
        Assertions.assertTrue(chosen.all { it.kind == Kind.FISH })
        Assertions.assertTrue(chosen.zipWithNext().none { (a, b) -> a == b }, "though not the same fish again at once")
        Assertions.assertEquals(listOf(Skills.FISHING, Skills.FISHING), state.recentSkills)
    }

    @Test fun onlyWhatIsHeldBackIsStillGivenAndTheSaveRemembersTheLastTasks() = topTiers {
        state.blockedSkills.addAll(Kind.values().map { it.skill }.distinct() - Skills.WOODCUTTING)
        repeat(4) { state.amount = 0; SkillingTasks.newTask(player); Assertions.assertEquals(Target.LOGS, state.active) }
        val save = org.json.simple.JSONObject()
        content.skill.SkillingSave().savePlayer(player, save)
        player.removeAttribute("academy:skilling")
        content.skill.SkillingSave().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as org.json.simple.JSONObject)
        Assertions.assertEquals(listOf(Skills.WOODCUTTING, Skills.WOODCUTTING), state.recentSkills)
        Assertions.assertEquals(mapOf(Skills.WOODCUTTING to listOf(Target.LOGS, Target.LOGS)), state.recentTasks)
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
        val dial = platform.scaling.Scaling.slayerPoints
        for (level in listOf(1, 45, 99)) {
            val base = SkillingTasks.base(level)
            Assertions.assertEquals(listOf(1, 5, 15, 25, 50, 1).map { it * base }, listOf(1, 10, 50, 100, 1000, 11).map { SkillingTasks.points(it, level) })
        }
        fun paid(n: Int) = if (dial > 1) (n * dial).toInt() else n
        state.streak = 9
        SkillingTasks.assign(player, Target.LOGS)
        state.amount = 2
        SkillingTasks.gathered(player, Kind.CUT, Target.LOGS.ids[0], 2)
        Assertions.assertNull(SkillingTasks.describe(player), "done")
        Assertions.assertEquals(10 to 1, state.streak to state.completed)
        Assertions.assertEquals(paid(5 * SkillingTasks.base(1)), state.points, "the 10th in a row")
    }

    /** With the host's switch, points follow the level in the task's skill as its size does: the Slayer master's of that range, 1 for Turael's. */
    @Test fun aTaskPaysByTheLevelInItsSkillWithTheHostsSwitch() {
        val levels = listOf(1, 19, 20, 39, 40, 69, 70, 84, 85, 99)
        Assertions.assertTrue(levels.all { SkillingTasks.base(it) == 10 }, "off: the same at every level")
        val dial = maxOf(1.0, platform.scaling.Scaling.slayerPoints)
        fun finish(target: Target) {
            SkillingTasks.assign(player, target)
            state.amount = 1
            SkillingTasks.gathered(player, target.kind, target.ids[0], 1)
        }
        try {
            core.ServerConstants.SKILLING_POINTS_BY_LEVEL = true
            Assertions.assertEquals(listOf(1, 1, 2, 2, 4, 4, 10, 10, 12, 12), levels.map { SkillingTasks.base(it) })
            Assertions.assertEquals(listOf(4, 20, 60, 100, 200), listOf(1, 10, 50, 100, 1000).map { SkillingTasks.points(it, 45) }, "the streaks' shape")
            player.skills.setStaticLevel(Skills.WOODCUTTING, 75)
            Assertions.assertEquals((10 * dial).toInt(), content.skill.RichPickings.points(player, Kind.CUT), "a Rich pickings tree pays a task's")
            Assertions.assertEquals((1 * dial).toInt(), content.skill.RichPickings.points(player, Kind.MINE), "each by its own skill")
            finish(Target.LOGS)
            Assertions.assertEquals((10 * dial).toInt(), state.points)
            finish(Target.COPPER_ORE)
            Assertions.assertEquals((10 * dial).toInt() + (1 * dial).toInt(), state.points)
        } finally {
            core.ServerConstants.SKILLING_POINTS_BY_LEVEL = false
        }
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
        val paid = SkillingTasks.points(1, 1).let { if (platform.scaling.Scaling.slayerPoints > 1) (it * platform.scaling.Scaling.slayerPoints).toInt() else it }
        Assertions.assertTrue("You've completed 1 skilling tasks in a row and received $paid points, with a total of ${40 + paid}" in text, text)
        Assertions.assertTrue("You have completed 1 skilling tasks in total. Return to the Skilling master." in text, text)
        Assertions.assertFalse(Regex("<col=[^>]*>You( have|'ve) completed").containsMatchIn(text), "plain, as SlayerManager's: $text")
    }

    @Test fun theVarpsTellTheClientTheTaskWhatIsLeftAndThePoints() {
        state.points = 1234
        state.streak = 7
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 90
        SkillingTasks.gathered(player, Kind.MINE, Target.IRON_ORE.ids[0], 3)
        val task = core.api.getVarp(player, SkillingTaskVarps.TASK)
        Assertions.assertEquals(Target.IRON_ORE.ordinal + 1, task and 0xFF)
        Assertions.assertEquals(87, task shr 8 and 0x3FFF)
        val points = core.api.getVarp(player, SkillingTaskVarps.POINTS)
        Assertions.assertTrue(points < 0, "the sent mark")
        Assertions.assertEquals(1234 to 7, (points and 0x1FFFF) to (points shr 17 and 0x3FFF))
        content.skill.SkillingBoard.cancel(player)
        Assertions.assertEquals(0, core.api.getVarp(player, SkillingTaskVarps.TASK), "no task")
        Assertions.assertTrue(Target.values().size < 1 shl 11, "the target has eleven bits: eight, and three above the belt")
        for (t in listOf(Target.COPPER_ORE, Target.values()[254], Target.values()[255], Target.values().last())) {
            SkillingTasks.assign(player, t)
            val varp = SkillingTaskVarps.task(player)
            Assertions.assertTrue(varp > 0)
            Assertions.assertEquals(t.ordinal + 1, varp and 0xFF or (varp shr 26 and 7 shl 8), "$t")
        }
    }

    @Test fun checkIsTheEnchantedGemsLine() {
        Assertions.assertEquals("You need a new skilling task.", SkillingTasks.progress(player))
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 12
        Assertions.assertEquals("You're assigned to mine iron ore; only 12 more to go.", SkillingTasks.progress(player))
        Assertions.assertEquals("Excellent, you're doing great. Your new task is to mine 12 iron ore.", SkillingMaster.newTaskLine(player))
    }

    @Test fun theFirstTaskBringsAGemOnceAndTheSaveRemembers() {
        Assertions.assertFalse(SkillingMaster.hasStarted(player))
        Assertions.assertTrue(SkillingGem.give(player))
        Assertions.assertEquals(1, player.inventory.getAmount(SkillingGem.ID))
        Assertions.assertFalse(SkillingGem.give(player), "one an account; the master sells more")
        val save = org.json.simple.JSONObject()
        content.skill.SkillingSave().savePlayer(player, save)
        player.removeAttribute("academy:skilling")
        content.skill.SkillingSave().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as org.json.simple.JSONObject)
        Assertions.assertTrue(state.gemGiven)
        SkillingTasks.assign(player, Target.LOGS)
        Assertions.assertTrue(SkillingMaster.hasStarted(player))
    }

    @Test fun getNewTaskFromAfarTellsTheTaskItGave() {
        val session = player.details.session as MockSession
        session.receivedPackets.clear()
        content.skill.Satchel.newTask(player)
        core.net.packet.PacketWriteQueue.flush()
        val text = session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
        Assertions.assertNotNull(state.active)
        Assertions.assertTrue("Excellent, you're doing great." in text, text)
    }

    @Test fun theMasterSellsTheGem() {
        if (core.game.shops.Shops.shopsById.isEmpty()) core.game.shops.Shops().startup()
        val shop = core.game.shops.Shops.shopsByNpc[SkillingMaster.ID]!!
        Assertions.assertTrue(shop.stock.any { it.itemId == SkillingGem.ID })
        Assertions.assertEquals("Gatherer's gem", core.api.getItemName(SkillingGem.ID))
    }

    /** Every task has a tip that a chat box holds: splitLines cuts at 54 characters, and a box shows four lines. */
    @Test fun everyTaskHasATipThatFits() {
        for (t in Target.values()) {
            val lines = core.api.splitLines(SkillingGuide.tip(t))
            Assertions.assertTrue(lines.size <= 4, "$t: ${lines.toList()}")
        }
    }

    /** Asked how it goes, he says that nothing is handed in and where the points are spent, in the four lines a box shows. */
    @Test fun theMasterSaysThatGatheringCountsByItself() {
        for (t in Target.values()) {
            SkillingTasks.assign(player, t)
            Assertions.assertTrue(core.api.splitLines(SkillingMaster.progressLine(player)).size <= 4, "$t: ${SkillingMaster.progressLine(player)}")
        }
        Assertions.assertTrue(core.api.splitLines(SkillingMaster.WORK).size <= 4)
        for (line in listOf(SkillingMaster.progressLine(player), SkillingMaster.WORK)) Assertions.assertTrue("counts by itself" in line && "Rewards" in line, line)
    }

    @Test fun theConversationIsASlayerMasters() {
        player.skills.setStaticLevel(Skills.MINING, 40)
        val d = SkillingMaster.Dialogue(assignment = true)
        d.player = player
        d.interpreter = player.dialogueInterpreter
        d.stage = 0
        d.handle(0, 0) // "I need another assignment."
        d.handle(0, 0) // the task
        Assertions.assertNotNull(state.active)
        Assertions.assertEquals(1, player.inventory.getAmount(SkillingGem.ID), "with the first task")
        d.handle(0, 0) // the gem's line
        d.handle(0, 0) // "Got any tips for me?"
        Assertions.assertEquals(2, player.dialogueInterpreter.activeTopics.size)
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

    @Test fun theToolbeltIsBoughtWithSkillingPointsAlone() {
        state.points = Gear.TOOLBELT.tiers[0].cost
        Assertions.assertEquals("You unlock the toolbelt.", GearTiers.unlock(player, Gear.TOOLBELT, Points.SKILLING))
        Assertions.assertEquals(0, state.points)
        Assertions.assertEquals(1, GearTiers.tier(player, Gear.TOOLBELT))
        SlayerManager.getInstance(player).slayerPoints = Gear.TOOLBELT.tiers[1].cost
        Assertions.assertEquals("The toolbelt is bought with skilling points.", GearTiers.unlock(player, Gear.TOOLBELT, Points.SLAYER))
        Assertions.assertEquals(1, GearTiers.tier(player, Gear.TOOLBELT))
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
