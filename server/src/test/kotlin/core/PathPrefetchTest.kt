package core

import MockPlayer
import TestUtils
import core.game.interaction.PathPrefetch
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.tools.RandomFunction
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * The walks' paths found ahead on all cores (PathPrefetch) leave a tick's outcome as the game thread alone made it: a
 * crowd walking about Lumbridge's castle (walls, doors, tiles nobody can reach) and fighting its cows, from the same
 * seeds, ends every tick in the same state (each player's tile, hitpoints, inventory and target, each cow's tile,
 * hitpoints and target, the world's generator) with the paths found ahead as without; and every path taken, a walk's
 * to its tile or a fighter's to its cow, is the path the game thread's own search finds at that moment, also in ticks
 * where the map changed under the walks.
 */
class PathPrefetchTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val castle = Location.create(3200, 3200, 0) // Lumbridge's castle and its yard, 40 tiles a side

    @AfterEach fun tidy() { PathPrefetch.mode = PathPrefetch.Mode.AUTO; PathPrefetch.verify = false }

    @Test fun aCrowdThatWalksAndFightsEndsEachTickAsWithoutIt() {
        clearSpawns()
        val alone = run(PathPrefetch.Mode.OFF)
        assertTrue(alone.last().lines().any { it.startsWith("cow") && !it.contains(" 250 ") }, "the cows were fought")
        assertEquals(alone, run(PathPrefetch.Mode.OFF), "the scene repeats from its seeds without the prefetch (the comparison's control)")
        PathPrefetch.counts()
        PathPrefetch.takenToEntities = 0
        val ahead = run(PathPrefetch.Mode.ALWAYS)
        val (taken, _, _) = PathPrefetch.counts()
        assertTrue(taken > 500, "paths were found ahead and taken ($taken)")
        assertTrue(PathPrefetch.takenToEntities > 20, "and fighters' paths to their cows among them (${PathPrefetch.takenToEntities})")
        for (t in alone.indices) assertEquals(alone[t], ahead[t], "tick $t")
    }

    @Test fun everyPathTakenIsTheOneTheGameThreadFinds() {
        clearSpawns()
        PathPrefetch.verify = true
        PathPrefetch.counts()
        run(PathPrefetch.Mode.ALWAYS, ticks = 80, fights = false, mapChanges = true)
        val (taken, refused, differed) = PathPrefetch.counts()
        assertTrue(taken > 500, "paths were found ahead and taken ($taken)")
        assertTrue(refused > 0, "a path found before the map changed is not taken ($refused)")
        assertEquals(0, differed, "paths taken that differ from the game thread's own search")
        PathPrefetch.takenToEntities = 0
        run(PathPrefetch.Mode.ALWAYS, ticks = 80)
        assertTrue(PathPrefetch.takenToEntities > 20, "fighters' paths to their cows were found ahead and taken (${PathPrefetch.takenToEntities})")
        assertEquals(0, PathPrefetch.counts().third, "a fighter's path taken that differs from the game thread's own search")
    }

    /** The regions' own spawns out of the way: their wandering would draw from the world's generator differently in each run. */
    private fun clearSpawns() {
        val regions = (0..1).flatMap { dx -> (0..1).map { dy -> castle.transform(dx * 64 - 32, dy * 64 - 32, 0).regionId } }.toSet()
        Repository.npcs.toTypedArray().filter { it.location.regionId in regions }.forEach { it.isRespawn = false; it.clear() }
    }

    /**
     * One run of the scene on [mode]: 120 people, 12 cows, [ticks] ticks of walk clicks (inside rooms, through doors, at
     * walls) and, with [fights], attacks on the cows; with [mapChanges], a pulse ahead of the walks sets or clears a tile's
     * flag every fifth tick. The state after each tick.
     */
    private fun run(mode: PathPrefetch.Mode, ticks: Int = 60, fights: Boolean = true, mapChanges: Boolean = false): List<String> {
        PathPrefetch.mode = mode
        GameWorld.ticks = 10_000
        RandomFunction.RANDOM.setSeed(42)
        val rnd = Random(9)
        fun near() = castle.transform(rnd.nextInt(40), rnd.nextInt(40), 0)
        val ps = (0 until 120).map { i ->
            TestUtils.getMockPlayer("pp$i").also { p ->
                p.session.lastPing = Long.MAX_VALUE
                p.location = near()
                p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.setLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99
                platform.rl.Rolls.group(listOf(p), 7L, i) // a player's fights draw from its own seeded generator
            }
        }
        val cows = (0 until 12).map { NPC(81, near()).also { n -> n.init(); n.isRespawn = false; n.skills.setStaticLevel(Skills.HITPOINTS, 250); n.skills.setLevel(Skills.HITPOINTS, 250); n.skills.lifepoints = 250 } }
        val flagged = castle.transform(20, 20, 0)
        val out = ArrayList<String>()
        try {
            repeat(ticks) { t ->
                for (p in ps) when (rnd.nextInt(6)) {
                    0, 1 -> { val to = near(); PacketProcessor.enqueue(Packet.WorldspaceWalk(p, to.x, to.y, rnd.nextBoolean())) }
                    2 -> if (fights && rnd.nextInt(4) == 0) p.attack(cows[rnd.nextInt(cows.size)])
                }
                if (mapChanges && t % 5 == 0) GameWorld.Pulser.submit(object : core.game.system.task.Pulse(1) {
                    override fun pulse(): Boolean {
                        if (t % 10 == 0) RegionManager.addClippingFlag(0, flagged.x, flagged.y, false, 0x100) else RegionManager.removeClippingFlag(0, flagged.x, flagged.y, false, 0x100)
                        return true
                    }
                })
                TestUtils.advanceTicks(1, false)
                out += state(ps, cows)
            }
        } finally {
            cows.forEach { it.clear() }
            ps.forEach { it.close() }
            TestUtils.advanceTicks(2, false) // their pulses see them gone and stop
        }
        return out
    }

    private fun state(ps: List<MockPlayer>, cows: List<NPC>): String = buildString {
        for (p in ps) append("${p.name} ${p.location} ${p.skills.lifepoints} ${p.inventory.toArray().filterNotNull().map { it.id to it.amount }} ${p.properties.combatPulse.getVictim()?.location}\n")
        for (n in cows) append("cow ${n.location} ${n.skills.lifepoints} ${n.properties.combatPulse.getVictim()?.name}\n")
        append("rng ${RandomFunction.RANDOM.nextLong().also { RandomFunction.RANDOM.setSeed(it) }}") // its state: a draw, and the draw as the next seed (the same in every run)
    }
}
