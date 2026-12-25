package tests

import TestUtils
import content.skill.slayer.DeathspawnBehavior
import content.skill.slayer.NechryaelBehavior
import content.skill.slayer.Superiors
import content.skill.slayer.Tasks
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.skill.Skills
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** The Nechryael and its superior in the Slayer Tower: they fight on beside their death spawns, which stay in the room. */
class NechryaelTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            NPCBehavior.register(Tasks.NECHRYAELS.npcs, NechryaelBehavior())
            NPCBehavior.register(intArrayOf(NPCs.DEATH_SPAWN_1614), DeathspawnBehavior())
        }
    }

    @Test fun itFightsOnBesideItsDeathSpawn() {
        for (superior in listOf(false, true)) TestUtils.getMockPlayer("nech$superior").use { p ->
            p.location = Location.create(3443, 3557, 2)
            for (s in listOf(Skills.HITPOINTS, Skills.DEFENCE, Skills.SLAYER)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            RegionManager.forId(p.location.regionId).flagActive()
            val npc = if (superior) Superiors.spawn(p, Superiors.ALL.first { it.task == Tasks.NECHRYAELS })
                else NPC.create(1613, p.location.transform(1, 0, 0)).also { it.isRespawn = false; it.init(); it.attack(p) }
            TestUtils.advanceTicks(10, false)
            (npc.behavior as NechryaelBehavior).spawnDeathSpawn(npc, p)
            var swings = 0; var last = npc.properties.combatPulse.lastSentAttack
            repeat(60) {
                p.skills.heal(99); TestUtils.advanceTicks(1, false)
                npc.properties.combatPulse.lastSentAttack.let { a -> if (a != last) { swings++; last = a } }
            }
            (npc.behavior as NechryaelBehavior).getSpawns(npc).toList().forEach { it.clear() }; npc.clear()
            assertTrue(swings > 8, "superior $superior swung $swings times in 60 ticks")
        }
    }

    @Test fun aDeathSpawnNeverComesThroughAWall() {
        val behavior = NechryaelBehavior()
        var walls = 0
        for (x in 3436..3451) for (y in 3554..3575) {
            val at = Location.create(x, y, 2)
            if (RegionManager.isClipped(at)) continue
            val npc = NPC(1613, at)
            for (d in Direction.values()) {
                npc.direction = d
                if (!d.canMove(at.transform(d))) walls++
                val tile = behavior.spawnTile(npc)
                assertTrue(tile == at || Direction.getDirection(at, tile).canMove(tile), "from $at facing $d to $tile")
            }
        }
        assertTrue(walls > 0, "the room has walls to face")
    }
}
