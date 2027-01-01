package content

import MockPlayer
import MockSession
import TestUtils
import content.data.Quests
import content.quest.deathtothedorgeshuun.DttdTears
import content.quest.tearsofguthix.*
import content.quest.tearsofguthix.TearsOfGuthixMinigame.Companion.INSIDE
import content.quest.tearsofguthix.TearsOfGuthixMinigame.Companion.OUTSIDE
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

/** The Tears of Guthix: the streams, the way in and out past Juna, the bowl, its sounds, and the ride over the chasm. */
class TearsOfGuthixTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(TearsOfGuthixMinigame(), TearsOfGuthixGlobalTick(), TearsOfGuthixListeners(), LightCreatureBehavior())) core.plugin.ClassScanner.loadContentInterface(c)
        }
    }

    private val Player.inCave get() = getAttribute(this, TearsOfGuthixMinigame.attributeInCave, false)
    private val Player.tears get() = getAttribute(this, TearsOfGuthixMinigame.attributeTearsCollected, 0)
    private fun bowl(p: Player) = inEquipment(p, Items.STONE_BOWL_4704)

    private fun stance(p: Player) = p.appearance.javaClass.getDeclaredField("renderAnimationId").also { it.isAccessible = true }.getInt(p.appearance)

    /** The sounds sent since the last call. */
    private fun heard(p: Player): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val s = p.session as MockSession
        val out = s.receivedPackets.toList(); s.receivedPackets.clear()
        return out.map { it.payload.map { b -> b.toInt() and 0xff } }.filter { it.size == 6 && it[0] == 172 }.map { (it[1] shl 8) or it[2] }
    }

    /** Ticks until [done], never more than a tile at a time unless [jumps]; how many it took. */
    private fun until(p: Player, most: Int = 80, done: () -> Boolean): Int {
        for (t in 0..most) {
            if (done()) return t
            val from = p.location
            TestUtils.advanceTicks(1, false)
            assertTrue(from.getDistance(p.location) < 1.5, "from $from to ${p.location} in one tick")
        }
        throw AssertionError("not in $most ticks; at ${p.location}")
    }

    private fun visitor(name: String, at: Location = Location.create(3250, 9517, 2), points: Int = 60): MockPlayer = TestUtils.getMockPlayer(name).also {
        it.questRepository.incrementPoints(points - getQuestPoints(it))
        it.settings.isRunToggled = true
        it.location = at
        TestUtils.advanceTicks(1, false)
        heard(it)
    }
    private fun wallWith(state: Int) = (1..9).first { TearsOfGuthixGlobalTick.globalWallState[it] == state }
    private fun leanIn(p: Player, wall: Int) {
        val at = TearsOfGuthixGlobalTick.allWalls[wall]
        InteractionListeners.get(6660, IntType.SCENERY.ordinal, "collect-from")!!.invoke(p, RegionManager.getObject(at.x, at.y, at.z, 6660, 0)!!)
    }

    @Test fun theStreamsMoveOneByOneAndRest() {
        val streams = TearsOfGuthixGlobalTick.streams
        val moved = ArrayList<Boolean>()
        repeat(TearsOfGuthixGlobalTick.CYCLE * 50) {
            val before = streams.clone(); val colours = before.map { TearsOfGuthixGlobalTick.globalWallState[it] }
            moved += TearsOfGuthixGlobalTick.step()
            assertEquals(if (moved.last()) 1 else 0, streams.indices.count { streams[it] != before[it] })
            assertEquals(colours, streams.map { TearsOfGuthixGlobalTick.globalWallState[it] }, "a stream keeps its colour")
            for (state in 0..2) assertEquals(3, (1..9).count { TearsOfGuthixGlobalTick.globalWallState[it] == state })
        }
        for (i in 0 until moved.size - 16) assertEquals(moved[i], moved[i + 16])
        val start = (1..16).first { moved[it] && !moved[it - 1] }
        assertEquals(List(6) { true } + List(10) { false }, moved.subList(start, start + 16))
    }

    @Test fun theWallsShowTheStreams() {
        visitor("tog-walls").use {
            TestUtils.advanceTicks(40, false)
            for (wall in 1..9) {
                val at = TearsOfGuthixGlobalTick.allWalls[wall]
                val name = RegionManager.getObject(at.x, at.y, at.z, -1, 4)!!.name
                assertEquals(listOf("Absence of tears", "Blue tears", "Green tears")[TearsOfGuthixGlobalTick.globalWallState[wall]], name)
                assertEquals("Weeping wall", RegionManager.getObject(at.x, at.y, at.z, 6660, 0)!!.name)
            }
        }
    }

    @Test fun aVisitFromTheFirstStepToTheLastSwallow() {
        visitor("tog-visit").use { p ->
            val cooking = p.skills.getExperience(Skills.COOKING)
            TearsOfGuthixMinigame.startGame(p)
            assertTrue(bowl(p)); assertEquals(357, stance(p))
            assertTrue(until(p) { p.inCave } in 5..10)
            assertEquals(INSIDE, p.location)
            assertEquals(listOf(Sounds.JUNA_HISS_1797), heard(p))
            assertFalse(p.locks.isMovementLocked)
            assertEquals(10, getVarbit(p, TearsOfGuthixMinigame.varbitTimeBar))

            leanIn(p, wallWith(TearsOfGuthixGlobalTick.BLUE))
            var expected = 0
            val sounds = ArrayList<Int>()
            val ticks = until(p) {
                sounds += heard(p)
                val gone = !p.inCave
                if (!gone) assertEquals(p.tears, getVarbit(p, TearsOfGuthixMinigame.varbitPoints))
                val wall = getAttribute(p, TearsOfGuthixMinigame.attributeIsCollecting, 0)
                if (!gone && wall != 0 && TearsOfGuthixGlobalTick.globalWallState[wall] != TearsOfGuthixGlobalTick.BLUE) leanIn(p, wallWith(TearsOfGuthixGlobalTick.BLUE)) // after the blue
                gone
            }
            assertEquals(60 - 1, ticks, "a tick for each quest point, the one they are let loose in among them")
            for (s in sounds) expected = if (s == Sounds.COLLECT_GOOD_TEAR_1794) expected + 1 else maxOf(0, expected - 1)
            assertEquals(expected, p.tears); assertTrue(Sounds.COLLECT_GOOD_TEAR_1794 in sounds)
            assertEquals(0, getVarbit(p, TearsOfGuthixMinigame.varbitTimeBar))
            val caught = p.tears

            until(p) { !bowl(p) }
            assertEquals(listOf(Sounds.JUNA_HISS_1797, Sounds.DRINK_AND_MAGIC_1796), heard(p).filter { it in 1793..1797 })
            assertEquals(OUTSIDE, p.location)
            assertEquals(cooking + 10.0 * caught, p.skills.getExperience(Skills.COOKING))
            assertFalse(p.locks.isMovementLocked); assertFalse(p.walkingQueue.isRunDisabled)
            assertFalse(357 == stance(p))
            assertEquals(7, TearsOfGuthix.daysLeft(p))
        }
    }

    @Test fun greenTakesAwayAndADryWallGivesNothing() {
        visitor("tog-green").use { p ->
            TearsOfGuthixMinigame.startGame(p); until(p) { p.inCave }
            TestUtils.advanceTicks(3, false)
            for ((state, sound, change) in listOf(Triple(1, listOf(1794), 1), Triple(2, listOf(1793), -1), Triple(0, emptyList(), 0))) {
                setAttribute(p, TearsOfGuthixMinigame.attributeTearsCollected, 5)
                val clockwork = TearsOfGuthixGlobalTick.globalWallState.clone()
                leanIn(p, wallWith(state)); val wall = getAttribute(p, TearsOfGuthixMinigame.attributeIsCollecting, 0)
                heard(p); TestUtils.advanceTicks(1, false)
                if (TearsOfGuthixGlobalTick.globalWallState[wall] != clockwork[wall]) continue // it moved on this very tick
                assertEquals(sound, heard(p).filter { it in 1793..1794 }); assertEquals(5 + change, p.tears)
            }
            p.walkingQueue.reset(); p.walkingQueue.addPath(3254, 9517)
            TestUtils.advanceTicks(2, false)
            assertEquals(0, getAttribute(p, TearsOfGuthixMinigame.attributeIsCollecting, 0), "a step away ends it")
        }
    }

    @Test fun anEndFromEveryTileWalksOut() {
        visitor("tog-ends").use { p ->
            val tiles = (3253..3262).flatMap { x -> (9513..9522).map { y -> Location.create(x, y, 2) } }.filter { RegionManager.isTeleportPermitted(it) && core.game.world.map.path.Pathfinder.find(INSIDE, it, false, core.game.world.map.path.Pathfinder.SMART).isSuccessful }
            assertTrue(tiles.size > 20, "${tiles.size} tiles")
            for (tile in tiles) {
                TearsOfGuthixMinigame.startGame(p); until(p) { p.inCave }
                p.location = tile
                TearsOfGuthixMinigame.endGame(p)
                val trail = LinkedHashSet<Location>()
                until(p) { trail += p.location; !bowl(p) }
                assertEquals(listOf(INSIDE, Location.create(3252, 9516, 2), OUTSIDE), trail.toList().takeLast(3), "under Juna's tail, from $tile")
                assertFalse(core.game.world.map.path.Pathfinder.find(tile, INSIDE).isMoveNear, "no walk to her from $tile")
            }
        }
    }

    @Test fun leavingAnyOtherWayTakesTheBowlBack() {
        for (wait in listOf(1, 4, 12)) visitor("tog-logout$wait").use { p ->
            TearsOfGuthixMinigame.startGame(p); TestUtils.advanceTicks(wait, false)
            ArrayList(p.logoutListeners.values).forEach { it.invoke(p) }
            assertEquals(OUTSIDE, p.location); assertFalse(bowl(p))
        }
        visitor("tog-taken").use { p ->
            TearsOfGuthixMinigame.startGame(p); until(p) { p.inCave }
            p.location = Location.create(3222, 3218, 0); TestUtils.advanceTicks(2, false)
            assertFalse(bowl(p)); assertFalse(p.inCave); assertFalse(p.walkingQueue.isRunDisabled)
        }
        visitor("tog-save").use { p ->
            p.equipment.replace(core.game.node.item.Item(Items.STONE_BOWL_4704), 3)
            TearsOfGuthixMinigame().login(p)
            assertFalse(bowl(p))
        }
    }

    @Test fun zaniksTearsAreNotDrunk() {
        visitor("tog-zanik").use { p ->
            val xp = p.skills.totalXp
            DttdTears.start(p); assertTrue(DttdTears.collecting(p))
            until(p) { p.inCave }
            setAttribute(p, TearsOfGuthixMinigame.attributeTearsCollected, 7)
            TearsOfGuthixMinigame.endGame(p); until(p) { !bowl(p) }
            assertEquals(xp, p.skills.totalXp); assertFalse(p.locks.isMovementLocked)
            assertEquals(0L, getAttribute(p, TearsOfGuthix.attributePreviousDate, 0L))
        }
    }

    @Test fun theRulesOfTimeAndReward() {
        assertEquals(listOf(10.0, 10.0, 10.1, 59.4, 60.0, 60.0), listOf(0.0, 26.0, 27.0, 13363.0, 13500.0, 2e8).map { TearsOfGuthixMinigame.xpPerTear(it) })
        assertEquals(listOf(10, 10, 9, 1, 0), listOf(50, 46, 45, 1, 0).map { TearsOfGuthixMinigame.timeBar(it, 50) })
        visitor("tog-week").use { p ->
            val day = 86_400_000L; val midnight = platform.clock.GameClock.wallMillis() / day * day
            for ((ago, left) in listOf(0 to 7, 1 to 6, 6 to 1, 7 to 0)) {
                setAttribute(p, TearsOfGuthix.attributePreviousDate, midnight - ago * day + day - 1)
                assertEquals(left, TearsOfGuthix.daysLeft(p), "late $ago days ago")
            }
        }
    }

    @Test fun theLowestSkillMayBeDungeoneering() {
        visitor("tog-dg").use { p ->
            for (skill in 0 until Skills.NUM_SKILLS) p.skills.setStaticLevel(skill, 30)
            fun gains(skill: Int) {
                val before = (0 until Skills.NUM_SKILLS).map { p.skills.getExperience(it) }
                setAttribute(p, TearsOfGuthixMinigame.attributeTearsCollected, 5)
                val each = TearsOfGuthixMinigame.xpPerTear(before[skill])
                TearsOfGuthixMinigame.rewardTears(p)
                for (s in 0 until Skills.NUM_SKILLS) assertEquals(before[s] + if (s == skill) 5 * each else 0.0, p.skills.getExperience(s), 0.01, Skills.SKILL_NAME[s])
            }
            p.skills.setStaticLevel(Skills.DUNGEONEERING, 20); gains(Skills.DUNGEONEERING)
            p.skills.setStaticLevel(Skills.FISHING, 10); gains(Skills.FISHING)
        }
        assertEquals("You feel the mysteries of Daemonheim unravel.", TearsOfGuthixMinigame.rewardText.last())
    }

    @Test fun eachSideOfJunaHasItsMusic() {
        fun track(l: Location) = l.region.let { r -> r.musicZones.firstOrNull { it.borders.insideBorder(l.x, l.y) }?.musicId ?: r.music }
        assertEquals(397, track(OUTSIDE)); assertEquals(398, track(INSIDE)); assertEquals(398, track(Location.create(3260, 9517, 2)))
    }

    @Test fun aLightCreatureCarriesItsRiderOver() {
        visitor("tog-rider", Location.create(3241, 9525, 2)).use { p ->
            visitor("tog-second", Location.create(3241, 9524, 2)).use { q ->
                for (north in listOf(false, true)) {
                    val from = if (north) TearsOfGuthixListeners.SOUTH_LEDGE else Location.create(3230, 9526, 2)
                    val to = if (north) TearsOfGuthixListeners.NORTH_LEDGE else TearsOfGuthixListeners.SOUTH_LEDGE
                    p.location = from; heard(p)
                    val creature = NPC.create(NPCs.LIGHT_CREATURE_2021, Location.create(3225, 9517, 2)).also { it.isRespawn = false; it.init() }
                    TearsOfGuthixListeners.crossTheChasm(p, creature)
                    TestUtils.advanceTicks(2, false)
                    TearsOfGuthixListeners.crossTheChasm(q, creature)
                    assertFalse(q.locks.isMovementLocked, "that one is carrying someone")
                    until(p) { creature.id == NPCs.LIGHT_CREATURE_2022 }
                    until(p) { p.location != from }
                    until(p) { assertEquals(p.location, creature.location, "they go together"); p.location == to }
                    until(p) { !p.locks.isMovementLocked }
                    assertEquals(NPCs.LIGHT_CREATURE_2021, creature.id); assertEquals(1.0, creature.location.getDistance(to), "off the rider's tile, where the client would not draw it")
                    assertEquals(to, p.location); assertFalse(p.locks.isMovementLocked); assertFalse(p.walkingQueue.isRunDisabled)
                    val sounds = heard(p).filter { it in 1792..1799 }
                    assertEquals(Sounds.LIGHT_CREATURE_UP_1799, sounds.first()); assertEquals(Sounds.LIGHT_CREATURE_DOWN_1792, sounds.last())
                    assertTrue(sounds.count { it == Sounds.LIGHT_CREATURE_LOOP_1798 } > 10)
                    creature.clear()
                }
            }
        }
    }

    @Test fun junaShowsTheRocksAndLetsGo() {
        visitor("tog-quest").use { p ->
            for (skill in listOf(Skills.FIREMAKING, Skills.CRAFTING, Skills.MINING)) p.skills.setStaticLevel(skill, 50)
            openDialogue(p, JunaDialogueFile(false), NPC(NPCs.JUNA_2023))
            var lines = 0; var held = false
            while (p.dialogueInterpreter.dialogue != null && lines++ < 40) {
                p.dialogueInterpreter.handle(0, 2); TestUtils.advanceTicks(1, false) // on, or the first option
                held = held || getAttribute(p, "close_c_", false)
            }
            assertTrue(held, "her view of the rocks is not walked away from")
            assertTrue(lines < 40, "her last line stays")
            assertEquals(1, getQuestStage(p, Quests.TEARS_OF_GUTHIX))
            assertFalse(getAttribute(p, "close_c_", false)); assertFalse(p.interfaceManager.hasChatbox())
        }
    }

    @Test fun lightCreaturesKeepOverTheChasm() {
        visitor("tog-watch", Location.create(3229, 9526, 2)).use {
            val home = Location.create(3225, 9517, 2)
            val creature = NPC.create(NPCs.LIGHT_CREATURE_2021, home).also { c -> c.isRespawn = false; c.init() }
            val rests = HashSet<Location>()
            repeat(1500) { TestUtils.advanceTicks(1, false); if (!creature.walkingQueue.hasPath()) rests += creature.location }
            assertTrue(rests.size > 10, "$rests")
            for (l in rests) {
                assertTrue(RegionManager.getClippingFlag(2, l.x, l.y) and 0x200000 != 0, "on a ledge at $l")
                assertTrue(maxOf(kotlin.math.abs(l.x - home.x), kotlin.math.abs(l.y - home.y)) <= 10, "gone to $l")
            }
            creature.clear()
        }
    }
}
