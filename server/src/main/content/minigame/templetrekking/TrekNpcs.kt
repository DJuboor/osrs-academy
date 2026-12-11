package content.minigame.templetrekking

import content.minigame.templetrekking.TempleTrekking.Trek
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.game.interaction.MovementPulse
import core.game.node.entity.impl.PulseType
import core.tools.RandomFunction
import org.rs09.consts.Items

/** The escorted refugee or mercenary: fights back, eats from their pack when hurt, and keeps up with the guide. */
class TrekFollower(val trek: Trek, location: Location) : NPC(trek.def.id, location) {
    /** Until this tick the follower stays put: an instant teleport lands a tick late, for the trekker too. */
    var settle = 0

    override fun init() {
        super.init()
        isRespawn = false
        isWalks = true
        isAggressive = false
        properties.isRetaliating = true
        val d = trek.def.diff
        skills.setStaticLevel(Skills.HITPOINTS, d.hp); skills.setLevel(Skills.HITPOINTS, d.hp); skills.lifepoints = d.hp
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) { skills.setStaticLevel(s, d.combat); skills.setLevel(s, d.combat) }
        properties.attackAnimation = Animation(422)
        properties.defenceAnimation = Animation(424)
        properties.deathAnimation = Animation(836)
    }

    override fun tick() {
        super.tick()
        val owner = trek.player
        if (!owner.isActive || TempleTrekking.trek(owner) !== trek || trek.follower !== this) { if (isActive) clear(); return }
        if (trek.travelling || isInvisible || DeathTaskCheck.dead(this) || GameWorld.ticks < settle) return
        if (skills.lifepoints < skills.maximumLifepoints * 2 / 5) eat()
        if (location.z != owner.location.z || !location.withinDistance(owner.location, 14)) {
            teleport(this, owner.location.transform(1, 0, 0)); return
        }
        if (!properties.combatPulse.isAttacking && !inCombat() && !pulseManager.hasPulseRunning() && !location.withinDistance(owner.location, 1)) {
            val self = this
            pulseManager.run(object : MovementPulse(self, owner, Pathfinder.SMART) {
                override fun pulse(): Boolean { face(self, owner); return false }
            }, PulseType.STANDARD)
        }
    }

    /** One item from the pack, healing what that food heals. */
    private fun eat() {
        val pack = TempleTrekking.pack(trek.player)
        if (pack.isEmpty()) return
        val food = pack.removeAt(0)
        TempleTrekking.savePack(trek.player, pack)
        heal(this, TempleTrekking.PACK_FOOD[food] ?: 10)
        animate(this, 829)
    }

    override fun finalizeDeath(killer: Entity?) {
        super.finalizeDeath(killer)
        val owner = trek.player
        if (TempleTrekking.trek(owner) === trek) {
            sendMessage(owner, "${trek.def.name} has been killed! Your trek has failed.")
            TempleTrekking.abort(owner)
        }
    }
}

private object DeathTaskCheck { fun dead(e: Entity) = core.game.node.entity.combat.DeathTask.isDead(e) }

