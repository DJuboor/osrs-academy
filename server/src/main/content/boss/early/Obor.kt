package content.boss.early

import content.boss.early.EarlyBosses.anim
import content.boss.early.EarlyBosses.beside
import content.boss.early.EarlyBosses.land
import content.boss.early.EarlyBosses.nearest
import content.boss.early.EarlyBosses.oneIn
import content.boss.early.EarlyBosses.protects
import content.boss.early.EarlyBosses.roll
import content.boss.early.EarlyBosses.shake
import core.api.*
import core.game.event.EventHook
import core.game.event.NPCKillEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Obor, the Hill Titan, as OSRS's. Beside him he punches (up to [MELEE]), one blow in [KNOCK_ONE_IN] sending the player
 * sliding up to five tiles away; from further off the same swing throws a boulder; and he stamps, rocks falling tile by
 * tile along the line to the player ([RANGED], ranged, half of it through Protect from Missiles). Beside him one attack in [STAMP_BESIDE] is a stamp, one in
 * [STAMP_PRAYED] through Protect from Melee. From up to [REACH] tiles off he always throws or stamps, and then comes closer
 * one time in [CLOSES_ONE_IN], or always at one who prays against missiles. One knocked back in [FALL_ONE_IN] falls over.
 * Only the share of stamps among his attacks from afar is an estimate.
 */
object Obor {
    const val MELEE = 22
    const val RANGED = 26
    const val REACH = 8
    const val KNOCK_ONE_IN = 4
    const val FALL_ONE_IN = 3
    const val STAMP_BESIDE = 3
    const val STAMP_PRAYED = 2
    const val STAMP_AFAR = 2
    const val CLOSES_ONE_IN = 3
    const val SWING = 4666
    const val STAMP = 14722
    private const val CLOSES = "academy:obor:closes"

    object Swing : BossSwing() {
        override fun reaches(npc: NPC, p: Entity): Boolean = beside(npc, p) ||
            (!getAttribute(npc, CLOSES, false) || npc.properties.combatPulse.getNextAttack() <= GameWorld.ticks) && EarlyBosses.distance(npc, p) in 1..REACH && isProjectileClipped(npc, p, false)

        override fun attack(npc: NPC, p: Player) {
            val near = beside(npc, p)
            setAttribute(npc, CLOSES, protects(p, CombatStyle.RANGE) || oneIn(CLOSES_ONE_IN))
            when {
                oneIn(if (!near) STAMP_AFAR else if (protects(p, CombatStyle.MELEE)) STAMP_PRAYED else STAMP_BESIDE) -> stamp(npc, p)
                near -> punch(npc, p)
                else -> boulder(npc, p)
            }
        }
    }

    private fun punch(npc: NPC, p: Player) {
        npc.animate(anim(SWING))
        val hit = roll(npc, p, CombatStyle.MELEE, MELEE)
        if (oneIn(KNOCK_ONE_IN) && knock(npc, p)) {
            if (oneIn(FALL_ONE_IN)) runWorldTask(2) { if (p.isActive && p.skills.lifepoints > 0) p.animate(anim(14724)) }
            land(npc, p, CombatStyle.MELEE, hit, 2, MELEE)
            return
        }
        p.animate(p.properties.defenceAnimation)
        land(npc, p, CombatStyle.MELEE, hit, 1, MELEE)
    }

    /** The slide: straight away from him, still facing him, stopped by a wall; false with no room for one. */
    fun knock(npc: NPC, p: Player): Boolean {
        val mid = npc.location; val half = (npc.size() - 1) / 2.0
        val x = p.location.x - (mid.x + half); val y = p.location.y - (mid.y + half)
        val dx = if (abs(x) >= abs(y)) (if (x < 0) -1 else 1) else 0
        val dy = if (dx == 0) (if (y < 0) -1 else 1) else 0
        val to = EarlyBosses.slide(p, dx, dy, 5)
        if (to == p.location) return false
        val face = Direction.values().first { it.stepX == -dx && it.stepY == -dy }
        p.walkingQueue.reset()
        playAudio(p, 10182, 29)
        playAudio(p, 10183, 53)
        forceMove(p, p.location, to, 20, 20, face, 1157)
        return true
    }

    private fun boulder(npc: NPC, p: Player) {
        npc.animate(anim(SWING))
        val hit = roll(npc, p, CombatStyle.RANGE, RANGED, 0.5)
        runWorldTask(1) {
            if (!p.isActive) return@runWorldTask
            p.graphics(Graphics(98, 160, 20))
            p.animate(anim(14724, 20))
            playAudio(p, 2841, 20)
            shake(p)
        }
        land(npc, p, CombatStyle.RANGE, hit, 1, RANGED)
    }

