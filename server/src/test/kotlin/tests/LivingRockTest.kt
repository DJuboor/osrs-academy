package tests

import MockPlayer
import TestUtils
import content.area.livingrock.CavefishBoost
import content.area.livingrock.LivingRock
import content.area.livingrock.LivingRockListeners
import content.data.consumables.Consumables
import content.skill.cooking.CookableItems
import content.skill.cooking.CookingRewrite
import content.skill.fishing.Fish
import content.skill.fishing.FishSpots
import content.skill.fishing.FishingListener
import core.api.findLocalNPCs
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.tools.RandomFunction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.rs09.consts.Items
import java.io.File

/** 2009's Living Rock Caverns (content.area.livingrock). The cache must hold server/tools/cache LivingRock575.kt. */
class LivingRockTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            FishingListener().defineListeners()
            LivingRockListeners().defineListeners()
        }
        val FIELD: Location = Location.create(2972, 3530, 0) // open field
    }

    private fun at(name: String, skill: Int, level: Int): MockPlayer = TestUtils.getMockPlayer(name).also { p ->
        p.skills.setStaticLevel(skill, level)
        p.skills.setLevel(skill, level)
        p.location = FIELD.transform(0, -1, 0)
    }

    private fun eat(p: Player, id: Int) {
        p.inventory.add(Item(id))
        Consumables.getConsumableById(id)!!.consumable.consume(p.inventory.get(p.inventory.getSlot(Item(id))), p)
    }

    @Test fun theCavernsAreOnTheMapWithTheirDepositsStanding() {
        val kinds = LivingRock.DEPOSITS.map { RegionManager.getObject(it)?.id }
        assertEquals(8, kinds.count { it == LivingRock.COAL_DEPOSIT }, "$kinds")
        assertEquals(4, kinds.count { it == LivingRock.GOLD_DEPOSIT }, "$kinds")
        assertEquals(LivingRock.PULLEY_LIFT, RegionManager.getObject(Location.create(3650, 5113, 0))?.id)
        assertTrue(RegionManager.isTeleportPermitted(LivingRock.CAVERN_LANDING), "the landing by the rope up")
        assertTrue(RegionManager.isTeleportPermitted(LivingRock.MINE_LANDING), "the landing by the rope down")
    }

    /** 575's hollow in the mine's west wall is on the map, and the rope in it is walked to from the landing before it. */
    @Test fun theRopeDownIsReachedInItsHollow() {
        val p = at("lrc-rope", Skills.MINING, 1)
        try {
            p.location = LivingRock.MINE_LANDING
            val rope = RegionManager.getObject(Location.create(3012, 9831, 0))!!
            assertEquals(LivingRock.ROPE_DOWN, rope.id)
            val path = core.game.world.map.path.Pathfinder.find(p, rope)
            assertTrue(path.isSuccessful && !path.isMoveNear, "ends at ${path.points.lastOrNull()?.let { "${it.x},${it.y}" }}")
        } finally { p.close() }
    }

    @Test fun rocktailIsBaitedWithLivingMineralsFromNinety() {
        for (level in listOf(89, 99)) {
            val shoal = NPC.create(8958, FIELD).also { it.isWalks = false; it.init() }
            val p = at("rocktail-$level", Skills.FISHING, level)
            try {
                p.inventory.add(Item(Items.FISHING_ROD_307), Item(LivingRock.LIVING_MINERALS, 100))
                val xp = p.skills.getExperience(Skills.FISHING)
                InteractionListeners.run(shoal.id, IntType.NPC, "bait", p, shoal)
                var caught = 0
                for (tick in 0 until 400) {
                    TestUtils.advanceTicks(1, false)
                    caught = p.inventory.getAmount(16528)
                    if (caught > 0) break
                }
                if (level == 89) {
                    assertEquals(0, caught)
                    assertEquals(100, p.inventory.getAmount(LivingRock.LIVING_MINERALS))
                } else {
                    assertEquals(1, caught)
                    assertEquals(99, p.inventory.getAmount(LivingRock.LIVING_MINERALS), "a mineral a fish")
                    assertTrue(p.skills.getExperience(Skills.FISHING) > xp)
                    assertEquals(380.0, Fish.ROCKTAIL.experience)
                }
            } finally {
                p.pulseManager.clear(); p.scripts.reset(); p.close(); shoal.clear()
            }
        }
    }

    /** The tiles a shoal of [id] at [spot] covers: 575 made a rocktail shoal 2x2, a cavefish shoal 1x1. */
    private fun covers(id: Int, spot: Location): List<Location> {
        val size = NPCDefinition.forId(id).size
        return (0 until size).flatMap { dx -> (0 until size).map { dy -> spot.transform(dx, dy, 0) } }
    }

    /** Where a shoal of [id] at [spot] is fished from: a tile beside one it covers (not diagonal: a walk to it ends
     *  beside it) that a person walks to from the rope's landing. */
    private fun shore(id: Int, spot: Location): Location? = covers(id, spot)
        .flatMap { listOf(it.transform(0, -1, 0), it.transform(0, 1, 0), it.transform(-1, 0, 0), it.transform(1, 0, 0)) }
        .filter { it !in covers(id, spot) }
        .firstOrNull { !RegionManager.isClipped(it) && walks(LivingRock.CAVERN_LANDING, it) }

    /** A walk from [from] to [to] in legs, as a player re-paths: one path finds at most 25 tiles. */
    private fun walks(from: Location, to: Location): Boolean {
        var at = from
        repeat(8) {
            val p = Pathfinder.find(at, to)
            if (p.isSuccessful && !p.isMoveNear) return true
            val last = p.points.peekLast() ?: return false
            val next = Location.create(last.x, last.y, at.z)
            if (!p.isSuccessful || next == at) return false
            at = next
        }
        return false
    }

    @Test fun everyShoalSitsInTheWaterBesideATileItIsFishedFrom() {
        val spawns = (JSONParser().parse(File("data/configs/npc_spawns.json").readText()) as JSONArray).map { it as JSONObject }
        for ((id, spot) in listOf(8957 to FishSpots.LIVING_ROCK_CAVEFISH, 8958 to FishSpots.LIVING_ROCK_ROCKTAIL)) {
            val spawned = spawns.filter { it["npc_id"] == "$id" }
                .flatMap { (it["loc_data"] as String).split("-").filter(String::isNotBlank).map { t -> t.trim('{', '}').split(",").map(String::toInt).let { (x, y, z) -> Location.create(x, y, z) } } }
            val places = spot.locations.toList()
            assertEquals(places.toSet(), spawned.toSet(), "$id spawns on the places it moves among")
            assertEquals(emptyList<Location>(), places.filter { shore(id, it) == null }, "$id places with no tile to fish them from")
            assertEquals(emptyList<Location>(), places.filter { covers(id, it).any { t -> !RegionManager.isClipped(t) } }, "$id shoals partly on dry land")
        }
        assertEquals(15, FishSpots.LIVING_ROCK_CAVEFISH.locations.size + FishSpots.LIVING_ROCK_ROCKTAIL.locations.size)
    }

    @Test fun rocktailIsCaughtAtItsShoalCookedOnAFireAndEaten() {
        val spot = FishSpots.LIVING_ROCK_ROCKTAIL.locations.first()
        val shoal = NPC.create(8958, spot).also { it.isWalks = false; it.init() }
        core.api.setAttribute(shoal, "fishing:switchdelay", core.api.getWorldTicks() + 10_000) // stays put while fished (a shoal moves every 200-390 ticks)
        val p = at("rocktail-shore", Skills.FISHING, 99)
        p.skills.setStaticLevel(Skills.COOKING, 99); p.skills.setLevel(Skills.COOKING, 99)
        p.location = Location.create(3651, 5085, 0) // on the bank north of its 2x2: two tiles from the shoal's own tile, beside the tiles it covers
        val fire = Scenery(2732, Location.create(3651, 5124, 0), 10, 0)
        try {
            p.inventory.add(Item(Items.FISHING_ROD_307), Item(LivingRock.LIVING_MINERALS, 10))
            InteractionListeners.run(shoal.id, IntType.NPC, "bait", p, shoal)
            for (tick in 0 until 400) {
                TestUtils.advanceTicks(1, false)
                if (p.inventory.getAmount(16528) > 0) break
            }
            assertEquals(1, p.inventory.getAmount(16528))
            p.pulseManager.clear(); p.scripts.reset()
            p.equipment.replace(Item(Items.COOKING_GAUNTLETS_775), core.api.EquipmentSlot.HANDS.ordinal)
            p.location = fire.location.transform(0, -1, 0)
            SceneryBuilder.add(fire)
            CookingRewrite.cook(p, fire, 16528, 16529, 1)
            for (tick in 0 until 20) { TestUtils.advanceTicks(1, false); if (p.inventory.getAmount(16529) > 0) break }
            assertEquals(1, p.inventory.getAmount(16529), "no burns at 99 in gauntlets")
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 90
            Consumables.getConsumableById(16529)!!.consumable.consume(p.inventory.get(p.inventory.getSlot(Item(16529))), p)
            assertEquals(99 + 10, p.skills.lifepoints)
        } finally {
            SceneryBuilder.remove(fire)
            p.pulseManager.clear(); p.scripts.reset(); p.close(); shoal.clear()
        }
    }

    @Test fun aDepositGivesItsOre() {
        val p = at("lrc-coal", Skills.MINING, 99)
        val deposit = LivingRock.DEPOSITS.map { RegionManager.getObject(it)!! }.first { it.id == LivingRock.COAL_DEPOSIT }
        p.location = (-3..3).flatMap { dx -> (-3..3).map { dy -> deposit.location.transform(dx, dy, 0) } }.first { !RegionManager.isClipped(it) } // walks to it from there
        try {
            p.inventory.add(Item(Items.RUNE_PICKAXE_1275))
            InteractionListeners.run(deposit.id, IntType.SCENERY, "mine", p, deposit)
            for (tick in 0 until 100) { TestUtils.advanceTicks(1, false); if (p.inventory.getAmount(Items.COAL_453) > 0) break }
            assertTrue(p.inventory.getAmount(Items.COAL_453) > 0)
        } finally {
            p.pulseManager.clear(); p.scripts.reset(); p.close()
        }
    }

    @Test fun noBurnsFromNinetyFourAndNinetyFiveInGauntletsAndNeverWithout() {
        val gauntlets = { raw: Int, level: Int -> CookableItems.gauntletValues[raw]!!.let { RandomFunction.getSkillSuccessChance(it[0].toDouble(), it[1].toDouble(), level) } }
        assertTrue(gauntlets(16525, 93) < 100.0); assertEquals(100.0, gauntlets(16525, 94))
        assertTrue(gauntlets(16528, 94) < 100.0); assertEquals(100.0, gauntlets(16528, 95))
        for (raw in listOf(16525, 16528)) {
            val item = CookableItems.forId(raw)
            assertTrue(RandomFunction.getSkillSuccessChance(item.low.toDouble(), item.high.toDouble(), 99) < 100.0)
        }
        assertEquals(93, CookableItems.forId(16528).level); assertEquals(88, CookableItems.forId(16525).level)
    }

    @Test fun rocktailHealsTwentyThreeToTenPastTheMaximumAndCavefishBoostsACombatSkill() {
        val p = at("lrc-food", Skills.HITPOINTS, 99)
        p.skills.lifepoints = 95
        eat(p, 16529)
        assertEquals(99 + 10, p.skills.lifepoints)
        eat(p, 16529)
        assertEquals(99 + 10, p.skills.lifepoints, "no further past the cap")
        eat(p, 16526)
        assertEquals(99 + 10, p.skills.lifepoints, "other food leaves the extra 10 alone")
        p.skills.lifepoints = 50
        for (s in CavefishBoost.SKILLS) { p.skills.setStaticLevel(s, 90); p.skills.setLevel(s, 90) }
        eat(p, 16526)
        assertEquals(70, p.skills.lifepoints)
        assertEquals(listOf(92), CavefishBoost.SKILLS.map { p.skills.getLevel(it) }.filter { it != 90 })
        p.close()
    }

    @Test fun remainsAreTheKillersForAMinuteAndGiveFiveToTwentyFourMinerals() {
        val creature = NPC.create(LivingRock.PROTECTOR, FIELD).also { it.isWalks = false; it.init() }
        val killer = at("lrc-killer", Skills.MINING, 99)
        val other = at("lrc-other", Skills.MINING, 99)
        try {
            LivingRock.leaveRemains(creature, killer)
            creature.clear()
            val remains = findLocalNPCs(FIELD, 0).first { it.id == 8953 }
            assertFalse(LivingRock.mayMine(other, remains))
            assertTrue(LivingRock.mayMine(killer, remains))
            killer.inventory.add(Item(Items.RUNE_PICKAXE_1275))
            val xp = killer.skills.getExperience(Skills.MINING)
            InteractionListeners.run(remains.id, IntType.NPC, "mine", killer, remains)
            for (tick in 0 until 60) {
                TestUtils.advanceTicks(1, false)
                if (killer.inventory.getAmount(LivingRock.LIVING_MINERALS) > 0) break
            }
            assertTrue(killer.inventory.getAmount(LivingRock.LIVING_MINERALS) in 5..24, "${killer.inventory.getAmount(LivingRock.LIVING_MINERALS)}")
            assertTrue(killer.skills.getExperience(Skills.MINING) > xp)
            assertFalse(remains.isActive, "mined out")
        } finally {
            killer.pulseManager.clear(); killer.scripts.reset(); killer.close(); other.close()
        }
    }
}