/** One kind of trek monster per route: npc ids, stats (hp, attack, strength, defence), max hit and speed. */
enum class TrekFoe(val ids: IntArray, val hp: IntArray, val att: IntArray, val str: IntArray, val def: IntArray, val max: IntArray,
                   val speed: Int, val attackAnim: Int, val deathAnim: Int) {
    SNAKE(intArrayOf(3599, 3600, 3601), intArrayOf(120, 125, 130), intArrayOf(50, 70, 90), intArrayOf(50, 110, 170), intArrayOf(70, 80, 90), intArrayOf(6, 12, 18), 4, 3736, 3737),
    SNAIL(intArrayOf(3612, 3613, 3614), intArrayOf(125, 150, 160), intArrayOf(30, 30, 30), intArrayOf(30, 30, 30), intArrayOf(60, 75, 86), intArrayOf(8, 13, 17), 4, 3724, 3727),
    GHAST(intArrayOf(3609, 3610, 3611), intArrayOf(115, 135, 160), intArrayOf(80, 110, 135), intArrayOf(30, 70, 110), intArrayOf(60, 70, 80), intArrayOf(4, 8, 12), 8, -1, -1),
    JUVINATE(intArrayOf(3576, 3577, 3578), intArrayOf(60, 90, 120), intArrayOf(55, 80, 110), intArrayOf(55, 80, 110), intArrayOf(40, 60, 80), intArrayOf(6, 8, 10), 4, -1, -1),
    NAIL_BEAST(intArrayOf(1521, 1522, 1523), intArrayOf(55, 65, 75), intArrayOf(150, 215, 320), intArrayOf(6, 16, 26), intArrayOf(2, 30, 40), intArrayOf(2, 3, 4), 8, -1, 5990),
    SHADE(intArrayOf(3615, 3616, 3617), intArrayOf(76, 94, 115), intArrayOf(87, 110, 130), intArrayOf(56, 96, 136), intArrayOf(60, 80, 100), intArrayOf(7, 11, 15), 4, -1, -1),
    VYREWATCH(intArrayOf(4805, 4806, 4808), intArrayOf(90, 105, 120), intArrayOf(110, 120, 140), intArrayOf(96, 106, 120), intArrayOf(85, 85, 90), intArrayOf(11, 12, 14), 8, -1, -1),
    TENTACLE(intArrayOf(3618, 3618, 3618), intArrayOf(75, 75, 75), intArrayOf(115, 115, 115), intArrayOf(76, 76, 76), intArrayOf(75, 75, 75), intArrayOf(12, 12, 12), 6, -1, 3620),
    HEAD(intArrayOf(3619, 3619, 3619), intArrayOf(150, 150, 150), intArrayOf(73, 73, 73), intArrayOf(186, 186, 186), intArrayOf(75, 75, 75), intArrayOf(20, 20, 20), 10, 3731, 3733),
    ZOMBIE(intArrayOf(3622, 3622, 3622), intArrayOf(20, 20, 20), intArrayOf(20, 20, 20), intArrayOf(20, 20, 20), intArrayOf(20, 20, 20), intArrayOf(3, 3, 3), 4, -1, -1),
    LUMBERJACK(intArrayOf(5678, 5678, 5678), intArrayOf(10, 10, 10), intArrayOf(73, 73, 73), intArrayOf(6, 6, 6), intArrayOf(10, 10, 10), intArrayOf(2, 2, 2), 4, -1, 5972);

    companion object {
        val HIDDEN_GHASTS = intArrayOf(3606, 3607, 3608)
        val ANGRY_JUVINATES = intArrayOf(4463, 4464, 4465)
        val CURED = intArrayOf(3570, 3571, 3572, 3573)   // Benjamin, Liam, Miala and Verak: the juvinates turned back
        val LUMBERJACK_LEVELS = intArrayOf(30, 35, 40, 45, 50, 55, 60, 64, 70)
        /** The Undead Lumberjacks of difficulty 0..8 (route and follower), eight looks each. */
        fun lumberjacks(level: Int): IntArray =
            if (level == 0) intArrayOf(1524, 1525, 5678, 5679, 5680, 5681, 5682, 5683)
            else IntArray(8) { 5684 + (level - 1) * 8 + it }
        val SILVER = intArrayOf(Items.SILVERLIGHT_2402, 6745, Items.DARKLIGHT_6746, 2961, 2963, 13155, Items.WOLFBANE_2952, 10491,
            Items.ROD_OF_IVANDIS10_7639, Items.ROD_OF_IVANDIS9_7640, Items.ROD_OF_IVANDIS8_7641, Items.ROD_OF_IVANDIS7_7642,
            Items.ROD_OF_IVANDIS6_7643, Items.ROD_OF_IVANDIS5_7644, Items.ROD_OF_IVANDIS4_7645, Items.ROD_OF_IVANDIS3_7646,
            Items.ROD_OF_IVANDIS2_7647, Items.ROD_OF_IVANDIS1_7648) + FLAILS
        val FLAILS get() = IntArray(30) { 13117 + it }
        fun silverArmed(p: Player) = SILVER.any { inEquipment(p, it) } ||
            (inEquipment(p, Items.SILVER_BOLTS_9145) || inEquipment(p, Items.SILVER_BOLTS_P_9292))
        fun flailArmed(p: Player) = FLAILS.any { inEquipment(p, it) }
    }
}

