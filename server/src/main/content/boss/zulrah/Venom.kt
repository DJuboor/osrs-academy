package content.boss.zulrah

import core.api.getTimer
import core.api.hasTimerActive
import core.api.registerTimer
import core.api.removeTimer
import core.api.sendMessage
import core.game.consumable.ConsumableEffect
import core.game.consumable.Potion
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.timer.PersistTimer
import core.game.system.timer.RSTimer
import core.game.system.timer.TimerFlag
import core.game.system.timer.impl.Poison
import core.tools.secondsToTicks
import org.json.simple.JSONObject

/**
 * OSRS's venom, the stronger poison of Zulrah, its snakelings and the toxic weapons: a hit of 6 every 18 seconds (30
 * ticks, poison's interval), 2 more each time to 20. Poison immunity (any antipoison's, a charged serpentine helm's)
 * stops a venom from landing, and an antipoison drunk while envenomed turns it to nothing (OSRS turns it into a poison
 * the antipoison then cures). Anti-venom and anti-venom+ cure it and give venom immunity ([Immunity]). The hitsplat is
 * 530's poison splat: 530 has no venom one. Monsters immune to poison (their config's poison_immune) are immune to venom.
 */
object Venom {
    const val TIMER = "academy:venom"
    const val IMMUNITY = "academy:venom:immunity"
    const val START = 6
    const val STEP = 2
    const val MAX = 20

    @JvmStatic fun isVenomed(entity: Entity): Boolean = hasTimerActive(entity, TIMER)

    /**
     * Whether [entity] can't be envenomed now: venom immunity, a charged serpentine helm, or a monster immune to poison.
     * An antipoison's poison immunity doesn't keep venom off (OSRS's doesn't).
     */
    @JvmStatic fun immune(entity: Entity): Boolean =
        hasTimerActive(entity, IMMUNITY) || (entity is Player && helmProtects(entity)) || (entity is NPC && entity.isPoisonImmune)

    /** A charged serpentine (or tanzanite or magma) helm worn: immune to poison and venom (also Player.isPoisonImmune). */
    @JvmStatic fun helmProtects(player: Player): Boolean =
        player.equipment.getNew(EquipmentContainer.SLOT_HAT).id in ZulrahItems.CHARGED_HELMS

    /**
     * A charged serpentine helm's passive (CombatSwingHandler.adjustBattleState): a hit landed on a monster envenoms it,
     * 1 in 2 with a poisoned weapon or ammunition, else 1 in 6. The blowpipe and the trident do their own (every hit).
     */
    @JvmStatic fun helmEffect(entity: Entity, victim: Entity, state: core.game.node.entity.combat.BattleState) {
        if (entity !is Player || victim !is NPC || state.estimatedHit <= 0 || !helmProtects(entity)) return
        val weapon = entity.equipment.getNew(EquipmentContainer.SLOT_WEAPON)
        if (weapon.id == ZulrahItems.BLOWPIPE || weapon.id == ZulrahItems.TRIDENT) return
        val ammo = entity.equipment.getNew(EquipmentContainer.SLOT_ARROWS)
        val poisoned = listOf(weapon, ammo).any { it.id > 0 && it.name.contains("(p") }
        if (core.tools.RandomFunction.random(if (poisoned) 2 else 6) == 0) apply(victim, entity)
    }

    /** Envenoms [entity] from [source] unless it's immune or already envenomed. */
    @JvmStatic fun apply(entity: Entity, source: Entity) {
        if (immune(entity) || isVenomed(entity)) return
        if (entity is NPC && entity.id in Zulrah.FORMS) return
        // a poison running is replaced: venom is the stronger
        if (hasTimerActive(entity, "poison")) removeTimer(entity, "poison")
        val timer = Active()
        timer.source = source
        registerTimer(entity, timer)
    }

    /** Cures venom (and poison) and gives venom immunity for [immunitySeconds]. */
    @JvmStatic fun cure(entity: Entity, immunitySeconds: Int) {
        if (isVenomed(entity)) {
            removeTimer(entity, TIMER)
            if (entity is Player) sendMessage(entity, "Your venom has been cured.")
        }
        if (hasTimerActive(entity, "poison")) removeTimer(entity, "poison")
        removeTimer(entity, IMMUNITY)
        val immunity = Immunity()
        immunity.ticks = secondsToTicks(immunitySeconds)
        registerTimer(entity, immunity)
    }

