package tests

import TestUtils
import core.cache.def.impl.ItemDefinition
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import content.item.ItemOps
import content.skill.Kind
import content.skill.RichPickings
import content.skill.Satchel
import content.skill.SkillingItems
import content.skill.SkillingTasks
import content.skill.SkillingUnlock
import content.skill.Target
import content.skill.slayer.SuperiorItems
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The Skilling master's satchel and the Rich pickings unlock (content.skill.Satchel, RichPickings). */
class SkillingSatchelTest {
    companion object { init { TestUtils.preTestSetup(); Satchel.Listener().defineListeners() } }

    private val player = TestUtils.getMockPlayer("skillingsatchel")
    private val state get() = SkillingTasks.of(player)
    private val iron = Target.IRON_ORE.ids[0]

    @BeforeEach fun onIronTask() {
        // the whole suite leaves players and scenery about the home tile: stand where a tile beside is free, as rich
        // pickings needs one, rather than wherever the last test left the crowd
        val home = core.ServerConstants.HOME_LOCATION!!
        player.location = (0..30).asSequence().flatMap { d -> (0..30).asSequence().map { e -> home.transform(d, e, 0) } }
            .first { spot -> core.game.world.map.Direction.values().any { RichPickings.free(spot.transform(it)) } }
        player.removeAttribute("academy:skilling")
        player.removeAttribute(Satchel.SET)
        player.inventory.clear()
        player.equipment.clear()
        player.bank.clear()
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 50
    }

    @Test fun satchelBanksATaskResourceAndNotANonTaskOne() {
        player.inventory.add(Item(Satchel.ID))
        SkillingTasks.gathered(player, Kind.MINE, iron, 1)
        Assertions.assertEquals(0, Satchel.collect(player, iron, 1), "nothing left for the inventory")
        Assertions.assertTrue(player.bank.getAmount(iron) in 1..2, "banked, with perhaps a bonus haul")
        val coal = Target.COAL.ids[0]
        SkillingTasks.gathered(player, Kind.MINE, coal, 1)
        Assertions.assertEquals(1, Satchel.collect(player, coal, 1), "not the task's: the inventory's")
        Assertions.assertEquals(0, player.bank.getAmount(coal))
    }

    @Test fun aTaskThiefsHaulIsBankedAndAnotherMarksIsNot() {
        SkillingTasks.assign(player, Target.GUARDS)
        val guard = Target.GUARDS.ids[0]
        Assertions.assertFalse(Satchel.stolen(player, Kind.PICKPOCKET, guard, Item(995, 30)), "no satchel yet")
        player.inventory.add(Item(Satchel.ID))
        Assertions.assertTrue(Satchel.stolen(player, Kind.PICKPOCKET, guard, Item(995, 30)))
        Assertions.assertEquals(30, player.bank.getAmount(995), "coins have no bonus haul")
        Assertions.assertFalse(Satchel.stolen(player, Kind.PICKPOCKET, Target.PALADINS.ids[0], Item(995, 80)), "not the task's mark")
        Assertions.assertFalse(Satchel.stolen(player, Kind.STALL, guard, Item(1891)), "nor its kind of theft")
    }

    @Test fun bonusHaulChanceGrowsWithTheStreakUpTo15Percent() {
        Assertions.assertEquals(listOf(0.01, 0.06, 0.15, 0.15), listOf(0, 10, 28, 500).map { Satchel.bonusChance(it) }.map { Math.round(it * 1000) / 1000.0 })
    }

    @Test fun aHostSetsTheBonusHaulsTopChance() {
        val was = core.ServerConstants.SATCHEL_BONUS_MAX
        try {
            core.ServerConstants.SATCHEL_BONUS_MAX = 10
            Assertions.assertEquals(listOf(0.01, 0.06, 0.095, 0.1, 0.1), listOf(0, 10, 17, 18, 500).map { Satchel.bonusChance(it) }.map { Math.round(it * 1000) / 1000.0 })
        } finally { core.ServerConstants.SATCHEL_BONUS_MAX = was }
    }

    @Test fun aHostLeavesATaskThiefsHaulInTheBackpack() {
        SkillingTasks.assign(player, Target.GUARDS)
        player.inventory.add(Item(Satchel.ID))
        try {
            core.ServerConstants.SATCHEL_THIEVING = false
            Assertions.assertFalse(Satchel.stolen(player, Kind.PICKPOCKET, Target.GUARDS.ids[0], Item(995, 30)))
            Assertions.assertEquals(0, player.bank.getAmount(995))
        } finally { core.ServerConstants.SATCHEL_THIEVING = true }
    }

