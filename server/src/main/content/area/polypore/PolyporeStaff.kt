package content.area.polypore

import core.api.sendMessage
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MagicSwingHandler
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * The polypore staff's own spell (Polypore Strike), cast when no spell is chosen (Player.getSwingHandler asks [swingHandler]
 * first): a charge a cast and no runes, every 5 ticks at 6 tiles (7 on longrange, January 2012's wiki), a hit of up to
 * (5 x Magic - 180) / 10 at magic's accuracy, the staff's +13% magic damage on top, Magic XP for the damage only (2
 * a point, as a powered staff's). A chosen spell casts as from any staff. Its look: 699's own cast (seq 12701, a spin
 * and crouch) with the spore glow, cloud and burst (spots 2901-2903).
 */
object PolyporeStaff : MagicSwingHandler() {
    private val CAST = Animation(12701, core.game.node.entity.impl.Animator.Priority.HIGH)
    private val START = Graphics(2901)
    private const val PROJECTILE = 2902
    private val SPLASH = Graphics(85, 96)
    private val IMPACT = Graphics(2903)
    const val DAMAGE_BONUS = 13

    @JvmStatic fun swingHandler(player: Player, weaponId: Int): CombatSwingHandler? =
        if (weaponId in intArrayOf(Polypore.STAFF, Polypore.STAFF_DEGRADED, Polypore.STAFF_SPENT) &&
            player.properties.spell == null && player.properties.autocastSpell == null) this else null

    /** (5 x Magic - 180) / 10 (2011's life points are ten of ours), with the staff's 13%. */
    fun max(player: Player): Int {
        val base = (5 * player.skills.getLevel(Skills.MAGIC) - 180) / 10.0
        return maxOf(1, (base * (100 + DAMAGE_BONUS) / 100).toInt())
    }

    override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
        if (entity is Player && PolyporeItems.staffCharges(entity.equipment[3] ?: return InteractionType.NO_INTERACT) <= 0) {
            sendMessage(entity, "Your staff has no charges left.")
            entity.properties.combatPulse.stop()
            return InteractionType.NO_INTERACT
        }
        val range = if (entity.properties.attackStyle.style == WeaponInterface.STYLE_LONG_RANGE) 7 else 6
        if (!entity.location.withinDistance(victim.location, range)) return InteractionType.MOVE_INTERACT
        return super.canSwing(entity, victim)
    }

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (victim == null || state == null || !PolyporeItems.useStaffCharge(player)) return -1
        state.style = CombatStyle.MAGIC
        state.spell = null
        state.targets = null
        state.estimatedHit = if (isAccurateImpact(entity, victim, CombatStyle.MAGIC)) {
            state.maximumHit = max(player)
            minOf(RandomFunction.random(state.maximumHit + 1), victim.skills.lifepoints)
        } else -1
        return 2 + (entity.location.getDistance(victim.location) / 3).toInt()
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.visualize(CAST, START)
        Projectile.create(entity, victim, PROJECTILE, 40, 36, 52, 75, 15).send()
    }

    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
        victim ?: return
        victim.graphics(if (state == null || state.estimatedHit < 0) SPLASH else IMPACT)
    }

    override fun addExperience(entity: Entity?, victim: Entity?, state: BattleState?) {
        val player = entity as? Player ?: return
        val hit = state?.estimatedHit?.coerceAtLeast(0) ?: return
        val mod = if (victim is NPC) victim.behavior.getXpMultiplier(victim, player) else 1.0
        player.skills.addExperience(Skills.MAGIC, hit * 2.0 * mod, true)
        player.skills.addExperience(Skills.HITPOINTS, hit * 1.33 * mod, true)
    }
}
