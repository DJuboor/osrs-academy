package content.item

import core.api.hasLineOfSight
import core.api.playGlobalAudio
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.Sounds

/**
 * Korasi's sword and its special, Disrupt, as October 2010 had them (the wiki of December 2010): 60% of the bar for a
 * magic hit that never misses and goes through protection prayers, from half to one and a half times the wielder's
 * maximum melee hit. In a multi-combat area the least is dropped (none to one and a half times; the wiki of July 2011)
 * and it jumps on to the nearest of those around that the last one struck can see, twice: the second takes half the
 * first hit, the third a quarter. It trains Magic, not the melee style. The sword was The Void Stares Back's reward,
 * which this world lacks (the Void Knights may sell it: content.minigame.pestcontrol.KorasiReward); the item and its
 * look are build 634's (Korasi634.kt in the cache tool), as is Disrupt's animation; its spots and sounds are 530's own.
 */
@Initializable
class KorasiSword : MeleeSwingHandler(), Plugin<Any> {
    override fun newInstance(arg: Any?): Plugin<Any> {
        CombatStyle.MELEE.swingHandler.register(ID, this)
        return this
    }

    override fun fireEvent(identifier: String?, vararg args: Any?): Any = Unit

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (victim == null || state == null) return -1
        if (!player.settings.drainSpecial(SPECIAL_ENERGY)) return -1
        val max = calculateHit(player, victim, 1.0)
        val first = if (victim.properties.isMultiZone) disruptMulti(max) else disrupt(max)
        state.style = CombatStyle.MAGIC
        state.targets = chain(player, victim).mapIndexed { i, e ->
            BattleState(player, e).also { it.style = CombatStyle.MAGIC; it.estimatedHit = first shr i }
        }.toTypedArray()
        return 1
    }

    /** Protection prayers don't cut it; the hit is only kept to what its own target has left. */
    override fun getFormattedHit(attacker: Entity, victim: Entity, state: BattleState, rawHit: Int): Int =
        formatHit(state.victim ?: victim, rawHit)

    override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
        for (s in state?.targets ?: return) {
            if (s != null && s.estimatedHit > -1) s.victim.impactHandler.handleImpact(entity, s.estimatedHit, CombatStyle.MAGIC, s)
        }
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.visualize(ANIMATION, CAST)
        playGlobalAudio(entity.location, Sounds.GODWARS_GODSWORD_SPECIAL_ATTACK_3865)
    }

    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
        for (s in state?.targets ?: return) {
            val struck = s?.victim ?: continue
            struck.visualize(struck.properties.defenceAnimation, STRIKE)
            playGlobalAudio(struck.location, Sounds.GODWARS_SARADOMIN_MAGIC_IMPACT_3853)
        }
    }

    /** Magic and Hitpoints, as a spell's damage trains them: 2 Magic a point, as OSRS gives for the same special. */
    override fun addExperience(entity: Entity?, victim: Entity?, state: BattleState?) {
        val player = entity as? Player ?: return
        if (state == null || (victim is Player && player.ironmanManager.isIronman)) return
        val share = if (victim is NPC) victim.behavior.getXpMultiplier(victim, player) else 1.0
        val hit = state.totalDamage
        player.skills.addExperience(Skills.HITPOINTS, hit * 1.33 * share, true)
        player.skills.addExperience(Skills.MAGIC, hit * EXPERIENCE_MOD / 2 * share, true)
    }

    companion object {
        const val ID = 16590
        const val SPECIAL_ENERGY = 60
        private val ANIMATION = Animation(11880, Priority.HIGH)
        private val CAST = Graphics(1729)
        private val STRIKE = Graphics(1730)

        /** 50% to 150% of [max]. */
        @JvmStatic
        fun disrupt(max: Int): Int = max / 2 + RandomFunction.random(max + 1)

        /** None to 150% of [max]. */
        @JvmStatic
        fun disruptMulti(max: Int): Int = RandomFunction.random(max + max / 2 + 1)

        /** [victim], then in a multi-combat area up to two more: each the nearest attackable one to the one before. */
        @JvmStatic
        fun chain(player: Player, victim: Entity): List<Entity> {
            val hit = mutableListOf(victim)
            if (!victim.properties.isMultiZone) return hit
            while (hit.size < 3) {
                val from = hit.last()
                hit += RegionManager.getLocalEntities(from.location, CHAIN_REACH)
                    .filter { it != player && it !in hit && it.properties.isMultiZone && it.isAttackable(player, CombatStyle.MAGIC, false) }
                    .sortedBy { it.location.getDistance(from.location) }.firstOrNull { hasLineOfSight(from, it) } ?: break
            }
            return hit
        }

        private const val CHAIN_REACH = 3
    }
}