    @Test fun satchelSetIntoTheCapeGivesItsPerksAndRemoveGivesItBack() {
        player.inventory.add(Item(Satchel.ID))
        player.inventory.add(Item(SkillingItems.CAPE))
        Assertions.assertTrue(Satchel.set(player, player.inventory.get(player.inventory.getSlot(Item(Satchel.ID)))))
        Assertions.assertFalse(player.inventory.containsItem(Item(Satchel.ID)), "the satchel is in the cape")
        Assertions.assertEquals(Satchel.BIT, core.api.getVarp(player, SuperiorItems.VARP) and Satchel.BIT, "the client lists the cape's options")
        SkillingTasks.gathered(player, Kind.MINE, iron, 1)
        Assertions.assertEquals(0, Satchel.collect(player, iron, 1), "the cape banks the task's ore")
        Satchel.remove(player)
        Assertions.assertTrue(player.inventory.containsItem(Item(Satchel.ID)), "given back")
        Assertions.assertEquals(0, core.api.getVarp(player, SuperiorItems.VARP) and Satchel.BIT)
        player.inventory.remove(Item(Satchel.ID))
        SkillingTasks.gathered(player, Kind.MINE, iron, 1)
        Assertions.assertEquals(1, Satchel.collect(player, iron, 1), "the bare cape has no perks")
    }

    @Test fun capeOptionsAreTheSatchelsOnlyWhileItIsSet() {
        // the cache lists them behind Satchel.BIT (the client's AcademyItemOps hides them without it); clicked as the client sends them
        for (cape in Satchel.CAPES) {
            Assertions.assertEquals(listOf("Check", "Get new task", "Remove satchel"), ItemOps.options(cape, ItemOps.BACKPACK))
            Assertions.assertEquals(listOf("Check", "Get new task", "Remove satchel"), ItemOps.options(cape, ItemOps.WORN))
            Assertions.assertEquals(Satchel.BIT, ItemDefinition.forId(cape).clientScriptData?.get(9508))
        }
        val click = { name: String -> ItemOps.click(player, player.inventory, ItemOps.BACKPACK, intArrayOf(155, 196, 124)[ItemOps.options(SkillingItems.CAPE, ItemOps.BACKPACK).indexOf(name)], 0) }
        player.inventory.add(Item(SkillingItems.CAPE))
        player.inventory.add(Item(Satchel.ID))
        SkillingTasks.of(player).task = null
        Assertions.assertTrue(click("Get new task"))
        Assertions.assertNull(SkillingTasks.of(player).active, "no satchel: no task")
        Satchel.set(player, player.inventory[1])
        click("Get new task")
        Assertions.assertNotNull(SkillingTasks.of(player).active, "the satchel's Get new task")
        click("Remove satchel")
        Assertions.assertFalse(Satchel.isSet(player))
        Assertions.assertTrue(player.inventory.containsItem(Item(Satchel.ID)), "given back")
    }

    @Test fun noItemGivesATaskWhereTheyComeOnlyFromTheMaster() {
        SkillingTasks.of(player).task = null
        try {
            core.ServerConstants.TASKS_IN_PERSON = true
            for (id in intArrayOf(Satchel.ID, content.skill.SkillingGem.ID, content.skill.SkillingRing.ETERNAL) + content.skill.SkillingRing.RINGS) {
                player.inventory.clear()
                player.inventory.add(Item(id))
                core.game.interaction.InteractionListeners.run(id, core.game.interaction.IntType.ITEM, "Get new task", player, player.inventory[0])
                Assertions.assertNull(SkillingTasks.of(player).active, "item $id")
            }
            // the master himself, by NPC Contact: his picture, then "I need another assignment."
            content.interfaces.NPCContactInterface().defineInterfaceListeners()
            SkillingTasks.of(player).completed = 1
            core.game.interaction.InterfaceListeners.run(player, core.game.component.Component(429), 155, 53, -1, -1)
            repeat(20) { if (SkillingTasks.of(player).active == null) player.dialogueInterpreter.handle(0, 2) }
            Assertions.assertNotNull(SkillingTasks.of(player).active, "the Skilling master answers NPC Contact")
        } finally {
            core.ServerConstants.TASKS_IN_PERSON = false
        }
    }

    @Test fun wornSatchelHasCheckAndGetNewTask() {
        Assertions.assertEquals(listOf("Check", "Get new task"), ItemOps.options(Satchel.ID, ItemOps.WORN))
    }

