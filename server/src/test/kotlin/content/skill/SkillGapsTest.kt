package content.skill

import TestUtils
import content.skill.agility.RockPassageShortcut
import content.skill.hunter.CommonKebbitEast
import content.skill.hunter.CommonKebbitWest
import content.skill.hunter.DesertDevilTracking
import content.skill.hunter.FeldipWeaselTracking
import content.skill.hunter.HunterTracking
import content.skill.hunter.TrailDefinition
import content.skill.slayer.Molanisks
import content.skill.slayer.Zygomites
import content.skill.thieving.DorgeshKaanChests
import content.skill.thieving.KeldagrimStalls
import content.skill.thieving.Pickpockets
import content.skill.thieving.Stall
import content.skill.thieving.StallGuards
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as Objects

/** The 2009 skill gaps filled on branch s-skills: thieving, hunter tracking, slayer and agility. */
class SkillGapsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
    }

    private fun trackers(): List<HunterTracking> =
        listOf(FeldipWeaselTracking(), DesertDevilTracking(), CommonKebbitWest(), CommonKebbitEast()).onEach { it.addExtraTrails() }

    @Test fun everyBurrowLeadsToAHidingSpot() {
        for (t in trackers()) {
            Assertions.assertTrue(t.hidingSpots.isNotEmpty(), t::class.simpleName)
            for ((burrow, starts) in t.initialMap) for (first in starts) {
                val seen = HashSet<Int>()
                val queue = ArrayDeque<TrailDefinition>(listOf(first))
                var reached = false
                while (queue.isNotEmpty()) {
                    val trail = queue.removeFirst()
                    if (!seen.add(trail.varbit * 2 + if (trail.inverted) 1 else 0)) continue
                    if (t.hidingSpots.any { it == trail.endLocation }) { reached = true; break }
                    queue.addAll(t.linkingTrails.filter { it.startLocation == trail.endLocation && it.varbit != trail.varbit })
                }
                Assertions.assertTrue(reached, "${t::class.simpleName} burrow $burrow trail ${first.varbit}")
            }
        }
    }

    @Test fun feldipTrailsRunBetweenPlacesTheFootprintsMeet() {
        val t = FeldipWeaselTracking().also { it.addExtraTrails() }
        val burrows = t.initialMap.values.flatten().map { it.startLocation }.toSet()
        val all = t.initialMap.values.flatten() + t.linkingTrails
        for (trail in t.linkingTrails) {
            Assertions.assertNotEquals(trail.startLocation, trail.endLocation, "trail ${trail.varbit} leads somewhere")
            for (end in listOf(trail.startLocation, trail.endLocation))
                Assertions.assertTrue(end in t.hidingSpots || end in burrows || all.any { it.varbit != trail.varbit && (it.startLocation == end || it.endLocation == end) },
                    "trail ${trail.varbit} ends at $end, where no other trail and no hiding spot is")
        }
        // a long trail is found from its other end by the plant there
        val there = t.linkingTrails.first { it.varbit == 3048 && it.startLocation == Location.create(2553, 2888, 0) }
        val back = t.linkingTrails.first { it.varbit == 3048 && it.startLocation == Location.create(2539, 2890, 0) }
        Assertions.assertEquals(Location.create(2551, 2888, 0), there.triggerObjectLocation)
        Assertions.assertEquals(Location.create(2543, 2890, 0), back.triggerObjectLocation)
    }

    @Test fun aLaidTrailEndsInAHidingSpot() {
        val player = TestUtils.getMockPlayer("tracker")
        for (t in trackers()) for ((burrow, starts) in t.initialMap) repeat(10) {
            t.clearTrail(player)
            t.generateTrail(Scenery(burrow, starts[0].startLocation, 10, 0), player)
            val trail = player.getAttribute(t.attribute, ArrayList<TrailDefinition>())
            if (trail.isEmpty()) return@repeat // a failed lay is retried by the player, never a dead end
            Assertions.assertTrue(t.hidingSpots.any { it == trail.last().endLocation }, "${t::class.simpleName} $burrow")
            for (i in 1 until trail.size) Assertions.assertEquals(trail[i - 1].endLocation, trail[i].startLocation)
        }
    }

    @Test fun razorBackedKebbitsNeedFortyNine() {
        val player = TestUtils.getMockPlayer("razor")
        val east = CommonKebbitEast()
        Assertions.assertEquals(49, east.levelFor(player))
        Assertions.assertEquals(348.5, east.experienceFor(player))
        Assertions.assertEquals(Items.LONG_KEBBIT_SPIKE_10107, east.rewardsFor(player)[0].id)
    }

    @Test fun newPickpocketClasses() {
        Assertions.assertEquals(Pickpockets.POLLNIVNIAN_BANDIT, Pickpockets.forID(NPCs.BANDIT_1881))
        Assertions.assertEquals(Pickpockets.BEARDED_BANDIT, Pickpockets.forID(6388))
        Assertions.assertEquals(Pickpockets.ELF, Pickpockets.forID(NPCs.GOREU_2363))
        Assertions.assertEquals(Pickpockets.ELF, Pickpockets.forID(NPCs.KELYN_7435))
        Assertions.assertEquals(85, Pickpockets.ELF.requiredLevel)
    }

    @Test fun keldagrimStalls() {
        val player = TestUtils.getMockPlayer("keldagrim")
        Assertions.assertEquals(25, KeldagrimStalls.delay(Objects.GEM_STALL_6162, 50))
        Assertions.assertEquals(8, KeldagrimStalls.delay(Objects.BAKERY_STALL_6163, 4))
        Assertions.assertEquals(50, KeldagrimStalls.delay(Objects.GEM_STALL_34385, 50))
        Assertions.assertEquals(27.0, KeldagrimStalls.experience(player, Objects.SILVER_STALL_6164, 54.0))
        Assertions.assertEquals(32.0, KeldagrimStalls.experience(player, Objects.BAKERY_STALL_6163, 16.0))
        Assertions.assertTrue(StallGuards.watchers(Stall.GEM_STALL).any { NPCs.BLACK_GUARD_2130 in it })
    }

    @Test fun dorgeshKaanChests() {
        Assertions.assertEquals(DorgeshKaanChests.Chest.RICH, DorgeshKaanChests.Chest.of(Objects.CHEST_22682))
        Assertions.assertEquals(0.5, DorgeshKaanChests.successChance(52, 52))
        Assertions.assertEquals(0.95, DorgeshKaanChests.successChance(99, 52))
    }

    @Test fun fungicideSprayCounts() {
        Assertions.assertEquals(Items.FUNGICIDE_SPRAY_9_7422, Zygomites.afterUse(Items.FUNGICIDE_SPRAY_10_7421))
        Assertions.assertEquals(Items.FUNGICIDE_SPRAY_0_7431, Zygomites.afterUse(Items.FUNGICIDE_SPRAY_1_7430))
        Assertions.assertEquals(Items.FUNGICIDE_SPRAY_0_7431, Zygomites.afterUse(Items.FUNGICIDE_SPRAY_0_7431))
        Assertions.assertEquals(11, Zygomites.SPRAYS.size)
    }

    @Test fun slayerBellReachesThreeTiles() {
        val wall = Molanisks.WALLS[0]
        Assertions.assertTrue(Molanisks.reach(wall, wall.transform(3, -3, 0)))
        Assertions.assertFalse(Molanisks.reach(wall, wall.transform(4, 0, 0)))
        Assertions.assertEquals(10, Molanisks.WALLS.size)
        Assertions.assertEquals(6019, Molanisks.jumpAnim(0))
    }

    @Test fun ooglogRockPassage() {
        Assertions.assertEquals(Location.create(2597, 2869, 0), RockPassageShortcut.across(Location.create(2597, 2871, 0)))
        Assertions.assertEquals(Location.create(2595, 2871, 0), RockPassageShortcut.across(Location.create(2594, 2869, 0)))
    }
}
