package tests

import TestUtils
import content.quest.defenderofvarrock.DefenderListeners
import content.quest.defenderofvarrock.DefenderOfVarrock
import content.quest.forgettabletale.ForgettableTaleListeners
import content.quest.summersend.SummersEndListeners
import content.quest.summersend.SummersEndStartup
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Scenery a quest adds at startup is still there after its region sleeps and loads again (an empty region unloads,
 *  and the reload reads the cache's map alone). */
class LastingSceneryTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun reload(l: Location) {
        val r = RegionManager.forId(l.regionId)
        Region.load(r)
        assertTrue(r.flagInactive(true), "region ${r.id} would not unload")
        Region.load(r)
    }

    @Test fun questSceneryAddedAtStartupOutlastsARegionReload() {
        ForgettableTaleListeners().startup()
        SummersEndStartup().startup()
        DefenderListeners().startup()
        val firstPrint = DefenderListeners.TRAIL.first().let { (_, x, y) ->
            val from = DefenderOfVarrock.GRAVEYARD_ARRIVAL
            Location.create(from.x + ((x - from.x) * 0.25).toInt(), from.y + ((y - from.y) * 0.25).toInt(), 0)
        }
        val added = mapOf(
            "Forgettable Tale's Keldagrim cart" to (Location.create(2919, 10164, 0) to ForgettableTaleListeners.KELDAGRIM_CART),
            "Summer's End's rubble" to (SummersEndListeners.RUBBLE_TILE to SummersEndListeners.RUBBLE),
            "Defender of Varrock's first footprint" to (firstPrint to DefenderListeners.GRAVEYARD_PRINTS[0]),
        )
        added.values.forEach { (l, _) -> reload(l) }
        val lost = added.filter { (_, v) -> RegionManager.getObject(v.first.x, v.first.y, v.first.z, v.second) == null }
        assertTrue(lost.isEmpty(), "gone after a reload: ${lost.keys}")
    }
}
