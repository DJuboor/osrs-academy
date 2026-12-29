package content.minigame.theatreofblood

import content.boss.BossHits
import content.boss.kalphiteking.KalphiteKing
import content.minigame.theatreofblood.Theatre.Mode
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.config.NPCConfigParser
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs
import kotlin.math.max

/**
 * The Pestilent Bloat, the second room of the Theatre of Blood ([Theatre]).
 *
 * It walks a square round the tank in the middle of the room, and while it moves its flies hurt whoever it can see, every
 * tick, and whoever those players can see: the tank is what a team hides behind. It takes half damage while it moves. After
 * [WALK_TICKS] it falls asleep for [SLEEP_TICKS], when it is to be fought; [STOMP_TICK] ticks into its sleep it stomps, on
 * everyone near that it sees, and has its Defence back. It may turn round every [TURN_TICKS] ticks of walking, and never falls asleep in
 * the [STEADY_TICKS] after a turn or a change of pace.
 *
 * It walks down to 60% of its hitpoints and runs from there to 40%; under that, each attack made on it changes its pace.
 * Under 90% flesh falls from the ceiling while it moves: a shadow, then a blow that stuns. The timings are those of recorded raids
 * (blert.io's, and the wiki's).
 */
object Bloat {
    const val BLOAT = 14481
    val PLACE = Theatre.Place("The Pestilent Bloat", "bloat", 51, 69, ::Fight, supplies = Triple(5, 33, 3))

    /** Its numbers in each mode: its hitpoints, levels and bonuses, and what its flies and its stomp do. */
    enum class Level(val hitpoints: Int, val attack: Int, val strength: Int, val defence: Int, val magic: Int, val range: Int, val stab: Int, val slash: Int, val crush: Int, val flies: IntRange, val stomp: IntRange, val flesh: IntRange) {
        ENTRY(1280, 100, 180, 80, 120, 72, 10, 5, 10, 4..8, 20..40, 20..25),
        NORMAL(2000, 250, 340, 100, 150, 180, 40, 20, 40, 10..20, 40..80, 30..50),
    }

    /** The first walk's ticks, and each later one's: from the first of them it may fall asleep on any, one chance in [DOWN_ODDS], and on the last it does. */
    val FIRST_WALK_TICKS = 39..47
    val WALK_TICKS = 34..42
    const val DOWN_ODDS = 5
    /** Added to a walk after a sleep nobody attacked it in. */
    const val LEFT_ALONE_TICKS = 4
    const val SLEEP_TICKS = 33
    const val STOMP_TICK = 29
    /** How near the stomp reaches. */
    const val STOMP_REACH = 3
    const val TURN_TICKS = 32
    /** Once it may turn, one chance in this many each tick. */
    const val TURN_ODDS = 17
    const val STEADY_TICKS = 5
    const val FLESH_TICKS = 3
    /** Ticks from one fall of flesh to the next, and under 40% of its hitpoints. */
    const val FLESH_EVERY = 6
    const val FLESH_EVERY_HURT = 4
    const val FLESH_TILES = 16
    const val STUN_TICKS = 5

    private const val SIZE = 5
    /** The room's floor, a 16x16, and the tank in the middle of it. */
    private val FLOOR = 24..39
    private val TANK = 29..34
    /** The barrier the team comes in by; the other is on the way out. */
    private const val BARRIER_X = 40
    private val DOOR_Y = 30..33
    /** How far along each side of its round it goes. */
    private const val SIDE = 11
    const val ROUND = SIDE * 4
    /** Where it waits: across the tank from the way in. */
    private const val START = 38

    private const val ANIM_WALK = 12073
    private const val ANIM_SLEEP = 12074
    private const val ANIM_DEATH = 12077
    private const val FLIES_LARGE = 2545
    private const val FLIES_SMALL = 2546
    private val FLESH = 2547..2550
    private const val STUNNED = 2552
    private const val BLOOD = 2553

    class Fight(raid: Theatre.Raid, base: Location, regionIds: Set<Int>) : Theatre.Room(raid, PLACE, base, regionIds) {
        lateinit var bloat: NPC
        override val boss get() = bloat
        override val arrive = local(58, 31)
        override val back = local(BARRIER_X + 2, 31)
        private val level = Level.valueOf(mode.name)
        /** Where on its round it is (0 the south-west corner, on by the south-east), and which way it goes. */
        var step = START
        var way = 1
        var running = false
        /** Ticks of its sleep so far, or -1 while it moves. */
        var asleep = -1
        /** Ticks it has walked, and how many it may this time. */
        var walked = 0
        private var walks = FIRST_WALK_TICKS
        /** Ticks it walks before it may turn again, and before it may fall asleep. */
        var turnIn = TURN_TICKS
        private var steady = 0
        /** Whether anyone has attacked it since it last fell asleep. */
        private var attacked = false
        private var fleshIn = 0
        private val falling = ArrayList<Pair<Collection<Location>, Int>>()

