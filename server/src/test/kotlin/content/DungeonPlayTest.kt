package content

import MockSession
import TestUtils
import content.minigame.dungeoneering.*
import core.api.inEquipment
import core.api.inInventory
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListeners
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** What a party meets in play on Daemonheim's floors, beyond each piece's own test: what is there, for whom, and that it works. */
class DungeonPlayTest {
    companion object { init { Sweep.boot() } }

    private fun with(tag: String, s: DungeonSettings, level: Int = 1, seed: Long = 1L, party: Int = 1, body: (List<Player>, Dungeon) -> Unit) {
        val ps = (1..party).map { i -> TestUtils.getMockPlayer("dgplay-$tag-$i") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                for (k in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(k, if (k == Skills.HITPOINTS) maxOf(10, level) else level); p.skills.setLevel(k, level) }
                p.skills.updateCombatLevel(); p.skills.lifepoints = p.skills.maximumLifepoints
            }
            val d = Dungeon(s, ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            body(ps, d)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    private fun tiles(d: Dungeon, room: Int) = (0 until 16).flatMap { x -> (0 until 16).map { y -> d.map.roomBase(room).transform(x, y, 0) } }
    private fun lying(d: Dungeon, room: Int) = tiles(d, room).toSet().let { t -> GroundItemManager.getItems().filter { it.location in t } }

    @Test fun the_behemoth_does_not_fight_while_it_eats() {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(9, it) == Boss.GLUTTONOUS_BEHEMOTH }
        with("eat", DungeonSettings(9, 1, DungeonSize.SMALL, 1), 99, seed) { (p), d ->
            d.open(d.layout.boss)
            val b = d.bossMonster!!.fight as Behemoth; val npc = b.npc
            npc.isAggressive = false
            p.properties.isRetaliating = false
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2); TestUtils.advanceTicks(1, false)
            npc.properties.combatPulse.stop()
            npc.skills.lifepoints = npc.skills.maximumLifepoints / 3
            TestUtils.advanceTicks(2, false)
            assertNotNull(b.eating, "it goes to its carcass")
            npc.onImpact(p, BattleState(p, npc))
            assertFalse(npc.properties.combatPulse.isAttacking, "a hit turned it from its meal")
            p.properties.teleportLocation = b.carcasses[0].transform(2, 0, 0); TestUtils.advanceTicks(2, false)
            assertNull(b.eating)
            npc.properties.combatPulse.stop()
            npc.onImpact(p, BattleState(p, npc))
            assertTrue(npc.properties.combatPulse.isAttacking, "driven off it, it fights back")
        }
    }
}
