package content.boss.zulrah

import core.api.sendMessage
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MagicSwingHandler
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.combat.equipment.Ammunition
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.config.ItemConfigParser
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The toxic blowpipe and the trident of the swamp in combat (Player.getSwingHandler asks [swingHandler] first).
 *
 * The blowpipe fires its loaded darts at the dart's range (5, 7 on longrange) every 3 ticks (2 on rapid, as darts), a tick slower on a
 * player ([slower]):
 * a dart's ranged strength on top of the blowpipe's +20, each shot a dart (Ava's devices keep 4 in 5, as for any
 * dart) and two scales in three. 25% of hits envenom (all of them against a monster with a serpentine helm worn).
 *
 * The trident casts its own spell when no spell is chosen: a charge a cast, a hit of up to Magic / 3 - 2 at magic's
 * accuracy, every 4 ticks at 10 tiles, Magic XP 2 a damage as a powered staff's; 25% of hits envenom (or all, as the
 * blowpipe's). A chosen spell casts as from any staff.
 */
object ZulrahWeapons {
    @JvmStatic fun swingHandler(player: Player, weaponId: Int): CombatSwingHandler? = when (weaponId) {
        ZulrahItems.BLOWPIPE -> Blowpipe
        ZulrahItems.TRIDENT -> if (player.properties.spell == null && player.properties.autocastSpell == null) Trident else null
        else -> null
    }

    /** The ticks more between [handler]'s shots at [victim]: one for a blowpipe at a player, OSRS's 4 (3 on rapid). */
    @JvmStatic fun slower(handler: CombatSwingHandler?, victim: Entity?): Int = if (handler is BlowpipeHandler && victim is Player) 1 else 0

    /** Toxic Siphon's projectile (OSRS's spotanim 1043, new in server/tools/cache Zulrah.kt). */
    private const val SIPHON = 2047

    /** A toxic weapon's venom: 25%, or every hit on a monster when a charged serpentine helm is worn. */
    fun toxicHit(player: Player, victim: Entity, state: BattleState) {
        if (state.estimatedHit <= 0) return
        val helm = victim is NPC && Venom.helmProtects(player)
        if (helm || RandomFunction.random(4) == 0) Venom.apply(victim, player)
    }

    object Blowpipe : BlowpipeHandler()

    /**
     * The blowpipe's special, Toxic Siphon, for half the bar: a shot at twice the accuracy and half as much damage again,
     * which heals the shooter half of what it rolled, whatever the victim had left.
     */
    @Initializable
    class ToxicSiphon : BlowpipeHandler(), Plugin<Any> {
        override fun newInstance(arg: Any?): Plugin<Any> {
            CombatStyle.RANGE.swingHandler.register(ZulrahItems.BLOWPIPE, this)
            return this
        }

        override fun fireEvent(identifier: String, vararg args: Any): Any = Unit

        override fun pay(player: Player): Boolean = player.settings.drainSpecial(50)
        override val accuracy get() = 2.0
        override val damage get() = 1.5

