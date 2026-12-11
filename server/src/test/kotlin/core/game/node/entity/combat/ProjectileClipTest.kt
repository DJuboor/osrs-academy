package core.game.node.entity.combat

import TestUtils
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * The projectile check's kept answer (an attacker keeps its last one while both stand where they did and no
 * clipping under them has changed) is the one a search gives: a boss several tiles a side and a player about it, either
 * moving now and then, walls going up and coming down between them, asked both ways for a projectile and for a reach.
 */
class ProjectileClipTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theKeptAnswerIsTheSearchs() {
        val rnd = Random(11)
        val home = Location.create(3195, 3195, 0) // by a corner where four regions meet
        val boss = NPC.create(50, home).also { it.init() }
        val walls = HashSet<Location>()
        TestUtils.getMockPlayer("clipkept").use { p ->
            TestUtils.getMockPlayer("clipfresh").use { fresh ->
                try {
                    assertTrue(boss.size() > 1, "a boss of several tiles a side")
                    var clear = 0; var blocked = 0
                    repeat(4000) { step ->
                        if (step == 0 || rnd.nextInt(6) == 0) p.location = home.transform(rnd.nextInt(-8, 14), rnd.nextInt(-8, 14), 0)
                        if (rnd.nextInt(40) == 0) boss.location = home.transform(rnd.nextInt(-2, 3), rnd.nextInt(-2, 3), 0)
                        if (rnd.nextInt(10) == 0) {
                            val at = home.transform(rnd.nextInt(-8, 14), rnd.nextInt(-8, 14), 0)
                            if (walls.add(at)) RegionManager.addClippingFlag(0, at.x, at.y, true, 0x20000)
                            else { walls.remove(at); RegionManager.removeClippingFlag(0, at.x, at.y, true, 0x20000) }
                        }
                        fresh.location = p.location
                        for (close in listOf(false, true)) {
                            // the search itself: an attacker that has never asked, standing where the asker stands
                            fresh.clipSeen = null
                            val bossAsks = CombatSwingHandler.isProjectileClipped(NPC.create(50, boss.location), p, close)
                            val playerAsks = CombatSwingHandler.isProjectileClipped(fresh, boss, close)
                            assertEquals(bossAsks, CombatSwingHandler.isProjectileClipped(boss, p, close), "step $step: the boss at ${boss.location} to ${p.location}, close $close")
                            assertEquals(playerAsks, CombatSwingHandler.isProjectileClipped(p, boss, close), "step $step: from ${p.location} to the boss at ${boss.location}, close $close")
                            if (playerAsks) clear++ else blocked++
                        }
                    }
                    assertTrue(clear > 500 && blocked > 500, "both answers met: $clear clear, $blocked blocked")
                } finally {
                    for (at in walls) RegionManager.removeClippingFlag(0, at.x, at.y, true, 0x20000)
                    boss.clear()
                }
            }
        }
    }
}
