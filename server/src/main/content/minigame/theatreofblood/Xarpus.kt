package content.minigame.theatreofblood

import content.boss.BossHits
import content.boss.hitpoints
import content.boss.kalphiteking.KalphiteKing
import content.minigame.theatreofblood.Theatre.Mode
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.system.config.NPCConfigParser
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs
import kotlin.math.max

/**
 * Xarpus, the fifth room of the Theatre of Blood ([Theatre]).
 *
 * First he feeds: the exhumed rise one after another, and each sends him an orb a tick that heals him and makes him stronger, unless
 * somebody stands on it. Then he takes wing and can be fought. Every [SPIT_EVERY] ticks he spits at the next of the team in
 * turn, at where they stood [AIM_TICKS] ticks before: acid that hurts all beside it, lies where it fell for good, and splatters on to
 * others, or to clear tiles. Under him he fouls whoever stands there, and doesn't spit at them.
 *
 * With a third of his hitpoints left he screeches, and stares at a quarter of the room, another every [STARE_TICKS] ticks: every hit
 * made on him from there is answered with a far worse one.
 *
 * The rules and timings are those of recorded raids (blert.io's, and players' own), and the numbers the OSRS wiki's.
 */
object Xarpus {
    const val FEEDING = 14492
    const val XARPUS = 14493
    const val DEAD = 14494
    const val EXHUMED = 45019
    const val ACID = 45020
    val PLACE = Theatre.Place("Xarpus", "xarpus", 49, 68, ::Fight, plane = 1)

    /** His numbers in each mode: hitpoints for a full team, levels, his defence against ranged, acid's hurt to one on it and one it lands by, what falls from him, and his answer. */
    enum class Level(val hitpoints: Int, val defence: Int, val magic: Int, val range: Int, val rangedDefence: Int, val acid: IntRange, val splash: IntRange, val droppings: List<IntRange>, val answer: IntRange) {
        ENTRY(2080, 100, 80, 50, 100, 2..4, 2..3, listOf(2..4, 2..3), 38..57),
        NORMAL(5000, 250, 220, 100, 160, 4..8, 3..6, listOf(4..7, 3..6), 50..75),
    }

    /** By how many came: the exhumed, the ticks from one to the next, and what each orb heals; in entry mode an orb heals [ENTRY_HEAL]. */
    val EXHUMED_COUNT = intArrayOf(7, 9, 12, 15, 18)
    val EXHUMED_EVERY = intArrayOf(12, 8, 8, 4, 4)
    val ORB_HEALS = intArrayOf(20, 16, 12, 9, 8)
    const val ENTRY_HEAL = 6
    const val FIRST_EXHUMED = 8
    const val EXHUMED_TICKS = 11
    /** Ticks after it rises that an exhumed's first orb flies; one a tick from then on, [ORBS] in all. */
    const val FIRST_ORB = 3
    const val ORBS = EXHUMED_TICKS - FIRST_ORB
    /** Ticks after the last exhumed rises that he takes wing. */
    const val WING_TICKS = 20

    const val FIRST_SPIT = 9
    const val SPIT_EVERY = 4
    const val AIM_TICKS = 2
    /** Ticks on the wing before anything falls from him. */
    const val FIRST_DROPPINGS = 7
    /** Two splatters from a spit, else one, in so many of 100. */
    const val TWO_SPLATTERS = 49
    /** What he has left when he screeches, of what he took wing with. */
    const val SCREECH_AT = 0.3326
    const val STARE_TICKS = 8
    /** How much stronger he hits with every orb taken. */
    const val STRONGER = 0.4

    private const val ANIM_SPIT = 12057
    private const val ANIM_WING = 12059
    private const val ANIM_DYING = 12060
    private const val ANIM_DEAD = 12061
    private const val EXHUMED_GONE = 2526
    private const val ORB = 2527
    private const val ACID_GONE = 2528
    private const val SPIT = 2532
    private const val SPLASH = 2533
    private const val DROPPING = 2534
    private const val SOUND_RISES = 10293
    private const val SOUND_ORB = 10299
    private const val SOUND_HEALS = 10294
    private const val SOUND_GOES = 10295
    private const val SOUND_ACID = 10296
    private const val SOUND_SCREECH = 10297
    private const val SOUND_ANSWER = 604
    private const val KIND = 22

    private val FLOOR_X = 27..41
    private val FLOOR_Y = 28..42
    private const val BARRIER_Y = 27
    /** The tile his middle is over. */
    private const val MID_X = 34
    private const val MID_Y = 35