        override fun inside(l: Location) = l.regionId in regionIds && l.z == base.z && x(l) in FLOOR && y(l) in FLOOR
        override fun past(from: Location) = local(if (x(from) >= BARRIER_X) FLOOR.last else FLOOR.first, y(from).coerceIn(DOOR_Y))

        override fun prepare() {
            step = START; way = if (RandomFunction.nextBool()) 1 else -1
            running = false; asleep = -1; turnIn = TURN_TICKS; steady = 0; fleshIn = 0; attacked = false; walked = 0; walks = FIRST_WALK_TICKS
            bloat = make(BLOAT, tile(step), Direction.EAST)
            levels(bloat, level.attack, level.strength, level.defence, level.magic, level.range, intArrayOf(0, 0, 0, 0, 0, level.stab, level.slash, level.crush, 600, 800, 0, 0, 0, 0, 0))
        }

        override fun begun() = healthy(bloat, level.hitpoints)

        /** Its south-west tile [at] steps on its round. */
        fun tile(at: Int): Location {
            val i = Math.floorMod(at, ROUND); val along = i % SIDE; val far = FLOOR.first + SIDE
            return when (i / SIDE) {
                0 -> local(FLOOR.first + along, FLOOR.first)
                1 -> local(far, FLOOR.first + along)
                2 -> local(far - along, far)
                else -> local(FLOOR.first, far - along)
            }
        }

        override fun fight() {
            if (bloat.skills.lifepoints <= 0) return
            if (asleep >= 0) sleep() else move()
        }

        private fun sleep() {
            asleep++
            if (asleep == STOMP_TICK) stomp()
            if (asleep < SLEEP_TICKS) return
            asleep = -1
            val more = if (attacked) 0 else LEFT_ALONE_TICKS
            walked = 0; walks = WALK_TICKS.first + more..WALK_TICKS.last + more
            fleshIn = 0
            bloat.animate(Animation(-1))
            move()
        }

        private fun move() {
            pace(when (val hp = bloat.skills.lifepoints * 100.0 / bloat.skills.maximumLifepoints) { in 40.0..60.0 -> true; else -> hp < 40 && running })
            if (steady > 0) steady--
            if (--turnIn <= 0 && RandomFunction.random(TURN_ODDS) == 0) turn()
            walked++
            if (steady == 0 && walked >= walks.first && (walked >= walks.last || RandomFunction.random(DOWN_ODDS) == 0)) { fallAsleep(); return }
            val to = if (running) listOf(tile(step + way), tile(step + 2 * way)) else listOf(tile(step + way))
            step = Math.floorMod(step + way * to.size, ROUND)
            walk(bloat, *to.toTypedArray())
            if (walked % 2 == 0) sound(bloat.centerLocation, ANIM_WALK)
            swarm(seenBy())
            val left = bloat.skills.lifepoints * 100.0 / bloat.skills.maximumLifepoints
            if (left < 90 && --fleshIn <= 0) { fleshIn = if (left < 40) FLESH_EVERY_HURT else FLESH_EVERY; rain() }
        }

        fun turn() { way = -way; turnIn = TURN_TICKS; steady = STEADY_TICKS }

        private fun pace(run: Boolean) { if (run != running) { running = run; steady = STEADY_TICKS } }

        fun fallAsleep() {
            asleep = 0
            attacked = false
            bloat.walkingQueue.reset()
            act(bloat, ANIM_SLEEP)
            danger("asleep: it stomps", STOMP_TICK)
        }

        private fun stomp() {
            bloat.skills.setLevel(Skills.DEFENCE, bloat.skills.getStaticLevel(Skills.DEFENCE))
            for (p in fighters()) if (gap(bloat, p.location) <= STOMP_REACH && sees(p.location)) BossHits.strike(bloat, p, null, RandomFunction.random(level.stomp.first, level.stomp.last + 1), 0, level.stomp.last)
        }

        /** Whether it sees [l]: any tile of its side nearest there does. */
        fun sees(l: Location): Boolean {
            val at = bloat.location
            val (dx, dy) = off(bloat, l)
            if (dx == 0 && dy == 0) return true
            return (0 until SIZE).any { i ->
                sight(if (abs(dx) >= abs(dy)) at.transform(if (dx < 0) 0 else SIZE - 1, i, 0) else at.transform(i, if (dy < 0) 0 else SIZE - 1, 0), l)
            }
        }

