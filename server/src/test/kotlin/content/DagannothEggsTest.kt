package content

import TestUtils
import content.area.waterbirth.WaterBirthDungeonZone
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/**
 * Waterbirth's eggs hatch a dagannoth spawn as a player walks beside them and close again later (2009 wiki, Dagannoth
 * spawn: "The eggs will hatch as players walk near"); the spawn has the 2009 page's 36 hitpoints.
 */
class DagannothEggsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun anEggHatchesASpawnThatAttacksAndCloses() {
        val at = Location(2458, 10147, 0) // one of the dungeon's eggs (npc_spawns.json)
        Region.load(RegionManager.forId(at.regionId))
        val egg = NPC(NPCs.EGG_2449, at).also { it.isRespawn = false; it.init() }
        val by = listOf(-1, 0, 1).flatMap { dx -> listOf(-1, 0, 1).map { dy -> at.transform(dx, dy, 0) } }
            .first { it != at && RegionManager.isTeleportPermitted(it) }
        TestUtils.getMockPlayer("dag-egg").use { p ->
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99); p.skills.lifepoints = 99
            p.location = by.transform(by.x - at.x, by.y - at.y, 0)
            WaterBirthDungeonZone().move(p, p.location, by)
            TestUtils.advanceTicks(4, false)
            assertEquals(NPCs.EGG_2451, egg.id, "the egg is open")
            val spawn = RegionManager.getLocalNPCs(at, 2).firstOrNull { it.id == NPCs.DAGANNOTH_SPAWN_2454 }
            assertNotNull(spawn, "a spawn hatched")
            assertEquals(36, spawn!!.skills.maximumLifepoints)
            assertTrue(spawn.properties.combatPulse.getVictim() == p, "it goes for the player who woke it")
            TestUtils.advanceTicks(50, false)
            assertEquals(NPCs.EGG_2449, egg.id, "the egg closes again")
            spawn.clear()
        }
        egg.clear()
    }
}
