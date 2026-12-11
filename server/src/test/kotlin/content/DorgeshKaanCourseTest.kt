package content

import TestUtils
import content.data.Quests
import content.skill.agility.DorgeshKaanCourse
import content.skill.agility.DorgeshKaanCourse.Companion.OBSTACLES
import content.skill.agility.DorgeshKaanCourse.Companion.PYLONS
import content.skill.agility.TurgallDialogue
import core.api.getAttribute
import core.api.setAttribute
import core.api.setQuestStage
import core.game.global.action.SpecialLadders
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Dorgesh-Kaan agility course (DorgeshKaanCourse) and Turgall's parts (TurgallDialogue). */
class DorgeshKaanCourseTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            DorgeshKaanCourse().defineListeners()
            Region.load(RegionManager.forId(Location(2720, 5216, 3).regionId))
            Region.load(RegionManager.forId(Location(2720, 5250, 3).regionId))
        }
    }

    private val course = DorgeshKaanCourse()

    /** The route there by the obstacles: one of each pair of swinging cables. */
    private val route = listOf(0, 1, 3, 4, 6, 7, 8, 9).map { OBSTACLES[it] }

    private fun runner(name: String) = TestUtils.getMockPlayer(name).also {
        for (s in listOf(Skills.AGILITY, Skills.RANGE, Skills.STRENGTH, Skills.HITPOINTS)) { it.skills.setStaticLevel(s, 80); it.skills.setLevel(s, 80) }
        it.skills.lifepoints = 80
    }

    private fun waitFor(p: Player, at: Location) {
        for (t in 1..40) { if (p.location == at && !p.locks.isMovementLocked) return; TestUtils.advanceTicks(1, false) }
    }

    @Test fun theCourseWaitsForDeathToTheDorgeshuun() {
        runner("dka-quest").use { p ->
            assertFalse(course.mayUse(p), "70 Agility alone")
            setQuestStage(p, Quests.DEATH_TO_THE_DORGESHUUN, 100)
            assertTrue(course.mayUse(p), "the quest done")
        }
    }

    @Test fun everyEndAndPylonSideCanBeStoodOnAndEveryObstacleIsOnTheMap() {
        for (o in OBSTACLES) {
            for (end in listOf(o.a, o.b)) assertTrue(RegionManager.isTeleportPermitted(end), "$end can be stood on")
            for (at in o.at) assertEquals(o.id, RegionManager.getObject(at.x, at.y, at.z, o.id)?.id, "${o.id} at $at")
        }
        for (p in PYLONS) for (end in listOf(p.a, p.b)) assertTrue(RegionManager.isTeleportPermitted(end), "$end can be stood on")
    }

    @Test fun theObstaclesThereGiveTheirAgilityAndReachTheOldPowerStation() {
        runner("dka-lap").use { p ->
            p.location = route.first().a
            val xp = p.skills.getExperience(Skills.AGILITY)
            for (o in route) {
                course.cross(p, o, forward = true, fails = false)
                waitFor(p, o.b)
                assertEquals(o.b, p.location, "across ${o.id} at ${o.at.first()}")
            }
            assertEquals(159.0, p.skills.getExperience(Skills.AGILITY) - xp, 0.01, "the obstacles one way (the 2009 page's 318 there and back)")
            assertEquals(DorgeshKaanCourse.AGILITY, getAttribute(p, DorgeshKaanCourse.ATTR_ARRIVED, ""))
        }
    }

    @Test fun theTunnelBreaksADelicatePartAndAFallBreaksEverything() {
        runner("dka-break").use { p ->
            val tunnel = OBSTACLES.first { it.kind == DorgeshKaanCourse.Kind.TUNNEL }
            p.location = tunnel.a
            p.inventory.add(Item(Items.FUSE_10985))
            course.cross(p, tunnel, forward = true, fails = false)
            assertEquals(1, p.inventory.getAmount(Items.FUSE_10986), "the fuse is broken")
            val cable = OBSTACLES.first()
            p.location = cable.a
            p.inventory.add(Item(Items.COG_10983))
            course.cross(p, cable, forward = true, fails = true)
            TestUtils.advanceTicks(10, false)
            assertEquals(0, p.location.z, "on the cavern floor")
            assertTrue(RegionManager.isTeleportPermitted(p.location))
            assertEquals(1, p.inventory.getAmount(Items.COG_10984), "the cog is broken")
            assertEquals(70, p.skills.lifepoints, "a fall hits 10")
        }
    }

    @Test fun grapplesGiveAgilityAndRangedAndAHeavyPartFalls() {
        runner("dka-grapple").use { p ->
            p.location = PYLONS.first().a
            val agility = p.skills.getExperience(Skills.AGILITY)
            val ranged = p.skills.getExperience(Skills.RANGE)
            course.grapple(p, PYLONS.first(), forward = true, fails = false)
            TestUtils.advanceTicks(6, false)
            assertEquals(PYLONS.first().b, p.location)
            assertEquals(18.0, p.skills.getExperience(Skills.AGILITY) - agility, 0.01)
            assertEquals(18.0, p.skills.getExperience(Skills.RANGE) - ranged, 0.01)
        }
    }

    @Test fun turgallPaysTheRoutesBonusAndAsksAgain() {
        runner("dka-pay").use { p ->
            val agility = p.skills.getExperience(Skills.AGILITY)
            val ranged = p.skills.getExperience(Skills.RANGE)
            setAttribute(p, DorgeshKaanCourse.ATTR_OUT, DorgeshKaanCourse.AGILITY)
            TurgallDialogue.paid(p, Items.COG_10983)
            assertEquals(2432.0, p.skills.getExperience(Skills.AGILITY) - agility, 0.01, "obstacles both ways")
            setAttribute(p, DorgeshKaanCourse.ATTR_OUT, DorgeshKaanCourse.AGILITY)
            TurgallDialogue.paid(p, Items.FUSE_10985)
            assertEquals(2432.0 + 1216.0, p.skills.getExperience(Skills.AGILITY) - agility, 0.01, "half for one of each")
            assertEquals(571.0, p.skills.getExperience(Skills.RANGE) - ranged, 0.01)
            assertTrue(TurgallDialogue.request(p, DorgeshKaanCourse.HEAVY) in DorgeshKaanCourse.HEAVY)
        }
    }

    @Test fun theCoursesStairsAndLadderLeadToFloorsYouCanStandOn() {
        for (from in listOf(Location(2716, 5241, 0), Location(2719, 5241, 3), Location(2702, 5196, 3), Location(2702, 5195, 2), Location(2742, 5237, 3), Location(2742, 5238, 2))) {
            val to = SpecialLadders.getDestination(from)
            assertTrue(to != null && RegionManager.isTeleportPermitted(to), "$from leads to $to")
        }
        assertTrue(RegionManager.isTeleportPermitted(Location(2741, 5241, 2)), "Turgall's tile")
    }
}
