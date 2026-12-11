package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.skill.thieving.Stall
import content.skill.thieving.StallThiefPulse
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import platform.scaling.Preset

/** A stall's refill after a theft (StallThiefPulse): Keldagrim's own timings, then the respawn dial, or the next tick
 *  with instant_resources. */
class StallRespawnTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    /** Steals once from Keldagrim's bakery stall (6163) in an open field; the stall's id each tick for [ticks] ticks after. */
    private fun steal(name: String, ticks: Int): List<Int?> {
        val at = Location.create(2972, 3534, 0) // open field, no guards
        val stall = Scenery(6163, at, 10, 0)
        SceneryBuilder.add(stall)
        val p = TestUtils.getMockPlayer(name)
        try {
            p.location = at.transform(0, -1, 0)
            p.skills.setStaticLevel(Skills.THIEVING, 99)
            p.skills.setLevel(Skills.THIEVING, 99)
            p.pulseManager.run(StallThiefPulse(p, stall, Stall.forObject(stall)))
            var waited = 0
            while (RegionManager.getObject(at)?.id == 6163 && waited++ < 20) TestUtils.advanceTicks(1, false)
            return (1..ticks).map { TestUtils.advanceTicks(1, false); RegionManager.getObject(at)?.id }
        } finally {
            p.pulseManager.clear(); p.close()
            RegionManager.getObject(at)?.let { SceneryBuilder.remove(it) }
        }
    }

    @Test fun keldagrimsBakeryRefillsAtTwiceTheBakersTimeOn2009sRates() {
        val ids = at("authentic") { steal("stall-2009", 14) }
        val bakers = Stall.BAKER_STALL.delay // 2009's baker's stall; Keldagrim's bakery takes twice as long
        assertEquals(1, ids.take(bakers * 2 - 2).toSet().size, "empty and unchanged until Keldagrim's refill: $ids")
        assertEquals(6163, ids.last(), "refilled by then: $ids")
    }

    @Test fun withInstantResourcesTheStallIsBackAtOnce() {
        val ids = at("express") { steal("stall-express", 3) }
        assertEquals(6163, ids.last(), "back the next tick or so: $ids")
    }
}
