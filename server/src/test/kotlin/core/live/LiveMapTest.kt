package core.live

import TestUtils
import core.game.container.impl.EquipmentContainer
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.HitMark
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.LiveMap
import platform.live.Profiles

/** The website's live map: every tick as a client saw it, five minutes behind, for the area a viewer looks at; and a
 *  private bank keeps the worn items and backpack off it. */
class LiveMapTest {
    init { TestUtils.preTestSetup() }

    private fun at(t: Long, area: LiveMap.Area?, after: Long = 0) = JSONValue.parse(LiveMap.players(area, after, at = t)) as Map<*, *>
    private fun frames(d: Map<*, *>) = (d["frames"] as List<*>).map { it as Map<*, *> }
    private fun entities(f: Map<*, *>) = (f["e"] as List<*>).map { it as Map<*, *> }

    @Test
    fun whatEachTickShowedIsServedFiveMinutesLaterForTheAreaAsked() {
        LiveMap.clear()
        TestUtils.getMockPlayer("mapwalker").use { p ->
            val t0 = 10_000_000_000L
            val here = LiveMap.Area(3200, 3200, 3250, 3250, null)
            // Given a character standing a tick, then stepping east swinging an axe and taking a hit
            p.location = Location.create(3222, 3218, 0)
            p.inventory.add(Item(379, 1))
            LiveMap.tick(listOf(p), t0, npcs = emptyList())
            p.updateMasks.reset()
            p.location = Location.create(3223, 3218, 0)
            p.animate(Animation(879))
            p.updateMasks.register(EntityFlag.PrimaryHit, HitMark(3, 1, p))
            LiveMap.tick(listOf(p), t0 + 600, npcs = emptyList())
            p.updateMasks.reset()
            // When the map is asked a moment before five minutes have passed: nothing yet
            assertEquals(emptyList<Any>(), frames(at(t0 + LiveMap.DELAY_MS - 1, here)))
            assertNull(LiveMap.player("mapwalker", t0 + LiveMap.DELAY_MS - 1))
            // Then five minutes on: first the character whole where it stood, with its row
            val d = at(t0 + LiveMap.DELAY_MS + 600, here)
            val (first, second) = frames(d)
            assertEquals(1L, first["full"]); assertEquals(t0, first["t"])
            assertEquals(3222L, entities(first)[0]["x"])
            assertEquals("mapwalker", ((d["players"] as List<*>)[0] as Map<*, *>)["n"])
            // and on the next tick the step, the swing and the hit
            val step = entities(second)[0]
            assertEquals(3223L, step["x"]); assertEquals(879L, step["anim"])
            assertEquals(3L, ((step["hits"] as List<*>)[0] as Map<*, *>)["damage"])
            assertEquals(1, (LiveMap.player("mapwalker", t0 + LiveMap.DELAY_MS + 1)!!["inventory"] as List<*>).size)
            // And a viewer looking elsewhere gets no frames of it, though the roster has it
            val away = at(t0 + LiveMap.DELAY_MS + 600, LiveMap.Area(3000, 3000, 3050, 3050, null))
            assertTrue(frames(away).all { entities(it).isEmpty() })
            assertEquals(listOf("mapwalker", 3223L, 3218L, 0L), (away["roster"] as List<*>)[0])
            // nor once it has those frames: the next answer starts after the last tick it was sent
            assertTrue(frames(at(t0 + LiveMap.DELAY_MS + 600, here, after = d["end"] as Long)).isEmpty())
        }
    }

    @Test
    fun aFollowedCharacterIsSentWhereverItIs() {
        LiveMap.clear()
        TestUtils.getMockPlayer("mapfollowed").use { a ->
            val t0 = 30_000_000_000L
            // Given a character far outside the box a viewer looks at, followed by it
            a.location = Location.create(3093, 3243, 0)
            LiveMap.tick(listOf(a), t0, npcs = emptyList())
            // When the map is asked five minutes on
            val d = at(t0 + LiveMap.DELAY_MS, LiveMap.Area(3200, 3200, 3250, 3250, "mapfollowed"))
            // Then it is in the frame all the same
            assertEquals("mapfollowed", entities(frames(d)[0])[0]["n"])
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
            LiveMap.tick(listOf(p), t0, npcs = emptyList())
            // When its panels are asked for five minutes on
            val d = LiveMap.player("mapprivate", t0 + LiveMap.DELAY_MS)!!
            // Then the skills are there and neither the worn items nor the backpack
            assertTrue((d["skills"] as Map<*, *>).containsKey("Attack"))
            assertEquals(true, d["private"])
            assertFalse(d.containsKey("worn") || d.containsKey("inventory"))
            // And the same character with its bank public shows both
            p.setAttribute(Profiles.BANK_PRIVATE, false)
            LiveMap.tick(listOf(p), t0 + LiveMap.PANEL_MS, npcs = emptyList())
            val open = LiveMap.player("mapprivate", t0 + LiveMap.DELAY_MS)!!
            assertEquals(1007, ((open["worn"] as Map<*, *>)["cape"] as Map<*, *>)["id"])
            assertEquals(379, ((open["inventory"] as List<*>)[0] as Map<*, *>)["id"])
        }
    }

    @Test
    fun aFamiliarsPackIsSentOnlyForABeastOfBurden() {
        content.skill.summoning.PackYakNPC().newInstance(null)
        content.skill.summoning.UnicornStallionNPC().newInstance(null)
        for ((pouch, carries, t0) in listOf(Triple(12093, true, 30_000_000_000L), Triple(12039, false, 40_000_000_000L))) TestUtils.getMockPlayer("mapfamiliar$pouch").use { p ->
            // Given a character with a pack yak (a beast of burden) or a unicorn stallion (none) out
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.SUMMONING, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.SUMMONING, 99)
            p.inventory.add(Item(pouch, 1)); p.familiarManager.summon(Item(pouch), false)
            LiveMap.tick(listOf(p), t0, npcs = emptyList())
            // Then its familiar comes with a pack, empty here, only when it is a beast of burden
            val f = LiveMap.player("mapfamiliar$pouch", t0 + LiveMap.DELAY_MS)!!["familiar"] as Map<*, *>
            if (carries) assertEquals(emptyList<Any>(), f["items"]) else assertNull(f["items"], "${f["name"]} has no pack")
        }
    }
}
