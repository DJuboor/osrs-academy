package content

import TestUtils
import content.event.random.Beekeeper
import content.event.random.EvilTwin
import content.event.random.InstancedRandomEventBorders
import content.event.random.MIME_SUCCESS_COUNT
import content.event.random.MimeActivity
import content.event.random.MimeInterface
import content.event.random.Pinball
import content.event.random.RandomEventInstance
import core.api.*
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The r-events puzzles played through their own rules: the score, the hive, the claw, and what each pays. */
class RandomEventsPlayTest {
    companion object { init { TestUtils.preTestSetup(); ClassScanner.loadContentInterface(InstancedRandomEventBorders()) } }

    private val posts = listOf(15001 to Location.create(1967, 5046, 0), 15003 to Location.create(1969, 5049, 0),
        15005 to Location.create(1972, 5050, 0), 15007 to Location.create(1975, 5049, 0), 15009 to Location.create(1977, 5046, 0))

    @Test fun pinballCountsTheLitPostResetsOnAWrongOneAndPaysGemsAtTen() {
        TestUtils.getMockPlayer("pinballplay").use { p ->
            setAttribute(p, Pinball.ATTR_SCORE, 0)
            setAttribute(p, "pinball:lit", 2)
            Pinball.tag(p, Scenery(posts[2].first - 1, posts[2].second))
            Assertions.assertEquals(1, getAttribute(p, Pinball.ATTR_SCORE, 0), "the glowing post scores")
            val lit = getAttribute(p, "pinball:lit", -1)
            Assertions.assertNotEquals(2, lit, "the rings move to another post")
            val wrong = (0 until 5).first { it != lit }
            Pinball.tag(p, Scenery(posts[wrong].first, posts[wrong].second))
            Assertions.assertEquals(0, getAttribute(p, Pinball.ATTR_SCORE, 0), "a dark post resets the score")

            Pinball.exit(p)
            Assertions.assertEquals(0, getAttribute(p, Pinball.ATTR_SCORE, 0), "the trolls send a player back below ten")
            Assertions.assertEquals(28, freeSlots(p), "and pays nothing")

            setAttribute(p, Pinball.ATTR_SCORE, 10)
            Pinball.exit(p)
            val gems = intArrayOf(Items.SAPPHIRE_1608, Items.EMERALD_1606, Items.RUBY_1604, Items.DIAMOND_1602).sumOf { amountInInventory(p, it) }
            Assertions.assertTrue(gems in 2..5, "noted gems for ten points: $gems")
        }
    }

    @Test fun theHiveBuildsOnlyWithEveryPartInPlaceAndTheSixthMissBringsTheBees() {
        TestUtils.getMockPlayer("beekeeperplay").use { p ->
            val right = Beekeeper.TARGET.map { intArrayOf(it.first, it.second) }.toTypedArray()
            setAttribute(p, Beekeeper.ATTR_POS, right.map { it.copyOf() }.toTypedArray())
            setAttribute(p, Beekeeper.ATTR_FAILS, 0)
            Beekeeper.button(p, 3) // Build
            Assertions.assertEquals(0, getAttribute(p, Beekeeper.ATTR_FAILS, 0), "the example's stack is right")

            // stacked by eye with small gaps, as players do, is right too; a part under the one below it is not
            val gaps = right.map { it.copyOf() }.toTypedArray().also { it[0][1] -= 3 * Beekeeper.STEP; it[1][1] -= 2 * Beekeeper.STEP; it[2][1] -= Beekeeper.STEP }
            Assertions.assertTrue(Beekeeper.stacked(gaps), "small gaps between the parts are fine")
            Assertions.assertFalse(Beekeeper.stacked(gaps.also { it[0][1] -= 2 * Beekeeper.STEP }), "a roof floating far above is not")
            Assertions.assertFalse(Beekeeper.stacked(right.map { it.copyOf() }.toTypedArray().also { it[2][0] += 2 * Beekeeper.STEP }), "a part off to the side is not")
            val swapped = right.map { it.copyOf() }.toTypedArray().also { it[0][1] = right[3][1] + 64; it[3][1] = right[0][1] }
            Assertions.assertFalse(Beekeeper.stacked(swapped), "parts in the wrong order are not")
            val wrong = right.map { it.copyOf() }.toTypedArray().also { it[3][1] -= 2 * Beekeeper.STEP }
            setAttribute(p, Beekeeper.ATTR_POS, wrong)
            repeat(5) { Beekeeper.button(p, 3) }
            Assertions.assertEquals(5, getAttribute(p, Beekeeper.ATTR_FAILS, 0), "a part out of place is a miss")

            setAttribute(p, Beekeeper.ATTR_SEL, -1)
            Beekeeper.button(p, 2) // an arrow with nothing picked up moves nothing
            Assertions.assertEquals(right[3][1] - 2 * Beekeeper.STEP, wrong[3][1])
            Beekeeper.button(p, 12) // a click on any part picks up the next one, roof first, whichever box the client reports
            Assertions.assertEquals(0, getAttribute(p, Beekeeper.ATTR_SEL, -1))
            Beekeeper.button(p, 10); Beekeeper.button(p, 11)
            Assertions.assertEquals(2, getAttribute(p, Beekeeper.ATTR_SEL, -1))
            Beekeeper.button(p, 10); Beekeeper.button(p, 2); Beekeeper.button(p, 2) // the bottom part, down twice
            Assertions.assertEquals(right[3][1], (getAttribute<Array<IntArray>?>(p, Beekeeper.ATTR_POS, null)!!)[3][1], "back in place")
            Beekeeper.button(p, 2) // below its place its box would cover the arrows
            Assertions.assertEquals(right[3][1], (getAttribute<Array<IntArray>?>(p, Beekeeper.ATTR_POS, null)!!)[3][1], "no lower")
            Beekeeper.button(p, 13) // after the bottom part, the roof again
            Assertions.assertEquals(0, getAttribute(p, Beekeeper.ATTR_SEL, -1))

            Beekeeper.reward(p)
            Assertions.assertTrue(amountInInventory(p, 1780) in 1..28, "noted flax")
        }
    }

