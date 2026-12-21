package content.skill.agility

import TestUtils
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Sounds

/** Agility obstacles make their sounds: a crossing's sound lasts as long as the walk, and every Gnome course obstacle is heard. */
class AgilitySoundsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @AfterEach fun quiet() { AgilitySounds.heard = null }

    @Test fun aCrossingsSoundLastsTheWalk() {
        // log_balance is 850 ms: 7 tiles at a tile a tick (4.2 s) is 5 of them
        assertEquals(listOf(0 to 5), AgilitySounds.parts(Sounds.LOG_BALANCE_2470, 7))
        // monkeybars_loop is 300 ms: 6 tiles is 12, in parts of at most 7 (an area sound's most), the second when the first ends
        assertEquals(listOf(2 to 7, 6 to 5), AgilitySounds.parts(Sounds.MONKEYBARS_LOOP_2466, 6, 2))
        // at least once, however short
        assertEquals(listOf(0 to 1), AgilitySounds.parts(Sounds.SIDESTEP_2485, 0))
    }

    /** The Gnome Stronghold course's obstacles, each with the sound it must make (the pipe's squeeze in is its seq's own). */
    private val gnome = linkedMapOf(
        2295 to Sounds.LOG_BALANCE_2470,
        2285 to Sounds.ROPECLIMB_2482,
        35970 to Sounds.TREE_CLIMBING_1705,
        2312 to Sounds.TIGHTROPE_2495,
        2314 to Sounds.TREE_CLIMBING_1705,
        2286 to Sounds.ROPECLIMB_2482,
        154 to Sounds.SQUEEZE_OUT_2490
    )

    private fun find(id: Int): Scenery {
        for (z in 0..2) for (x in 2470..2492) for (y in 3414..3440) {
            val o = RegionManager.getObject(Location.create(x, y, z))
            if (o != null && o.id == id) return o
        }
        error("no scenery $id on the Gnome course")
    }

    @Test fun everyGnomeObstacleMakesItsSound() {
        val course = GnomeStrongholdCourse()
        course.configure()
        for ((id, sound) in gnome) {
            TestUtils.getMockPlayer("gnome$id").use { p ->
                p.skills.setStaticLevel(Skills.AGILITY, 99); p.skills.setLevel(Skills.AGILITY, 99)
                val o = find(id)
                p.location = course.getDestination(p, o) ?: o.location
                val heard = ArrayList<Int>()
                AgilitySounds.heard = { who, s, _ -> if (who === p) heard += s }
                course.handle(p, o, "")
                assertTrue(sound in heard, "obstacle $id: heard $heard")
            }
        }
    }
}
