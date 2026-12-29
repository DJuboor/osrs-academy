package tests

import TestUtils
import content.skill.Kind
import content.skill.LikeSlayer
import content.skill.RichPickings
import content.skill.SkillingExtend
import content.skill.SkillingGuide
import content.skill.SkillingMaster
import content.skill.SkillingPace
import content.skill.SkillingSave
import content.skill.SkillingTasks
import content.skill.SkillingUnlock
import content.skill.Target
import content.skill.cooking.CookableItems
import content.skill.crafting.Gems
import content.skill.crafting.LeatherCrafting
import content.skill.farming.Plantable
import content.skill.fletching.LogCraftInfo
import content.skill.herblore.FinishedPotion
import core.ServerConstants
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The Skilling master's tasks as rewarding and as mixed as a Slayer master's, a host's switch (content.skill.LikeSlayer). */
class SkillingLikeSlayerTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
        private val SKILLS = Kind.values().map { it.skill }.distinct()
    }

    private val player = TestUtils.getMockPlayer("skillinglikeslayer")
    private val state get() = SkillingTasks.of(player)

    @BeforeEach fun switchOn() {
        ServerConstants.SKILLING_LIKE_SLAYER = true
        player.removeAttribute("academy:skilling")
        player.removeAttribute("academy:slayer-rewards")
        player.inventory.clear()
        player.equipment.clear()
        level(1)
    }

    @AfterEach fun switchOff() { ServerConstants.SKILLING_LIKE_SLAYER = false }

    private fun level(n: Int) = SKILLS.forEach { player.skills.setStaticLevel(it, n) }
    private fun unlockAll() = SkillingUnlock.values().forEach { state.unlocks.add(it.name) }
    private fun save(): JSONObject = JSONObject().also { SkillingSave().savePlayer(player, it) }.let { JSONParser().parse(it.toJSONString()) as JSONObject }

    @Test fun withTheSwitchOffNothingOfItShows() {
        ServerConstants.SKILLING_LIKE_SLAYER = false
        level(99)
        unlockAll()
        Assertions.assertEquals(133, Target.values().count { !it.added }, "the targets there were")
        Assertions.assertTrue(Target.values().filter { it.added }.none { SkillingTasks.canAssign(player, it) })
        val old = setOf(Skills.HERBLORE, Skills.CRAFTING, Skills.FLETCHING)
        Assertions.assertTrue(content.skill.SkillingPerks.pickable(player).none { it in old })
        Assertions.assertTrue(SkillingExtend.shown().none { it.skill in old })
        Assertions.assertEquals("Adds Agility, Firemaking, Cooking and Smithing tasks.", SkillingUnlock.BROADER_HORIZONS.cell)
        Assertions.assertEquals(10, SkillingTasks.base(99))
        repeat(200) {
            state.amount = 0
            SkillingTasks.newTask(player)
            Assertions.assertTrue(state.amount in SkillingTasks.range(state.task!!, 99))
        }
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 5
        val xp = player.skills.getExperience(Skills.MINING)
        Assertions.assertFalse(LikeSlayer.easier(player))
        SkillingTasks.gathered(player, Kind.MINE, Target.IRON_ORE.ids[0], 5)
        Assertions.assertEquals(xp, player.skills.getExperience(Skills.MINING), "no XP for finishing")
        LikeSlayer.caught(player, 5085, 100.0)
        Assertions.assertFalse("earned" in save().toJSONString())
    }

    @Test fun givesEachSkillsEightHighestAndMixesThem() {
        level(99)
        unlockAll()
        val pool = Target.values().filter { SkillingTasks.canAssign(player, it) }.groupBy { it.kind.skill }
        Assertions.assertEquals(12, pool.size, "Runecrafting waits for Rune Mysteries and Herblore for Druidic Ritual")
        val given = List(30_000) { state.amount = 0; SkillingTasks.newTask(player); state.task!! }
        for ((skill, all) in pool) {
            val mine = given.filter { it.kind.skill == skill }
            Assertions.assertEquals(1.0 / pool.size, mine.size / 30_000.0, 0.02, Skills.SKILL_NAME[skill])
            val best = LikeSlayer.best(all)
            Assertions.assertTrue(best.size >= minOf(8, all.size))
            Assertions.assertEquals(best.toSet(), mine.toSet(), "all of ${Skills.SKILL_NAME[skill]}'s best and no other")
        }
        Assertions.assertTrue(given.zipWithNext().none { (a, b) -> a == b }, "never the same task again at once")
        Assertions.assertTrue(given.map { it.kind.skill }.windowed(3).none { it.distinct().size == 1 })
        Assertions.assertTrue(given.distinct().size > 90, "${given.distinct().size} tasks to be had at 99")
    }

    /** At every level each target's task takes about the band's time at its own pace, and its amount fits the varp and reads well. */
    @Test fun everyTaskTakesAboutAsLong() {
        for (t in Target.values()) {
            val pace = SkillingPace.of(t)
            Assertions.assertTrue(pace.early > 0 && pace.late >= pace.early * 0.9 && pace.xp > 0, "$t")
            for (l in listOf(t.level, (t.level + 99) / 2, 99)) {
                val r = LikeSlayer.range(t, l)
                val minutes = (r.first + r.last) / 2.0 / pace.at(t.level, l) * 60
                val off = 0.5 / pace.at(t.level, l) * 60 // half of one, for the slow ones
                Assertions.assertEquals(LikeSlayer.minutes(l).toDouble(), minutes, 1 + off, "$t at $l: $r")
                Assertions.assertTrue(r.last * 1.5 * 2 < 1 shl 14, "$t: $r in the varp, extended")
            }
        }
        player.skills.setStaticLevel(Skills.MINING, 99)
        SkillingTasks.assign(player, Target.COAL)
        Assertions.assertEquals(0, state.amount % 5)
    }

    @Test fun finishingPaysATenthAndHalfThatWhereMaterialsAreUsed() {
        fun finish(target: Target, of: Int, each: Double = 0.0): Double {
            val start = player.skills.getExperience(target.kind.skill)
            player.skills.addExperience(target.kind.skill, 1000.0, true)
            val rate = (player.skills.getExperience(target.kind.skill) - start) / 1000 // the world's own
            SkillingTasks.assign(player, target)
            state.amount = of
            val before = player.skills.getExperience(target.kind.skill)
            SkillingTasks.gathered(player, target.kind, target.ids[0], of - 1, null, each)
            Assertions.assertEquals(before, player.skills.getExperience(target.kind.skill), "only at the end")
            SkillingTasks.gathered(player, target.kind, target.ids[0], 5, null, each)
            return (player.skills.getExperience(target.kind.skill) - before) / rate
        }
        Assertions.assertEquals(35.0 * 100 / 10, finish(Target.IRON_ORE, 100), 0.2, "what counts, and no more")
        Assertions.assertEquals(17.5 * 100 / 20, finish(Target.STEEL, 100), 0.2)
        Assertions.assertEquals(56.2 * 100 / 20, finish(Target.GOLD, 100, 56.2), 0.2, "the XP the skill gave")
        Assertions.assertEquals(0.0, state.earned)
    }

    @Test fun aCancelledOrBlockedTaskPaysNoneAndTheNextStartsAtNothing() {
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 50
        SkillingTasks.gathered(player, Kind.MINE, Target.IRON_ORE.ids[0], 40)
        Assertions.assertEquals(1400.0, state.earned)
        val xp = player.skills.getExperience(Skills.MINING)
        content.skill.SkillingBoard.cancel(player)
        Assertions.assertEquals(xp, player.skills.getExperience(Skills.MINING))
        SkillingTasks.assign(player, Target.COPPER_ORE)
        Assertions.assertEquals(0.0, state.earned)
    }

    @Test fun payFollowsTheLevelUpToDuradels() {
        Assertions.assertEquals(listOf(1, 1, 2, 4, 10, 12, 12, 15, 15), listOf(1, 19, 20, 40, 70, 85, 94, 95, 99).map { SkillingTasks.base(it) })
        Assertions.assertEquals(75, SkillingTasks.points(10, 99))
    }

    @Test fun aHostSetsTheLeastATaskPays() {
        try {
            ServerConstants.SKILLING_POINTS_LEAST = 10
            Assertions.assertEquals(listOf(10, 10, 10, 10, 12, 15), listOf(1, 20, 40, 70, 85, 95).map { SkillingTasks.base(it) })
            Assertions.assertEquals(50, SkillingTasks.points(10, 1), "every 10th still pays five times")
            Assertions.assertEquals(1, SkillingTasks.points(1, 99, easy = true), "an easier one's is its own")
            ServerConstants.SKILLING_POINTS_EASIER = 5
            level(80)
            SkillingTasks.assign(player, Target.ADAMANTITE_ORE)
            Assertions.assertTrue(LikeSlayer.easier(player))
            val t = state.active!!
            state.amount = 1
            SkillingTasks.gathered(player, t.kind, t.ids[0], 1)
            Assertions.assertEquals((5 * maxOf(1.0, platform.scaling.Scaling.slayerPoints)).toInt(), state.points)
        } finally { ServerConstants.SKILLING_POINTS_LEAST = 1; ServerConstants.SKILLING_POINTS_EASIER = 1 }
    }

    @Test fun anEasierTaskIsShortPaysOneAndEndsTheStreak() {
        level(80)
        state.streak = 9
        Assertions.assertFalse(LikeSlayer.easier(player), "only for a task")
        SkillingTasks.assign(player, Target.ADAMANTITE_ORE)
        Assertions.assertTrue(LikeSlayer.easier(player))
        val t = state.active!!
        Assertions.assertTrue(t.level <= 40 && state.easy, "$t")
        Assertions.assertEquals(0, state.streak)
        Assertions.assertTrue(state.assigned <= LikeSlayer.round(LikeSlayer.range(t, 80, true).last))
        Assertions.assertFalse(LikeSlayer.easier(player), "once")
        val json = save()
        player.removeAttribute("academy:skilling")
        SkillingSave().parsePlayer(player, json)
        Assertions.assertTrue(state.easy, "kept over a login")
        state.amount = 1
        SkillingTasks.gathered(player, t.kind, t.ids[0], 1)
        Assertions.assertEquals(maxOf(1, (1 * platform.scaling.Scaling.slayerPoints).toInt()), state.points)
        SkillingTasks.assign(player, Target.ADAMANTITE_ORE)
        Assertions.assertFalse(state.easy)
        level(1)
        Assertions.assertFalse(LikeSlayer.easier(player), "nothing needs half of level 1")
        Assertions.assertEquals(Target.ADAMANTITE_ORE, state.active)
    }

    @Test fun theMasterOffersAnEasierTaskToWhoeverHasOne() {
        level(80)
        SkillingTasks.assign(player, Target.ADAMANTITE_ORE)
        val d = SkillingMaster.Dialogue(assignment = true)
        d.player = player
        d.interpreter = player.dialogueInterpreter
        d.stage = 0
        d.handle(0, 0) // "I need another assignment."
        d.handle(0, 0) // "You're still working on something."
        d.handle(0, 0)
        Assertions.assertEquals(2, player.dialogueInterpreter.activeTopics.size, "\"Do you have anything easier?\"")
        d.stage = 71
        d.handle(0, 0) // the price of it
        d.handle(0, 0) // yes or no
        Assertions.assertEquals(Target.ADAMANTITE_ORE, state.active)
        d.stage = 73
        d.handle(0, 0)
        Assertions.assertTrue(state.easy)
        for (line in listOf(SkillingMaster.EASIER, SkillingMaster.NOTHING_EASIER)) Assertions.assertTrue(core.api.splitLines(line).size <= 4)
    }

    @Test fun whatWasEarnedIsKeptOverALogin() {
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 50
        SkillingTasks.gathered(player, Kind.MINE, Target.IRON_ORE.ids[0], 10)
        val json = save()
        player.removeAttribute("academy:skilling")
        SkillingSave().parsePlayer(player, json)
        Assertions.assertEquals(350.0, state.earned)
        Assertions.assertEquals(Target.IRON_ORE to 40, state.active to state.amount)
    }

    @Test fun aDepositCountsOnlyForItsOwnTask() {
        val deposit = Scenery(content.area.livingrock.LivingRock.COAL_DEPOSIT, Location.create(3615, 5090, 0))
        SkillingTasks.assign(player, Target.LIVING_ROCK_COAL)
        state.amount = 10
        SkillingTasks.gathered(player, Kind.MINE, 453, 1)
        SkillingTasks.gathered(player, Kind.MINE, 453, 1, Scenery(2096, Location.create(3200, 3200, 0)))
        Assertions.assertEquals(10, state.amount, "not from a coal rock")
        SkillingTasks.gathered(player, Kind.MINE, 453, 2, deposit)
        Assertions.assertEquals(8, state.amount)
        SkillingTasks.assign(player, Target.COAL)
        state.amount = 10
        SkillingTasks.gathered(player, Kind.MINE, 453, 1, deposit)
        Assertions.assertEquals(9, state.amount, "coal is coal")
    }

    @Test fun broaderHorizonsBringsTheNewSkills() {
        level(99)
        Assertions.assertTrue(Target.values().filter { it.kind in Kind.HORIZONS }.none { SkillingTasks.canAssign(player, it) })
        state.unlocks.add(SkillingUnlock.BROADER_HORIZONS.name)
        val skills = content.skill.SkillingPerks.pickable(player)
        Assertions.assertTrue(listOf(Skills.CRAFTING, Skills.FLETCHING, Skills.AGILITY).all { it in skills })
        Assertions.assertTrue(core.api.splitLines(SkillingUnlock.BROADER_HORIZONS.text).size <= 4)
        Assertions.assertEquals(SkillingExtend.values().toList(), SkillingExtend.shown())
        state.unlocks.add(SkillingExtend.MORE_CRAFTING.name)
        Assertions.assertEquals(1.5, SkillingExtend.factor(player, Skills.CRAFTING))
        Assertions.assertNull(RichPickings.roll(player, Kind.MAKE, null, 1))
        Assertions.assertNull(RichPickings.roll(player, Kind.GROW, null, 1))
    }

    @Test fun aNetsCatchCounts() {
        player.skills.setStaticLevel(Skills.HUNTER, 99)
        SkillingTasks.assign(player, Target.RUBY_HARVESTS)
        state.amount = 5
        LikeSlayer.caught(player, 5085, 0.0)
        Assertions.assertEquals(4, state.amount)
        SkillingTasks.assign(player, Target.POLAR_KEBBITS)
        state.amount = 5
        LikeSlayer.tracked(player, arrayOf(core.game.node.item.Item(526), core.game.node.item.Item(10117)), 30.0)
        Assertions.assertEquals(4, state.amount)
    }

    /** The skills' own actions report what they made: a potion, a cut gem, a smithed item (its own task, or its metal's), a picked crop. */
    @Test fun whatIsMadeCounts() {
        fun on(t: Target) { player.inventory.clear(); SkillingTasks.assign(player, t); state.amount = 9 }
        level(99)
        on(Target.ATTACK_POTIONS)
        val potion = content.skill.herblore.GenericPotion.transform(FinishedPotion.ATTACK_POTION)
        player.inventory.add(potion.base, potion.ingredient)
        content.skill.herblore.HerblorePulse(player, potion.base, 1, potion).handleFinished()
        Assertions.assertEquals(8 to 25.0, state.amount to state.earned)

        on(Target.CUT_SAPPHIRES)
        player.inventory.add(core.game.node.item.Item(1755), core.game.node.item.Item(1623))
        content.skill.crafting.GemCutPulse(player, core.game.node.item.Item(1623), 1, Gems.SAPPHIRE).reward()
        Assertions.assertEquals(8 to 50.0, state.amount to state.earned)

        for ((task, left) in listOf(Target.BRONZE_PLATEBODIES to 8, Target.BRONZE to 8, Target.IRON to 9, Target.IRON_PLATEBODIES to 9)) {
            on(task)
            player.inventory.add(core.game.node.item.Item(2347), core.game.node.item.Item(2349, 5))
            val pulse = content.skill.smithing.SmithingPulse(player, core.game.node.item.Item(1117), content.skill.smithing.Bars.BRONZE_PLATEBODY, 1)
            pulse.reward()
            pulse.reward()
            Assertions.assertEquals(left, state.amount, "$task")
            if (left == 8) Assertions.assertEquals(62.5, state.earned, 0.1, "five bars' XP")
        }

        on(Target.REDBERRIES)
        LikeSlayer.picked(player, Plantable.values().first { it.harvestItem == 1951 }, 1)
        Assertions.assertEquals(8 to 4.5, state.amount to state.earned)
    }

    /** What the pace table says one is worth, against the skills' own tables. */
    @Test fun theXpOfATargetIsTheSkills() {
        fun same(t: Target, xp: Double) = Assertions.assertEquals(xp, SkillingPace.of(t).xp, 0.11, "$t")
        for (t in Target.values()) when (t.kind) {
            Kind.COOK -> CookableItems.values().firstOrNull { it.cooked == t.ids[0] }?.let { same(t, it.experience) }
            Kind.HARVEST -> Plantable.values().firstOrNull { it.harvestItem == t.ids[0] }?.let { same(t, it.harvestXP) } ?: Assertions.fail("$t")
            Kind.GROW -> Plantable.values().firstOrNull { it.harvestItem == t.ids[0] }?.let { same(t, it.checkHealthXP) } ?: Assertions.fail("$t")
            Kind.FISH -> content.skill.fishing.Fish.values().firstOrNull { it.id == t.ids[0] }?.let { same(t, it.experience) } ?: Assertions.fail("$t")
            Kind.MIX -> FinishedPotion.values().firstOrNull { it.potion.id in t.ids }?.let { same(t, it.experience); Assertions.assertEquals(it.level, t.level, "$t") } ?: Assertions.fail("$t")
            Kind.MAKE -> {
                Gems.values().firstOrNull { it.gem.id == t.ids[0] }?.let { same(t, it.exp) }
                LeatherCrafting.DragonHide.values().firstOrNull { it.product == t.ids[0] }?.let { same(t, it.experience); Assertions.assertEquals(it.level, t.level, "$t") }
            }
            Kind.FLETCH -> LogCraftInfo.values().firstOrNull { it.finishedItemId == t.ids[0] && t != Target.ARROW_SHAFTS }?.let { same(t, it.experience); Assertions.assertEquals(it.level, t.level, "$t") }
            else -> {}
        }
    }

    /** Every item, creature and place a target names is there: an item with a name, an NPC with a spawn. */
    @Test fun targetsNameRealThings() {
        for (t in Target.values().filter { it.added }) {
            Assertions.assertTrue(SkillingGuide.of(t).where.isNotBlank(), "$t")
            if (t.kind in setOf(Kind.MINE, Kind.CUT, Kind.FISH, Kind.HARVEST, Kind.COOK, Kind.SMITH, Kind.MIX, Kind.MAKE, Kind.FLETCH, Kind.CRAFT))
                for (id in t.ids) {
                    val item = core.game.node.item.Item(id)
                    Assertions.assertTrue(item.name != "null" && item.definition.isUnnoted, "$t: $id ${item.name}")
                    println("target $t ${t.noun} = ${item.name}")
                }
            if (t.kind == Kind.PICKPOCKET) for (id in t.ids) println("target $t = ${NPC(id).name}")
        }
    }
}
