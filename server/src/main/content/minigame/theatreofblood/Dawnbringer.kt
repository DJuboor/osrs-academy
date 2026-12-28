package content.minigame.theatreofblood

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MagicSwingHandler
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Plugin
import core.tools.RandomFunction

/**
 * The Dawnbringer, out of the skeleton's hands by Verzik's door: a powered staff that never misses, with a spell of half a swamp
 * trident's strength, and Pulsate, 35% of the bar for the [PULSATE] that goes through her shield. It falls apart with the shield, and
 * nobody takes it out of the Theatre; dropped, it lies there for the whole team.
 */
object Dawnbringer : MagicSwingHandler() {
    const val ID = 16678
    const val SKELETON = 45021
    const val ENERGY = 35
    val PULSATE = 75..150
    private const val REACH = 7
    private val CAST = Animation(1167)

    @JvmStatic fun swingHandler(player: Player, weaponId: Int): CombatSwingHandler? =
        if (weaponId == ID && player.properties.spell == null && player.properties.autocastSpell == null) this else null

    /** Half of a swamp trident's, and never under 2. */
    fun max(p: Player) = ((p.skills.getLevel(Skills.MAGIC) / 3 - 2) / 2).coerceAtLeast(2)

    override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
        if (!entity.location.withinDistance(victim.centerLocation, REACH + victim.size() / 2)) return InteractionType.NO_INTERACT
        // a spell's check draws the weapon tab anew, which switches the special bar off: it is left as it was
        val special = (entity as? Player)?.settings?.isSpecialToggled == true
        val can = super.canSwing(entity, victim)
        if (special && !(entity as Player).settings.isSpecialToggled) entity.settings.toggleSpecialBar()
        return can
    }

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val p = entity as? Player ?: return -1
        if (victim == null || state == null) return -1
        state.style = CombatStyle.MAGIC
        state.spell = null
        state.targets = null
        state.maximumHit = max(p)
        state.estimatedHit = minOf(RandomFunction.random(state.maximumHit + 1), victim.skills.lifepoints)
        return 2 + (p.location.getDistance(victim.centerLocation) / 3).toInt()
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.visualize(CAST, Graphics(3780, 92))
        Projectile.create(entity, victim, 3781, 40, 36, 52, 75, 15).send()
    }

    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) { victim?.graphics(Graphics(3782, 124)) }

    override fun addExperience(entity: Entity?, victim: Entity?, state: BattleState?) {
        val p = entity as? Player ?: return
        val hit = state?.estimatedHit?.coerceAtLeast(0) ?: return
        p.skills.addExperience(Skills.MAGIC, hit * 2.0, true)
        p.skills.addExperience(Skills.HITPOINTS, hit * 1.33, true)
    }

    /** Pulsate: only Verzik on her throne can be hurt by it so. */
    object Pulsate : MagicSwingHandler(), Plugin<Any?> { // a plugin, as the special bar's click asks each special it finds (CombatTabInterface.instantSpec)
        override fun newInstance(arg: Any?): Plugin<Any?> = this
        override fun fireEvent(identifier: String?, vararg args: Any?): Any? = null
        override fun canSwing(entity: Entity, victim: Entity) = Dawnbringer.canSwing(entity, victim)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val p = entity as? Player ?: return -1
            val f = Theatre.room(p) as? Verzik.Fight
            if (victim == null || state == null) return -1
            if (f == null || victim !== f.verzik || f.phase != 1) {
                p.settings.toggleSpecialBar()
                sendMessage(p, "Its power is only for Verzik's shield.")
                return -1
            }
            if (!p.settings.drainSpecial(ENERGY)) return -1
            state.style = CombatStyle.MAGIC
            state.estimatedHit = RandomFunction.random(PULSATE.first, PULSATE.last + 1)
            return 2 + (p.location.getDistance(victim.centerLocation) / 3).toInt()
        }

        override fun adjustBattleState(entity: Entity, victim: Entity, state: BattleState) {}
        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            val p = entity as? Player ?: return
            (Theatre.room(p) as? Verzik.Fight)?.pulsate(p, state?.estimatedHit ?: return)
        }

        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            entity.visualize(CAST, Graphics(3783, 92))
            Projectile.create(entity, victim, 3784, 40, 36, 52, 75, 15).send()
        }

        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) { victim?.graphics(Graphics(3785, 124)) }
        override fun addExperience(entity: Entity?, victim: Entity?, state: BattleState?) = Dawnbringer.addExperience(entity, victim, state)
    }

    fun has(p: Player) = inInventory(p, ID) || inEquipment(p, ID)

    /** One for the team, from the skeleton. */
    fun take(p: Player) {
        val r = Theatre.room(p) as? Xarpus.Fight ?: return
        when {
            !r.over -> sendMessage(p, "Not while Xarpus lives.")
            r.raid.dawnbringer -> sendMessage(p, "There is nothing left on the skeleton.")
            freeSlots(p) == 0 -> sendMessage(p, "You don't have enough inventory space.")
            else -> {
                r.raid.dawnbringer = true
                addItem(p, ID)
                sendItemDialogue(p, ID, "You find the Dawnbringer; you feel a pulse of energy burst through it.")
            }
        }
    }

    /** Out of [p]'s hands: with her shield, or as they leave the Theatre. */
    fun crumble(p: Player, broken: Boolean) {
        if (!has(p)) return
        removeItem(p, Item(ID), Container.INVENTORY); removeItem(p, Item(ID), Container.EQUIPMENT)
        if (broken) sendMessage(p, "The weapon falls apart in your hand as Verzik's shield is destroyed.")
    }

    /** Dropped, for any of the team to take up. */
    fun drop(p: Player) {
        if (removeItem(p, Item(ID), Container.INVENTORY)) GroundItemManager.create(GroundItem(Item(ID), p.location, 500, null))
    }

    fun configure() {
        for (s in listOf(CombatStyle.MELEE, CombatStyle.MAGIC)) s.swingHandler.register(ID, Pulsate)
    }
}