    /** Jumbled parts start apart, above the arrows, a whole number of steps from their place, never already built. */
    @Test fun theJumbledPartsCanAllBeMovedHome() {
        repeat(50) {
            val pos = Beekeeper.jumble()
            for (i in 0 until 4) {
                Assertions.assertEquals(0, (pos[i][0] - Beekeeper.TARGET[i].first) % Beekeeper.STEP)
                Assertions.assertEquals(0, (pos[i][1] - Beekeeper.TARGET[i].second) % Beekeeper.STEP)
                Assertions.assertTrue(pos[i][0] >= 0 && pos[i][1] >= 0)
            }
            Assertions.assertTrue((0 until 4).any { pos[it][0] != Beekeeper.TARGET[it].first || pos[it][1] != Beekeeper.TARGET[it].second })
        }
    }

    /** A player the bee keeper still holds goes back where they were taken from at login, not to the field. */
    @Test fun theBeeKeeperLetsAHeldPlayerGoAtLogin() {
        Assertions.assertTrue(content.event.random.RandomEvents.nonSkillList.contains(content.event.random.RandomEvents.BEEKEEPER), "given again")
        TestUtils.getMockPlayer("beekeeperheld").use { p ->
            val home = Location.create(3222, 3218, 0)
            setAttribute(p, "/save:original-loc", home)
            RandomEventInstance.makeMandatory(p, content.event.random.RandomEvents.BEEKEEPER)
            RandomEventInstance.recapture(p)
            Assertions.assertNull(getAttribute<String?>(p, RandomEventInstance.MANDATORY, null), "no longer held")
            Assertions.assertNull(getAttribute<Location?>(p, "/save:original-loc", null), "sent back")
            Assertions.assertNull(RandomEventInstance.region(p), "no field copy")
        }
    }

    /** The door stands on the last tile of Molly's room: from there a briefed player goes through to the claw, and back once the twin is caught. */
    @Test fun mollysDoorLetsABriefedPlayerThrough() {
        TestUtils.getMockPlayer("eviltwindoor").use { p ->
            p.location = EvilTwin.enter(p, 4)
            val region = RandomEventInstance.region(p)!!
            val base = region.baseLocation
            fun at(l: Location) = l.x - base.x + 1856 to l.y - base.y + 5120
            fun tile(x: Int, y: Int) = base.transform(x - 1856, y - 5120, 0)
            Assertions.assertEquals(EvilTwin.DOOR, getScenery(tile(1864, 5137))?.id)
            p.location = tile(1864, 5137)
            EvilTwin.setState(p, 1)
            EvilTwin.door(p)
            Assertions.assertEquals(1865 to 5137, at(p.properties.teleportLocation ?: p.location), "through to the claw")
            p.location = p.properties.teleportLocation
            EvilTwin.setState(p, 2)
            EvilTwin.door(p)
            Assertions.assertEquals(1864 to 5137, at(p.properties.teleportLocation), "and back to Molly")
            // no suspect starts walled in, where the claw's catch is put
            val suspects = region.NPCs.filter { it.id in 3852..3871 }
            Assertions.assertEquals(5, suspects.size)
            for (n in suspects) Assertions.assertFalse(RegionManager.isClipped(n.location), "a suspect starts at ${at(n.location)}")
            EvilTwin.leave(p)
        }
    }

    @Test fun mollyPaysNotedUncutGemsForHerSister() {
        TestUtils.getMockPlayer("eviltwinplay").use { p ->
            setAttribute(p, EvilTwin.ATTR_LOOK, 4)
            Assertions.assertEquals(org.rs09.consts.NPCs.SUSPECT_3852 + 4, EvilTwin.suspectFor(EvilTwin.look(p)))
            EvilTwin.succeed(p)
            val gems = intArrayOf(1624, 1622, 1620, 1618).sumOf { amountInInventory(p, it) }
            Assertions.assertTrue(gems in 1..6, "noted uncut gems: $gems")
            Assertions.assertEquals(0, EvilTwin.state(p), "the event's state is cleared")
        }
    }

