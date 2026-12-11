package core.live

import TestUtils
import core.game.container.impl.EquipmentContainer
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.LiveMap
import platform.live.Profiles

/** The website's live map: five minutes behind for everything, and a private bank keeps the worn items and backpack off it. */
class LiveMapTest {
    init { TestUtils.preTestSetup() }

    @Test
    fun aPositionAndThePanelsAreServedFiveMinutesAfterTheyHappened() {
        TestUtils.getMockPlayer("mapwalker").use { p ->
            val t0 = 10_000_000_000L
            // Given a character sampled at one tile with a lobster in its pack, then at another with two
            p.location = Location.create(3222, 3218, 0)
            p.inventory.add(Item(379, 1))
            LiveMap.tick(listOf(p), t0)
            p.location = Location.create(3230, 3230, 0)
            p.inventory.add(Item(379, 1))
            LiveMap.tick(listOf(p), t0 + LiveMap.PANEL_MS)
            // When the map is asked a moment before five minutes have passed: nothing yet
            assertEquals(emptyList<Any>(), LiveMap.players(t0 + LiveMap.DELAY_MS - 1)["frames"])
            assertNull(LiveMap.player("mapwalker", t0 + LiveMap.DELAY_MS - 1))
            // Then five minutes on, the first tile and the one lobster, and never the later ones
            val at = LiveMap.players(t0 + LiveMap.DELAY_MS + 1)
            val frames = at["frames"] as List<*>
            assertEquals(1, frames.size)
            val frame = frames[0] as Map<*, *>
            assertTrue((frame["t"] as Long) <= t0 + 1, "served no sooner than five minutes after it happened")
            assertEquals(listOf(0, 3222, 3218, 0), (frame["p"] as List<*>)[0])
            assertEquals("mapwalker", ((at["players"] as List<*>)[0] as Map<*, *>)["n"])
            assertEquals(1, (LiveMap.player("mapwalker", t0 + LiveMap.DELAY_MS + 1)!!["inventory"] as List<*>).size)
            // And the later sample once its own five minutes are up
            val later = LiveMap.players(t0 + LiveMap.PANEL_MS + LiveMap.DELAY_MS)["frames"] as List<*>
            assertEquals(listOf(0, 3230, 3230, 0), ((later.last() as Map<*, *>)["p"] as List<*>)[0])
        }
    }

    @Test
    fun theRosterHasEveryonePastTheDrawnCap() {
        TestUtils.getMockPlayer("mapdrawn").use { a ->
            TestUtils.getMockPlayer("mappast").use { b ->
                val t0 = 30_000_000_000L
                // Given two characters online and room to draw one
                a.location = Location.create(3222, 3218, 0)
                b.location = Location.create(3093, 3243, 0)
                LiveMap.tick(listOf(a, b), t0, max = 1)
                // When the map is asked five minutes on
                val at = LiveMap.players(t0 + LiveMap.DELAY_MS)
                // Then one is drawn in the frame, and the roster has both where they stand
                val frame = (at["frames"] as List<*>).last() as Map<*, *>
                assertEquals(1, (frame["p"] as List<*>).size)
                val roster = (at["roster"] as List<*>).map { it as List<*> }.associate { it[0] to it.drop(1) }
                assertEquals(listOf(3222, 3218, 0), roster["mapdrawn"])
                assertEquals(listOf(3093, 3243, 0), roster["mappast"])
            }
        }
    }

    @Test
    fun aCharacterThatKeepsItsBankPrivateShowsItsSkillsOnly() {
        TestUtils.getMockPlayer("mapprivate").use { p ->
            val t0 = 20_000_000_000L
            // Given a character wearing a cape with a lobster in its pack, who keeps its bank private
            p.equipment.replace(Item(1007), EquipmentContainer.SLOT_CAPE)
            p.inventory.add(Item(379, 1))
            p.setAttribute(Profiles.BANK_PRIVATE, true)
            LiveMap.tick(listOf(p), t0)
            // When its panels are asked for five minutes on
            val d = LiveMap.player("mapprivate", t0 + LiveMap.DELAY_MS)!!
            // Then the skills are there and neither the worn items nor the backpack
            assertTrue((d["skills"] as Map<*, *>).containsKey("Attack"))
            assertEquals(true, d["private"])
            assertFalse(d.containsKey("worn") || d.containsKey("inventory"))
            // And the same character with its bank public shows both
            p.setAttribute(Profiles.BANK_PRIVATE, false)
            LiveMap.tick(listOf(p), t0 + LiveMap.PANEL_MS)
            val open = LiveMap.player("mapprivate", t0 + LiveMap.DELAY_MS)!!
            assertEquals(1007, ((open["worn"] as Map<*, *>)["cape"] as Map<*, *>)["id"])
            assertEquals(379, ((open["inventory"] as List<*>)[0] as Map<*, *>)["id"])
        }
    }
}