    /** The tiles the stamp's rocks fall on: from beside him to [at], in a line. */
    fun line(npc: NPC, at: Location): List<Location> {
        val from = nearest(npc, at)
        val n = max(abs(at.x - from.x), abs(at.y - from.y))
        return (1..n).map { Location.create(from.x + ((at.x - from.x) * it / n.toDouble()).roundToInt(), from.y + ((at.y - from.y) * it / n.toDouble()).roundToInt(), at.z) }
    }

    private fun stamp(npc: NPC, p: Player) {
        npc.animate(anim(STAMP))
        val tiles = line(npc, p.location)
        Graphics.send(Graphics(140, 0, 40), nearest(npc, p.location))
        val hit = roll(npc, p, CombatStyle.RANGE, RANGED, 0.5)
        runWorldTask(1) {
            if (!p.isActive || npc.skills.lifepoints <= 0) return@runWorldTask
            tiles.forEachIndexed { i, t -> Graphics.send(Graphics(60, 96, 6 * (i + 1)), t) }
            p.animate(anim(14725, 6 * tiles.size))
            playAudio(p, 860)
            playAudio(p, 1464)
            shake(p)
        }
        land(npc, p, CombatStyle.RANGE, hit, 2, RANGED)
    }

    /** The pit's rocks, [x] along: down from the ledge, or up out of the pit; he goes for the player on their way down. */
    fun climb(p: Player, x: Int) {
        val visit = Lair.of(p) ?: return
        val down = p.location.y >= visit.at(0, TOP - 1).y
        val from = visit.at(Lair.OBOR.squareX, if (down) TOP else BOTTOM).let { Location.create(x, it.y, 0) }
        val to = visit.at(Lair.OBOR.squareX, if (down) BOTTOM else TOP).let { Location.create(x, it.y, 0) }
        if (p.location != from) p.properties.teleportLocation = from
        playAudio(p, 2454, 0, 3)
        sendMessage(p, if (down) "You climb into the pit." else "You climb out of the pit.")
        val boss = visit.boss
        if (down && boss != null) boss.attack(p)
        forceMove(p, from, to, 10, 80, Direction.NORTH, 1148) { if (down && visit.alive() && visit.here()) visit.boss?.attack(p) }
    }
    private const val TOP = 9807
    private const val BOTTOM = 9804
}

class OborBehavior : NPCBehavior(EarlyBosses.OBOR) {
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = Obor.Swing
    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = 1.075
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target is Player && !target.locks.isInteractionLocked
    override fun onDeathStarted(self: NPC, killer: Entity) { LairDeaths.of(self)?.killed(self) }
}

/** A lair's boss knows its visit (Lair.Visit.spawnBoss). */
internal object LairDeaths { fun of(npc: NPC): Lair.Visit? = Lair.of(npc) }

class OborListener : InteractionListener {
    override fun defineListeners() {
        on(59608, IntType.SCENERY, "climb") { p, node -> Obor.climb(p, node.location.x); true }
    }
}

/** The giants' keys: 1 in 128 from a hill giant (64 in the Wilderness), 1 in 150 from a moss giant (100 there, 75 on a task), under the giant as it dies. */
class GiantKeys : LoginListener, EventHook<NPCKillEvent> {
    override fun login(player: Player) { player.hook(Event.NPCKilled, this) }

    override fun process(entity: Entity, event: NPCKillEvent) {
        val p = entity as? Player ?: return
        if (p.isArtificial) return
        val npc = event.npc
        val wild = npc.location.z == 0 && core.game.world.map.zone.impl.WildernessZone.isInZone(npc)
        val (key, one) = when (npc.id) {
            in HILL -> EarlyBosses.GIANT_KEY to if (wild) 64 else 128
            in MOSS -> EarlyBosses.MOSSY_KEY to if (EarlyBosses.onTask(p, npc)) 75 else if (wild) 100 else 150
            else -> return
        }
        if (!platform.scaling.Drops.roll(one)) return
        GroundItemManager.create(Item(key), npc.location, p)
        content.system.CollectionLog.obtain(p, listOf(Item(key)), true)
    }

    companion object {
        val HILL = setOf(117, 4689, 4690, 4691, 4692, 4693)
        val MOSS = setOf(112, 1587, 1588, 1681, 4534, 4688, 4706)
    }
}
