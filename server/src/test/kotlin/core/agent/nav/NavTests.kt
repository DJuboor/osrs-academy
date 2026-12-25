package core.agent.nav

import MockPlayer
import TestUtils
import content.data.Quests
import content.scenery.DoorManagingPlugin
import content.scenery.LadderManagingPlugin
import core.api.sendMessage
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.OptionHandler
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.plugin.Plugin
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import java.util.concurrent.TimeUnit

import platform.agent.nav.Caps
import platform.agent.nav.Collision
import platform.agent.nav.Danger
import platform.agent.nav.EdgeKind
import platform.agent.nav.Leg
import platform.agent.nav.Nav
import platform.agent.nav.NavSnapshot
import platform.agent.nav.Plan
import platform.agent.nav.Planner
import platform.agent.nav.PlayerView
import platform.agent.nav.Req
import platform.agent.nav.TravelResult
import platform.agent.nav.cheb
import platform.agent.nav.key
import platform.agent.nav.keyLoc
import platform.agent.nav.keyX
import platform.agent.nav.keyY
import platform.agent.nav.keyZ
import platform.agent.nav.shownObject
import platform.agent.nav.tileKey
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class NavTests {
    companion object {
        init {
            TestUtils.preTestSetup()
            // handlers bind to an object's options when it is first used, so they are defined before anything is
            ClassScanner.definePlugins(DoorManagingPlugin(), LadderManagingPlugin(), content.area.draynor.DraynorManorPlugin())
            // a glider flight starts by talking to its pilot (travelFliesAGliderWithoutBeingAsked): Talk-to on an NPC
            content.npc.NPCTalkListener().defineListeners()
            // the Draynor Manor hall door refuses, as a locked door's own handler would; the manor's other doors of its
            // kind open
            SceneryDefinition.forId(11470).handlers["option:open"] = object : OptionHandler() {
                override fun newInstance(arg: Any?): Plugin<Any> = this
                override fun handle(player: Player, node: Node, option: String): Boolean {
                    if (node.location.x == hallDoor.x && node.location.y in hallDoor.y..hallDoor.y + 1) sendMessage(player, "The door is locked.")
                    else core.api.handleDoor(player, node as core.game.node.scenery.Scenery)
                    return true
                }
            }
            val rt = Runtime.getRuntime()
            System.gc()
            val before = rt.totalMemory() - rt.freeMemory()
            Nav.init()
            System.gc()
            println("nav: built in ${Nav.buildMillis} ms; map copy ${Nav.map!!.bytes / 1024 / 1024} MB; heap grew ${(rt.totalMemory() - rt.freeMemory() - before) / 1024 / 1024} MB")
        }

        val sailor = PlayerView(IntArray(24) { 1 }, mapOf(Quests.PIRATES_TREASURE to 100), 100, emptySet(), true)
        val hallDoor = Location(3109, 3357, 0) // Draynor Manor: the door from the hall toward the stairs
    }

    // the expansion cap only: the 600 ms wall-clock cap made results depend on how busy the machine was
    private fun plan(from: Location, to: Location, view: PlayerView = PlayerView.NOBODY, avoid: Set<String> = emptySet(), reach: Int = 0): Plan =
        Nav.planner!!.plan(from.key(), to.key(), reach, view, avoid, Caps(millis = 60_000))

    private fun crossings(p: Plan) = p.legs!!.filterIsInstance<Leg.Cross>().map { it.edge }

    @Test @Order(1) fun graphCoversTheWorld() {
        val g = Nav.graph!!
        println("nav: edges ${g.edges.size} by kind ${g.counts()}")
        g.notes.forEach { (k, v) -> println("nav:   $k: $v") }
        for (k in listOf(EdgeKind.DOOR, EdgeKind.STAIRS, EdgeKind.SHIP)) assertTrue((g.counts()[k] ?: 0) > 0, "no $k edges")
    }

    @Test @Order(1) fun aSnapshotPlansAsTheBuild() {
        fun temp() = java.io.File.createTempFile("nav", ".snapshot").apply { deleteOnExit() }
        val f = temp()
        NavSnapshot.write(f, "k", Nav.map!!, Nav.graph!!, Nav.released, Nav.preloaded)
        assertNull(NavSnapshot.read(f, "another key"), "read under another key")
        val s = NavSnapshot.read(f, "k")!!
        // saved again from what it read, the same bytes: every tile, edge and note came back as it was
        val again = temp()
        NavSnapshot.write(again, "k", s.map, s.graph, s.released, s.preloaded)
        assertTrue(f.readBytes().contentEquals(again.readBytes()), "the snapshot read back saves differently")
        // a file cut short or with a byte changed is no snapshot (a build), never an error
        val bytes = f.readBytes()
        val cut = temp().apply { writeBytes(bytes.copyOf(bytes.size / 2)) }
        assertNull(NavSnapshot.read(cut, "k"), "a file cut short read")
        for (at in listOf(bytes.size / 3, bytes.size - 12)) {
            val bad = temp().apply { writeBytes(bytes.copyOf().also { it[at] = (it[at].toInt() xor 0x5a).toByte() }) }
            assertNull(NavSnapshot.read(bad, "k"), "a file with byte $at changed read")
        }
        val loaded = Planner(s.map, s.graph)
        fun said(p: Plan) = listOf(p.cost, p.expansions, p.reason, p.blockers, p.avoided, p.locked, p.legs?.map { l ->
            when (l) { is Leg.Walk -> l.tiles.toList().toString(); is Leg.Cross -> l.edge.let { e -> "$e ${e.crossing} ${e.kind} ${e.cost} ${e.reqs} ${e.answer} ${e.scripted} ${e.ticks} ${e.then} ${e.press} ${e.pick} ${e.before != null}" } }
        }).toString()
        val lvl = { n: Int -> IntArray(24) { n } }
        val walker = PlayerView(lvl(99), emptyMap(), 1000, setOf(org.rs09.consts.Items.BATTERED_KEY_2887), true)
        // the trips of this class's hard cases: floors, ladders, ships, requirements met and not, traps, the dark, the
        // long walks that run out of tiles, and the ones with no route
        val trips = listOf(
            Triple(Location(3016, 3515, 0), Location(3026, 3507, 0), PlayerView(lvl(1), mapOf(Quests.BLACK_KNIGHTS_FORTRESS to 20), 100, emptySet(), true)) to 1,
            Triple(Location(3016, 3515, 0), Location(3031, 3507, 1), PlayerView(lvl(1), mapOf(Quests.BLACK_KNIGHTS_FORTRESS to 20), 100, emptySet(), true)) to 1,
            Triple(Location(2709, 3494, 0), Location(2709, 3497, 0), PlayerView(lvl(1), mapOf(Quests.ELEMENTAL_WORKSHOP_I to 3), 100, emptySet(), true)) to 0,
            Triple(Location(2709, 3494, 0), Location(2709, 3497, 0), PlayerView(lvl(1), mapOf(Quests.ELEMENTAL_WORKSHOP_I to 3), 100, setOf(org.rs09.consts.Items.BATTERED_KEY_2887), true)) to 0,
            Triple(content.quest.monkeymadness.MonkeyMadnessListeners.JAIL_CELL, Location(2765, 2798, 0), PlayerView.EVERYTHING) to 0,
            Triple(Location(2156, 3119, 0), content.boss.zulrah.ZulAndra.SHORE, PlayerView.NOBODY) to 0,
            Triple(Location(2965, 3380, 0), Location(3110, 3367, 2), PlayerView.NOBODY) to 0,
            Triple(Location(2965, 3380, 0), Location(3019, 9850, 0), PlayerView.NOBODY) to 4,
            Triple(Location(3222, 3218, 0), Location(3212, 3428, 0), PlayerView.NOBODY) to 0,
            Triple(Location(3027, 3218, 0), Location(2918, 3176, 0), sailor) to 0,
            Triple(Location(3027, 3218, 0), Location(2918, 3176, 0), PlayerView.NOBODY) to 0,
            Triple(Location(2478, 9678, 0), Location(2466, 9673, 0), PlayerView.NOBODY) to 0,
            Triple(Location(2606, 3093, 0), Location(3027, 3218, 0), PlayerView(lvl(1), mapOf(Quests.PIRATES_TREASURE to 100), 1000, emptySet(), true, combat = 3)) to 2,
            Triple(Location(3317, 9612, 0), Location(3428, 3537, 0), PlayerView(lvl(99), mapOf(Quests.THE_LOST_TRIBE to 100, Quests.PRIEST_IN_PERIL to 100), 1000, emptySet(), true, varbits = mapOf(532 to 11), lit = false)) to 0,
            Triple(Location(3169, 3175, 0), Location(3252, 9516, 2), PlayerView.EVERYTHING) to 1,
            Triple(Location(2369, 9718, 0), Location(2172, 4725, 1), PlayerView(lvl(1), mapOf(Quests.UNDERGROUND_PASS to 70), 0, emptySet(), true)) to 0,
            Triple(Location(3013, 3355, 0), Location(3650, 5084, 0), PlayerView.NOBODY) to 0,
            Triple(Location(2790, 2944, 0), Location(2790, 2910, 0), PlayerView(lvl(1), emptyMap(), 0, setOf(org.rs09.consts.Items.MACHETE_975), true)) to 0,
            Triple(Location(2790, 2944, 0), Location(2790, 2910, 0), PlayerView.NOBODY) to 0,
            Triple(Location(3487, 9237, 0), Location(3405, 2839, 1), PlayerView.NOBODY) to 0,
            Triple(Location(3296, 5273, 0), Location(2592, 3365, 0), PlayerView.NOBODY) to 1,
            Triple(Location(3360, 3400, 0), Location(2715, 9902, 0), walker) to 1,
            Triple(Location(3316, 3235, 0), Location(3082, 3510, 0), walker) to 1,
            Triple(Location(2336, 9656, 0), Location(2290, 3143, 0), PlayerView.EVERYTHING) to 1,
            Triple(Location(2654, 9767, 0), Location(2637, 9819, 0), PlayerView(lvl(1), emptyMap(), 0, emptySet(), true, blade = true)) to 1,
            Triple(Location(2654, 9767, 0), Location(2637, 9819, 0), PlayerView.NOBODY) to 1,
        )
        for ((trip, reach) in trips) {
            val (from, to, view) = trip
            val built = Nav.planner!!.plan(from.key(), to.key(), reach, view, caps = Caps(millis = 60_000))
            assertEquals(said(built), said(loaded.plan(from.key(), to.key(), reach, view, caps = Caps(millis = 60_000))), "$from to $to")
        }
    }

    @Test @Order(2) fun previewChecksBothRoutesAndBlocksWildernessTeleportLandings() {
        val from = Location(3221, 3219, 0)
        val goal = Location(3213, 3424, 0)
        val player = TestUtils.getMockPlayer("preview")
        player.location = from
        val spell = platform.agent.nav.Teleport("Varrock", goal, 12, { error("a preview cannot cast") })
        val (walk, best) = Nav.preview(player, goal, listOf(spell), true).join()
        assertTrue(walk.found && best.cost < walk.cost)
        assertTrue(crossings(walk).none { it.kind == EdgeKind.TELEPORT })
        assertEquals("Varrock", crossings(best).first().name)
        assertEquals(from, player.location)
        val wild = Location(3200, 3580, 0)
        val jump = platform.agent.nav.Teleport("Wild", wild, 1, { false })
        val restricted = Nav.planner!!.plan(from.key(), wild.key(), 0, PlayerView.NOBODY,
            caps = platform.agent.nav.Caps(100, 500, true), previewStarts = listOf(jump))
        assertFalse(restricted.found)
        assertTrue(Nav.planner!!.plan(from.key(), wild.key(), 0, PlayerView.NOBODY, previewStarts = listOf(jump)).found)
    }

    @Test @Order(2) fun theBlackKnightsFortressGrillAndCabbageHoleAreReachedAsIn2009() {
        // in the disguise past the guarded door: the grill through the first secret wall and the ladders, no meeting room;
        // the hole above the cauldron through the meeting room (answering its guard that you're going in anyway), its
        // ladder up and the second secret wall by the chaos altar
        val v = PlayerView(IntArray(24) { 1 }, mapOf(Quests.BLACK_KNIGHTS_FORTRESS to 20), 100, emptySet(), true)
        val grill = plan(Location(3016, 3515, 0), Location(3026, 3507, 0), v, reach = 1)
        assertTrue(grill.found && crossings(grill).none { it.click.id == 2338 }, "${grill.reason} ${grill.legs}")
        val hole = plan(Location(3016, 3515, 0), Location(3031, 3507, 1), v, reach = 1)
        assertTrue(hole.found, hole.reason)
        assertEquals("I don't care. I'm going in anyway.", crossings(hole).first { it.click.id == 2338 }.answer, "${hole.legs}")
        assertTrue(crossings(hole).any { it.click.id == 2341 && it.click.z == 1 }, "not through the second secret wall: ${hole.legs}")
    }

    @Test @Order(2) fun theElementalWorkshopWallTakesTheBatteredKeyInAndNoneOut() {
        val bare = PlayerView(IntArray(24) { 1 }, mapOf(Quests.ELEMENTAL_WORKSHOP_I to 3), 100, emptySet(), true)
        val keyed = PlayerView(IntArray(24) { 1 }, mapOf(Quests.ELEMENTAL_WORKSHOP_I to 3), 100, setOf(org.rs09.consts.Items.BATTERED_KEY_2887), true)
        val outside = Location(2709, 3494, 0); val inside = Location(2709, 3497, 0)
        val without = plan(outside, inside, bare)
        assertFalse(without.found, "in without the key: ${without.legs}")
        assertTrue(without.reason?.contains("a battered key") == true, without.reason)
        assertTrue(plan(outside, inside, keyed).found, "in with the key")
        assertTrue(plan(inside, outside, bare).found, "out needs no key")
    }

    @Test @Order(2) fun aCaughtPlayerWakesInsideTheMonkeyJailCell() {
        // the tile the guards put you back on: out of it only through the cell door, which takes a lock pick's turn
        val p = plan(content.quest.monkeymadness.MonkeyMadnessListeners.JAIL_CELL, Location(2765, 2798, 0), PlayerView.EVERYTHING)
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).any { it.click.id == content.quest.monkeymadness.MonkeyMadnessListeners.JAIL_DOOR }, "out of the cell without its door: ${p.legs}")
    }

    @Test @Order(2) fun zulAndraIsAWalkDownTheCoastFromPortTyras() {
        // OSRS's village (its map squares 8751 and 8495, ported where OSRS has them) meets 530's coast at y 3072
        val p = plan(Location(2156, 3119, 0), content.boss.zulrah.ZulAndra.SHORE)
        assertTrue(p.found, p.reason)
        assertTrue(p.legs!!.all { it is Leg.Walk }, "the walk needed a crossing: ${p.legs}")
    }

    @Test @Order(2) fun plansThroughDoorsAndUpFloors() {
        val p = plan(Location(2965, 3380, 0), Location(3110, 3367, 2))
        println("nav: Falador to Draynor Manor's top floor: $p")
        p.legs?.forEach { println("nav:     $it") }
        assertTrue(p.found, p.reason)
        val kinds = crossings(p).map { it.kind }
        assertTrue(EdgeKind.DOOR in kinds, "no door on $kinds")
        assertTrue(crossings(p).count { it.kind == EdgeKind.STAIRS } >= 2, "not up two floors: $kinds")
    }

    @Test @Order(3) fun plansOverABridgeAndDownALadder() {
        // east out of Lumbridge over the River Lum: the bridge's tiles are a floor up in the map data
        val bridge = plan(Location(3222, 3218, 0), Location(3259, 3228, 0))
        println("nav: Lumbridge over the bridge: $bridge")
        assertTrue(bridge.found, bridge.reason)
        assertTrue(bridge.legs!!.all { it is Leg.Walk }, "the bridge needed a crossing: ${bridge.legs}")
        // Falador to the Dwarven Mine under Ice Mountain: down a ladder to the underground, 6400 tiles north
        val mine = plan(Location(2965, 3380, 0), Location(3019, 9850, 0), reach = 4)
        println("nav: Falador to the Dwarven Mine: $mine")
        mine.legs?.forEach { println("nav:     $it") }
        assertTrue(mine.found, mine.reason)
        assertTrue(crossings(mine).any { it.name.contains("Ladder", true) }, "no ladder in ${crossings(mine)}")
    }

    @Test @Order(4) fun plansLongRoutesIncludingAShip() {
        val lumbridgeVarrock = plan(Location(3222, 3218, 0), Location(3212, 3428, 0))
        println("nav: Lumbridge to Varrock: $lumbridgeVarrock")
        assertTrue(lumbridgeVarrock.found, lumbridgeVarrock.reason)
        val p = plan(Location(3027, 3218, 0), Location(2918, 3176, 0), sailor)
        println("nav: Port Sarim to Karamja: $p")
        p.legs?.forEach { println("nav:     $it") }
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).any { it.kind == EdgeKind.SHIP })
    }

    @Test @Order(5) fun blockedRouteNamesItsRequirement() {
        val broke = PlayerView(IntArray(24) { 1 }, mapOf(Quests.PIRATES_TREASURE to 100), 0, emptySet(), true)
        val p = plan(Location(3027, 3218, 0), Location(2918, 3176, 0), broke)
        println("nav: Port Sarim to Karamja with no coins: $p")
        assertFalse(p.found)
        assertTrue("30 coins" in p.blockers, "blockers ${p.blockers}")
        assertTrue(p.reason!!.contains("30 coins"), p.reason)
    }

    @Test @Order(5) fun theUndergroundPassGridIsCrossedByHand() {
        // the inner stones trap, so a trip stops at the grid and says how to cross it; the edge columns stay walkable
        val p = plan(Location(2478, 9678, 0), Location(2466, 9673, 0))
        println("nav: across the Underground Pass grid: $p")
        assertFalse(p.found, "planned through the grid")
        assertTrue(p.blockers.any { "grid of stones" in it }, "blockers ${p.blockers}: ${p.reason}")
        assertTrue(plan(Location(2478, 9678, 0), Location(2476, 9680, 0)).found, "the east column is not walkable")
    }

    @Test @Order(5) fun aWeakPlayerGoesAroundWhiteWolfMountain() {
        // Yanille to Port Sarim: a level-3 account with the fare takes ships rather than walk through the wolves
        val weak = PlayerView(IntArray(24) { 1 }, mapOf(Quests.PIRATES_TREASURE to 100), 1000, emptySet(), true, combat = 3)
        val p = plan(Location(2606, 3093, 0), Location(3027, 3218, 0), weak, reach = 2)
        println("nav: Yanille to Port Sarim at level 3: $p ${p.legs!!.map { l -> if (l is Leg.Walk) "walk ${l.tiles.size} ${keyX(l.tiles.first())},${keyY(l.tiles.first())}->${keyX(l.tiles.last())},${keyY(l.tiles.last())}" else l.toString() }}")
        assertTrue(p.found, p.reason)
        val dangerous = p.legs!!.filterIsInstance<Leg.Walk>().sumOf { w -> w.tiles.count { Danger.step(keyX(it), keyY(it), keyZ(it), weak) > 1 } }
        assertEquals(0, dangerous, "walked $dangerous tiles of White Wolf Mountain: ${p.legs!!.map { l -> if (l is Leg.Walk) "walk ${l.tiles.size} from ${keyX(l.tiles.first())},${keyY(l.tiles.first())}" else l.toString() }}")
    }

    @Test @Order(5) fun anUnlitPlayerTakesTheShortestWayOutOfTheDark() {
        // Wanted!: from the Dorgesh-Kaan mine to the Slayer Tower, the lit plan went west through the Lumbridge Swamp
        // Caves; without a light the insects bite every other tick, so the unlit plan keeps its dark steps few
        val from = Location(3317, 9612, 0); val to = Location(3428, 3537, 0)
        val lit = PlayerView(IntArray(24) { 99 }, mapOf(Quests.THE_LOST_TRIBE to 100, Quests.PRIEST_IN_PERIL to 100), 1000, emptySet(), true, varbits = mapOf(532 to 11))
        val unlit = PlayerView(IntArray(24) { 99 }, mapOf(Quests.THE_LOST_TRIBE to 100, Quests.PRIEST_IN_PERIL to 100), 1000, emptySet(), true, varbits = mapOf(532 to 11), lit = false)
        val dark = { p: Plan -> p.legs!!.filterIsInstance<Leg.Walk>().sumOf { w -> w.tiles.count { core.game.world.map.zone.impl.DarkZone.isDark(keyX(it), keyY(it), keyZ(it)) } } }
        val a = plan(from, to, lit); val b = plan(from, to, unlit)
        assertTrue(a.found && b.found, "${a.reason} / ${b.reason}")
        println("nav: mine to Slayer Tower: lit ${dark(a)} dark tiles $a; unlit ${dark(b)} dark tiles $b")
        assertEquals(1, Danger.step(3161, 9546, 0, lit)); assertEquals(Danger.COST, Danger.step(3161, 9546, 0, unlit))
        assertTrue(dark(b) <= dark(a) && dark(b) < 120, "unlit ${dark(b)} dark tiles against lit ${dark(a)}")
    }

    @Test @Order(5) fun aSearchCappedOnTheDarkStillReturnsTheRouteItCanTake() {
        // Death to the Dorgeshuun: from the swamp to Juna, an unlit maxed account's search capped on the dark's step
        // cost while the every-requirement search found a route this account can take; the answer was no_route with
        // an empty reason
        val maxed = PlayerView(IntArray(24) { 99 }, Quests.values().associateWith { 100 }, 100_000, emptySet(), true, combat = 126,
            varbits = mapOf(532 to 11), swampRope = true, lit = false)
        val p = Nav.planner!!.plan(Location(3169, 3175, 0).key(), Location(3252, 9516, 2).key(), 1, maxed, caps = Caps(millis = 60_000))
        println("nav: swamp to Juna unlit: $p")
        assertTrue(p.found, "swamp to Juna: ${p.reason}")
    }

    @Test @Order(5) fun theMyrequesCellarLeadsOutOverTheInnsWall() {
        // Darkness of Hallowvale: from Veliaf in the cellar to the inn's bar, up the ladder and over the broken down wall
        val p = plan(Location(3494, 9628, 0), Location(3491, 3229, 0))
        assertTrue(p.found, p.reason)
        assertTrue(p.legs!!.any { "broken down wall" in it.toString() }, "$p")
    }

    @Test @Order(5) fun theSecondWorkshopsJunctionBoxIsUpTheStairs() {
        // Elemental Workshop II: from the hatch's landing to the junction box upstairs (the plan once climbed back to EW1)
        val p = plan(Location(1955, 5155, 2), Location(1942, 5152, 3))
        assertTrue(p.found, p.reason)
        assertTrue(p.legs!!.none { "1955,5155,2" in it.toString() } && p.legs!!.any { "-> 1948,5149,3" in it.toString() }, "${p.legs}")
    }

    @Test @Order(5) fun aPlanOnTheIceIsWholeSlides() {
        // the Land of Snow's first cavern: each step of the plan is a slide that stops where the next one starts (a plan
        // that turned mid-slide sent the walker past the turn and back, over and over)
        TestUtils.getMockPlayer("navice").use { p ->
            val room = content.quest.myths.LandOfSnow.room(1)
            p.location = room.start
            val pl = plan(room.start, room.door!!, PlayerView.of(p))
            assertTrue(pl.found, pl.reason)
            val tiles = pl.legs!!.filterIsInstance<Leg.Walk>().flatMap { it.tiles.toList() }.map { keyLoc(it) }.distinct()
            println("nav: the first cavern's slides: $tiles")
            assertEquals(room.door, tiles.last())
            for ((a, b) in tiles.zipWithNext()) {
                val d = Integer.signum(b.x - a.x) to Integer.signum(b.y - a.y)
                assertEquals(b, content.quest.myths.LandOfSnow.slideFor(p, a.x, a.y, a.z, d.first, d.second), "from $a in $tiles")
            }
        }
    }

    @Test @Order(5) fun plansThroughTheObservatoryDungeon() {
        // in at the north stairs, through the dungeon, up the south stairs (25429, "Climb up" in this cache) to the observatory
        val p = plan(Location(2457, 3186, 0), Location(2439, 3164, 0), reach = 1)
        println("nav: through the Observatory dungeon: $p")
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).any { it.click.id == 25429 }, "not up stairs 25429: ${crossings(p)}")
    }

    @Test @Order(5) fun crossesTheRiverSalve() {
        // Varrock's side to Canifis: down the Paterdomus trapdoor (closed: opened, then climbed) and out by the holy barrier
        val p = plan(Location(3390, 3480, 0), Location(3493, 3482, 0), reach = 2)
        println("nav: across the River Salve: $p")
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).any { it.then != null }, "not by the trapdoor: ${crossings(p)}")
    }

    @Test @Order(5) fun theEntranaBoatLandsWhereTheEngineSails() {
        // the Shortest Path table's Entrana boat docks on OSRS's deck (3048,3231,1); this engine's Ships lands on the quay
        val ships = Nav.graph!!.edges.filter { it.kind == EdgeKind.SHIP && it.click.option == "Take-boat" && it.click.y > 3300 }
        assertTrue(ships.isNotEmpty(), "no boat from Entrana")
        val sarim = content.travel.Ships.ENTRANA_TO_PORT_SARIM.location
        for (e in ships) assertEquals(Triple(sarim.x, sarim.y, sarim.z), Triple(keyX(e.to), keyY(e.to), keyZ(e.to)), "$e")
    }

    @Test @Order(5) fun importsAQuestStateForm() {
        // Zogre's barricade is a varbit form of object 6856: the row's Crushed barricade is kept, behind the varbit
        val e = Nav.graph!!.edges.firstOrNull { it.name == "Crushed barricade" }
        assertTrue(e != null, "no Crushed barricade edge")
        assertTrue(e!!.reqs.any { it is Req.Varbit }, "no varbit requirement: ${e.reqs}")
    }

    @Test @Order(5) fun aKeyedGateWantsItsKey() {
        // Taverley dungeon's gate to the blue dragons opens only with a dusty key carried
        val gate = Nav.graph!!.edges.filter { it.click.id == 2623 }
        assertTrue(gate.isNotEmpty(), "no Taverley dungeon gate")
        for (e in gate) assertTrue(e.reqs.any { it is Req.Item && 1590 in it.ids }, "no dusty key on $e")
    }

    @Test @Order(5) fun plansAcrossALabCrossing() {
        // data/academy/crossings.json: the Underground Pass rope swing is a shortcut from the west mouth to the east one
        val swing = plan(Location(2458, 9692, 0), Location(2466, 9692, 0))
        println("nav: Underground Pass rope swing: $swing")
        assertTrue(swing.found, swing.reason)
        assertTrue(crossings(swing).any { it.name == "Rope swing" && it.scripted }, "no rope swing in ${crossings(swing)}")
        // its great doors want the quest's stage: a nobody is told so, a player far enough in goes through
        val nobody = plan(Location(2369, 9718, 0), Location(2172, 4725, 1))
        assertTrue(!nobody.found && nobody.reason?.contains("Underground Pass") == true, "doors for a nobody: $nobody")
        val through = plan(Location(2369, 9718, 0), Location(2172, 4725, 1), PlayerView(IntArray(24) { 1 }, mapOf(Quests.UNDERGROUND_PASS to 70), 0, emptySet(), true))
        assertTrue(through.found && crossings(through).any { it.name == "Great doors" }, "doors at stage 70: $through")
    }

    @Test @Order(5) fun plansIntoEaglesPeaksFeatherRooms() {
        // the outcrop the metal feather opened and the peak's tunnels to its three feather rooms are academy crossings: a player
        // in the quest walks from the outcrop to the bronze feather's winch room, and back out
        val quest = PlayerView(IntArray(24) { 1 }, mapOf(Quests.EAGLES_PEAK to 15), 0, emptySet(), true)
        val bronze = plan(Location(2328, 3496, 0), Location(1974, 4910, 2), quest)
        println("nav: into the bronze feather room: $bronze")
        assertTrue(bronze.found, bronze.reason)
        assertTrue(crossings(bronze).any { it.click.id == 19790 } && crossings(bronze).any { it.click.id == 33018 }, "not through the peak: ${crossings(bronze)}")
        val out = plan(Location(1947, 4869, 2), Location(2328, 3496, 0), quest)
        assertTrue(out.found, out.reason)
        assertTrue(!plan(Location(2328, 3496, 0), Location(1974, 4910, 2)).found, "the outcrop opened for a nobody")
    }

    @Test @Order(5) fun plansDownTheRopeToTheLivingRockShoalsAndBackUp() {
        // the rope in the Dwarven Mine's north-east is an academy crossing: Falador's east bank to a rocktail shoal's shore
        val down = plan(Location(3013, 3355, 0), Location(3650, 5084, 0))
        assertTrue(down.found && crossings(down).any { it.click.id == 62002 }, "$down")
        val up = plan(Location(3650, 5084, 0), Location(3015, 9831, 0))
        assertTrue(up.found && crossings(up).any { it.click.id == 62005 }, "$up")
    }

    @Test @Order(5) fun plansIntoTheDorgeshuunDig() {
        // Another Slice of H.A.M.: Dorgesh-Kaan's south-west doorway (23052) leads down to the dig, its doorway (23285) back
        val quest = PlayerView(IntArray(24) { 1 }, mapOf(Quests.ANOTHER_SLICE_OF_HAM to 1), 0, emptySet(), true)
        val down = plan(Location(2696, 5277, 1), Location(2511, 5563, 0), quest)
        assertTrue(down.found && crossings(down).any { it.click.id == 23052 }, "$down")
        assertTrue(plan(Location(2511, 5563, 0), Location(2696, 5277, 1)).found, "no way out of the dig")
    }

    @Test @Order(5) fun plansIntoTheKharaziJungleWithAMachete() {
        // Legends' Quest: the jungle's edge is bushes several deep, chopped through with a machete (JungleBushHandler)
        val machete = PlayerView(IntArray(24) { 1 }, emptyMap(), 0, setOf(org.rs09.consts.Items.MACHETE_975), true)
        val into = plan(Location(2790, 2944, 0), Location(2790, 2910, 0), machete)
        println("nav: into the Kharazi Jungle: $into")
        assertTrue(into.found && crossings(into).any { it.name == "Jungle Bush" }, "$into")
        assertTrue(!plan(Location(2790, 2944, 0), Location(2790, 2910, 0)).found, "into the jungle with no machete")
    }

    @Test @Order(5) fun plansOutOfTheBansheeMistressChamber() {
        // Smoking Kills: out through the wavering barrier (31314) and up the well's bucket rope (31316) to Pollnivneach
        val out = plan(Location(3357, 9434, 0), Location(3358, 2993, 0))
        assertTrue(out.found && crossings(out).any { it.click.id == 31316 }, "$out")
    }

    @Test @Order(5) fun plansDownFromRupertsTower() {
        // Grim Tales: the tower top's only way down is back down the beard through its window (24774)
        val down = plan(Location(2969, 3467, 2), Location(2967, 3473, 0))
        assertTrue(down.found && crossings(down).any { it.click.id == 24774 }, "$down")
    }

    @Test @Order(5) fun plansOutOfCatolaxsTomb() {
        // Smoking Kills: the tomb's exit (31319) leads back to the ruins of Ullek, whose sealed door is the way in
        val out = plan(Location(3487, 9237, 0), Location(3405, 2839, 1))
        assertTrue(out.found && crossings(out).any { it.click.id == 31319 }, "$out")
        val quest = PlayerView(IntArray(24) { 1 }, mapOf(Quests.SMOKING_KILLS to 20), 0, emptySet(), true)
        assertTrue(plan(Location(3405, 2839, 1), Location(3487, 9237, 0), quest).found, "no way into the tomb")
    }

    @Test @Order(5) fun plansOffLunarIsleAndBack() {
        // the Lady Zay and Lokar's boat: the isle's village to Rellekka's docks and back, once the quest has reached the isle
        val quest = PlayerView(IntArray(24) { 1 }, mapOf(Quests.LUNAR_DIPLOMACY to 72), 0, emptySet(), true)
        val off = plan(Location(2097, 3919, 0), Location(2621, 3687, 0), quest)
        assertTrue(off.found && crossings(off).map { it.click.id }.containsAll(listOf(4540, 4536)), "$off")
        val back = plan(Location(2621, 3687, 0), Location(2097, 3919, 0), quest)
        assertTrue(back.found && crossings(back).map { it.click.id }.containsAll(listOf(4537, 4540)), "$back")
        assertTrue(!plan(Location(2621, 3687, 0), Location(2097, 3919, 0)).found, "a stranger sailed to the isle")
    }

    @Test @Order(6) fun plansAroundAFailedCrossing() {
        val from = Location(2965, 3380, 0)
        val to = Location(3110, 3367, 2)
        val first = plan(from, to)
        val door = crossings(first).first { it.kind == EdgeKind.DOOR && keyLoc(it.from) == hallDoor }
        val second = plan(from, to, avoid = setOf(door.crossing))
        println("nav: around the hall door: $second")
        assertTrue(second.found, second.reason)
        assertFalse(crossings(second).any { it.crossing == door.crossing }, "still through $door")
    }

    private fun drive(player: MockPlayer, goal: Location, budget: Int, reach: Int = 0): TravelResult {
        val done = Nav.travel(player, goal, budget, reach)
        for (i in 0 until budget * 3) {
            if (done.isDone) break
            TestUtils.advanceTicks(1, false)
            Nav.tick()
            Thread.sleep(10) // a pending plan lands on the planner thread, as it would within a real tick
        }
        return done.get(1, TimeUnit.SECONDS)
    }

    @Test @Order(5) fun aTripOnTheIceTakesItsSlides() {
        // Myths of the White Lands: from where Isidor puts you, S, NE and E slide to the cave mouth. The walk legs' tiles
        // are the slides' ends, farther apart than its walk span, and the trip clicked the tile it stood on
        content.quest.myths.LandOfSnowListeners().defineListeners()
        TestUtils.getMockPlayer("navslide").use { p ->
            p.location = content.quest.myths.LandOfSnow.ARRIVAL
            val r = drive(p, Location(2093, 5795, 0), 200)
            assertEquals("arrived", r.result, "${r.reason} ${r.legs} at ${p.location}")
        }
    }

    @Test @Order(5) fun theFirstCavernsLastSlideEndsInItsDoorway() {
        // Myths of the White Lands: partway through the first cavern (where a verify run stood), the doorway the
        // last slide stops in is planned to, though the map has no floor there
        TestUtils.getMockPlayer("navdoorway").use { p ->
            val room = content.quest.myths.LandOfSnow.room(1)
            p.location = Location(1997, 5709, 0)
            val pl = plan(p.location, room.door!!, PlayerView.of(p))
            assertTrue(pl.found, pl.reason)
        }
    }

    @Test @Order(7) fun travelRoutesAroundACrossingThatFails() {
        // the hall door is locked: the trip gives up on it, avoids it and goes round, out by the east door and in by the
        // front doors (which open inward only); it ends naming what failed if no way is left
        TestUtils.getMockPlayer("navaround").use { p ->
            p.location = Location(3109, 3360, 0)
            // a tick here is 10 ms: a hopeless plan can take up to 3 s of them (a handful of ticks on a real server)
            val r = drive(p, Location(3109, 3355, 0), 600)
            println("nav: travel past a locked door: ${r.result} ${r.reason} walked ${r.walkedTiles} in ${r.ticks} ticks")
            r.legs.forEach { println("nav:     $it") }
            val failed = r.legs.indexOfFirst { it.result == "failed" && it.leg.contains("3109,3358") }
            assertTrue(failed >= 0, "the locked door did not fail")
            assertTrue(Nav.avoided(p).isNotEmpty())
            assertTrue(r.legs.drop(failed + 1).any { it.leg.contains("Open") && it.result == "done" }, "no other door taken after the failure")
            assertTrue(r.result == "arrived" || r.reason!!.contains("failed recently"), "${r.result}: ${r.reason}")
        }
    }

    @Test @Order(8) fun travelClimbsStairs() {
        TestUtils.getMockPlayer("navclimb").use { p ->
            p.location = Location(3108, 3359, 0)
            val r = drive(p, Location(3106, 3363, 1), 60)
            println("nav: travel up the stairs: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, r.reason)
            assertEquals(1, p.location.z)
        }
    }

    /** The AI Spectator's route (platform.agent.Spectate): a trip under way, from the player's tile to its goal, each
     *  crossing a stop named by its option and object; none once the trip is over. */
    @Test @Order(8) fun aTripsRouteRunsFromThePlayerAndNamesItsCrossings() {
        TestUtils.getMockPlayer("navroute").use { p ->
            p.location = Location(3108, 3359, 0)
            val goal = Location(3106, 3363, 1)
            val done = Nav.travel(p, goal, 60)
            var r: Nav.Route? = null
            for (i in 0 until 20) {
                TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10)
                r = Nav.route(p)
                if (r != null && r.stops.isNotEmpty()) break
            }
            println("nav: route ${r?.pieces} stops ${r?.stops}")
            assertEquals(goal, r!!.goal)
            assertEquals(p.location, r.pieces.first().first())
            assertTrue(r.stops.any { it.second?.startsWith("Climb-up") == true && it.first.z == 0 }, "${r.stops}")
            for (i in 0 until 180) { if (done.isDone) break; TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10) }
            assertEquals("arrived", done.get(1, TimeUnit.SECONDS).result)
            assertEquals(null, Nav.route(p))
        }
    }

    @Test @Order(8) fun aTripStoppedOnItsBudgetNamesTheLegsAhead() {
        // bram left a right route in the Taverley tunnel because a stopped trip looked like the wrong place
        TestUtils.getMockPlayer("navahead").use { p ->
            p.location = Location(3108, 3359, 0)
            val r = drive(p, Location(3106, 3363, 1), 3)
            println("nav: stopped short of the stairs: ${r.result} ${r.reason} ahead ${r.ahead}")
            assertEquals("in_progress", r.result, r.reason)
            assertTrue(r.ahead.any { it.contains("Climb-up") }, "the stairs are not named ahead: ${r.ahead}")
            assertTrue(r.reason!!.contains("Climb-up"), r.reason)
            assertEquals(0, p.location.z)
        }
    }

    @Test @Order(8) fun travelCrossesTheGridOnThePlayersOwnPath() {
        // the grid's traps live: a player's own trip walks that player's safe tiles and is never dropped back
        ClassScanner.loadContentInterface(content.quest.undergroundpass.UndergroundPassGrid())
        TestUtils.getMockPlayer("navgrid").use { p ->
            p.location = Location(2478, 9678, 0)
            val hp = p.skills.lifepoints
            val r = drive(p, Location(2466, 9673, 0), 120)
            println("nav: travel over the grid: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, r.reason)
            assertEquals(hp, p.skills.lifepoints, "a trap hit the walker")
        }
    }

    @Test @Order(8) fun travelInACopyPlansOnTheRegionsOwnMap() {
        // a quest's private copy of a region (Icthlarin's pyramid memory): planned on the region's map, walked in the copy
        val copy = core.game.world.map.build.DynamicRegion.copy(12850, Location.create(66 shl 6, 2 shl 6, 0))
        val shift = { l: Location -> copy.baseLocation.transform(l.x - (50 shl 6), l.y - (50 shl 6), 0) }
        TestUtils.getMockPlayer("navcopy").use { p ->
            p.location = shift(Location(3222, 3218, 0))
            assertEquals((copy.baseLocation.x - (50 shl 6)) to (copy.baseLocation.y - (50 shl 6)), Nav.copyShift(p.location))
            val goal = shift(Location(3230, 3218, 0))
            val r = drive(p, goal, 40)
            println("nav: travel in a copy: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, r.reason)
            assertEquals(goal, p.location)
            // a goal given as a tile of the world (the way out of a copy) is planned as that tile, not shifted again
            val world = drive(p, Location(3226, 3218, 0), 40)
            assertEquals("arrived", world.result, world.reason)
            assertEquals(shift(Location(3226, 3218, 0)), p.location)
        }
    }

    @Test @Order(9) fun travelStopsOnItsBudgetAndResumes() {
        TestUtils.getMockPlayer("navbudget").use { p ->
            p.location = Location(3222, 3218, 0)
            val goal = Location(3212, 3428, 0)
            val first = drive(p, goal, 20)
            println("nav: budget run: $first")
            assertEquals("in_progress", first.result, first.reason)
            assertTrue(first.walkedTiles > 10, "walked ${first.walkedTiles}")
            val second = drive(p, goal, 20)
            assertEquals("in_progress", second.result)
            assertTrue(second.walkedTiles > 10 && cheb(p.location, goal) < cheb(first.at, goal), "${first.at} then ${p.location}")
        }
    }

    /** Draynor Manor's front doors slam behind you and never open from inside (DraynorManorPlugin): a way in, never a
     *  way out. Its big staircase climbs to the landing north of it, where its handler puts you. */
    @Test @Order(5) fun draynorManorsFrontDoorsAreAWayInAndItsStaircaseLandsAtItsTop() {
        val v = PlayerView(IntArray(24) { 1 }, mapOf(Quests.ERNEST_THE_CHICKEN to 20), 100, emptySet(), true)
        val front = setOf(134, 135)
        val out = plan(Location(3109, 3360, 0), Location(3088, 3336, 0), v)
        assertTrue(out.found, out.reason)
        assertTrue(crossings(out).none { it.click.id in front }, "out by the front doors: ${out.legs}")
        val into = plan(Location(3108, 3345, 0), Location(3109, 3356, 0), v)
        assertTrue(crossings(into).any { it.click.id in front }, "${into.legs}")
        val up = Nav.graph!!.edges.filter { it.click.id == 11498 }
        assertTrue(up.isNotEmpty() && up.all { cheb(keyLoc(it.to), Location(3108, 3366, 1)) <= 1 }, "${up}")
        TestUtils.getMockPlayer("navmanorup").use { p ->
            p.location = Location(3107, 3365, 0)
            val r = drive(p, Location(3108, 3366, 1), 60)
            assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
        }
    }

    /** Elena's staircase in East Ardougne climbs down to its foot inside her house (the engine's rule; OSRS's row lands
     *  west of the house): a trip out of the house walks out of its door. */
    @Test @Order(5) fun elenasStaircaseLandsInsideHerHouse() {
        val down = Nav.graph!!.edges.filter { it.click.id == 34499 && it.click.x == 2593 && it.click.y == 3334 && it.click.z == 1 }
        assertTrue(down.isNotEmpty() && down.all { keyLoc(it.to) == Location(2593, 3336, 0) }, "$down")
        val out = plan(Location(2593, 3337, 0), Location(2585, 3333, 0))
        assertTrue(out.found, out.reason)
        assertTrue(crossings(out).none { it.kind == EdgeKind.STAIRS }, "out by the stairs: ${out.legs}")
    }

    /** Port Sarim's sink (Prince Ali Rescue's water) stands against its house's south wall: the tile to stand on for it is
     *  inside the house, where a bucket used on it fills. */
    @Test @Order(14) fun theTileBesideTheSarimSinkIsInsideItsHouse() {
        val sink = Location(3025, 3259, 0)
        val near = platform.agent.Tools.nearestWalkable(sink)!!
        assertTrue(Nav.map!!.reaches(near.x, near.y, sink.x, sink.y, 0), "$near is across the wall from the sink")
        content.item.WaterSourceListener().defineListeners()
        TestUtils.getMockPlayer("navsink").use { p ->
            p.location = near
            p.inventory.clear()
            p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.BUCKET_1925))
            TestUtils.advanceTicks(2, false)
            core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.UseWithScenery(p, org.rs09.consts.Items.BUCKET_1925, 0, 40063, sink.x, sink.y))
            core.net.packet.PacketProcessor.processQueue()
            TestUtils.advanceTicks(10, false)
            assertTrue(p.inventory.contains(org.rs09.consts.Items.BUCKET_OF_WATER_1929, 1), "from $near: ${p.inventory.toArray().filterNotNull()}")
        }
    }

    /** Auto-retaliate stops a trip's walk whenever a hit lands as the player stands a tick: the trip clicks on at once, as a
     *  person does, and a fight going on as it starts is left for the walk (Black Knights' Fortress: 48 ticks, no tile). */
    @Test @Order(10) fun travelWalksOnFromAFightAutoRetaliateStarted() {
        TestUtils.getMockPlayer("navfight").use { p ->
            p.location = Location(3222, 3218, 0)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99); p.skills.lifepoints = 99
            val knight = core.game.node.entity.npc.NPC.create(178, Location(3223, 3218, 0)).also { it.init() }
            try {
                p.attack(knight)
                for (i in 0 until 3) TestUtils.advanceTicks(1, false)
                assertTrue(p.properties.combatPulse.isAttacking, "not fighting")
                val r = drive(p, Location(3212, 3428, 0), 12)
                println("nav: travel out of a fight: ${r.result} ${r.reason} walked ${r.walkedTiles} in ${r.ticks} ticks")
                assertTrue(r.walkedTiles >= 6, "walked ${r.walkedTiles} in ${r.ticks} ticks: ${r.result} ${r.reason}")
            } finally { knight.clear() }
        }
    }

    /** The Fleet view's orders (platform.live.FleetOrders) walk a character off at once: out of a fight, hurt, and with a
     *  co-pilot session, which the order pauses. */
    @Test @Order(10) fun aFleetOrderWalksAHurtCharacterOutOfAFight() {
        for (session in listOf(false, true)) TestUtils.getMockPlayer("navorder$session").use { p ->
            p.location = Location(3222, 3218, 0)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99); p.skills.lifepoints = 30
            val knight = core.game.node.entity.npc.NPC.create(178, Location(3223, 3218, 0)).also { it.init() }
            try {
                if (session) platform.agent.Copilot.take(p, "fight") else p.details.session = platform.agent.AgentSession(p.username)
                p.attack(knight); knight.attack(p)
                for (i in 0 until 5) TestUtils.advanceTicks(1, false)
                val order = java.util.concurrent.CompletableFuture.supplyAsync {
                    platform.live.FleetOrders.order(p.username, listOf(p.username), "send", to = Location(3212, 3428, 0)) }
                var ticks = 0; var stood = 0; var hits = 0
                for (i in 0 until 400) {
                    val at = p.location
                    platform.agent.Agents.tick()
                    TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10)
                    if (order.isDone) { ticks++; if (p.location == at) stood++; if (p.properties.combatPulse.isAttacking) hits++; if (cheb(p.location, Location(3222, 3218, 0)) >= 15) break }
                }
                println("nav: order (session $session): ${order.get(1, TimeUnit.SECONDS)} ${p.location} in $ticks ticks, stood $stood, fought $hits, hp ${p.skills.lifepoints}: ${platform.live.FleetOrders.held(p.username)?.text}")
                assertTrue(ticks < 100 && stood <= 6 && hits == 0, "session $session: ${order.get()} at ${p.location} after $ticks ticks, $stood standing, $hits fighting: ${platform.live.FleetOrders.held(p.username)?.text}")
            } finally { knight.clear(); platform.live.FleetOrders.release(p.username); platform.agent.Copilot.session(p.username)?.let { platform.agent.Copilot.end(it, "test over") } }
        }
    }

    @Test @Order(10) fun travelHandsBackInDanger() {
        TestUtils.getMockPlayer("navdanger").use { p ->
            p.location = Location(3222, 3218, 0)
            val done = Nav.travel(p, Location(3212, 3428, 0), 50)
            for (i in 0 until 10) { TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10) }
            p.skills.lifepoints = 4 // a hit takes it below half
            for (i in 0 until 3) { TestUtils.advanceTicks(1, false); Nav.tick() }
            val r = done.get(1, TimeUnit.SECONDS)
            assertEquals("in_danger", r.result, r.reason)
            assertEquals(1, r.hitsTaken)
        }
    }

    @Test @Order(10) fun aRestartKeepsAPlayersTripButNotABots() {
        TestUtils.getMockPlayer("navkept").use { p ->
            val bot = core.game.bots.AIPlayer(Location(3223, 3218, 0))
            try {
                p.location = Location(3222, 3218, 0)
                Nav.travel(p, Location(3212, 3428, 0), 50); Nav.travel(bot, Location(3212, 3428, 0), 50)
                for (i in 0 until 10) { TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10) }
                assertEquals(listOf(p.username), Nav.stopping().map { it["player"] })
            } finally { bot.clear() }
        }
    }

    @Test @Order(11) fun walkCostsRankGoals() {
        val from = Location(3222, 3218, 0)
        val costs = Nav.walkCosts(from, listOf(Location(3222, 3228, 0), Location(3240, 3218, 0), Location(3221, 3218, 3))).get(5, TimeUnit.SECONDS)
        println("nav: walk costs ${costs.toList()}")
        // a goal counts as reached within 2 tiles of it (find's hits are used from beside them): 10 tiles away costs 8
        assertTrue(costs[0] in 8..40 && costs[1] > 0, "costs ${costs.toList()}")
        // a floor no one gets to from here: no route, or the search's budget ran out first; never a cost
        assertTrue(costs[2] == -1 || costs[2] == Planner.NOT_SEARCHED, "costs ${costs.toList()}")
    }

    @Test @Order(11) fun aFullPlannerQueueRefusesASearchAndATripAsksAgain() {
        // only while the world's tick loop runs do searches go to the planner's threads (Nav.stepped)
        val loop = core.game.world.GameWorld.majorUpdateWorker
        val gate = java.util.concurrent.CountDownLatch(1)
        loop.started = true
        try {
            repeat(Nav.PLANNERS) { Nav.pool.execute { gate.await() } }
            while (Nav.pool.activeCount < Nav.PLANNERS) Thread.sleep(1)
            repeat(Nav.QUEUED) { Nav.pool.execute { gate.await() } }
            val refused = Nav.plan(Location(3222, 3218, 0), Location(3230, 3218, 0))
            assertTrue(refused.isCompletedExceptionally, "a search past the full queue was taken")
            assertTrue(runCatching { refused.join() }.exceptionOrNull()?.cause is Nav.Busy)
            TestUtils.getMockPlayer("navbusy").use { p ->
                p.location = Location(3222, 3218, 0)
                val done = Nav.travel(p, Location(3230, 3218, 0), 60)
                for (i in 0 until 10) { TestUtils.advanceTicks(1, false); Nav.tick() }
                assertFalse(done.isDone, "the trip ended while the planner was busy: ${if (done.isDone) done.get() else null}")
                assertEquals(Nav.QUEUED, Nav.plannerQueue(), "the trip queued a search past the bound")
                gate.countDown()
                for (i in 0 until 150) { if (done.isDone) break; TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10) }
                val r = done.get(1, TimeUnit.SECONDS)
                assertEquals("arrived", r.result, r.reason)
            }
        } finally { gate.countDown(); loop.started = false }
    }

    @Test @Order(11) fun aSearchWaitsWhileTheTicksWorkIsOnEveryCore() {
        val loop = core.game.world.GameWorld.majorUpdateWorker
        val busy = java.util.concurrent.CountDownLatch(1)
        val tick = Thread { core.game.world.update.RenderPass.forEach(64, 1) { busy.await() } }
        loop.started = true
        try {
            tick.start()
            while (!core.game.world.update.RenderPass.allCores) Thread.sleep(1)
            val plan = Nav.plan(Location(3222, 3218, 0), Location(3230, 3218, 0))
            Thread.sleep(300)
            assertFalse(plan.isDone, "a planner thread searched while the tick's work held every core")
            busy.countDown()
            tick.join()
            assertTrue(plan.get(5, TimeUnit.SECONDS).found, "and searched once it was off them")
        } finally { busy.countDown(); loop.started = false }
    }

    @Test @Order(11) fun aPlayersViewReusesTheSafeTilesKeys() {
        TestUtils.getMockPlayer("navsafekeys").use { p ->
            val view = PlayerView.of(p)
            for (n in Collision.NEVER_WALKED) assertTrue(n.safeKeys(p) === n.safeKeys(p), "${n.name}'s keys made again")
            val snow = Collision.NEVER_WALKED.filter { it.name.startsWith("Land of Snow") }
            assertTrue(snow[0].safeKeys(p) === snow[1].safeKeys(p), "the Land of Snow's one set keyed twice")
            // the tiles every place's content hands back, joined into one copy
            val floor = Collision.NEVER_WALKED.flatMap { n -> n.safe?.invoke(p).orEmpty() }.map { it.key() }.toSet()
            val slides = Collision.NEVER_WALKED.filter { it.slide }.flatMap { n -> n.safe?.invoke(p).orEmpty() }.map { it.key() }.toSet()
            assertTrue(floor.isNotEmpty() && slides.isNotEmpty())
            assertEquals(floor, view.floor); assertEquals(view.floor, floor)
            assertEquals(slides, view.slides); assertEquals(view.slides, slides)
            assertEquals(floor.hashCode(), view.floor.hashCode())
        }
    }

    @Test @Order(12) fun plansIntoAndOutOfTheWizardsTowerBasement() {
        // Rune Mysteries: Lumbridge to the Wizards' Tower basement through its doors (11993) and down its ladder (2147)
        val down = plan(Location(3221, 3218, 0), Location(3104, 9571, 0), reach = 2)
        println("nav: Lumbridge to the Wizards' Tower basement: $down")
        down.legs?.forEach { println("nav:     $it") }
        assertTrue(down.found, down.reason)
        // and back up its ladder to Varrock
        val up = plan(Location(3106, 9569, 0), Location(3253, 3403, 0), reach = 2)
        println("nav: Wizards' Tower basement to Aubury: $up")
        assertTrue(up.found, up.reason)
    }

    @Test @Order(13) fun nextToMeansReachable() {
        // Lumbridge castle's spinning wheel (3209,3212,1): 3209,3211 is beside it but across a wall, so it does not count
        val wheel = Location(3209, 3212, 1)
        val p = plan(Location(3222, 3218, 0), wheel, reach = 1)
        println("nav: Lumbridge courtyard to the spinning wheel: $p")
        assertTrue(p.found, p.reason)
        val end = when (val last = p.legs!!.last()) { is Leg.Walk -> last.tiles.last(); is Leg.Cross -> last.edge.to }
        p.legs!!.forEach { println("nav:     $it") }
        assertTrue(Nav.map!!.reaches(keyX(end), keyY(end), wheel.x, wheel.y, wheel.z), "ends at ${keyLoc(end)}, across a wall from the wheel")
    }

    @Test @Order(14) fun theTunnelUnderWhiteWolfMountainWantsFishingContest() {
        // Austri and Vestri turn back anyone who has not won the contest: the stairs down are no crossing before that
        val down = Nav.graph!!.edges.filter { it.click.id == 55 || it.click.id == 57 }
        assertTrue(down.isNotEmpty(), "no stairs into the tunnel")
        for (e in down) assertTrue(e.reqs.any { it is Req.Quest && it.quest == Quests.FISHING_CONTEST }, "no Fishing Contest on $e")
        val p = plan(Location(2880, 3440, 0), Location(2819, 3451, 0), reach = 2)
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).none { it.click.id == 55 || it.click.id == 57 }, "through the tunnel: ${crossings(p)}")
    }

    @Test @Order(14) fun theMuseumsDigSiteDoorsWantTheDigSite() {
        // the museum guards turn back anyone without The Dig Site at the cleaning area's gate and back doors
        // (MuseumInteractionListener): a route out of the museum went through them and stopped (The Golem)
        val ids = setOf(org.rs09.consts.Scenery.GATE_24536, org.rs09.consts.Scenery.DOOR_24565, org.rs09.consts.Scenery.DOOR_24567)
        val doors = Nav.graph!!.edges.filter { it.click.id in ids }
        assertTrue(doors.isNotEmpty(), "no museum doors")
        for (e in doors) assertTrue(e.reqs.any { it is Req.Quest && it.quest == Quests.THE_DIG_SITE }, "no Dig Site on $e")
    }

    @Test @Order(14) fun theFremennikIslesBrokenBridgesWantMending() {
        // the west and central bridges north of the isles open once mended in the quest, the runite isle's after it
        // (IslesListeners Bridges.mended): a trip from Jatizso to Neitiznot went north over them and stopped
        val bridges = Nav.graph!!.edges.filter { it.click.id in 21310..21315 }
        assertTrue(bridges.isNotEmpty(), "no isle bridges")
        for (e in bridges) assertTrue(e.reqs.isNotEmpty(), "no mending on $e")
    }

    @Test @Order(14) fun grewsIslandIsLeftOnItsRopeswing() {
        // the ropeswing north of Grew (JangerBerryPlugin, 2324) is the island's way out: without it a trip off it was closed off
        assertTrue(Nav.graph!!.edges.any { it.click.id == 2324 }, "no ropeswing off Grew's island")
    }

    @Test @Order(14) fun theMiscellaniaDungeonLadderWantsTheKingsScroll() {
        // the courtyard guard turns back the regent until Vargas's scroll (Royal Trouble's misc varbit 50) or the quest's end:
        // a route from Etceteria to the throne room went down it and stopped at the guard every time
        val down = Nav.graph!!.edges.filter { it.click.id == content.quest.royaltrouble.RoyalTroubleListeners.LADDER_DOWN }
        assertTrue(down.isNotEmpty(), "no courtyard ladder")
        val early = PlayerView(IntArray(24) { 99 }, mapOf(Quests.ROYAL_TROUBLE to 20, Quests.THRONE_OF_MISCELLANIA to 100), 1000, emptySet(), true)
        for (e in down) assertFalse(e.usable(early), "usable before the scroll: $e")
        val done = PlayerView(IntArray(24) { 99 }, mapOf(Quests.ROYAL_TROUBLE to 100), 1000, emptySet(), true)
        for (e in down) assertTrue(e.usable(done), "not usable after the quest: $e")
    }

    @Test @Order(14) fun aTargetNothingLeadsIntoIsNamedAsClosedOff() {
        // Grew's island in the Watchtower's swamp: a rope on a branch swings over, which is no click the planner knows
        val p = plan(Location(3222, 3218, 0), Location(2511, 3085, 0), reach = 1)
        assertFalse(p.found)
        assertTrue(p.reason!!.contains("closed-off area"), p.reason)
    }

    @Test @Order(14) fun theCorporealBeastsLairIsReachedThroughItsPassages() {
        // the fight service walks a seat to where the lair's west passage puts a player (Boss.CORP's start): it was
        // "a closed-off area of 454 tiles". From the west a passage opens its warning (650), whose button 17 goes on four
        // tiles east (WildernessPlugin, CorporealBeastWarningInterface: Summer's End done); from the east it puts you back
        val lair = platform.rl.Boss.CORP.start
        val cave = Location(2885, 4372, 2) // where the Wilderness cave's entrance lands
        val summers = PlayerView(IntArray(24) { 99 }, mapOf(Quests.SUMMERS_END to 100), 0, emptySet(), true)
        val p = plan(cave, lair, summers)
        assertTrue(p.found, "$p")
        val passages = crossings(p).filter { it.click.id in intArrayOf(37929, 38811) }
        assertEquals(2, passages.size, "${p.legs}")
        for (e in passages) assertEquals(Pair(650, 17), e.press, "$e")
        assertTrue(plan(lair, cave, PlayerView.NOBODY).found, "the way back out")
        // a player's AI handing off a fight from the Wilderness above, by the cave's mouth
        plan(Location(3206, 3684, 0), lair, summers).let { assertTrue(it.found, "from the cave's mouth: $it") }
        assertTrue(plan(cave, lair, PlayerView.NOBODY).blockers.isNotEmpty(), "Summer's End opens the way in")
    }

    @Test @Order(14) fun iceIsCrossedAlongADiagonalSlide() {
        // the Land of Snow's field: a step is a slide, and the answer has diagonal lines
        val line = setOf(tileKey(2060, 5785, 0), tileKey(2061, 5786, 0), tileKey(2062, 5787, 0))
        fun view(slides: Set<Int>) = PlayerView(IntArray(24) { 1 }, emptyMap(), 0, emptySet(), true, floor = line, slides = slides)
        assertFalse(plan(Location(2060, 5785, 0), Location(2062, 5787, 0), view(emptySet())).found, "a trap floor is stepped diagonally")
        assertTrue(plan(Location(2060, 5785, 0), Location(2062, 5787, 0), view(line)).found, "the ice's diagonal line is not taken")
    }

    @Test @Order(15) fun travelBuysAShantayPassAndGoesThrough() {
        ClassScanner.definePlugin(content.area.desert.ShantayPassPlugin())
        TestUtils.getMockPlayer("navshantay").use { p ->
            p.location = Location(3303, 3119, 0)
            p.inventory.add(core.game.node.item.Item(995, 5))
            val r = drive(p, Location(3304, 3112, 0), 80)
            println("nav: through the Shantay Pass: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
            assertEquals(0, p.inventory.getAmount(995))
            assertFalse(p.inventory.contains(1854, 1), "the pass was not handed over")
        }
    }

    @Test @Order(15) fun theDesertStrykewyrmsAreOverTheStileEastOfAlKharid() {
        // 601's fence along x 3328 closes their ground off; its stile (StileShortcut) is the one way in
        val bank = Location(3270, 3167, 0)
        val mounds = listOf(3365 to 3157, 3376 to 3171, 3377 to 3158, 3381 to 3152, 3379 to 3167, 3383 to 3157, 3380 to 3164,
            3364 to 3147, 3383 to 3148, 3374 to 3150, 3371 to 3154, 3359 to 3158)
        for ((x, y) in mounds) {
            val p = plan(bank, Location(x, y, 0), reach = 1)
            assertTrue(p.found && crossings(p).any { it.click.id == content.skill.agility.StileShortcut.DESERT_STRYKEWYRMS }, "$x,$y: $p")
        }
        content.skill.agility.StileShortcut().defineListeners()
        TestUtils.getMockPlayer("navstrykewyrms").use { p ->
            p.location = bank
            val r = drive(p, Location(3365, 3157, 0), 200, reach = 1)
            println("nav: over the stile to the desert strykewyrms: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
            assertTrue(p.location.x > 3329, "${p.location}")
        }
    }

    @Test @Order(15) fun thePolyporeVinesLeadUpFromEveryFloor() {
        // a vine puts the player where Polypore.vineLanding says (crossings.json's rows), not where the scan's ladder
        // guess put them; from the foot of every vine up the planner reaches its part's top floor: the Merchant's, the
        // one past the gaps, or the resource dungeon's
        val poly = content.area.polypore.Polypore
        val ups = setOf(poly.VINE_UP, poly.VINE_UP_BOTTOM)
        val vines = Nav.graph!!.edges.filter { it.click.id in ups || it.click.id == poly.VINE_DOWN || it.click.id == poly.VINE_DOWN_TOP }
        assertEquals(30, vines.size, "a climb up and a climb down on each of the 15 vines: $vines")
        val wrong = ArrayList<String>()
        for (e in vines) {
            val lands = poly.vineLanding(Location(e.click.x, e.click.y, e.click.z), e.click.id !in ups)
            if (keyLoc(e.to) != lands) wrong.add("$e lands at $lands")
        }
        for (e in vines.filter { it.click.id in ups }) {
            val foot = keyLoc(e.from)
            val top = when { foot.y > 5560 -> poly.RESOURCE_IN; foot.x > 4680 -> Location(4697, 5458, 3); else -> poly.INSIDE }
            val p = plan(foot, top, reach = 1)
            if (!p.found) wrong.add("no way up from $foot to $top: $p")
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    @Test @Order(15) fun thePolyporeDungeonIsEnteredFromItsIslandAndLeftByItsSteps() {
        // the island's cave (by B-I-P's ring) puts the player by the Merchant; the vines go down to the beasts; the steps
        // by the Merchant lead out
        val ring = Location(3410, 3324, 0)
        val beasts = Location(4646, 5412, 0)
        val inside = plan(ring, beasts, reach = 1)
        assertTrue(inside.found && crossings(inside).any { it.click.id == content.area.polypore.Polypore.CAVE_ENTRANCE }, "$inside")
        val out = plan(Location(4623, 5455, 3), ring, reach = 1)
        assertTrue(out.found && crossings(out).any { it.click.id == content.area.polypore.Polypore.STEPS }, "$out")
    }

    @Test @Order(15) fun theJungleAndIceStrykewyrmsAreWalkedTo() {
        // the jungle wyrms' mounds from Yanille, over the Feldip Hills; the ice wyrms' from inside their cave's archway,
        // where Enter on its mouth in the Muspah's caves puts the player (StrykewyrmTest)
        val jungle = listOf(2460 to 2898, 2465 to 2900, 2446 to 2897, 2446 to 2894, 2450 to 2893, 2455 to 2903, 2454 to 2906,
            2464 to 2906, 2463 to 2912, 2459 to 2913, 2474 to 2905, 2458 to 2919, 2466 to 2922, 2416 to 2856)
        for ((x, y) in jungle) plan(Location(2612, 3093, 0), Location(x, y, 0), reach = 1).let { assertTrue(it.found, "jungle $x,$y: $it") }
        val ice = listOf(3436 to 5668, 3439 to 5665, 3437 to 5662, 3433 to 5662, 3432 to 5659, 3434 to 5656, 3429 to 5656, 3432 to 5652,
            3429 to 5651, 3424 to 5654, 3419 to 5654, 3415 to 5654, 3414 to 5659, 3417 to 5660, 3415 to 5664, 3417 to 5668, 3417 to 5672,
            3414 to 5673, 3413 to 5677, 3412 to 5674, 3422 to 5677, 3425 to 5673)
        for ((x, y) in ice) plan(content.skill.slayer.IceStrykewyrmCave.INSIDE, Location(x, y, 0), reach = 1).let { assertTrue(it.found, "ice $x,$y: $it") }
    }

    @Test @Order(15) fun theEdgevilleDungeonGateIntoTheWildernessPressesThroughItsWarning() {
        // EdgevilleNodePlugin opens the Wilderness warning (382) on the way north: the trip presses "Enter Wilderness"
        val gates = Nav.graph!!.edges.filter { it.kind == EdgeKind.DOOR && it.click.id in intArrayOf(29319, 29320) }
        assertTrue(gates.isNotEmpty(), "no Edgeville dungeon gates")
        for (e in gates) assertEquals(if (keyY(e.to) > keyY(e.from)) Pair(382, 18) else null, e.press, "$e")
    }

    @Test @Order(15) fun theKeldagrimCartsWaitForTheGiantDwarfsStageTen() {
        // KeldagrimCartMethods runs the carts from stage 10 (Veldaban lets you loose); OSRS's rows read varbit 571 > 4
        val carts = Nav.graph!!.edges.filter { it.name.equals("Train cart", true) }
        assertTrue(carts.isNotEmpty(), "no train carts")
        for (e in carts) {
            assertTrue(e.reqs.any { it is Req.Quest && it.quest == Quests.THE_GIANT_DWARF && it.stage == 10 }, "$e ${e.reqs}")
            assertTrue(e.reqs.none { it is Req.Varbit && it.id == 571 }, "$e ${e.reqs}")
            // the ride sets you down 20-odd ticks after the click (KeldagrimCartMethods): a trip waiting less gave up on
            // the track and replanned from it, "no way there"
            assertTrue(e.ticks >= 25, "$e waits ${e.ticks} ticks")
        }
    }

    @Test @Order(15) fun aGliderFlightPressesItsDestinationOnTheMap() {
        // the trip presses the map's button for the destination (GliderInterface); no flight is handed back as an answer to give
        val flights = Nav.graph!!.edges.filter { it.kind == EdgeKind.GLIDER }
        assertTrue(flights.isNotEmpty(), "no glider flights")
        for (e in flights) { assertEquals(138, e.press?.first, "$e"); assertEquals(null, e.answer, "$e") }
        val gandius = flights.first { it.name == "glider to GANDIUS" }
        assertEquals(content.travel.Gliders.GANDIUS.button, gandius.press!!.second)
    }

    @Test @Order(14) fun isafdarsLeafTrapsAreNeverWalked() {
        // Catapult Construction: Tyras Camp to the engineer was walked over the leaf trap at 2209,3203, into its pit
        val pits = setOf(tileKey(2274, 3174, 0), tileKey(2209, 3203, 0), tileKey(2267, 3203, 0), tileKey(2277, 3262, 0))
        val p = plan(Location(2188, 3149, 0), Location(2185, 3199, 0), PlayerView(IntArray(24) { 99 }, mapOf(Quests.REGICIDE to 100), 0, emptySet(), true), reach = 1)
        assertTrue(p.found, p.reason)
        val onPit = p.legs!!.filterIsInstance<Leg.Walk>().flatMap { it.tiles.toList() }.filter { it in pits }
        assertEquals(emptyList<Int>(), onPit, "walked onto a leaf trap: ${onPit.map { "${keyX(it)},${keyY(it)}" }}")
    }

    @Test @Order(14) fun aTrappedLevelIsEnteredAndLeftByItsLadders() {
        // Contact!'s tunnels are kept off the map (the player's own safe line crosses them); their ladders are crossings all the same
        val g = Nav.graph!!
        for (id in listOf(20275, 20280, 20340, 20281, 20287, 20286)) assertTrue(g.edges.any { it.click.id == id && it.kind == EdgeKind.OTHER }, "no crossing for ladder $id")
        assertTrue(g.edges.any { it.click.id == 20340 && it.to == tileKey(3318, 9273, 2) }, "no trapdoor into the tunnels")
        // with a safe line as this player's floor, Kaleef's body is reached from the ruined bank
        val line = (3268..3318).map { tileKey(it, 9273, 2) }.toSet() + (9228..9273).map { tileKey(3268, it, 2) }.toSet()
        val p = plan(Location(2766, 5131, 0), Location(3239, 9243, 0), PlayerView(IntArray(24) { 99 }, mapOf(Quests.CONTACT to 50), 0, emptySet(), true, floor = line), reach = 1)
        assertTrue(p.found, p.reason)
        // and by the tunnels' real safe line, which turns some corners diagonally
        val safe = content.quest.contact.ContactTunnels.SAFE.map { tileKey(it.x, it.y, it.z) }.toSet()
        val real = plan(Location(2766, 5131, 0), Location(3239, 9243, 0), PlayerView(IntArray(24) { 99 }, mapOf(Quests.CONTACT to 50), 0, emptySet(), true, floor = safe, slides = safe), reach = 1)
        assertTrue(Collision.NEVER_WALKED.first { it.name == "Sophanem tunnels" }.slide)
        assertTrue(real.found, real.reason)
    }

    @Test @Order(14) fun aRuneLiteRowGivesWayToThisWorldsOwnCrossing() {
        // the Underground Pass rockpile 3307: OSRS's row lands across a cavern this world's handler does not cross
        assertTrue(Nav.graph!!.edges.none { it.click.id == 3307 && it.to == tileKey(2420, 9667, 0) })
    }

    @Test @Order(14) fun aFenceOnARegionsEdgeIsClosedFromBothSides() {
        // the Mort Myre fence runs along a region's edge (y 3456): its far side's flags belong to the next region
        assertFalse(Nav.map!!.canStep(3454, 3456, 0, 0, -1), "the fence is open from the north")
        val p = plan(Location(3454, 3456, 0), Location(3453, 3442, 0))
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).any { it.click.id == 3506 || it.click.id == 3507 }, "not through the swamp gate: ${p.legs}")
    }

    @Test @Order(14) fun someoneBehindACounterIsFacedAcrossIt() {
        // Ali the barman's strip in Pollnivneach: nothing leads onto it, and he is talked to over the bar
        assertEquals(tileKey(3361, 2956, 0), Nav.planner!!.acrossCounter(3363, 2956, 0))
        assertEquals(null, Nav.planner!!.acrossCounter(3222, 3218, 0), "open ground has no counter")
        // an island nothing leads onto is no counter
        assertEquals(null, Nav.planner!!.acrossCounter(2511, 3085, 0))
    }

    @Test @Order(14) fun aTripOutOfAClosedOffPlaceSaysSo() {
        // the First Age the enchanted key leads to (Meeting History): the key is the only way back
        val p = plan(Location(3296, 5273, 0), Location(2592, 3365, 0), reach = 1)
        assertFalse(p.found)
        assertTrue(p.reason!!.contains("leads out of"), p.reason)
    }

    @Test @Order(14) fun theWildernessLeversAreNoShortCut() {
        // from the Digsite to the workshop under Seers' Village: not by Edgeville's lever and the Deserted Keep's (the
        // walker holds the battered key the workshop's wall takes)
        val walker = PlayerView(IntArray(24) { 99 }, emptyMap(), 1000, setOf(org.rs09.consts.Items.BATTERED_KEY_2887), true)
        val p = plan(Location(3360, 3400, 0), Location(2715, 9902, 0), walker, reach = 1)
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).none { Danger.wilderness(keyX(it.to), keyY(it.to)) }, "through the Wilderness: ${crossings(p)}")
        // a trip into the Wilderness still pulls the lever
        val keep = plan(Location(3094, 3476, 0), Location(3158, 3924, 0), walker, reach = 1)
        assertTrue(keep.found && crossings(keep).any { it.name == "Lever" }, "to the Deserted Keep: ${keep.legs} ${keep.reason}")
    }

    @Test @Order(14) fun aWalkOverTheDitchIsNoShortCutEither() {
        // the ditch's far side is short of the Wilderness: a walk north from it went in for nothing, and Varrock to
        // Taverley went by the ditch, a level 48 web and the Mage Bank's lever (Nulodion to Ardougne by the same)
        val walker = PlayerView(IntArray(24) { 99 }, emptyMap(), 1000, emptySet(), true)
        for ((from, to) in listOf(Location(3258, 3382, 0) to Location(2780, 3515, 0), Location(3013, 3452, 0) to Location(2567, 3459, 0))) {
            val p = plan(from, to, walker, reach = 1)
            assertTrue(p.found, p.reason)
            val wild = p.legs!!.flatMap { l -> if (l is Leg.Walk) l.tiles.toList() else listOf((l as Leg.Cross).edge.to) }.filter { Danger.wilderness(keyX(it), keyY(it)) }
            assertTrue(wild.isEmpty(), "$from to $to through the Wilderness: ${wild.take(3).map { "${keyX(it)},${keyY(it)}" }} in ${p.legs}")
        }
    }

    @Test @Order(14) fun noRouteGoesThroughTheDigSitesWorkmensGates() {
        // the Duel Arena to Edgeville went by the Dig Site's glider and then its workmen's gates, which never open
        val walker = PlayerView(IntArray(24) { 99 }, emptyMap(), 1000, emptySet(), true)
        val p = plan(Location(3316, 3235, 0), Location(3082, 3510, 0), walker, reach = 1)
        assertTrue(p.found, p.reason)
        val gates = crossings(p).filter { it.click.id == org.rs09.consts.Scenery.GATE_24560 || it.click.id == org.rs09.consts.Scenery.GATE_24561 }
        assertTrue(gates.isEmpty(), "${p.legs}")
    }

    @Test @Order(14) fun aLongWalkIsFoundRatherThanNamingABalloonItNeeds() {
        // Varrock to Eagles' Peak on foot ran the search out of tiles, and the open route's balloon was named as the block
        val walker = PlayerView(IntArray(24) { 30 }, emptyMap(), 1000, emptySet(), true)
        val p = plan(Location(3282, 3397, 0), Location(2328, 3496, 0), walker, reach = 1)
        assertTrue(p.found, p.reason)
    }

    @Test @Order(14) fun aTripFromAnIsafdarLeafTrapPitClimbsItsRocks() {
        // the rocks fill the pit the trap drops a walker into: travel had no route out of it
        val pit = plan(Location(2336, 9656, 0), Location(2290, 3143, 0), PlayerView.EVERYTHING, reach = 1)
        assertTrue(pit.found && crossings(pit).first().name == "Protruding rocks", "${pit.reason} ${pit.legs}")
    }

    @Test @Order(14) fun brimhavensCustomsOfficerSailsToArdougneWithoutPiratesTreasure() {
        // her Talk-to (the search and 30 coins) sails as Karamja's does; only Pay-fare asks for the quest
        val walker = PlayerView(IntArray(24) { 99 }, emptyMap(), 1000, emptySet(), true)
        val p = plan(Location(2788, 3175, 0), Location(2605, 3093, 0), walker, reach = 1)
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).any { it.name == "ship to Ardougne" && it.click.option == "Talk-to" }, "${p.legs}")
    }

    @Test @Order(14) fun lletyasTreesLetItsGuestsThrough() {
        // the trees at Lletya's west edge (8742, Pass) step a player two tiles across once Eluned has led them in
        val nobody = plan(Location(2352, 3172, 0), Location(2300, 3194, 0))
        assertTrue(!nobody.found && nobody.reason?.contains("Mourning's End Part I") == true, "a stranger: $nobody")
        val guest = PlayerView(IntArray(24) { 99 }, mapOf(Quests.MOURNINGS_END_PART_I to 2, Quests.REGICIDE to 100, Quests.UNDERGROUND_PASS to 100), 0, emptySet(), true)
        val out = plan(Location(2352, 3172, 0), Location(2385, 3326, 0), guest, reach = 1)
        assertTrue(out.found, out.reason)
        assertTrue(crossings(out).any { it.name == "Lletya's tree" }, "${out.legs}")
        assertTrue(plan(Location(2385, 3326, 0), Location(2352, 3172, 0), guest, reach = 1).found, "no way back in")
    }

    @Test @Order(14) fun theObservatoryDungeonsWarningIsAccepted() {
        // the stairs 25432 down to the goblin dungeon open the warning 560; its button 17 goes on (ObservatoryQuestInterfaces)
        assertEquals(17, Nav.CONFIRMS[560])
        assertEquals(17, Nav.CONFIRMS[565])
    }

    @Test @Order(14) fun marimsJailIsLeftByPickingItsCellDoor() {
        // a human caught on Ape Atoll lands in the cell (2770-2776,2793-2795); its door (4799, Pick-lock) lets out to the north
        val caught = PlayerView(IntArray(24) { 99 }, mapOf(Quests.MONKEY_MADNESS to 50), 0, emptySet(), true)
        val out = plan(Location(2773, 2794, 0), Location(2807, 2763, 0), caught, reach = 1)
        assertTrue(out.found, out.reason)
        assertTrue(crossings(out).any { it.name == "Jail cell door" }, "${out.legs}")
    }

    @Test @Order(15) fun travelWaitsInTheJailCellUntilTheGuardsWalkAway() {
        // Trefaji or Aberab a step from a corridor tile the player steps on knocks a human back into the cell
        core.game.node.entity.player.link.quest.QuestRepository.register(content.quest.monkeymadness.MonkeyMadness())
        content.quest.monkeymadness.MonkeyMadnessListeners().defineListeners() // the cell door's Pick-lock
        ClassScanner.loadContentInterface(content.quest.monkeymadness.JailCorridorArea())
        val cell = Location(2773, 2794, 0)
        val out = Location(2765, 2798, 0) // west of the corridor, past it
        fun prisoner(name: String) = TestUtils.getMockPlayer(name).also {
            it.questRepository.setStageNonmonotonic(it.questRepository.getQuest(Quests.MONKEY_MADNESS), 50)
            it.location = cell
        }
        val caught = content.quest.monkeymadness.MonkeyMadness.ATTR_CAUGHT
        // the two spawned guards stand at the corridor's ends (2772,2796 by the cell door; 2772,2802): taken away, and
        // a guard of the test's own stands where each case wants him
        val spawned = core.game.world.map.RegionManager.getLocalNPCs(Location(2772, 2798, 0), 12).filter { it.id == 1431 || it.id == 1432 }
        assertEquals(2, spawned.size, "the jail guards' spawns")
        val home = spawned.map { it.id to it.location }
        spawned.forEach { it.clear() }
        var guard: core.game.node.entity.npc.NPC? = null
        fun put(at: Location?) {
            guard?.clear()
            guard = at?.let { core.game.node.entity.npc.NPC.create(1431, it).also { g -> g.isWalks = false; g.init() } }
            TestUtils.advanceTicks(1, false)
        }
        // no guard about: straight out
        prisoner("navjailfree").use { p ->
            val r = drive(p, out, 120)
            println("nav: out of the jail with no guard: ${r.result} ${r.reason} in ${r.ticks} ticks ${r.legs}")
            assertEquals("arrived", r.result, r.reason)
            assertTrue(r.ticks < 40, "waited ${r.ticks} ticks with no guard")
        }
        // a guard beside the door's far side: the trip holds in the cell; once he has gone up the corridor it goes
        put(Location(2772, 2797, 0))
        try {
            prisoner("navjailwait").use { p ->
                val done = Nav.travel(p, out, 300)
                for (i in 0 until 30) { TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10) }
                assertFalse(done.isDone, "${if (done.isDone) done.get() else ""}")
                assertTrue(p.location.y <= 2795, "stepped out by the guard to ${p.location}")
                assertEquals(0, p.getAttribute(caught, 0), "caught")
                put(Location(2773, 2803, 0)) // up at the corridor's north end, clear of the way out
                for (i in 0 until 600) { if (done.isDone) break; TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10) }
                val r = done.get(1, TimeUnit.SECONDS)
                println("nav: out of the jail once the guard walked off: ${r.result} ${r.reason} in ${r.ticks} ticks ${r.legs}")
                assertEquals("arrived", r.result, r.reason)
                assertEquals(0, p.getAttribute(caught, 0), "caught")
            }
            // a guard who never leaves: the trip gives up waiting and says why
            put(Location(2772, 2797, 0))
            prisoner("navjailstuck").use { p ->
                val r = drive(p, out, 300)
                println("nav: a guard who stays: ${r.result} ${r.reason}")
                assertEquals("blocked", r.result, r.reason)
                assertTrue(r.reason!!.contains("guard"), r.reason)
                assertEquals(0, p.getAttribute(caught, 0), "caught")
            }
        } finally {
            put(null)
            home.forEach { (id, at) -> core.game.node.entity.npc.NPC.create(id, at).init() }
        }
    }

    @Test @Order(15) fun travelDisarmsTheUndergroundPassWallTrapsOnTheWay() {
        // the corridor west of the portcullis: a blade at each odd marking's columns unless its markings were searched lately
        content.quest.undergroundpass.UndergroundPassListeners().defineListeners() // Search on the markings
        ClassScanner.loadContentInterface(content.quest.undergroundpass.UndergroundPassWallTraps())
        val traps = content.quest.undergroundpass.UndergroundPassWallTraps.TRAP_COLUMNS
        val disarmed = content.quest.undergroundpass.UndergroundPassListeners.DISARMED
        TestUtils.getMockPlayer("navtraps").use { p ->
            p.location = Location(2429, 9676, 0)
            for (s in listOf(core.game.node.entity.skill.Skills.THIEVING, core.game.node.entity.skill.Skills.HITPOINTS)) {
                p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99)
            }
            p.skills.lifepoints = 99 // a failed search (5% at 99 thieving) cuts too, and is searched again
            val hp = p.skills.lifepoints
            // a blade can come only on a step onto a trapped column whose markings aren't disarmed (60% of those steps):
            // the trip must take none
            val armedSteps = ArrayList<Location>()
            var last = p.location.x
            val done = Nav.travel(p, Location(2446, 9678, 0), 200)
            for (i in 0 until 600) {
                if (done.isDone) break
                TestUtils.advanceTicks(1, false); Nav.tick(); Thread.sleep(10)
                val x = p.location.x
                val crossed = if (x > last) (last + 1)..x else x until last // a running step passes two columns
                if (crossed.any { c -> traps[c]?.let { p.getAttribute(disarmed + it, 0) <= core.game.world.GameWorld.ticks } == true }) armedSteps.add(p.location)
                last = x
            }
            val r = done.get(1, TimeUnit.SECONDS)
            println("nav: through the wall traps: ${r.result} ${r.reason} in ${r.ticks} ticks, hp $hp -> ${p.skills.lifepoints}, onto armed columns at $armedSteps")
            assertEquals("arrived", r.result, r.reason)
            assertEquals(emptyList<Location>(), armedSteps, "stepped onto an armed trap")
            for (m in traps.values.toSet()) assertTrue(p.getAttribute(disarmed + m, 0) > 0, "marking $m not searched")
        }
    }

    @Test @Order(14) fun theExperimentCavesEntranceWantsItsKey() {
        val all = Quests.values().associateWith { 100 }
        val p = plan(Location(3511, 9957, 0), Location(3500, 9967, 0), PlayerView(IntArray(24) { 99 }, all, 0, emptySet(), true), reach = 1)
        assertTrue(!p.found && p.reason?.contains("cavern key") == true, "without the key: $p ${p.legs}")
        assertTrue(plan(Location(3511, 9957, 0), Location(3500, 9967, 0), PlayerView(IntArray(24) { 99 }, all, 0, setOf(4184), true), reach = 1).found)
    }

    @Test @Order(15) fun travelFliesAGliderWithoutBeingAsked() {
        platform.rl.Seed.seed(1) // the pilot's walk and the flight's timing are rolls: one seed, the same flight every run
        ClassScanner.definePlugin(content.travel.GliderPlugin())
        content.interfaces.GliderInterface().defineInterfaceListeners()
        val e = Nav.graph!!.edges.first { it.kind == EdgeKind.GLIDER && it.name == "glider to AR_HEWO" && keyZ(it.from) == 3 }
        val at = Location(e.click.x, e.click.y, e.click.z)
        // the world's own pilot there was given its options before GliderPlugin was defined just now: without them its
        // Glider click only walks, and the trip clicks it whenever its wander leaves it on the same tile as this one
        core.game.world.map.RegionManager.getLocalNPCs(at, 16).filter { it.id in 3809..3813 }.forEach { it.interaction.init(it.id, *it.definition.options) }
        core.game.node.entity.npc.NPC.create(e.click.id, at).also { it.isWalks = false; it.init() }
        TestUtils.getMockPlayer("navglider").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GRAND_TREE), 100)
            p.location = keyLoc(e.from)
            // the pilot is clicked the moment the player appears beside him, as off the ladder up the Grand Tree
            val r = drive(p, keyLoc(e.to), 120)
            println("nav: the glider to Al Kharid: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
            assertTrue(r.legs.none { it.result == "failed" }, "${r.legs}")
        }
    }

    @Test @Order(14) fun aGuildsDoorIsARouteOnlyAtTheGuildsLevel() {
        // the Fishing Guild's door (68 Fishing): through it at 68, round it or nowhere below
        val door = Nav.graph!!.edges.first { it.kind == EdgeKind.DOOR && it.click.id == 2025 }
        assertTrue(door.reqs.any { it is Req.Skill && it.skill == core.game.node.entity.skill.Skills.FISHING && it.level == 68 }, "${door.reqs}")
        val levels = IntArray(24) { 1 }
        val novice = PlayerView(levels, emptyMap(), 0, emptySet(), false)
        assertFalse(door.reqs.all { it.met(novice) })
        assertTrue(door.reqs.all { it.met(PlayerView(IntArray(24) { 99 }, emptyMap(), 0, emptySet(), false)) })
    }

    @Test @Order(14) fun theSwampDarkHoleIsARouteOnlyOnATiedRope() {
        // LumbridgeSwampHoleListener: without the rope tied there the climb down only says a rope is needed
        val hole = Nav.graph!!.edges.filter { it.click.id == org.rs09.consts.Scenery.DARK_HOLE_5947 }
        assertTrue(hole.isNotEmpty())
        val view = { tied: Boolean -> PlayerView(IntArray(24) { 99 }, emptyMap(), 0, emptySet(), false, swampRope = tied) }
        assertTrue(hole.none { it.usable(view(false)) }, "${hole.map { it.reqs }}")
        assertTrue(hole.all { it.usable(view(true)) })
    }

    @Test @Order(14) fun theGuildsNetSpotsAreOutOfANovicesReach() {
        // the reach tool's answer for the account planner (A4): the knowledge store's first net site for shrimps is
        // inside the Fishing Guild, which a level-1 account cannot enter, and the blocker is named
        val lumbridge = Location(3222, 3218, 0)
        val netSpot = Location(2604, 3417, 0)
        val novice = plan(lumbridge, netSpot, PlayerView(IntArray(24) { 1 }, emptyMap(), 0, emptySet(), false), reach = 1)
        assertFalse(novice.found, "$novice")
        assertTrue(novice.blockers.any { "68" in it }, "${novice.blockers}")
        assertTrue(plan(lumbridge, netSpot, PlayerView(IntArray(24) { 99 }, emptyMap(), 0, emptySet(), false), reach = 1).found)
    }

    @Test @Order(15) fun travelPicksASpiritTreesDestinationWithoutBeingAsked() {
        // the tree's Teleport opens its list of destinations: the trip picks its own in it, no answer is handed back
        content.travel.GnomeSpiritTreeListener().defineListeners()
        val e = Nav.graph!!.edges.first { it.kind == EdgeKind.SPIRIT_TREE && it.name == "spirit tree to Battlefield of Khazard" && keyLoc(it.from).getDistance(Location(3184, 3508, 0)) < 8 }
        assertEquals("Battlefield of Khazard", e.pick)
        TestUtils.getMockPlayer("navtree").use { p ->
            platform.agent.Agents.online["navtree"] = platform.agent.Agent("navtree", live = true) // what the world sends the player reaches its agent: the menu's options
            try {
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TREE_GNOME_VILLAGE), 100)
                p.location = keyLoc(e.from)
                val r = drive(p, keyLoc(e.to), 120)
                println("nav: the spirit tree to Khazard: ${r.result} ${r.reason} ${r.legs}")
                assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
                assertTrue(r.legs.none { it.result == "answer" || it.result == "failed" }, "${r.legs}")
            } finally { platform.agent.Agents.online.remove("navtree") }
        }
    }

    @Test @Order(15) fun theKingBlackDragonsLeverGoesIntoThePublicLair() {
        // the lever's Pull goes into the public lair at once (its Private is the instance): the trip pulls it once, not
        // hand back each pull (an AI pulled it a dozen times beside the poison spiders)
        content.area.wilderness.WildernessPlugin.KBDPlugin().newInstance(null)
        val e = Nav.graph!!.edges.first { it.click.id == platform.agent.nav.TransportGraph.KBD_LEVER }
        TestUtils.getMockPlayer("navkbd").use { p ->
            platform.agent.Agents.online["navkbd"] = platform.agent.Agent("navkbd", live = true)
            try {
                p.location = keyLoc(e.from)
                val r = drive(p, keyLoc(e.to), 80, reach = 3)
                println("nav: the King Black Dragon's lever: ${r.result} ${r.reason} ${r.legs}")
                assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
            } finally { platform.agent.Agents.online.remove("navkbd") }
        }
    }

    @Test @Order(14) fun theCliffsOfUllekAreReachedThroughTheReedsAndUpTheFallenPillar() {
        // from the desert south of Sophanem's swamp to the archaeologists' camp on the plateau (Dealing with Scabaras)
        assertTrue(Nav.graph!!.edges.any { it.click.id == 28474 && it.click.option == "Push through" }, "no reeds crossing")
        val trip = plan(Location(3344, 2827, 0), Location(3409, 2812, 1), reach = 1)
        assertTrue(trip.found && crossings(trip).any { it.name == "Reeds" } && crossings(trip).any { it.click.id == 28515 }, "$trip ${trip.legs}")
    }

    @Test @Order(14) fun aWebIsACrossingForWhoeverCarriesABlade() {
        // the Temple of Ikov's web (33237) between the room of the boots of lightness and the stairs up
        assertTrue(Nav.graph!!.edges.any { it.click.id == 33237 && it.click.option == "Slash" && it.reqs.contains(Req.Blade) }, "no web crossing")
        val bare = plan(Location(2654, 9767, 0), Location(2637, 9819, 0), reach = 1)
        assertTrue(!bare.found && bare.reason?.contains("sharp blade") == true, "without a blade: $bare ${bare.legs}")
        // back out past the web and up the lower level's stairs
        val armed = plan(Location(2654, 9767, 0), Location(2637, 9819, 0), PlayerView(IntArray(24) { 1 }, emptyMap(), 0, emptySet(), true, blade = true), reach = 1)
        assertTrue(armed.found && crossings(armed).any { it.name == "Web" } && crossings(armed).any { it.click.id == 96 }, "with a blade: $armed ${armed.legs}")
        // and down to the boots only with a light
        val dark = plan(Location(2637, 9819, 0), Location(2654, 9767, 0), PlayerView(IntArray(24) { 1 }, emptyMap(), 0, emptySet(), true, blade = true))
        assertTrue(!dark.found && dark.reason?.contains("light source") == true, "in the dark: $dark ${dark.legs}")
    }

    @Test @Order(14) fun theUndergroundPassIsNoWayOutOfTirannwn() {
        // from the Tyras camp to Ice Mountain: over Arandar, not back through the pass and its traps
        val elfFriend = PlayerView(IntArray(24) { 99 }, mapOf(Quests.REGICIDE to 100, Quests.UNDERGROUND_PASS to 100), 1000, emptySet(), true)
        val p = plan(Location(2187, 3201, 0), Location(3020, 3452, 0), elfFriend, reach = 1)
        assertTrue(p.found, p.reason)
        assertTrue(crossings(p).none { Danger.zone(keyX(it.to), keyY(it.to)) != 0 }, "through the pass: ${crossings(p)}")
        // a trip into the pass still enters it
        assertTrue(plan(Location(2438, 3315, 0), Location(2495, 9715, 0), elfFriend).found)
    }

    @Test @Order(14) fun theTileToStandOnBesideAnObjectIsOneThatCanBeReached() {
        // Grimgnash's nest fills 3x3 tiles and a walled-in gap lies beside it; the mining camp's winch has a nook at its corner
        for ((target, sealed) in listOf(Location(2862, 3511, 0) to Location(2860, 3511, 0), Location(3279, 3017, 0) to Location(3278, 3016, 0))) {
            val near = platform.agent.Tools.nearestWalkable(target)!!
            assertTrue(near != sealed && Nav.planner!!.enclosed(near.x, near.y, near.z, 0) == null, "$target: $near")
        }
        assertTrue(plan(Location(2893, 3457, 0), platform.agent.Tools.nearestWalkable(Location(2862, 3511, 0))!!).found, "Grimgnash from Taverley")
    }

    @Test @Order(14) fun aCrossingShownByAWrapperObjectIsFoundUnderIt() {
        // Legacy of Seergaze's columbarium stairway (30533) is the basement wall's form once its varbit is set: the map holds the wall
        TestUtils.getMockPlayer("navstairway").use { p ->
            assertEquals(null, shownObject(p, 3424, 9900, 0, 30533))
            core.api.setVarbit(p, 4582, 1)
            val o = shownObject(p, 3424, 9900, 0, 30533)
            assertTrue(o != null && o.id != 30533, "$o")
        }
    }

    @Test @Order(14) fun eadgarsCaveIsOnTheGroundPlane() {
        // TrollheimPlugin lands at 2893,10074,0; OSRS's row has the cave two planes up
        val boots = PlayerView(IntArray(24) { 99 }, Quests.values().associateWith { 100 }, 0, setOf(3105), true)
        val p = plan(Location(2888, 10086, 0), Location(2845, 10058, 1), boots, reach = 1)
        assertTrue(p.found && crossings(p).any { it.name == "Eadgar's cave exit" }, "${p.reason} ${p.legs}")
        assertTrue(plan(Location(2845, 10058, 1), Location(2888, 10086, 0), boots, reach = 1).found, "no way back to Eadgar")
        // Trollheim's rocks want climbing boots: without them the answer names the boots
        val bare = plan(Location(2899, 3545, 0), Location(2893, 3671, 0), PlayerView(IntArray(24) { 99 }, Quests.values().associateWith { 100 }, 0, emptySet(), true), reach = 1)
        assertTrue(!bare.found && bare.reason?.contains("climbing boots") == true, "bootless: $bare ${bare.legs}")
    }

    @Test @Order(14) fun theMazeIsCrossedThroughItsWallsToTheShrine() {
        // the Maze random event (content.event.random.MazeInterface): only the walls that open are crossings, one-way ones
        // from their open side, and the last opens onto the shrine's own tiles (the shrine is walled in)
        val shrine = Location(2911, 4575, 0)
        val opening = content.event.random.MazeInterface.OPENING_WALLS
        for (start in content.event.random.MazeInterface.STARTING_POINTS.distinct()) {
            val p = plan(start, shrine, reach = 1)
            assertTrue(p.found, "from $start: ${p.reason}")
            assertTrue(crossings(p).all { it.click.id in opening }, "from $start through a wall that doesn't open: ${crossings(p)}")
        }
        content.event.random.MazeInterface().defineListeners()
        TestUtils.getMockPlayer("navmaze").use { p ->
            p.location = content.event.random.MazeInterface.STARTING_POINTS[0]
            val r = drive(p, shrine, 600, reach = 1)
            println("nav: travel through the maze: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, r.reason)
            assertTrue(p.location.withinDistance(shrine, 1), "at ${p.location}")
        }
    }

    @Test @Order(14) fun theGodWarsDungeonIsWalkedFromItsRopeToTheGeneralsDoors() {
        // data/academy/crossings.json: Bandos's big door (70 Strength and a hammer) and Zamorak's ice bridge (70 Hitpoints)
        val tripper = PlayerView(IntArray(24) { 99 }, emptyMap(), 0, setOf(org.rs09.consts.Items.HAMMER_2347), true)
        val rope = Location(2882, 5311, 2)
        val graardor = plan(rope, Location(2862, 5354, 2), tripper)
        val kril = plan(rope, Location(2925, 5333, 2), tripper)
        for ((name, p) in listOf("Graardor" to graardor, "K'ril" to kril)) {
            assertTrue(p.found, "$name's door: $p")
            println("nav: the God Wars Dungeon's rope to $name's door: $p, ${p.legs!!.filterIsInstance<Leg.Walk>().sumOf { it.tiles.size }} tiles walked, crossings ${crossings(p).map { it.name }}")
        }
        assertTrue(crossings(graardor).any { it.name == "God Wars Bandos big door" }, "${crossings(graardor)}")
        assertTrue(crossings(kril).any { it.name == "God Wars ice bridge north" }, "${crossings(kril)}")
        // without the hammer the stronghold is shut
        assertTrue(!plan(rope, Location(2862, 5354, 2), PlayerView(IntArray(24) { 99 }, emptyMap(), 0, emptySet(), true)).found)
    }

    /** A tool on the toolbelt counts as carried for a crossing that needs it, as for the game's own checks
     *  (travel_to said "needs a hammer" at the Bandos stronghold's door with one on the belt). */
    @Test @Order(16) fun aToolOnTheToolbeltIsCarried() {
        TestUtils.getMockPlayer("navbelt").use { p ->
            val hammer = org.rs09.consts.Items.HAMMER_2347
            assertTrue(hammer !in PlayerView.of(p).carried)
            content.skill.slayer.GearTiers.setTier(p, content.skill.slayer.Gear.TOOLBELT, 1)
            content.skill.slayer.SlayerRewards.of(p).tools.add(hammer)
            assertTrue(content.item.Toolbelt.holds(p, hammer), "the belt holds it")
            assertTrue(hammer in PlayerView.of(p).carried, "and the planner counts it")
        }
    }

    /** A player past the Brimhaven Dungeon's vines with no axe to chop back through still gets out: the book's free
     *  Home Teleport is a trip's first leg (an AI was told only "needs an axe" and stayed). */
    @Test @Order(16) fun travelOutOfADungeonWithNoOtherWayTakesHomeTeleport() {
        content.skill.magic.ModernListeners().defineListeners()
        content.interfaces.MagicTabInterface().defineInterfaceListeners() // the spellbook's button clicks
        TestUtils.getMockPlayer("navhome").use { p ->
            p.setAttribute("/save:tutorial:complete", true)
            p.interfaceManager.openDefaultTabs() // the spellbook a logged-in player has open, which the cast is a click on
            p.location = Location(2647, 9557, 0)
            val home = Location(3222, 3218, 0)
            val plan = Nav.planner!!.plan(p.location.key(), home.key(), 2, PlayerView.of(p), caps = Caps(millis = 60_000))
            assertEquals("Home Teleport", (plan.legs?.first() as? Leg.Cross)?.edge?.name, plan.reason)
            val r = drive(p, home, 60, reach = 3)
            assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
        }
    }

    @Test @Order(16) fun travelTakesTheConstructionCapeToAFarTown() {
        content.skill.skillcapes.SkillcapeFunctions.Listener().defineListeners()
        val yanille = content.skill.construction.HouseLocation.YANILLE.exitLocation
        TestUtils.getMockPlayer("navcape").use { p ->
            p.location = Location(3222, 3218, 0)
            assertTrue(PlayerView.of(p).teleports.none { it.name != "Home Teleport" }, "no cape, no house: nothing but the book's Home Teleport")
            p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.CONSTRUCT_CAPE_9789))
            val first = Nav.planner!!.plan(p.location.key(), yanille.key(), 2, PlayerView.of(p), caps = Caps(millis = 60_000)).legs!!.first()
            assertEquals("Construction cape to Yanille", (first as Leg.Cross).edge.name)
            val r = drive(p, yanille, 60, reach = 2)
            println("nav: Lumbridge to Yanille with the Construction cape: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
            assertTrue(r.walkedTiles < 10, "walked ${r.walkedTiles} tiles")
        }
    }

    @Test @Order(16) fun travelGoesHomeByTabletAndOutByTheJewelleryBox() {
        content.skill.construction.JewelleryBoxListener().let { it.defineListeners(); it.defineInterfaceListeners() }
        content.item.HouseTeleTabOptionListener().defineListeners()
        val p = TestUtils.getMockPlayer("navhouse", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER)
        val house = p.houseManager
        house.createNewHouseAt(content.skill.construction.HouseLocation.RIMMINGTON)
        val gallery = content.skill.construction.Room.create(p, content.skill.construction.RoomProperties.ACHIEVEMENT_GALLERY)
        gallery.getHotspot(content.skill.construction.BuildHotspot.JEWELLERY_BOX_SPACE).decorationIndex = 2 // the ornate box
        // north of the garden, turned so a door opens south onto it
        gallery.rotation = core.game.world.map.Direction.values().first { gallery.getExits(it)[1] }
        house.rooms[0][4][4] = gallery
        try {
            p.location = Location(3222, 3218, 0)
            p.inventory.add(core.game.node.item.Item(platform.agent.nav.Teleports.TABLET))
            // with the house's doors closed a click on a piece in another room stops at the door: no house pieces then
            assertEquals(listOf("Home Teleport"), PlayerView.of(p).teleports.map { it.name })
            p.setAttribute("poh:doors", content.skill.construction.HouseOptions.DOORS_OPEN)
            val ge = content.skill.construction.JewelleryBox.held(content.skill.construction.JewelleryBox.ORNATE).first { it.name == "Grand Exchange" }
            val names = PlayerView.of(p).teleports.map { it.name }
            assertTrue("house tablet, jewellery box to Grand Exchange" in names, names.toString())
            // observe names the house's hub pieces (Character.state's house)
            assertEquals(mapOf("town" to "Rimmington", "utility" to listOf("jewellery box (ornate)")), platform.agent.Character.state(null, p)["house"])
            val r = drive(p, ge.location, 120, reach = 2)
            println("nav: Lumbridge to the Grand Exchange through the house: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, "${r.reason} ${r.legs}")
            assertTrue(r.walkedTiles < 20, "walked ${r.walkedTiles} tiles: Lumbridge to the exchange is 260 or more on foot") // the steps in the house
            assertEquals(0, p.inventory.getAmount(platform.agent.nav.Teleports.TABLET), "the tablet was not broken")
            // with Teleport inside off the house's pieces are out of reach: home is the portal outside
            p.setAttribute("poh:teleport-outside", true)
            p.inventory.add(core.game.node.item.Item(platform.agent.nav.Teleports.TABLET))
            assertEquals(listOf("Home Teleport", "house tablet, to the house portal"), PlayerView.of(p).teleports.map { it.name })
        } finally {
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            for ((id, region) in core.game.world.map.RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === house.zone }) continue
                house.zone.unregisterRegion(id)
                core.game.world.map.RegionManager.removeRegion(id)
            }
        }
    }

    /** A way home that does not land in the house fails at once and the trip routes around the house, rather than
     *  waiting out each of its pieces in turn, a tablet each (a player was left in an empty house instance). */
    @Test @Order(16) fun aHouseTeleportThatDoesNotLandIsDroppedWithEveryWayThroughTheHouse() {
        content.skill.construction.JewelleryBoxListener().let { it.defineListeners(); it.defineInterfaceListeners() }
        content.item.HouseTeleTabOptionListener().defineListeners()
        val noTeleports = object : core.game.world.map.zone.MapZone("nav-no-teleports", true) {
            override fun teleport(e: core.game.node.entity.Entity, type: Int, node: Node?) = false
            override fun configure() = register(core.game.world.map.zone.ZoneBorders(3215, 3210, 3230, 3225))
        }
        core.game.world.map.zone.ZoneBuilder.configure(noTeleports)
        val p = TestUtils.getMockPlayer("navhousefail", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER)
        val house = p.houseManager
        house.createNewHouseAt(content.skill.construction.HouseLocation.RIMMINGTON)
        val gallery = content.skill.construction.Room.create(p, content.skill.construction.RoomProperties.ACHIEVEMENT_GALLERY)
        gallery.getHotspot(content.skill.construction.BuildHotspot.JEWELLERY_BOX_SPACE).decorationIndex = 2
        gallery.rotation = core.game.world.map.Direction.values().first { gallery.getExits(it)[1] }
        house.rooms[0][4][4] = gallery
        try {
            p.location = Location(3222, 3218, 0)
            p.inventory.add(core.game.node.item.Item(platform.agent.nav.Teleports.TABLET, 5))
            p.setAttribute("poh:doors", content.skill.construction.HouseOptions.DOORS_OPEN)
            val ge = content.skill.construction.JewelleryBox.held(content.skill.construction.JewelleryBox.ORNATE).first { it.name == "Grand Exchange" }
            val r = drive(p, ge.location, 40, reach = 2)
            println("nav: a refused way home: ${r.result} ${r.reason} ${r.legs} ahead ${r.ahead.take(2)}")
            val home = r.legs.filter { "house tablet" in it.leg }
            assertEquals(1, home.size, "one house leg tried, failed: ${r.legs}")
            assertEquals("failed", home[0].result)
            assertTrue(r.ahead.none { "house tablet" in it }, "the house is routed around: ${r.ahead.take(2)}")
            assertTrue("teleport:house" in platform.agent.nav.Nav.avoided(p))
        } finally {
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            noTeleports.unregister(core.game.world.map.zone.ZoneBorders(3215, 3210, 3230, 3225))
            for ((id, region) in core.game.world.map.RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === house.zone }) continue
                house.zone.unregisterRegion(id)
                core.game.world.map.RegionManager.removeRegion(id)
            }
        }
    }

    @Test @Order(14) fun theChaosTunnelsAreCrossedByTheirPortals() {
        // The Hunt for Surok: from where the Tunnel of Chaos lands a player to the portal into the red spider chamber
        val p = plan(content.quest.huntforsurok.HuntForSurok.TUNNELS_ARRIVAL, Location(3266, 5552, 0))
        assertTrue(p.found, "$p")
        assertTrue(crossings(p).any { it.click.id == platform.agent.nav.TransportGraph.CHAOS_PORTAL }, "${crossings(p)}")
    }

    @Test @Order(14) fun theHoleUnderTheLumbridgeCellarIsOpenToEveryone() {
        // Wanted!'s way to the Dorgesh-Kaan mine: the hole's handler asks nothing, but OSRS's row wanted varbit 538 = 1,
        // which nothing in this world sets, and the planner found no way through
        val fresh = PlayerView(IntArray(24) { 1 }, emptyMap(), 0, emptySet(), true)
        val p = plan(Location(3224, 9605, 0), Location(3224, 9599, 0), fresh)
        assertTrue(p.found && crossings(p).any { it.click.id == 6912 }, "${p.reason} ${p.legs}")
    }

    @Test @Order(15) fun theLighthouseIsReachedOverTheBasaltRocks() {
        // Horror from the Deep: the beach north of the Barbarian Outpost to the lighthouse's rocky shore, jumping the basalt
        // rocks (BasaltRockShortcut, 4550-4559); a trip stopped at the middle rocks' jump, 2516,3611 to 2518,3611
        // each jump clicks the rock it lands on; the one underfoot jumps back
        val middle = Nav.graph!!.edges.single { it.from == Location(2516, 3611, 0).key() && it.click.id in 4550..4559 }
        assertEquals(4554, middle.click.id, "$middle")
        val fresh = PlayerView(IntArray(24) { 1 }, emptyMap(), 0, emptySet(), true)
        val north = plan(Location(2522, 3594, 0), Location(2514, 3619, 0), fresh)
        assertTrue(north.found && crossings(north).count { it.click.id in 4550..4559 } == 5, "${north.reason} ${north.legs}")
        val south = plan(Location(2514, 3619, 0), Location(2522, 3594, 0), fresh)
        assertTrue(south.found && crossings(south).count { it.click.id in 4550..4559 } == 5, "${south.reason} ${south.legs}")
        content.skill.agility.BasaltRockShortcut().newInstance(null)
        TestUtils.getMockPlayer("navbasalt").use { p ->
            p.location = Location(2522, 3594, 0)
            val r = drive(p, Location(2514, 3619, 0), 200)
            println("nav: over the basalt rocks: ${r.result} ${r.reason} ${r.legs}")
            assertEquals("arrived", r.result, "${r.reason} ${r.legs} at ${p.location}")
        }
    }

    /** OffMap sends home a player saved off the map, but not one a random event has just taken back into its copy of a room. */
    @Test @Order(16) fun aLoginMidEventStaysInTheEventsRoom() {
        ClassScanner.loadContentInterface(content.event.random.InstancedRandomEventBorders())
        TestUtils.getMockPlayer("navtwin").use { p ->
            content.event.random.RandomEventInstance.makeMandatory(p, content.event.random.RandomEvents.EVIL_TWIN)
            content.event.random.RandomEventInstance.recapture(p)
            platform.agent.nav.OffMap().login(p)
            TestUtils.advanceTicks(6, false)
            val room = content.event.random.RandomEventInstance.region(p)!!
            assertEquals(room.id, p.location.regionId, "back with Molly, at ${p.location}")
            val there = p.location
            content.event.random.EvilTwin.leave(p)
            p.location = there // the room is gone: this is off the map
            platform.agent.nav.OffMap().login(p)
            TestUtils.advanceTicks(6, false)
            assertEquals(core.ServerConstants.HOME_LOCATION, p.location)
        }
    }

    /** A paused Inferno run resumes on login in a new copy of its arena, off the map as well: OffMap leaves the player there. */
    @Test @Order(17) fun aPausedInfernoRunResumesInItsArena() {
        TestUtils.getMockPlayer("navinferno").use { p ->
            content.minigame.inferno.Inferno.enter(p, 5).pause()
            content.minigame.inferno.Inferno.resume(p)
            platform.agent.nav.OffMap().login(p)
            TestUtils.advanceTicks(6, false)
            val run = content.minigame.inferno.Inferno.run(p)
            assertTrue(run != null && p.location.regionId in run.regionIds, "in the arena, at ${p.location}")
            run!!.end()
        }
    }
}