        override fun rolled(player: Player, hit: Int) {
            if (hit > 1) player.skills.heal(hit / 2)
        }

        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            entity.animate(SHOT)
            state?.ammunition?.projectile?.copy(entity, victim, 5.0)?.apply { projectileId = SIPHON }?.send()
        }
    }

    open class BlowpipeHandler : RangeSwingHandler() {
        protected val SHOT = Animation(11319)

        /** What a shot costs past its dart and scales; false when it can't be paid. */
        protected open fun pay(player: Player): Boolean = true
        protected open val accuracy: Double get() = 1.0
        protected open val damage: Double get() = 1.0
        /** A shot that rolled [hit], before the victim's lifepoints cap it. */
        protected open fun rolled(player: Player, hit: Int) = Unit

        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            if (entity is Player && !ready(entity)) return InteractionType.NO_INTERACT
            return super.canSwing(entity, victim)
        }

        private fun ready(player: Player): Boolean {
            if (ZulrahItems.blowpipeScales(player) <= 0) {
                sendMessage(player, "Your blowpipe needs to be charged with Zulrah's scales.")
                player.properties.combatPulse.stop()
                return false
            }
            if (ZulrahItems.loadedDart(player) == null) {
                sendMessage(player, "Your blowpipe contains no darts.")
                player.properties.combatPulse.stop()
                return false
            }
            return true
        }

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val player = entity as? Player ?: return -1
            if (victim == null || state == null || !ready(player) || !pay(player)) return -1
            val dart = ZulrahItems.loadedDart(player)!!.first
            state.style = CombatStyle.RANGE
            state.weapon = Weapon(player.equipment[EquipmentContainer.SLOT_WEAPON])
            state.ammunition = Ammunition.get(dart)
            var hit = 0
            if (isAccurateImpact(entity, victim, CombatStyle.RANGE, accuracy, 1.0)) {
                val max = calculateHit(entity, victim, damage)
                state.maximumHit = max
                hit = RandomFunction.random(max + 1)
            }
            rolled(player, hit)
            state.estimatedHit = minOf(hit, victim.skills.lifepoints)
            return 1 + ceil(entity.location.getDistance(victim.location) * 0.3).toInt()
        }

        override fun postSwing(entity: Entity?, victim: Entity?, state: BattleState?) {
            if (entity is Player) ZulrahItems.fireBlowpipe(entity)
        }

        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            entity.animate(SHOT)
            state?.ammunition?.projectile?.copy(entity, victim, 5.0)?.send()
        }

        override fun adjustBattleState(entity: Entity, victim: Entity, state: BattleState) {
            if (entity is Player) toxicHit(entity, victim, state)
            super.adjustBattleState(entity, victim, state)
        }

        /** Ranged's max hit with the loaded dart's ranged strength added to the blowpipe's (worn arrows don't count). */
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int {
            val player = entity as? Player ?: return 0
            var strength = player.properties.bonuses[14]
            player.equipment[EquipmentContainer.SLOT_ARROWS]?.let { strength -= it.definition.getConfiguration(ItemConfigParser.BONUS, IntArray(15))[14] }
            ZulrahItems.loadedDart(player)?.let { strength += core.cache.def.impl.ItemDefinition.forId(it.first).getConfiguration(ItemConfigParser.BONUS, IntArray(15))[14] }
            var level = player.skills.getLevel(Skills.RANGE).toDouble()
            level = floor(level + player.prayer.rangedStrengthBonus * level)
            if (player.properties.attackStyle.style == core.game.node.entity.combat.equipment.WeaponInterface.STYLE_RANGE_ACCURATE) level += 3
            level += 8
            level = floor(level * getSetMultiplier(player, Skills.RANGE))
            return (floor(0.5 + level * (strength + 64) / 640.0) * modifier).toInt()
        }
    }

    object Trident : MagicSwingHandler() {
        private val CAST = Animation(1167)
        private val START = Graphics(2044, 92)
        private const val PROJECTILE = 2045
        private val SPLASH = Graphics(85, 96)
        private val IMPACT = Graphics(2046, 124)

        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            if (entity is Player && ZulrahItems.tridentCharges(entity) <= 0) {
                sendMessage(entity, "Your trident has no charges left.")
                entity.properties.combatPulse.stop()
                return InteractionType.NO_INTERACT
            }
            return super.canSwing(entity, victim)
        }

        /** OSRS's max: Magic / 3 - 2 (24 at 78). */
        fun max(player: Player): Int = player.skills.getLevel(Skills.MAGIC) / 3 - 2

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val player = entity as? Player ?: return -1
            if (victim == null || state == null || !ZulrahItems.useTridentCharge(player)) return -1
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

        override fun adjustBattleState(entity: Entity, victim: Entity, state: BattleState) {
            if (entity is Player && state.estimatedHit > 0) toxicHit(entity, victim, state)
            super.adjustBattleState(entity, victim, state)
        }

        override fun addExperience(entity: Entity?, victim: Entity?, state: BattleState?) {
            val player = entity as? Player ?: return
            val hit = state?.estimatedHit?.coerceAtLeast(0) ?: return
            var mod = 1.0
            if (victim is NPC) mod = victim.behavior.getXpMultiplier(victim, player)
            player.skills.addExperience(Skills.MAGIC, hit * 2.0 * mod, true)
            player.skills.addExperience(Skills.HITPOINTS, hit * 1.33 * mod, true)
        }
    }
}
