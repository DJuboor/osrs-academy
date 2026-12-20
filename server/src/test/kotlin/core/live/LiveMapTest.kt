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
    fun doorChangesAloneReachTheMapOnlyAfterTheDelay() {
        LiveMap.clear()
        val t = 10_000_000_000L
        val castle = LiveMap.Area(2368, 3072, 2432, 3136, null)
        for ((i, doors) in listOf(0, 4, 4, 0).withIndex())
            LiveMap.tick(emptyList(), t + 600L * i, emptyList(), doors)
        val start = t + LiveMap.DELAY_MS
        assertEquals(listOf(null, 4L), frames(at(start + 1200, castle)).map { it["doors"] })
        assertEquals(listOf(null, 4L, null), frames(at(start + 1800, castle)).map { it["doors"] })
    }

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

    /** Nobody finds a player in the Wilderness from the website, not even five minutes late. */
    @Test
    fun nobodyInTheWildernessIsOnTheMap() {
        LiveMap.clear()
        TestUtils.getMockPlayer("mapditch").use { p ->
            val t0 = 60_000_000_000L
            val world = LiveMap.Area(0, 0, 16383, 16383, "mapditch")
            val skeleton = core.game.node.entity.npc.NPC.create(90, Location.create(3093, 3526, 0)).also { it.isActive = true }
            // Given a character south of the ditch, then north of it beside a skeleton, then in the Wilderness's dungeon
            for ((at, l) in listOf(0L to Location.create(3093, 3520, 0), 600L to Location.create(3093, 3525, 0), LiveMap.KEY_MS to Location.create(3040, 10270, 0))) {
                p.location = l
                LiveMap.tick(listOf(p), t0 + at, npcs = listOf(skeleton))
            }
            // When the whole world is asked for, whoever is followed: it is shown up to the ditch and then gone
            val d = at(t0 + LiveMap.KEY_MS + LiveMap.DELAY_MS, world, after = t0 - 1)
            assertEquals(listOf(3520L), frames(d).flatMap { entities(it) }.map { it["y"] })
            assertEquals(listOf("mapditch"), frames(d)[1]["gone"])
            assertTrue(frames(d).all { (it["n"] as List<*>).isEmpty() }, "what it fights there would tell where it is")
            assertEquals(emptyList<Any>(), d["roster"])
            // nor are its worn items and backpack told from then on
            assertEquals("mapditch", LiveMap.player("mapditch", t0 + LiveMap.DELAY_MS)!!["n"])
            assertNull(LiveMap.player("mapditch", t0 + LiveMap.KEY_MS + LiveMap.DELAY_MS))
        }
    }

    /** With map_hide_wilderness on, whom the game itself flags as in the Wilderness (a Bounty Hunter crater) is off the
     *  map too; without it, only the zone's tiles hide. */
    @Test
    fun aWorldThatHidesTheWildernessHidesWhomTheGameFlagsThere() {
        TestUtils.getMockPlayer("mapcrater").use { p ->
            val world = LiveMap.Area(0, 0, 16383, 16383, null)
            // Given a character outside the zone that the game treats as in the Wilderness
            p.location = Location.create(3222, 3218, 0)
            p.skullManager.setWilderness(true)
            try {
                for ((t0, hide) in listOf(70_000_000_000L to false, 80_000_000_000L to true)) {
                    LiveMap.clear()
                    LiveMap.hideFlagged = { hide }
                    LiveMap.tick(listOf(p), t0, npcs = emptyList())
                    // When the whole world is asked for five minutes on: it is there only where the world does not hide it
                    val shown = frames(at(t0 + LiveMap.DELAY_MS, world)).flatMap { entities(it) }.map { it["n"] }
                    assertEquals(if (hide) emptyList() else listOf("mapcrater"), shown, "hide=$hide")
                }
            } finally {
                LiveMap.hideFlagged = { false }
                p.skullManager.setWilderness(false)
            }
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
    /** Snaps built on all cores (the render's threads) are the frames built one by one: a crowd and its NPCs walking,
     *  fighting each other, swinging and chatting for 30 ticks, the whole world's frames the same both ways. */
    @Test
    fun framesBuiltOnAllCoresAreTheOnesBuiltOneByOne() {
        val ps = (0 until 40).map { i -> TestUtils.getMockPlayer("mapcrowd$i").also { it.location = Location.create(3200 + i % 20, 3200 + i / 20, 0) } }
        val ns = (0 until 60).map { core.game.node.entity.npc.NPC(listOf(1, 2, 3, 41)[it % 4], Location.create(3200 + it % 30, 3220 + it / 30, 0)).also { n -> n.init() } }
        val t0 = 50_000_000_000L
        val start = (ps + ns).map { it.location }
        fun run(threads: Int): String {
            LiveMap.clear()
            core.game.world.update.RenderPass.threads = threads
            val rnd = kotlin.random.Random(4)
            (ps + ns).forEachIndexed { i, e -> e.location = start[i] }
            try {
                for (t in 0 until 30) {
                    for (e in ps + ns) {
                        e.location = e.location.transform(rnd.nextInt(-1, 2), rnd.nextInt(-1, 2), 0)
                        if (rnd.nextInt(4) == 0) e.animate(Animation(rnd.nextInt(800, 900)))
                        if (rnd.nextInt(6) == 0) e.updateMasks.register(EntityFlag.PrimaryHit, HitMark(rnd.nextInt(20), 1, e))
                        if (rnd.nextInt(8) == 0) e.updateMasks.register(EntityFlag.FaceEntity, if (rnd.nextBoolean()) ps.random(rnd) else ns.random(rnd))
                        if (rnd.nextInt(10) == 0) e.sendChat("hi ${rnd.nextInt(100)}")
                    }
                    LiveMap.tick(ps, t0 + t * 600L, npcs = ns)
                    (ps + ns).forEach { it.updateMasks.reset() }
                }
            } finally { core.game.world.update.RenderPass.threads = Runtime.getRuntime().availableProcessors() }
            return LiveMap.players(LiveMap.Area(3100, 3100, 3300, 3300, null), at = t0 + 30 * 600L + LiveMap.DELAY_MS)
        }
        try {
            val one = run(1)
            assertTrue(one.contains("mapcrowd7") && one.contains("\"#${ns[3].index}\""), "the crowd and its NPCs were captured")
            assertEquals(one, run(8))
        } finally {
            ns.forEach { it.clear() }
            ps.forEach { it.close() }
        }
    }
}
