package content

import TestUtils
import core.cache.def.impl.AnimationDefinition
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.Animator
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** An attack and a block of the same tick: the attack is the one the clients get (Animator.losesBlock). */
class AttackOverBlockTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val goblin = 101
    private val abyssalDemon = 1615 // no block of its own in npc_configs.json

    /** The animation this tick's update carries for [e], or null. */
    private fun sent(e: Entity): Int? =
        e.updateMasks.academyFlags().firstOrNull { it.first == EntityFlag.Animate }?.let { (it.second as Animation).id }

    private fun swing(by: Entity, at: Entity) = assertTrue(core.game.node.entity.combat.CombatPulse.swing(by, at, CombatStyle.MELEE.swingHandler))

    private fun fight(id: Int, test: (Player, NPC) -> Unit) {
        TestUtils.getMockPlayer("attackoverblock$id").use { p ->
            val n = NPC(id, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                for (e in listOf(p, n)) { e.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99); e.skills.setLifepoints(99) }
                n.updateMasks.reset(); p.updateMasks.reset()
                test(p, n)
            } finally { n.clear() }
        }
    }

    @Test fun bothAttacksShowWhoeverSwingsFirst() {
        for (monsterFirst in listOf(true, false)) fight(goblin) { p, n ->
            if (monsterFirst) { swing(n, p); swing(p, n) } else { swing(p, n); swing(n, p) }
            assertEquals(n.properties.attackAnimation.id, sent(n), "the goblin's, goblin first: $monsterFirst")
            assertEquals(p.properties.attackAnimation.id, sent(p), "the player's, goblin first: $monsterFirst")
        }
    }

    @Test fun aBlockShowsWhenNothingElseDoes() = fight(goblin) { p, n ->
        swing(p, n)
        assertEquals(n.properties.defenceAnimation.id, sent(n))
    }

    @Test fun aBlockShowsTheTickAfterAnAttack() = fight(goblin) { p, n ->
        swing(n, p)
        core.game.world.GameWorld.pulse(); n.updateMasks.reset()
        swing(p, n)
        assertEquals(n.properties.defenceAnimation.id, sent(n), "the client weighs the two by their own priorities")
    }

    @Test fun aMonsterWithoutABlockIsNotReset() = fight(abyssalDemon) { p, n ->
        assertTrue(n.properties.defenceAnimation.id <= 0, "the demon has no block here")
        swing(p, n)
        assertNull(sent(n), "a reset would cut an attack of the tick before")
        swing(n, p); swing(p, n)
        assertEquals(n.properties.attackAnimation.id, sent(n))
    }

    @Test fun anAttackOfLowerPriorityShowsOverABlock() = fight(goblin) { p, n ->
        assertEquals(Animator.Priority.HIGH, n.properties.defenceAnimation.priority)
        swing(p, n)
        assertTrue(n.animate(Animation(6184)), "a boss's attack made without a priority")
        assertEquals(6184, sent(n))
    }

    @Test fun theBlocksGraphicStaysAndAResetWaits() = fight(goblin) { p, n ->
        swing(n, p)
        assertTrue(n.visualize(n.properties.defenceAnimation, Graphics(76)))
        assertEquals(n.properties.attackAnimation.id, sent(n))
        assertEquals(76, n.animator.graphics?.id)
        n.updateMasks.reset(); core.game.world.GameWorld.pulse()
        n.animate(n.properties.defenceAnimation)
        n.animator.stop()
        assertEquals(n.properties.defenceAnimation.id, sent(n), "a reset does not take a block away")
    }

    /** What makes it OSRS's: the cache itself ranks a weapon's swing over a block. */
    @Test fun theCacheRanksASwingOverABlock() {
        for (swing in listOf(422, 423, 390, 426)) assertTrue(AnimationDefinition.forId(swing).anInt2142 > AnimationDefinition.forId(404).anInt2142, "$swing")
    }
}