    enum class Quarter(val label: String, val dx: Int, val dy: Int, val acid: Int) {
        NORTH_EAST("north-east", 1, 1, 3), NORTH_WEST("north-west", -1, 1, 2), SOUTH_WEST("south-west", -1, -1, 1), SOUTH_EAST("south-east", 1, -1, 0);
        /** Whether ([x], [y]) from his middle is in it; the lines between two are in both. */
        fun has(x: Int, y: Int) = x * dx >= 0 && y * dy >= 0
    }

    class Exhumed(val tile: Location, val loc: Scenery) { var age = 0 }

    class Fight(raid: Theatre.Raid, base: Location, regionIds: Set<Int>) : Theatre.Room(raid, PLACE, base, regionIds) {
        lateinit var xarpus: NPC
        override val boss get() = xarpus
        override val arrive = local(34, BARRIER_Y - 2)
        override val wayOn = Theatre.DOOR
        private val level = Level.valueOf(mode.name)
        private val middle = local(MID_X, MID_Y)
        private var clock = 0
        val exhumed = ArrayList<Exhumed>()
        private var risen = 0
        var orbs = 0
        /** The tick he took wing at, and what he had then. */
        var wingAt = 0
        private var whole = 0
        val acid = HashMap<Location, Scenery>()
        /** Whose turn it is to be spat at, and the spit he has aimed: at whom, and where they stood. */
        private var turn = 0
        private var aimed: Pair<Player, Location>? = null
        private var stood: Map<Player, Location> = emptyMap()
        private var spitIn = FIRST_SPIT
        var screeched = 0
        var stare: Quarter? = null
        private val flying get() = xarpus.id == XARPUS

        private fun i() = (team - 1).coerceIn(0, 4)
        fun floor(l: Location) = l.z == base.z && x(l) in FLOOR_X && y(l) in FLOOR_Y
        override fun inside(l: Location) = l.regionId in regionIds && floor(l)
        override fun past(from: Location) = local(x(from).coerceIn(33, 35), if (y(from) > MID_Y) FLOOR_Y.last else FLOOR_Y.first)

        override fun prepare() {
            clock = 0; risen = 0; orbs = 0; wingAt = 0; turn = 0; aimed = null; spitIn = FIRST_SPIT; screeched = 0; stare = null; stood = emptyMap()
            xarpus = make(FEEDING, local(MID_X - 1, MID_Y - 1))
            armed()
        }

        private fun armed() = level.let { levels(xarpus, 1, 1, it.defence, it.magic, it.range, IntArray(15).also { b -> b[9] = level.rangedDefence }) }
        private fun heals() = scaled((if (mode == Mode.ENTRY) ENTRY_HEAL else ORB_HEALS[i()]).toDouble())

        /** His share of the hitpoints; every orb there will be on top of it is what he can come to have. */
        override fun begun() {
            healthy(xarpus, level.hitpoints)
            val start = xarpus.skills.maximumLifepoints
            hitpoints(xarpus, start + EXHUMED_COUNT[i()] * ORBS * heals(), start)
        }

        /** How much harder he hits for what he has taken. */
        fun stronger(n: Int) = (n * (1 + STRONGER * orbs / (EXHUMED_COUNT[i()] * ORBS))).toInt()
        private fun roll(r: IntRange) = stronger(RandomFunction.random(r.first, r.last + 1))
        private fun under(l: Location) = abs(l.x - middle.x) <= 2 && abs(l.y - middle.y) <= 2

        override fun fight() {
            clock++
            burn()
            if (!flying) feed() else if (xarpus.skills.lifepoints > 0) hunt()
            stood = fighters().associateWith { it.location }
        }

        // the exhumed

        private fun feed() {
            for (e in exhumed.toList()) {
                e.age++
                if (e.age >= EXHUMED_TICKS) {
                    exhumed -= e
                    removeScenery(e.loc)
                    sendGraphics(Graphics(EXHUMED_GONE), e.tile)
                    playGlobalAudio(e.tile, SOUND_GOES)
                } else if (e.age >= FIRST_ORB && fighters().none { it.location == e.tile }) orb(e)
            }
            val count = EXHUMED_COUNT[i()]; val every = EXHUMED_EVERY[i()]
            if (risen < count && clock == FIRST_EXHUMED + risen * every) rise()
            if (clock == FIRST_EXHUMED + (count - 1) * every + WING_TICKS) wing()
        }

        private fun rise() {
            risen++
            val rows = FLOOR_Y.map { y -> FLOOR_X.map { x -> local(x, y) }.filter { l -> !(abs(l.x - middle.x) <= 1 && abs(l.y - middle.y) <= 1) && exhumed.none { it.tile == l } } }
            val at = rows.random().random()
            exhumed += Exhumed(at, addScenery(EXHUMED, at, 0, KIND))
            playGlobalAudio(at, SOUND_RISES)
            danger("an exhumed: stand on it before it heals him", FIRST_ORB, listOf(at))
        }