/** A trek monster: only the trekker and their follower fight it; it picks whichever of them is nearer when it wakes. */
open class TrekMonster(id: Int, location: Location, val trek: Trek, val foe: TrekFoe, private val r: Int,
                       val event: TrekEvents.TrekEvent, private val graceTicks: Int = 4) : NPC(id, location) {
    var wakeAt = 0
    var onFollower = false
    var lumberLevel = 0

    override fun init() {
        super.init()
        isRespawn = false
        isWalks = true
        isAggressive = false
        isNeverWalks = false
        properties.isRetaliating = true
        var hp = foe.hp[r]; var att = foe.att[r]; var str = foe.str[r]; var def = foe.def[r]
        if (foe == TrekFoe.LUMBERJACK) { hp = 10 + lumberLevel; att = 73 + 14 * lumberLevel; str = 6 + 3 * lumberLevel; def = 10 + lumberLevel }
        skills.setStaticLevel(Skills.HITPOINTS, hp); skills.setLevel(Skills.HITPOINTS, hp); skills.lifepoints = hp
        skills.setStaticLevel(Skills.ATTACK, att); skills.setLevel(Skills.ATTACK, att)
        skills.setStaticLevel(Skills.STRENGTH, str); skills.setLevel(Skills.STRENGTH, str)
        skills.setStaticLevel(Skills.DEFENCE, def); skills.setLevel(Skills.DEFENCE, def)
        skills.setStaticLevel(Skills.RANGE, if (foe == TrekFoe.SNAIL) intArrayOf(70, 110, 160)[r] else 1)
        properties.attackSpeed = foe.speed
        if (foe.attackAnim >= 0) properties.attackAnimation = Animation(foe.attackAnim)
        if (foe.deathAnim >= 0) properties.deathAnimation = Animation(foe.deathAnim)
        wakeAt = GameWorld.ticks + graceTicks
    }

    private val handler: CombatSwingHandler by lazy {
        val max = if (foe == TrekFoe.LUMBERJACK) 2 + lumberLevel / 3 else foe.max[r]
        when (foe) {
            TrekFoe.SNAIL -> CappedMulti(max, SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(3724), Graphics(627), Graphics(629),
                Projectile.create(null as Entity?, null, 628, 40, 36, 41, 46, 5, 11)))
            TrekFoe.NAIL_BEAST -> Flurry(max)
            TrekFoe.GHAST -> GhastTouch(max)
            else -> CappedMelee(max)
        }
    }

    override fun getSwingHandler(swing: Boolean): CombatSwingHandler = handler

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        if (entity is Player && entity !== trek.player) { if (message) sendMessage(entity, "That is someone else's fight."); return false }
        if (entity is NPC && entity !== trek.follower) return false
        return super.isAttackable(entity, style, message)
    }

    override fun checkImpact(state: BattleState) {
        super.checkImpact(state)
        val attacker = state.attacker as? Player ?: return
        if (foe == TrekFoe.JUVINATE && !TrekFoe.silverArmed(attacker)) {
            state.neutralizeHits(); sendMessage(attacker, "Your weapon seems to have no effect on the vampyre: silver is what they fear.")
        }
        if (foe == TrekFoe.VYREWATCH && !TrekFoe.flailArmed(attacker)) {
            state.neutralizeHits(); sendMessage(attacker, "Only the Ivandis flail seems able to harm the Vyrewatch.")
        }
    }

    override fun onImpact(entity: Entity, state: BattleState) {
        super.onImpact(entity, state)
        // a giant snail needs only be hit once to leave the follower alone
        if (foe == TrekFoe.SNAIL && entity === trek.player && onFollower) { onFollower = false; attack(trek.player) }
    }

    override fun tick() {
        super.tick()
        if (!trek.player.isActive || TempleTrekking.trek(trek.player) !== trek || trek.event !== event) { if (isActive) clear(); return }
        if (DeathTaskCheck.dead(this)) return
        if (foe == TrekFoe.SNAIL && GameWorld.ticks % 2 == 0 && skills.lifepoints < skills.maximumLifepoints) skills.heal(1)
        if (GameWorld.ticks < wakeAt) return
        val victim = properties.combatPulse.getVictim()
        if (victim == null || !victim.isActive || DeathTaskCheck.dead(victim)) engage()
        event.tick(this)
    }

    /** The nearer of the trekker and the follower. */
    open fun engage() {
        val f = trek.follower
        val p = trek.player
        val target: Entity = if (f != null && f.isActive && !f.isInvisible && f.location.getDistance(location) < p.location.getDistance(location)) f else p
        onFollower = target === f
        attack(target)
    }

    override fun finalizeDeath(killer: Entity?) {
        val at = location
        val wasOnFollower = onFollower
        super.finalizeDeath(killer)
        event.died(this, at, wasOnFollower)
    }

    private class CappedMelee(val max: Int) : MeleeSwingHandler() {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = max
    }

    /** Three strikes a flurry, each up to the beast's small maximum. */
    private class Flurry(val max: Int) : MeleeSwingHandler() {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = max
        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            if (victim == null || entity == null) return
            for (i in 1..2) runWorldTask(i) { if (victim.isActive && !DeathTaskCheck.dead(victim)) impact(victim, RandomFunction.random(max + 1)) }
        }
    }

    /** A ghast's touch: with no filled druid pouch on the trekker it rots food instead of drawing blood. */
    private class GhastTouch(val max: Int) : MeleeSwingHandler() {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = max
        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            if (victim is Player && state != null && !inInventory(victim, Items.DRUID_POUCH_2958)) {
                val food = victim.inventory.toArray().firstOrNull { it != null && TempleTrekking.PACK_FOOD.containsKey(it.id) || it != null && it.definition.hasAction("Eat") }
                if (food != null && removeItem(victim, food.id)) {
                    addItem(victim, Items.ROTTEN_FOOD_2959)
                    sendMessage(victim, "The ghast touches your ${food.name.lowercase()} and it rots.")
                    state.neutralizeHits()
                }
            }
            super.impact(entity, victim, state)
        }
    }

    private class CappedMulti(val max: Int, attack: SwitchAttack) : MultiSwingHandler(attack) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = max
    }
}