    @Test fun aForcedRichPickingsRollSpawnsTheBountifulNodeOwnedByThePlayerAndPaysWhenSpent() {
        state.unlocks.add(SkillingUnlock.RICH_PICKINGS.name)
        val rock = Scenery(2092, player.location.transform(0, 1, 0)) // an iron rock
        val vein = RichPickings.roll(player, Kind.MINE, rock, oneIn = 1) as Scenery?
        Assertions.assertNotNull(vein, "spawned")
        Assertions.assertEquals(2092, vein!!.id, "the same rock")
        Assertions.assertTrue(vein.location.withinMaxnormDistance(player.location, 1), "beside the player")
        Assertions.assertEquals(player, RichPickings.of(vein)!!.owner)
        TestUtils.getMockPlayer("skillingsatchel-other").use { other ->
            Assertions.assertFalse(RichPickings.mayUse(other, vein), "someone else's")
        }
        val points = state.points
        repeat(RichPickings.YIELD) { SkillingTasks.gathered(player, Kind.MINE, iron, 1, vein) }
        Assertions.assertFalse(RichPickings.holds(vein), "spent")
        Assertions.assertFalse(vein.isActive, "gone")
        Assertions.assertEquals(50 - RichPickings.YIELD, state.amount, "each gather counted")
        Assertions.assertEquals(RichPickings.points(player, Kind.MINE), state.points - points, "a task's worth of points")
    }

    @Test fun aBumperGivesThreeMoreCatchesOrThefts() {
        state.unlocks.add(SkillingUnlock.RICH_PICKINGS.name)
        RichPickings.roll(player, Kind.HUNT, null, oneIn = 1)
        Assertions.assertEquals(0, RichPickings.extra(player, Kind.STALL), "a hunting bumper isn't a theft's")
        val points = state.points
        Assertions.assertEquals(RichPickings.BUMPER_EXTRA, RichPickings.extra(player, Kind.HUNT))
        Assertions.assertEquals(RichPickings.points(player, Kind.HUNT), state.points - points, "a task's base points")
        Assertions.assertEquals(0, RichPickings.extra(player, Kind.HUNT), "once")
    }

    @Test fun aBumperHarvestGivesHalfAgainAndAtLeastOne() {
        state.unlocks.add(SkillingUnlock.RICH_PICKINGS.name)
        Assertions.assertEquals(listOf(1, 1, 2, 3), listOf(1, 2, 4, 7).map { yielded ->
            RichPickings.roll(player, Kind.HARVEST, null, oneIn = 1)
            RichPickings.extra(player, Kind.HARVEST, yielded)
        })
    }

    @Test fun twoPlayersTriggeringAtTheSameSpotGetDifferentTiles() {
        state.unlocks.add(SkillingUnlock.RICH_PICKINGS.name)
        TestUtils.getMockPlayer("skillingsatchel-second").use { second ->
            SkillingTasks.assign(second, Target.IRON_ORE)
            SkillingTasks.of(second).unlocks.add(SkillingUnlock.RICH_PICKINGS.name)
            second.location = player.location
            val rock = Scenery(2092, player.location.transform(0, 2, 0))
            val first = RichPickings.roll(player, Kind.MINE, rock, oneIn = 1) as Scenery
            val other = RichPickings.roll(second, Kind.MINE, rock, oneIn = 1) as Scenery
            Assertions.assertNotEquals(first.location, other.location)
            listOf(first, other).forEach { Assertions.assertTrue(it.location.withinMaxnormDistance(player.location, 1)) }
            RichPickings.release(second)
        }
        RichPickings.release(player)
    }

    @Test fun anotherPlayerCantMineSomeonesVein() {
        state.unlocks.add(SkillingUnlock.RICH_PICKINGS.name)
        val vein = RichPickings.roll(player, Kind.MINE, Scenery(2092, player.location.transform(0, 2, 0)), oneIn = 1) as Scenery
        TestUtils.getMockPlayer("skillingsatchel-thief").use { other ->
            other.location = vein.location.transform(1, 0, 0)
            other.inventory.add(Item(org.rs09.consts.Items.RUNE_PICKAXE_1275))
            other.skills.setStaticLevel(core.game.node.entity.skill.Skills.MINING, 99)
            other.skills.setLevel(core.game.node.entity.skill.Skills.MINING, 99)
            val xp = other.skills.getExperience(core.game.node.entity.skill.Skills.MINING)
            TestUtils.simulateInteraction(other, vein, 0)
            TestUtils.advanceTicks(20, false)
            Assertions.assertEquals(0, other.inventory.getAmount(iron), "no ore")
            Assertions.assertEquals(xp, other.skills.getExperience(core.game.node.entity.skill.Skills.MINING), "no XP")
            Assertions.assertEquals(RichPickings.YIELD, RichPickings.of(vein)!!.left, "untouched")
        }
        RichPickings.release(player)
    }

    @Test fun logoutDespawnsTheNode() {
        val leaver = TestUtils.getMockPlayer("skillingsatchel-leaver")
        SkillingTasks.assign(leaver, Target.IRON_ORE)
        SkillingTasks.of(leaver).unlocks.add(SkillingUnlock.RICH_PICKINGS.name)
        val vein = RichPickings.roll(leaver, Kind.MINE, Scenery(2092, leaver.location.transform(0, 2, 0)), oneIn = 1) as Scenery
        leaver.close()
        Assertions.assertFalse(RichPickings.holds(vein), "no longer bountiful")
        Assertions.assertFalse(vein.isActive, "gone from the world")
    }
}