        /** Whether the tank leaves [b] in sight of [a], along the tiles a line between them crosses. */
        fun sight(a: Location, b: Location): Boolean {
            val dx = b.x - a.x; val dy = b.y - a.y
            val n = max(abs(dx), abs(dy))
            for (i in 1 until n) {
                // the line's tile this far along its longer way, to the nearest whole tile
                val px = x(a) + Math.floorDiv(2 * dx * i + n, 2 * n); val py = y(a) + Math.floorDiv(2 * dy * i + n, 2 * n)
                if (px in TANK && py in TANK) return false
            }
            return true
        }

        fun seenBy(): List<Player> = fighters().filter { sees(it.location) }

        /** The flies: from it to each of [seen], and from each of them to whoever they see. */
        fun swarm(seen: List<Player>) {
            if (seen.isEmpty()) return
            val bitten = LinkedHashSet(seen)
            for (p in seen) Projectile.create(bloat, p, FLIES_LARGE, 40, 20, 0, 30, 0, 64).send()
            val from = ArrayDeque(seen)
            while (from.isNotEmpty()) {
                val a = from.removeFirst()
                for (b in fighters()) if (b !in bitten && sight(a.location, b.location)) {
                    bitten += b; from += b
                    Projectile.create(a, b, FLIES_SMALL, 20, 20, 0, 30, 0, 32).send()
                }
            }
            for (p in bitten) {
                val rolled = RandomFunction.random(level.flies.first, level.flies.last + 1)
                BossHits.strike(bloat, p, CombatStyle.RANGE, if (p.prayer.get(PrayerType.PROTECT_FROM_MISSILES)) rolled * 3 / 4 else rolled, 1, level.flies.last)
            }
        }

        /** Flesh from the ceiling, on tiles all round the room. */
        private fun rain() {
            val floor = FLOOR.flatMap { x -> FLOOR.map { y -> x to y } }.filter { (x, y) -> x !in TANK || y !in TANK }
            flesh(List(FLESH_TILES) { floor.random() }.distinct().map { (x, y) -> local(x, y) })
        }

        fun flesh(tiles: List<Location>) {
            for (t in tiles) sendGraphics(Graphics(FLESH.random()), t)
            val falls = tiles to GameWorld.ticks + FLESH_TICKS
            falling += falls
            danger("flesh falling", FLESH_TICKS, tiles)
            later(FLESH_TICKS) {
                falling -= falls
                for (t in tiles) sendGraphics(Graphics(BLOOD), t)
                for (p in fighters()) if (p.location in tiles) {
                    BossHits.strike(bloat, p, null, RandomFunction.random(level.flesh.first, level.flesh.last + 1), 0, level.flesh.last)
                    stun(p, STUN_TICKS)
                    p.graphics(Graphics(STUNNED, 96))
                }
            }
        }

        /** Half, while it moves; but a hit comes capped at what it has left, and one that would take all of that does. */
        override fun takes(n: NPC, hit: Int, state: BattleState?): Int = if (asleep < 0 && hit < bloat.skills.lifepoints) hit / 2 else hit

        override fun struck(n: NPC, attacker: Entity, state: BattleState) {
            attacked = true
            if (asleep < 0 && bloat.skills.lifepoints * 100.0 / bloat.skills.maximumLifepoints < 40) pace(!running)
        }

        override fun clearUp() { falling.clear() }

        override fun seen(p: Player): Map<String, Any?> = linkedMapOf(
            "it" to if (asleep >= 0) mapOf("is" to "asleep", "stompsIn" to (STOMP_TICK - asleep).coerceAtLeast(0), "wakesIn" to SLEEP_TICKS - asleep)
                else mapOf("is" to if (running) "running" else "walking", "round" to if (way > 0) "counterclockwise" else "clockwise", "halfDamage" to true),
            "seesYou" to (started && asleep < 0 && inside(p.location) && sees(p.location)),
            "tank" to at(local(TANK.first, TANK.first)) + mapOf("size" to TANK.count(), "hides" to "whoever it is between"),
            "fleshFalling" to falling.map { (tiles, tick) -> mapOf("ticks" to tick - GameWorld.ticks, "tiles" to tiles.map(::at)) })
    }

    fun configure() {
        val l = Level.NORMAL
        KalphiteKing.stats(BLOAT, l.hitpoints, l.attack, l.strength, l.defence, l.range, l.magic, 1, CombatStyle.RANGE, IntArray(15), ANIM_WALK, ANIM_WALK, ANIM_DEATH, false,
            "An infinite mass of decay and death.")
        NPCDefinition.forId(BLOAT).handlers.remove(NPCConfigParser.DEFENCE_ANIMATION)
    }
}