/** A ghast that hasn't been seen yet: it only goes for the follower, until a druid pouch shows it up. */
class HiddenGhast(id: Int, location: Location, trek: Trek, r: Int, event: TrekEvents.TrekEvent) :
    TrekMonster(id, location, trek, TrekFoe.GHAST, r, event) {
    override fun engage() {
        val f = trek.follower
        if (id in TrekFoe.HIDDEN_GHASTS && f != null && f.isActive) { onFollower = true; attack(f) } else super.engage()
    }

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        if (id in TrekFoe.HIDDEN_GHASTS && entity is Player) { if (message) sendMessage(entity, "You can't see it clearly enough to attack it."); return false }
        return super.isAttackable(entity, style, message)
    }

    /** A filled druid pouch on a hidden ghast: it shows itself and turns on the trekker. */
    fun reveal(player: Player) {
        if (id !in TrekFoe.HIDDEN_GHASTS) return
        if (!removeItem(player, Items.DRUID_POUCH_2958)) return
        val r = TrekFoe.HIDDEN_GHASTS.indexOf(id)
        transform(TrekFoe.GHAST.ids[r])
        sendMessage(player, "The ghast is revealed!")
        properties.combatPulse.stop()
        onFollower = false
        attack(player)
    }
}

/** A world pulse helper so an event can wait a few ticks without a player lock. */
object TrekClock {
    fun later(ticks: Int, task: () -> Unit) {
        GameWorld.Pulser.submit(object : Pulse(ticks) { override fun pulse(): Boolean { task(); return true } })
    }
}