        private fun orb(e: Exhumed) {
            val cycles = 10 * max(abs(e.tile.x - middle.x), abs(e.tile.y - middle.y))
            Projectile.create(e.tile, middle, ORB, 0, 80, 0, cycles.coerceAtLeast(10), 50, 0).send()
            playGlobalAudio(e.tile, SOUND_ORB)
            later(cycles / 30 + 1) {
                orbs++
                xarpus.skills.heal(heals())
                playGlobalAudio(middle, SOUND_HEALS)
            }
        }

        /** Fed, he takes wing, and may be fought. */
        fun wing() {
            if (flying) return
            for (e in exhumed) removeScenery(e.loc)
            exhumed.clear()
            val left = xarpus.skills.lifepoints; val most = xarpus.skills.maximumLifepoints
            xarpus.clear()
            xarpus = make(XARPUS, local(MID_X - 2, MID_Y - 2))
            armed()
            hitpoints(xarpus, most, left)
            whole = left; wingAt = clock
            act(xarpus, ANIM_WING, Priority.VERY_HIGH)
        }

        // on the wing

        private fun hunt() {
            if (clock - wingAt >= FIRST_DROPPINGS) foul()
            if (screeched > 0) {
                val since = clock - screeched
                if (since > 0 && since % STARE_TICKS == 0) look(Quarter.values().filter { it != stare }.random())
                return
            }
            spitIn--
            if (spitIn == AIM_TICKS) {
                if (xarpus.skills.lifepoints <= whole * SCREECH_AT) { screech(); return }
                aim()
            }
            if (spitIn > 0) return
            spitIn = SPIT_EVERY
            val (p, at) = aimed ?: return
            spit(p, at)
        }

        /** The next of the team in turn who isn't under him, where they stand now. */
        private fun aim() {
            aimed = null
            val order = players.toList()
            for (k in order.indices) {
                val p = order[(turn + k) % order.size]
                if (p !in fighters() || under(p.location)) continue
                turn = (turn + k + 1) % order.size
                aimed = p to p.location
                return
            }
        }

        fun spit(p: Player, at: Location) {
            val far = max(abs(at.x - middle.x), abs(at.y - middle.y))
            val ticks = max(2, far - 1)
            xarpus.faceLocation(at)
            act(xarpus, ANIM_SPIT)
            Projectile.create(middle, at, SPIT, 100, 0, 30, ticks * 30, 16, 32).send()
            danger("acid at ${p.username}'s last place", ticks, around(at))
            // whom the splatters are for is settled as he spits: the next of the team in turn, where they stand
            val order = players.toList(); val i = order.indexOf(p)
            val next = (1 until order.size).map { order[(i + it) % order.size] }.filter { it in fighters() }.map { it.location }
            val splatters = List(if (RandomFunction.random(100) < TWO_SPLATTERS) 2 else 1) { next.getOrNull(it) }
            later(ticks) {
                lands(at)
                for (s in splatters) if (s != at) (s ?: clear())?.let { to -> splatter(at, to) }
            }
        }

        private fun splatter(from: Location, to: Location) {
            val ticks = max(abs(to.x - from.x), abs(to.y - from.y)) + 1
            Projectile.create(from, to, SPIT, 0, 0, 15, ticks * 30, 45, 32).send()
            danger("a splatter of acid", ticks, around(to))
            later(ticks) { lands(to) }
        }

        private fun around(l: Location) = (-1..1).flatMap { dx -> (-1..1).map { dy -> l.transform(dx, dy, 0) } }.filter(::floor)

        /** A tile with no acid on it: any row that has one, then any of its. */
        private fun clear(): Location? = FLOOR_Y.map { y -> FLOOR_X.map { x -> local(x, y) }.filter { it !in acid } }.filter { it.isNotEmpty() }.randomOrNull()?.random()

        fun lands(at: Location) {
            sendGraphics(Graphics(SPLASH), at)
            playGlobalAudio(at, SOUND_ACID)
            for (p in fighters()) if (max(abs(p.location.x - at.x), abs(p.location.y - at.y)) <= 1) BossHits.strike(xarpus, p, null, roll(level.splash), 0, stronger(level.splash.last), HitsplatType.POISON)
            if (at !in acid) acid[at] = addScenery(ACID, at, Quarter.values().first { it.has(at.x - middle.x, at.y - middle.y) }.acid, KIND)
        }