    /** The venom running: [damage] every 30 ticks, 2 more each time to [MAX]. */
    class Active : PersistTimer(30, TIMER, flags = arrayOf(TimerFlag.ClearOnDeath)) {
        var damage = START
        var source: Entity? = null
        /** Whether an antipoison's immunity was running at the last hit: one drunk since turns the venom away. */
        private var antipoison = true

        override fun save(root: JSONObject, entity: Entity) { root["damage"] = damage.toString() }
        override fun parse(root: JSONObject, entity: Entity) { damage = root["damage"].toString().toInt() }

        override fun onRegister(entity: Entity) {
            antipoison = hasTimerActive(entity, "poison:immunity")
            if (entity is Player) {
                varp(entity) // the academy client's green orb, as poison's
                sendMessage(entity, "You have been envenomed!")
            }
        }

        override fun onRemoval(entity: Entity) {
            if (entity is Player && !hasTimerActive(entity, "poison")) core.api.setVarp(entity, Poison.VARP, 0)
        }

        override fun run(entity: Entity): Boolean {
            val now = hasTimerActive(entity, "poison:immunity")
            val drunk = now && !antipoison
            antipoison = now
            if (drunk) { // an antipoison drunk since: the venom ends
                if (entity is Player) sendMessage(entity, "The antipoison neutralises the venom.")
                return false
            }
            entity.impactHandler.manualHit(source ?: entity, damage, ImpactHandler.HitsplatType.POISON)
            damage = minOf(MAX, damage + STEP)
            varp(entity)
            return true
        }

        /** OSRS's venom in the poison varp: past [Poison.VENOM], one a step from the first hit's [START]. */
        private fun varp(entity: Entity) {
            if (entity is Player) core.api.setVarp(entity, Poison.VARP, Poison.VENOM + (damage - START) / STEP)
        }

        override fun getTimer(vararg args: Any): RSTimer = Active()
    }

    /** Venom immunity for [ticks]. */
    class Immunity : PersistTimer(1, IMMUNITY) {
        var ticks = 0

        override fun save(root: JSONObject, entity: Entity) { root["ticks"] = ticks.toString() }
        override fun parse(root: JSONObject, entity: Entity) { ticks = root["ticks"].toString().toInt() }

        override fun run(entity: Entity): Boolean {
            if (--ticks == secondsToTicks(15) && entity is Player) sendMessage(entity, "Your venom immunity is about to run out.")
            if (ticks > 0) return true
            if (entity is Player) sendMessage(entity, "Your venom immunity has run out.")
            return false
        }

        override fun getTimer(vararg args: Any): RSTimer = Immunity()
    }

    /** The ticks of venom immunity [entity] has left (0 for none). */
    fun immunityLeft(entity: Entity): Int = (getTimer(entity, IMMUNITY) as? Immunity)?.ticks ?: 0
}

/**
 * Anti-venom and anti-venom+ (objs 15710-15717): cure venom and poison; anti-venom gives 45 seconds of venom immunity
 * (OSRS's 36-54) and 12 minutes of poison immunity, anti-venom+ 216 seconds and 15 minutes. Their dose lists are
 * registered in content.data.consumables.Consumables (ANTI_VENOM, ANTI_VENOM_PLUS).
 */
object AntiVenom {
    @JvmField val DOSES = intArrayOf(15710, 15711, 15712, 15713)
    @JvmField val PLUS_DOSES = intArrayOf(15714, 15715, 15716, 15717)

    class Effect(private val venomSeconds: Int, private val poisonMinutes: Int) : ConsumableEffect() {
        override fun activate(p: Player) {
            Venom.cure(p, venomSeconds)
            removeTimer(p, "poison:immunity")
            registerTimer(p, core.api.spawnTimer("poison:immunity", core.tools.minutesToTicks(poisonMinutes)))
        }
    }

    class Drink(plus: Boolean) : Potion(if (plus) PLUS_DOSES else DOSES, if (plus) Effect(216, 15) else Effect(45, 12))
}