    /**
     * The claw's panel: its arrows move the claw as seen from the panel (the player north of the pen, looking south over
     * it), not by the compass, which worked backwards; and the panel, a walkable side panel, goes when the event ends.
     */
    @Test fun theClawsArrowsGoTheWayTheyPointFromThePanelAndThePanelCloses() {
        TestUtils.getMockPlayer("eviltwinclaw").use { p ->
            p.location = EvilTwin.enter(p, 4)
            EvilTwin.setState(p, 1)
            EvilTwin.openPanel(p)
            Assertions.assertEquals(EvilTwin.IFACE, p.interfaceManager.singleTab?.id, "the panel is the side panel")
            fun claw() = getAttribute(p, "eviltwin:claw", intArrayOf(0, 0)).let { it[0] to it[1] }
            // the claw and the red mark under it (both the room's scenery) are on the claw's tile, and nowhere else
            val base = RandomEventInstance.region(p)!!.baseLocation
            fun tiles(id: Int) = (1865..1875).flatMap { cx -> (5123..5133).map { cy -> cx to cy } }
                .filter { (cx, cy) -> RegionManager.getObject(base.x + (cx and 63), base.y + (cy and 63), 0, id) != null }
            fun together(step: String) { for (id in intArrayOf(14976, 14977)) Assertions.assertEquals(listOf(claw()), tiles(id), "$step: $id") }
            together("at rest")
            val rest = claw()
            EvilTwin.button(p, 31); together("left from the rest")
            Assertions.assertEquals(rest.first + 1 to rest.second, claw(), "one tile, not a slant")
            EvilTwin.button(p, 32); together("and back")
            Assertions.assertEquals(rest, claw())
            EvilTwin.button(p, 29) // into the pen from the claw's rest
            together("into the pen")
            val (x, y) = claw()
            EvilTwin.button(p, 29) // up: away from the panel
            Assertions.assertEquals(x to y - 1, claw())
            EvilTwin.button(p, 31) // left: the player's left, east
            Assertions.assertEquals(x + 1 to y - 1, claw())
            EvilTwin.button(p, 30); EvilTwin.button(p, 32) // down and right bring it back
            Assertions.assertEquals(x to y, claw())
            repeat(15) { EvilTwin.button(p, 32) }
            together("against the wall")
            EvilTwin.succeed(p)
            Assertions.assertNull(p.interfaceManager.singleTab, "the panel closed with the event")
        }
    }

    /** The mime performs only once a newcomer stands on the stage; only a round's first pick counts, and a right pick never
     *  carries over: a wrong pick, or none, doesn't count, and four right copies send the player home. */
    @Test fun theMimeWaitsForThePlayerOnStageAndOnlyRightCopiesCount() {
        val mime = MimeActivity()
        TestUtils.getMockPlayer("mimeplay").use { p ->
            content.event.random.lastEmote = 0
            mime.configure()
            TestUtils.advanceTicks(8, false)
            Assertions.assertEquals(0, content.event.random.lastEmote, "nobody on stage: the mime waits")

            setAttribute(p, "/save:original-loc", Location.create(3222, 3218, 0))
            mime.areaEnter(p)
            var t = 0
            while (content.event.random.lastEmote == 0 && t++ < 30) TestUtils.advanceTicks(1, false)
            Assertions.assertEquals(mime.activeLocation, p.location, "the player stands on the stage before the mime's first emote")

            val iface = MimeInterface()
            fun button(right: Boolean) = MimeActivity.MimeEmote.values().first { (it.anim == content.event.random.lastEmote) == right }.buttonId
            fun waitFor(open: Boolean) { var n = 0; while ((p.interfaceManager.opened?.id == 188) != open && n++ < 40) TestUtils.advanceTicks(1, false) }
            fun round(pick: List<Boolean>): Int {
                waitFor(true)
                pick.forEach { iface.handle(p, null, 0, button(it), -1, -1) }
                waitFor(false)
                TestUtils.advanceTicks(12, false) // past the round's end
                return getAttribute(p, MIME_SUCCESS_COUNT, 0)
            }
            Assertions.assertEquals(0, round(listOf(false, true)), "a wrong pick fails the round; a second pick is not taken")
            Assertions.assertEquals(1, round(listOf(true)), "a right copy counts")
            Assertions.assertEquals(1, round(listOf(false)), "the right copy before doesn't carry over")
            Assertions.assertEquals(1, round(listOf()), "no pick, no count")
            Assertions.assertEquals(2, round(listOf(true)))
            Assertions.assertEquals(3, round(listOf(true)))
            Assertions.assertEquals(0, round(listOf(true)), "the fourth right copy ends the event")
            TestUtils.advanceTicks(6, false)
            Assertions.assertNull(getAttribute<Location?>(p, "/save:original-loc", null), "sent back home")
        }
    }
}
