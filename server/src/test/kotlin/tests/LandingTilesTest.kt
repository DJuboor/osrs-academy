package tests

import TestUtils
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Tiles quests teleport a player to (open-notes' guessed landings, checked against the map): each one is a tile
 *  to stand on, with a step off it. A wall or a table there leaves the player stuck. */
class LandingTilesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun walkable(l: Location): Boolean = RegionManager.isTeleportPermitted(l) &&
        (-1..1).flatMap { dx -> (-1..1).map { dy -> l.transform(dx, dy, 0) } }.filter { it != l }
            .any { val p = Pathfinder.find(l, it); p.isSuccessful && !p.isMoveNear }

    @Test fun everyQuestLandingCanBeStoodOnAndWalkedOff() {
        val landings = mapOf(
            "Death to the Dorgeshuun: the real cellar" to content.quest.deathtothedorgeshuun.DttdMill.REAL_CELLAR,
            "Defender of Varrock: out of Ice Mountain" to content.quest.defenderofvarrock.DefenderOfVarrock.ICE_MOUNTAIN_EXIT,
            "Defender of Varrock: where the trail's last tree is inspected" to content.quest.defenderofvarrock.DefenderListeners.LAST_TREE_STAND,
            "Another Slice of H.A.M.: out at Dorgesh-Kaan" to content.quest.anothersliceofham.SliceListeners.DK_EXIT,
            "The Path of Glouphrie: out of the sewer" to content.quest.pathofglouphrie.PathOfGlouphrieListeners.SEWER_OUT,
            "Ratcatchers: Keldagrim's pit" to content.quest.ratcatchers.RatPits.Pit.KELDAGRIM.landing,
            "Rum Deal: the island" to content.quest.rumdeal.RumDeal.ISLAND_LANDING,
            "The Slug Menace: into the shrine" to content.quest.slugmenace.SlugMenaceListeners.INTO_SHRINE,
            "Spirit of Summer: back at the farm" to content.quest.spiritofsummer.SpiritRealm.REAL_FARM_ARRIVE,
        ) + content.quest.spiritofsummer.SpiritRealm.PORTALS.filter { it.blessed }.flatMap { listOf(
            "Summer's End: the ${it.key} portal, real side" to it.real.transform(0, 1, 0),
            "Summer's End: the ${it.key} portal, realm side" to it.realm.transform(0, 1, 0),
        ) }
        val stuck = landings.filterValues { !walkable(it) }
        assertTrue(stuck.isEmpty(), "landings a player can't stand on or walk off: $stuck")
    }
}