        /** The acid lying about, on whoever stood on it or ran over it. */
        private fun burn() {
            if (acid.isEmpty()) return
            for (p in fighters()) for (t in trod(p)) if (t in acid) BossHits.strike(xarpus, p, null, roll(level.acid), 0, stronger(level.acid.last), HitsplatType.POISON)
        }

        private fun foul() {
            for (p in fighters()) if (stood[p]?.let(::under) == true) {
                Projectile.create(middle, stood.getValue(p), DROPPING, 40, 24, 0, 20, 0, 0).send()
                for (d in level.droppings) BossHits.strike(xarpus, p, null, RandomFunction.random(d.first, d.last + 1), 1, d.last)
            }
        }

        // the stare

        fun screech() {
            screeched = clock; aimed = null
            sendChat(xarpus, "Screeeeech!")
            playGlobalAudio(middle, SOUND_SCREECH)
            danger("he screeches: soon he stares at a quarter of the room, and answers every hit from it", STARE_TICKS)
        }

        fun look(q: Quarter) {
            stare = q
            xarpus.faceLocation(middle.transform(q.dx * 20, q.dy * 20, 0))
            danger("Xarpus stares ${q.label}: don't attack him from there", STARE_TICKS, FLOOR_X.flatMap { x -> FLOOR_Y.map { y -> x to y } }.filter { (x, y) -> q.has(x - MID_X, y - MID_Y) }.map { (x, y) -> local(x, y) })
        }

        /** An attack from the quarter he stares at is answered, once for each of its hits. */
        override fun swung(n: NPC, attacker: Entity, state: BattleState) {
            val q = stare ?: return
            val p = attacker as? Player ?: return
            val dx = p.location.x - middle.x; val dy = p.location.y - middle.y
            if (!q.has(dx, dy)) return
            val ticks = max(1, max(abs(dx), abs(dy)) - 2)
            Projectile.create(xarpus, p, SPIT, 90, 20, 0, ticks * 25, 16, 64).send()
            playAudio(p, SOUND_ANSWER)
            p.graphics(Graphics(SPLASH, 80))
            repeat(if (state.secondaryHit > 0) 2 else 1) { BossHits.strike(xarpus, p, null, roll(level.answer), ticks, stronger(level.answer.last), HitsplatType.POISON) }
        }

        override fun attackable(n: NPC, attacker: Entity, style: CombatStyle) = flying && super.attackable(n, attacker, style)

        override fun dying(n: NPC, killer: Entity) {
            if (n !== xarpus) return
            sound(n.centerLocation, ANIM_DYING)
            won()
        }

        override fun dead(n: NPC) {
            if (n !== xarpus) return
            val last = make(DEAD, n.location)
            act(last, ANIM_DEAD, Priority.VERY_HIGH)
            runWorldTask(3) { if (last.isActive) last.clear() }
        }

        override fun clearUp() {
            for (e in exhumed) removeScenery(e.loc)
            exhumed.clear()
            for ((at, loc) in acid) { removeScenery(loc); sendGraphics(Graphics(ACID_GONE + loc.rotation), at) }
            acid.clear()
        }

        override fun seen(p: Player): Map<String, Any?> = linkedMapOf(
            "phase" to when { !started -> null; !flying -> "feeding: stand on each exhumed as it rises"; screeched > 0 -> "staring"; else -> "spitting" },
            "exhumed" to exhumed.map { e -> at(e.tile) + mapOf("goneIn" to EXHUMED_TICKS - e.age, "covered" to fighters().any { it.location == e.tile }) }.takeIf { !flying },
            "stronger" to if (orbs > 0) "${stronger(100) - 100}%" else null,
            "spitsAt" to aimed?.takeIf { flying && screeched == 0 }?.let { (q, at) -> mapOf("whom" to if (q === p) "you" else q.username, "in" to spitIn) + at(at) },
            "stares" to stare?.let { mapOf("at" to it.label, "changesIn" to STARE_TICKS - (clock - screeched) % STARE_TICKS, "answers" to "every attack made from there") },
            "acid" to acid.keys.map(::at).takeIf { it.isNotEmpty() })
    }

    fun configure() {
        val l = Level.NORMAL
        for (id in listOf(FEEDING, XARPUS, DEAD)) {
            KalphiteKing.stats(id, l.hitpoints, 1, 1, l.defence, l.range, l.magic, SPIT_EVERY, CombatStyle.RANGE, IntArray(15), ANIM_SPIT, ANIM_SPIT, ANIM_DYING, false, "King of the yarasa.")
            NPCDefinition.forId(id).handlers.remove(NPCConfigParser.DEFENCE_ANIMATION)
        }
    }
}
