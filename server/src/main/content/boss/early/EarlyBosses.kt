package content.boss.early

import content.boss.BossHits
import core.ServerConstants
import core.api.playHurtAudio
import core.api.getSlayerTask
import core.api.utils.PlayerCamera
import core.api.runWorldTask
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.ArmourBlockAudio
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MagicSwingHandler
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import kotlin.math.max

/**
 * OSRS's six bosses for the early game and the Wilderness (world.early_bosses): Obor and Bryophyta behind their keys
 * ([Lair]), Brutus in the cows' field, and the Crazy archaeologist, the Chaos Fanatic and Scorpia in the open. Their maps,
 * models, animations, sounds and songs are OSRS's own, brought over by server/tools/cache (EarlyBosses.kt there); what
 * 530 already had (the giants' swings, most spell effects) is used as it is. What they share is here.
 */
object EarlyBosses {
    const val OBOR = 9120
    const val BRYOPHYTA = 9121
    const val GROWTHLING = 9122
    const val BRUTUS = 9123
    const val PEN_BULL = 9124
    const val ARCHAEOLOGIST = 9125
    const val FANATIC = 9126
    const val SCORPIA = 9127
    const val SCORPIA_OFFSPRING = 9128
    const val SCORPIA_GUARDIAN = 9129
    const val OFFSPRING_PET = 9130
    const val BEEF_PET = 9131
    const val CHAOS_PET = 9132

    const val GIANT_KEY = 16720
    const val HILL_GIANT_CLUB = 16721
    const val MOSSY_KEY = 16722
    const val BRYOPHYTAS_ESSENCE = 16723
    const val STAFF_UNCHARGED = 16724
    const val STAFF = 16725
    const val MALEDICTION_WARD = 16732
    const val BULL_BONES = 16749
    const val GIANT_BONES = 16750

    @JvmStatic val on: Boolean get() = ServerConstants.EARLY_BOSSES

    fun oneIn(n: Int): Boolean = RandomFunction.random(n) == 0

    /** An animation nothing of the same tick talks over (a block, a flinch). */
    fun anim(id: Int, delay: Int = 0) = Animation(id, delay, Priority.HIGH)

    /** The straight gap between [npc]'s tiles and [at]: how far along x and along y (0 where they overlap). */
    fun gap(npc: NPC, at: Location): Pair<Int, Int> {
        val x = npc.location.x; val y = npc.location.y; val s = npc.size() - 1
        return max(0, max(x - at.x, at.x - (x + s))) to max(0, max(y - at.y, at.y - (y + s)))
    }

    /** Whether [npc] can hit [p] hand to hand: beside one of its four sides, no wall between. */
    fun beside(npc: NPC, p: Entity): Boolean {
        val (dx, dy) = gap(npc, p.location)
        return dx + dy == 1 && npc.location.z == p.location.z && core.game.node.entity.combat.CombatSwingHandler.isProjectileClipped(npc, p, true)
    }

    fun distance(npc: NPC, p: Entity): Int = gap(npc, p.location).let { max(it.first, it.second) }

    /** The tile of [npc]'s own nearest [at]. */
    fun nearest(npc: NPC, at: Location): Location = Location.create(
        at.x.coerceIn(npc.location.x, npc.location.x + npc.size() - 1), at.y.coerceIn(npc.location.y, npc.location.y + npc.size() - 1), npc.location.z)

    private fun prayer(style: CombatStyle) = when (style) {
        CombatStyle.MELEE -> PrayerType.PROTECT_FROM_MELEE
        CombatStyle.RANGE -> PrayerType.PROTECT_FROM_MISSILES
        else -> PrayerType.PROTECT_FROM_MAGIC
    }

    fun protects(p: Player, style: CombatStyle): Boolean = p.prayer.get(prayer(style))

    /** What a blow of [max] rolls against [p]: accuracy, then damage, [through] of it past the matching prayer. */
    fun roll(npc: NPC, p: Player, style: CombatStyle, max: Int, through: Double = 0.0): Int {
        if (!style.swingHandler.isAccurateImpact(npc, p, style)) return 0
        val hit = RandomFunction.random(max + 1)
        return if (protects(p, style)) (hit * through).toInt() else hit
    }

    /**
     * Lands [hit] on [p] in [delay] ticks, if both still stand and [still] holds then, with the sound of it: a cry for a
     * hit that hurts, the block of what is worn for a melee or ranged one of nothing (CombatPulse's own, which these skip).
     */
    fun land(npc: NPC, p: Player, style: CombatStyle?, hit: Int, delay: Int, max: Int, still: () -> Boolean = { true }) {
        runWorldTask(delay) {
            if (!p.isActive || p.skills.lifepoints <= 0 || !still()) return@runWorldTask
            if (hit > 0) playHurtAudio(p) else if (style == CombatStyle.MELEE || style == CombatStyle.RANGE) ArmourBlockAudio.play(p)
            BossHits.strike(npc, p, style, hit, 0, max)
        }
    }

    /** The Prayer experience of the bones that can't be picked up, buried where they lie or crushed; 0 for any others. */
    @JvmStatic fun bonesXp(id: Int): Double = when (id) { GIANT_BONES -> 150.0; BULL_BONES -> 40.0; else -> 0.0 }

    /** OSRS's combat shake, for a tick. */
    fun shake(p: Player) {
        PlayerCamera(p).shake(4, 4, 0, 1, 0)
        runWorldTask(1) { if (p.isActive) PlayerCamera(p).reset() }
    }

    /** How far [p] can slide [dx],[dy] from where they stand: up to [tiles], a wall or anything standing there stops it. */
    fun slide(p: Player, dx: Int, dy: Int, tiles: Int): Location {
        val dir = Direction.values().first { it.stepX == dx && it.stepY == dy }
        var at = p.location
        repeat(tiles) { if (!dir.canMove(at.transform(dx, dy, 0))) return at; at = at.transform(dx, dy, 0) }
        return at
    }

    /** Whether [player] hunts [npc] on a Slayer task now. */
    fun onTask(player: Player, npc: NPC): Boolean = getSlayerTask(player)?.npcs?.contains(npc.id) == true

    fun free(at: Location): Boolean = RegionManager.isTeleportPermitted(at) && !RegionManager.isClipped(at)
}

/** A boss whose swing is its own code ([attack]); the combat pulse only walks it into [reaches] and keeps its time. */
abstract class BossSwing : MagicSwingHandler() {
    abstract fun attack(npc: NPC, p: Player)

    /** Whether it attacks [p] from where it stands now, rather than walking up. */
    abstract fun reaches(npc: NPC, p: Entity): Boolean

    override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
        val npc = entity as? NPC ?: return InteractionType.NO_INTERACT
        if (!reaches(npc, victim) || isAttackable(entity, victim) == InteractionType.NO_INTERACT) return InteractionType.NO_INTERACT
        entity.walkingQueue.reset()
        return InteractionType.STILL_INTERACT
    }

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val npc = entity as? NPC ?: return -1
        val p = victim as? Player ?: return -1
        attack(npc, p)
        state?.estimatedHit = 0 // [land] does the hits and their sounds; anything but 0 here cries out at every swing
        return 1
    }

    override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {}
    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {}
    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {}
}
