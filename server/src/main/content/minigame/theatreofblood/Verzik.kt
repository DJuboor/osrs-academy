package content.minigame.theatreofblood

import content.boss.hitpoints
import content.boss.kalphiteking.KalphiteKing
import content.boss.zulrah.Venom
import content.boss.zulrah.ZulrahItems
import content.minigame.theatreofblood.Theatre.Mode
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.config.NPCConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs
import kotlin.math.max

/**
 * Verzik Vitur, the last of the Theatre of Blood ([Theatre]), in three phases.
 *
 * On her throne a shield takes all but a few points of every hit, save the Dawnbringer's Pulsate. Every [BOLT_EVERY] ticks she throws a
 * bolt at each who has no pillar between them and her; a pillar takes it for those behind it, and comes down in the end.
 *
 * Off it, she flies at the middle of the room: urnbombs at where each player stands, lightning that jumps between them, a Nylocas
 * Athanatos that heals her until it is poisoned, others that hunt and burst, and a body slam for whoever is beside her as she attacks.
 * Under [REDS_AT] of her hitpoints she calls Matomenos, which give her what they have left, and drinks blood.
 *
 * Then as a spider she walks, chasing one of them, and between every four attacks does her next special of four: Nylocas, webs, a blast
 * only yellow pools shelter from, and a green ball to be passed on. Under [ENRAGED_AT] she attacks faster and a tornado follows each player.
 *
 * The rules and timings are those of recorded raids (blert.io's, and players' own), and the numbers the OSRS wiki's.
 */
object Verzik {
    const val SEATED = 14498
    /** Set on whoever has beaten her. */
    const val ATTR_BEATEN = "/save:theatre:verzik_beaten"
    const val THRONED = 14499
    const val LEAVING = 14500
    const val FLYING = 14501
    const val CHANGING = 14502
    const val SPIDER = 14503
    const val BAT = 14504
    const val WEB = 14505
    const val PILLAR = 14506
    const val COLLAPSING = 14507
    const val RUBBLE = 14508
    const val CRAB = 14509
    const val ATHANATOS = 14512
    const val MATOMENOS = 14513
    const val TORNADO = 14514
    const val THRONE_LOC = 45023
    const val PILLAR_LOC = 45024
    const val WEB_LOC = 45025
    /** The way on to the treasure room, where her throne stood. */
    const val WAY = 45027
    val PLACE = Theatre.Place("Verzik Vitur", "verzik", 52, 70, ::Fight)

    /** One phase's numbers: hitpoints for a full team, levels, and her bonuses: attack, defence against each style. */
    class Form(val hitpoints: Int, val attack: Int, val strength: Int, val defence: Int, val magic: Int, val range: Int, val bonuses: IntArray)

    private fun bonuses(attack: Int, magic: Int, range: Int, stab: Int, slash: Int, crush: Int, magicDefence: Int, rangedDefence: Int) =
        IntArray(15).also { b -> for (i in 0..2) b[i] = attack; b[3] = magic; b[4] = range; b[5] = stab; b[6] = slash; b[7] = crush; b[8] = magicDefence; b[9] = rangedDefence }

    /** What she does in each mode: the most a bolt, a falling pillar, an urnbomb, a slam, a stomp, a spider's shot, its shot enraged and its bite do, and the share of normal mode's that the rest does. */
    enum class Level(val throned: Form, val flying: Form, val spider: Form, val bolt: Int, val pillar: Int, val pillarFall: Int, val bomb: Int, val slam: Int, val stomp: Int,
                     val shot: Int, val shotEnraged: Int, val bite: Int, val crab: Int, val athanatos: Int, val share: Double) {
        ENTRY(Form(1200, 180, 150, 10, 180, 180, bonuses(0, 32, 32, 10, 10, 10, 10, 10)), Form(1600, 200, 150, 120, 180, 180, bonuses(0, 32, 32, 40, 20, 40, 40, 180)),
            Form(2400, 180, 200, 120, 180, 180, bonuses(32, 20, 20, 30, 10, 30, 60, 100)), 60, 200, 50, 16, 16, 34, 20, 20, 36, 3, 30, 0.4),
        NORMAL(Form(2000, 400, 400, 20, 400, 400, bonuses(0, 80, 80, 20, 20, 20, 20, 20)), Form(3500, 400, 400, 200, 400, 400, bonuses(0, 80, 80, 100, 60, 100, 70, 250)),
            Form(3500, 400, 400, 150, 300, 300, bonuses(80, 80, 80, 70, 30, 70, 100, 230)), 137, 185, 70, 44, 45, 82, 33, 34, 63, 25, 180, 1.0),
    }

    // on her throne
    const val FIRST_BOLT = 18
    const val BOLT_EVERY = 14
    /** Ticks into her wind-up that the bolt goes: who is behind what, and who prays, counts then. It lands as long after. */
    const val BOLT_GOES = 3
    val BOLT_ON_PILLAR = 40..60
    /** How near a pillar one has to be to hide behind it. */
    const val HIDE = 3
    const val CAP_MELEE = 10
    const val CAP_OTHER = 3
    private val PILLARS = listOf(25 to 30, 37 to 30, 25 to 24, 37 to 24, 25 to 18, 37 to 18)

    // flying
    const val FLYING_EVERY = 4
    /** Urnbombs between two bolts of lightning. */
    const val BOMBS = 4
    /** Attacks at least between two Athanatos, and one attack in how many brings it from then on. */
    const val PURPLE_EVERY = 20
    const val PURPLE_ODDS = 3
    const val REDS_AT = 0.35
    const val REDS_EVERY = 44
    const val REDS_FEED = 40
    const val REDS_REST = 12
    /** Ticks after she calls them that hurting her heals her. */
    const val REDS_HEAL = 5
    const val BLOOD_ODDS = 75

    // the Nylocas she calls in both phases
    const val CRAB_WAITS = 3
    const val CRAB_ARMS = 5
    const val CRAB_LIFE = 24
    const val CRAB_FUSE = 2
    /** A burst's hurt to one within it, beside it, and two and three tiles off, for a full team. */
    private val BURST = intArrayOf(76, 54, 32, 10)

    // the spider
    const val SPIDER_EVERY = 7
    const val ENRAGED_EVERY = 5
    const val ENRAGED_AT = 0.20
    const val AUTOS = 4
    /** Ticks out of her reach before she turns to another. */
    const val LOSES = 10
    const val WEBS_FROM = 3
    const val WEBS_TO = 29
    const val WEB_TICKS = 14
    const val POOLS_BLAST = 14
    const val BALL_FIRST = 8
    const val BALL_NEXT = 7
    const val TORNADO_BACK = 16
    enum class Special(val label: String) { NYLOCAS("Nylocas"), WEBS("webs"), POOLS("the blast that yellow pools shelter from"), BALL("the green ball") }
    enum class Doing { NOTHING, TO_WEBS, WEBS, POOLS }

    private const val ANIM_BOLT = 12085
    private const val ANIM_SHIELD_GONE = 12087
    private const val ANIM_LEAVES = 12088
    private const val ANIM_THROW = 12090
    private const val ANIM_SLAM = 12091
    private const val ANIM_CALLS = 12092
    private const val ANIM_FALLS = 12093
    private const val ANIM_CHANGES = 12094
    private const val ANIM_BITE = 12097
    private const val ANIM_MAGIC = 12098
    private const val ANIM_RANGED = 12099
    private const val ANIM_POOLS = 12100
    private const val ANIM_WEBS = 12101
    private const val ANIM_DYING = 12102
    private const val ANIM_BAT = 12103
    private const val ANIM_COLLAPSE = 12080
    private const val ANIM_RUBBLE = 12082
    private const val ANIM_GIVES = 12027
    private const val ANIM_ATHANATOS = 12071
    private const val ANIM_ATHANATOS_GOES = 12070
    private const val ANIM_KNOCKED = 1157

    private const val BOLT = 2557
    private const val BOLT_HIT = 2558
    private const val BOLT_PILLAR = 2559
    private const val URN = 2560
    private const val URN_LANDS = 2561
    private const val LIGHTNING = 2562
    private const val PURPLE = 2563
    private const val HEAL = 2564
    private const val VENOM = 2565
    private const val PURPLE_LANDS = 2566
    private const val POISONED = 2567
    private const val BLOOD = 2568
    private const val BLOOD_HIT = 2569
    private const val BARBS = 2570
    private const val MAGIC = 2571
    private const val POOL = 2572
    private const val BLAST = 2573
    private const val SHELTERED = 2574
    private const val GREEN = 2575
    private const val GREEN_PASSED = 2576
    private const val GREEN_HIT = 2577
    private const val WEB_THROWN = 2578
    private const val TORNADO_HIT = 2579

    /** Weapons that poison of themselves. */
    private val TOXIC = setOf(ZulrahItems.BLOWPIPE, ZulrahItems.TRIDENT)

    private val FLOOR_X = 18..46
    private val FLOOR_Y = 15..34
    private const val MIDDLE_X = 32
    /** Her south-west tile's y, a tick at a time, as she leaves the throne for the middle. */
    private val LEAVES = intArrayOf(35, 34, 33, 31, 30, 29, 28, 27, 26, 25, 24, 24, 24)
    private val CRABS_FROM = listOf(31 to 32, 21 to 23, 21 to 27, 40 to 27, 41 to 31, 43 to 22)

    class Pillar(val npc: NPC, val loc: Scenery) { var standing = true }
    class Crab(val npc: NPC, val style: Nylocas.Style, var target: Player) { var age = 0; var fuse = -1 }
    class Red(val npc: NPC, val from: Location)
    class Web(val npc: NPC, val loc: Scenery) { var age = 0; val held = HashSet<Player>() }
    class Tornado(val owner: Player) { var npc: NPC? = null; var wait = 0; var lost = 0 }
    class Athanatos(val npc: NPC, val since: Int) { var poisoned = false }

    /** Whether the straight way between the middles of two tiles crosses the square of [size] tiles from ([x], [y]). */
    fun crosses(from: Pair<Double, Double>, to: Pair<Double, Double>, x: Int, y: Int, size: Int): Boolean {
        var low = 0.0; var high = 1.0
        for ((a, b, least) in listOf(Triple(from.first, to.first, x), Triple(from.second, to.second, y))) {
            val d = b - a
            if (abs(d) < 1e-9) { if (a <= least || a >= least + size) return false; continue }
            val p = (least - a) / d; val q = (least + size - a) / d
            low = max(low, minOf(p, q)); high = minOf(high, max(p, q))
        }
        return low < high
    }

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))

    class Fight(raid: Theatre.Raid, base: Location, regionIds: Set<Int>) : Theatre.Room(raid, PLACE, base, regionIds) {
        lateinit var verzik: NPC
        override val boss get() = verzik
        override val arrive = local(MIDDLE_X, FLOOR_Y.first + 1)
        override val wayOn = WAY
        val level = Level.valueOf(mode.name)
        var clock = 0
        /** 1 on her throne, 2 flying, 3 a spider. */
        var phase = 1
        /** The tick the phase ended at, while she changes to the next. */
        var changing = -1
        val pillars = ArrayList<Pillar>()
        val crabs = ArrayList<Crab>()
        val reds = ArrayList<Red>()
        val webs = LinkedHashMap<Location, Web>()
        val tornadoes = ArrayList<Tornado>()
        var athanatos: Athanatos? = null
        private var throne: Scenery? = null
        private var pulsing = false
        /** The tick of her next attack. */
        var nextAt = 0
        // flying
        private var turns = 0
        private var bombs = 0
        private var purpleAt = -1
        /** Tiles an urnbomb is on its way to, and the tick it lands. */
        val urns = HashMap<Location, Int>()
        var redsAt = -1
        // the spider
        var doing = Doing.NOTHING
        private var since = 0
        private var form = 0
        var tank: Player? = null
        private var out = 0
        private var first = true
        var autos = 0
        var special = 0
        private var style = CombatStyle.MAGIC
        var enraged = false
        val pools = ArrayList<Location>()
        /** Whom the green ball is on its way to, and the tick it gets there. */
        var ball: Pair<Player, Int>? = null

        fun floor(x: Int, y: Int) = x in FLOOR_X && y in FLOOR_Y
        fun floor(l: Location) = l.z == base.z && floor(x(l), y(l))
        private fun open(l: Location) = floor(l) && pillars.none { it.standing && gap(it.npc, l) == 0 } && !RegionManager.isClipped(l)
        override fun inside(l: Location) = l.regionId in regionIds && floor(l)
        override fun past(from: Location) = from
        private val middle get() = verzik.centerLocation
        private fun mid(l: Location) = l.x + 0.5 to l.y + 0.5
        private fun most(n: Int) = (n * level.share).toInt().coerceAtLeast(1)
        private fun lands(on: Location, off: Int = 1) = (-off..off).flatMap { dx -> (-off..off).map { dy -> on.transform(dx, dy, 0) } }.filter(::floor)

        override fun prepare() {
            clock = 0; phase = 1; changing = -1; nextAt = FIRST_BOLT
            turns = 0; bombs = 0; purpleAt = -1; redsAt = -1
            doing = Doing.NOTHING; tank = null; out = 0; first = true; autos = 0; special = 0; enraged = false; ball = null
            verzik = make(SEATED, local(30, 35))
            for ((x, y) in PILLARS) pillars += Pillar(make(PILLAR, local(x, y)), addScenery(PILLAR_LOC, local(x, y), 0, 10))
        }

        /** [n]'s form: a new one in the old one's place, at ([x], [y]). */
        private fun form(id: Int, x: Int, y: Int, f: Form, full: Boolean): NPC {
            val most = verzik.skills.maximumLifepoints; val left = verzik.skills.lifepoints
            verzik.clear()
            verzik = make(id, local(x, y))
            levels(verzik, f.attack, f.strength, f.defence, f.magic, f.range, f.bonuses)
            setAttribute(verzik, "academy:magic_defence_level", f.defence) // she defends against magic with her Defence
            if (full) healthy(verzik, f.hitpoints) else hitpoints(verzik, most, left)
            return verzik
        }

        override fun begun() {
            form(THRONED, 30, 35, level.throned, true)
            for (p in pillars) hitpoints(p.npc, level.pillar)
        }

        override fun fight() {
            clock++
            urns.values.removeAll { it < clock }
            if (changing >= 0) change() else when (phase) { 1 -> throned(); 2 -> flying(); else -> spider() }
            if (over) return
            for (c in crabs.toList()) crab(c)
            reds.removeAll { !it.npc.isActive || it.npc.skills.lifepoints < 1 } // one killed has its hitpoints back once it is gone
            for (r in reds) wander(r)
            for ((at, w) in webs.toList()) web(at, w)
            for (t in tornadoes) tornado(t)
        }

        // hurt

        override fun attackable(n: NPC, attacker: Entity, style: CombatStyle): Boolean = super.attackable(n, attacker, style) && when {
            n === verzik -> changing < 0 && doing != Doing.TO_WEBS && doing != Doing.POOLS
            n.id == WEB -> attacker.location != n.location // one held in it can't free themselves
            else -> n.id != PILLAR && n.id != TORNADO && n.id != COLLAPSING && n.id != RUBBLE && n.id != BAT
        }

        override fun takes(n: NPC, hit: Int, state: BattleState?): Int {
            if (n === athanatos?.npc) return if (hit <= 0) hit else max(1, hit / 5)
            if (n !== verzik || hit <= 0) return hit
            if (changing >= 0 || doing == Doing.TO_WEBS || doing == Doing.POOLS) return 0
            var h = hit
            if (phase == 1 && !pulsing) {
                val cap = if (state?.style == CombatStyle.MELEE) CAP_MELEE else CAP_OTHER
                if (h > cap) h = RandomFunction.random(cap + 1)
            }
            if (phase == 2 && redsAt >= 0 && clock - redsAt <= REDS_HEAL) { verzik.skills.heal(h); return 0 }
            if (phase < 3 && h >= verzik.skills.lifepoints) { changing = clock; return (verzik.skills.lifepoints - 1).coerceAtLeast(0) }
            return h
        }

        /** The Dawnbringer's Pulsate on her shield, which it alone goes through. */
        fun pulsate(p: Player, hit: Int) {
            if (over || changing >= 0) return
            pulsing = true
            try { verzik.impactHandler.manualHit(p, hit.coerceAtMost(verzik.skills.lifepoints), HitsplatType.NORMAL) } finally { pulsing = false }
        }

        /** Any hit with a poisoned weapon is the end of an Athanatos, and its poison Verzik's. */
        override fun struck(n: NPC, attacker: Entity, state: BattleState) {
            val a = athanatos ?: return
            if (n !== a.npc || a.poisoned || state.estimatedHit < 0) return
            val weapon = (attacker as? Player)?.equipment?.get(3)?.name ?: return
            val ammo = attacker.equipment.get(13)?.name.orEmpty()
            if (!venomous(weapon) && !(state.style == CombatStyle.RANGE && venomous(ammo)) && attacker.equipment.get(3).id !in TOXIC && !Venom.helmProtects(attacker)) return
            a.poisoned = true
            a.npc.graphics(Graphics(POISONED, 64))
        }

        private fun venomous(item: String) = Regex("\\((p|p\\+|p\\+\\+|kp)\\)$").containsMatchIn(item)

        private fun hurt(p: Player, style: CombatStyle?, damage: Int, most: Int, delay: Int = 0, by: NPC = verzik) = strike(by, p, style, damage, delay, most)

        /** [p] thrown [tiles] away from [from], and stunned. */
        private fun knock(p: Player, from: Location, tiles: Int, ticks: Int) {
            var dx = Integer.signum(p.location.x - from.x); var dy = Integer.signum(p.location.y - from.y)
            if (dx == 0 && dy == 0) dy = -1
            var to = p.location
            repeat(tiles) { val next = to.transform(dx, dy, 0); if (open(next)) to = next }
            stun(p, ticks(ticks))
            p.animate(Animation(ANIM_KNOCKED, Priority.HIGH))
            if (to != p.location) forceMove(p, p.location, to, 0, 30, null, ANIM_KNOCKED)
        }

        // on her throne

        /** The pillar between [l] and her, near enough to hide behind. */
        fun shelter(l: Location): Pillar? = pillars.firstOrNull { it.standing && gap(it.npc, l) in 1..HIDE && crosses(mid(middle), mid(l), it.npc.location.x, it.npc.location.y, 3) }

        private fun throned() {
            if (clock == nextAt) {
                act(verzik, ANIM_BOLT)
                danger("a bolt at all with no pillar between them and her", BOLT_GOES, FLOOR_X.flatMap { x -> FLOOR_Y.map { y -> local(x, y) } }.filter { shelter(it) == null })
            }
            if (clock != nextAt + BOLT_GOES) return
            nextAt += BOLT_EVERY
            val hit = LinkedHashSet<Pillar>()
            for (p in fighters()) {
                val behind = shelter(p.location)
                if (behind != null) { hit += behind; continue }
                Projectile.create(verzik, p, BOLT, 80, 30, 20, 110, 10, 64).send()
                val rolled = RandomFunction.random(1, level.bolt + 1)
                hurt(p, CombatStyle.MAGIC, if (prays(p, CombatStyle.MAGIC)) rolled / 2 else rolled, level.bolt, BOLT_GOES)
                later(BOLT_GOES) { p.graphics(Graphics(BOLT_HIT)) }
            }
            for (s in hit) {
                Projectile.create(middle, s.npc.centerLocation, BOLT, 80, 30, 20, 110, 10, 64).send()
                later(BOLT_GOES) { batter(s, RandomFunction.random(BOLT_ON_PILLAR.first, BOLT_ON_PILLAR.last + 1)) }
            }
        }

        fun batter(s: Pillar, much: Int) {
            if (!s.standing) return
            sendGraphics(Graphics(BOLT_PILLAR), s.npc.centerLocation)
            playGlobalAudio(s.npc.centerLocation, SOUND_PILLAR_HIT)
            if (much >= s.npc.skills.lifepoints) collapse(s) else s.npc.impactHandler.manualHit(verzik, much, HitsplatType.NORMAL)
        }

        private fun collapse(s: Pillar) {
            s.standing = false
            val centre = s.npc.centerLocation
            for (p in fighters()) if (gap(s.npc, p.location) <= 2) {
                hurt(p, null, RandomFunction.random(level.pillarFall / 2, level.pillarFall + 1), level.pillarFall)
                knock(p, centre, 2, 5)
            }
            s.npc.clear()
            removeScenery(s.loc)
            val falling = make(COLLAPSING, centre.transform(-2, -2, 0))
            act(falling, ANIM_COLLAPSE)
            runWorldTask(ticks(4)) {
                falling.clear()
                if (!over) { val rubble = make(RUBBLE, centre.transform(-2, -2, 0)); act(rubble, ANIM_RUBBLE); runWorldTask(ticks(2)) { rubble.clear() } }
            }
        }

        // from one form to the next

        private fun change() {
            val t = clock - changing
            if (phase == 1) {
                when (t) {
                    1 -> { act(verzik, ANIM_SHIELD_GONE, Priority.VERY_HIGH); for (p in raid.party) Dawnbringer.crumble(p, true) }
                    3 -> {
                        form(LEAVING, 30, LEAVES[0], level.flying, false)
                        act(verzik, ANIM_LEAVES, Priority.VERY_HIGH)
                        throne = addScenery(THRONE_LOC, local(30, 36), 0, 10)
                        for (s in pillars) if (s.standing) collapse(s)
                    }
                    4 -> { sendChat(verzik, "You think you can defeat me?"); walk(verzik, local(30, LEAVES[1])) }
                    in 5..15 -> { val y = LEAVES[t - 3]; if (y != y(verzik.location)) walk(verzik, local(30, y)) }
                    16 -> { form(FLYING, 31, 25, level.flying, true); phase = 2; changing = -1; nextAt = clock + 3 }
                }
                return
            }
            when (t) {
                1 -> { act(verzik, ANIM_FALLS, Priority.VERY_HIGH); dismiss() }
                3 -> { form(CHANGING, 29, 23, level.spider, false); act(verzik, ANIM_CHANGES, Priority.VERY_HIGH) }
                7 -> {
                    form(SPIDER, 29, 23, level.spider, true)
                    sendChat(verzik, "Behold my true nature!")
                    phase = 3; changing = -1; nextAt = clock + 6; form = clock
                }
            }
        }

        /** What she called is gone. */
        private fun dismiss() {
            for (r in reds) r.npc.clear()
            reds.clear()
            athanatos?.npc?.clear(); athanatos = null
            for (c in crabs) c.npc.clear()
            crabs.clear(); urns.clear()
        }

        // flying

        private fun flight(to: Location) = max(1, 2 * cheb(middle, to) / 3)

        private fun flying() {
            if (clock != nextAt) return
            nextAt += FLYING_EVERY
            val since = clock - redsAt
            if (redsAt < 0 && verzik.skills.lifepoints <= verzik.skills.maximumLifepoints * REDS_AT || redsAt >= 0 && since >= REDS_EVERY) { callReds(); return }
            if (redsAt >= 0 && since == REDS_FEED) { feed(); return }
            turns++
            athanatos?.let(::tend)
            val (near, far) = fighters().partition { gap(verzik, it.location) <= 1 }
            if (near.isNotEmpty() && (far.isEmpty() || RandomFunction.random(2) == 0)) { slam(near.random()); return }
            val target = far.randomOrNull() ?: return
            verzik.faceLocation(target.location)
            act(verzik, ANIM_THROW)
            playGlobalAudio(middle, SOUND_THROW)
            when {
                redsAt >= 0 && RandomFunction.random(100) < BLOOD_ODDS -> blood(target)
                bombs >= BOMBS -> { bombs = 0; zap(target) }
                redsAt < 0 && athanatos == null && (purpleAt < 0 || turns - purpleAt > PURPLE_EVERY) && RandomFunction.random(PURPLE_ODDS) == 0 -> { purpleAt = turns; purple(target); call() }
                else -> { bombs++; bomb(target) }
            }
        }

        fun slam(p: Player) {
            val under = gap(verzik, p.location) == 0
            verzik.faceLocation(p.location)
            act(verzik, ANIM_SLAM)
            playGlobalAudio(middle, SOUND_THROW, 10)
            playGlobalAudio(middle, SOUND_URN, 25)
            if (under) sendChat(verzik, "There's nothing for you there!")
            val most = if (under) level.stomp else level.slam
            hurt(p, CombatStyle.MELEE, if (under) RandomFunction.random(most / 2, most + 1) else rolled(verzik, p, CombatStyle.MELEE, most), most, 1)
            later(1) { if (p in fighters()) knock(p, middle, 3, if (under) 7 else 5) }
        }

        /** An urnbomb on every tile somebody stands on, all landing together. */
        private fun bomb(target: Player) {
            val ticks = flight(target.location)
            val tiles = fighters().map { it.location }.distinct().filter { it !in urns }
            for (t in tiles) {
                urns[t] = clock + ticks
                Projectile.create(middle, t, URN, 60, 0, 21, ticks * 30, 25, 32).send()
            }
            danger("urnbombs: off your tile", ticks, tiles)
            later(ticks) {
                for (t in tiles) {
                    sendGraphics(Graphics(URN_LANDS), t)
                    playGlobalAudio(t, SOUND_URN)
                    for (p in fighters()) if (p.location == t) {
                        val rolled = RandomFunction.random(level.bomb * 2 / 3, level.bomb + 1)
                        hurt(p, CombatStyle.RANGE, if (prays(p, CombatStyle.RANGE)) rolled / 2 else rolled, level.bomb)
                    }
                }
            }
        }

        /** Lightning, from her to [to] and from each it lands on to another who hasn't had it; the last of four, or one with nobody left near, takes it all. */
        private fun zap(to: Player) {
            playGlobalAudio(middle, SOUND_ZAP, 21)
            danger("lightning at ${to.username}: it jumps on to the next within nine tiles, and through her it hurts her", flight(to.location), target = to)
            leap(middle, to, setOf(to), flight(to.location), 21)
        }

        private fun leap(from: Location, to: Player, had: Set<Player>, ticks: Int, start: Int) {
            Projectile.create(from, to.location, LIGHTNING, 40, 30, start, ticks * 30, 10, 0).send()
            later(ticks) {
                if (to !in fighters()) return@later
                val at = to.location
                playGlobalAudio(at, SOUND_ZAPPED)
                fun through(p: Player) = crosses(mid(at), mid(p.location), verzik.location.x, verzik.location.y, 3)
                val next = if (had.size >= 4) null else fighters().filter { it !== to && cheb(it.location, at) <= 9 && (it !in had || through(it)) }.randomOrNull()
                if (next == null) {
                    val r = if (team == 1) 10..14 else 45..49
                    hurt(to, null, most(RandomFunction.random(r.first, r.last + 1)), most(r.last))
                    return@later
                }
                hurt(to, null, most(RandomFunction.random(3, 8)), most(7))
                if (through(next)) {
                    val far = max(1, 2 * cheb(at, middle) / 3)
                    Projectile.create(at, middle, LIGHTNING, 30, 40, 0, far * 30, 10, 0).send()
                    later(far) { if (changing < 0) verzik.impactHandler.manualHit(to, RandomFunction.random(15, 21), HitsplatType.NORMAL) }
                } else leap(at, next, had + next, max(1, 2 * cheb(at, next.location) / 3), 0)
            }
        }

        /** The purple ball at [target]'s tile, slow enough to walk from, out of which an Athanatos comes. */
        private fun purple(target: Player) {
            val at = target.location; val ticks = 3 * flight(at)
            playGlobalAudio(middle, SOUND_PURPLE, 21)
            Projectile.create(middle, at, PURPLE, 60, 0, 21, ticks * 30, 25, 32).send()
            danger("a Nylocas Athanatos lands: off the tile, then hit it with a poisoned weapon", ticks, lands(at))
            later(ticks) {
                if (changing >= 0) return@later
                sendGraphics(Graphics(PURPLE_LANDS), at)
                playGlobalAudio(at, SOUND_PURPLE_LANDS)
                for (p in fighters()) when (cheb(p.location, at)) {
                    0 -> hurt(p, null, most(RandomFunction.random(50, 79)), most(78))
                    1 -> hurt(p, null, most(RandomFunction.random(8, 13)), most(12))
                }
                val n = make(ATHANATOS, local((x(at) - 1).coerceIn(FLOOR_X.first, FLOOR_X.last - 2), (y(at) - 1).coerceIn(FLOOR_Y.first, FLOOR_Y.last - 2)))
                val d = if (mode == Mode.ENTRY) 40 else 50
                levels(n, 1, 1, d, d, 1, IntArray(15))
                add(n, level.athanatos)
                act(n, ANIM_ATHANATOS)
                athanatos = Athanatos(n, clock)
            }
        }

        /** [n]'s hitpoints: normal mode's are a full team's, entry mode's the same for any. */
        private fun add(n: NPC, most: Int) = if (mode == Mode.ENTRY) hitpoints(n, scaled(most.toDouble())) else healthy(n, most)

        /** As she attacks, her Athanatos heals her, or is spent poisoning her. */
        private fun tend(a: Athanatos) {
            if (!a.npc.isActive || a.npc.skills.lifepoints < 1) { athanatos = null; return }
            val from = a.npc.centerLocation
            if (a.poisoned) {
                athanatos = null
                act(a.npc, ANIM_ATHANATOS_GOES, Priority.VERY_HIGH)
                playGlobalAudio(from, SOUND_VENOM)
                Projectile.create(from, middle, VENOM, 40, 40, 0, 30, 10, 0).send()
                verzik.impactHandler.manualHit(a.npc, most(RandomFunction.random(68, 76)), HitsplatType.POISON)
                runWorldTask(ticks(3)) { a.npc.clear() }
            } else if (redsAt < 0 && clock - a.since >= 2) {
                playGlobalAudio(from, SOUND_HEAL)
                Projectile.create(from, middle, HEAL, 40, 40, 0, 30, 2, 0).send()
                verzik.skills.heal(most(RandomFunction.random(9, 12)))
            }
        }

        fun callReds() {
            redsAt = clock
            nextAt = clock + REDS_REST
            act(verzik, ANIM_CALLS, Priority.VERY_HIGH)
            danger("Matomenos: hurting her heals her for ${ticks(REDS_HEAL)} ticks, and in ${ticks(REDS_FEED)} each gives her all it has left", REDS_FEED)
            for (x in listOf(27, 35).take(fighters().size)) {
                val at = local(x, 26)
                val n = make(MATOMENOS, at)
                playGlobalAudio(at, SOUND_PURPLE_LANDS2)
                levels(n, 1, 1, 50, 50, 1, IntArray(15))
                if (mode == Mode.ENTRY) hitpoints(n, scaled(20.0 * team)) else healthy(n, 200)
                reds += Red(n, at)
            }
        }

        private fun feed() {
            for (r in reds) {
                val left = r.npc.skills.lifepoints
                if (!r.npc.isActive || left < 1) continue
                act(r.npc, ANIM_GIVES, Priority.VERY_HIGH)
                playGlobalAudio(r.npc.location, SOUND_HEAL)
                Projectile.create(r.npc.location, middle, HEAL, 30, 40, 0, 30, 8, 0).send()
                verzik.skills.heal(left)
                runWorldTask(ticks(2)) { r.npc.clear() }
            }
            reds.clear()
        }

        private fun wander(r: Red) {
            if (RandomFunction.random(8) != 0) return
            step(r.npc, RandomFunction.random(-1, 2), RandomFunction.random(-1, 2)) { x, y -> floor(x, y) && abs(x - x(r.from)) <= 3 && abs(y - y(r.from)) <= 3 && !(x in 31..33 && y in 25..27) }
        }

        /** Blood at [target] and all beside them: Protect from Magic as she casts keeps it off, though not her from drinking. */
        private fun blood(target: Player) {
            val at = target.location; val ticks = flight(at)
            val most = most(45)
            danger("blood at ${target.username}: pray against magic now", 0, lands(at), target)
            playGlobalAudio(middle, SOUND_BLOOD, 21)
            Projectile.create(middle, at, BLOOD, 60, 30, 21, ticks * 30, 10, 0).send()
            for (p in fighters()) if (cheb(p.location, at) <= 1) {
                val prayed = prays(p, CombatStyle.MAGIC)
                val rolled = rolled(verzik, p, CombatStyle.MAGIC, most)
                if (prayed && rolled > 0) p.skills.decrementPrayerPoints((rolled + 9) / 10.0)
                later(ticks) {
                    if (p !in fighters()) return@later
                    if (rolled == 0) { p.graphics(Graphics(85, 96)); hurt(p, CombatStyle.MAGIC, 0, most); return@later }
                    p.graphics(Graphics(BLOOD_HIT))
                    hurt(p, CombatStyle.MAGIC, if (prayed) 0 else rolled, most)
                    if (changing < 0) verzik.skills.heal((if (prayed) rolled / 2 else rolled) / 2)
                }
            }
        }

        // the Nylocas she calls

        /** One to as many as there are players, each after one of them. */
        private fun call() {
            val all = fighters().ifEmpty { return }
            val n = RandomFunction.random(1, all.size + 1)
            val from = if (n == 1) listOf(if (gap(verzik, local(31, 32)) >= 3) CRABS_FROM[0] else 41 to 31) else CRABS_FROM.shuffled().take(n)
            for ((x, y) in from) {
                val style = Nylocas.Style.values().random()
                val npc = make(CRAB + style.ordinal, local(x, y))
                levels(npc, 1, 1, 1, 1, 1, IntArray(15))
                add(npc, level.crab)
                crabs += Crab(npc, style, all.random())
            }
            danger("Nylocas hunt you: kill them or outrun them, they burst beside whom they chase", CRAB_LIFE)
        }

        private fun crab(c: Crab) {
            c.age++
            if (!c.npc.isActive || c.npc.skills.lifepoints < 1) { crabs -= c; return }
            if (c.fuse > 0) { if (--c.fuse == 0) burst(c); return }
            if (c.age < CRAB_WAITS) return
            if (c.age >= CRAB_LIFE || c.age >= CRAB_ARMS && beside(c.npc, c.target.location)) c.fuse = CRAB_FUSE
            else if (!beside(c.npc, c.target.location) && inside(c.target.location)) close(c.npc, c.target.location, ::floor)
        }

        private fun burst(c: Crab) {
            crabs -= c
            val part = when { mode == Mode.ENTRY -> level.share; team <= 3 -> 0.75; team == 4 -> 0.875; else -> 1.0 }
            for (p in fighters()) BURST.getOrNull(gap(c.npc, p.location))?.let { val d = (it * part).toInt(); hurt(p, null, d, d, by = c.npc) }
            sound(c.npc.location, c.style.burst)
            sendGraphics(Graphics(c.style.burstLeft), c.npc.location)
            c.npc.clear()
        }

        // the spider

        private fun spider() {
            if (!enraged && verzik.skills.lifepoints <= verzik.skills.maximumLifepoints * ENRAGED_AT) {
                enraged = true
                sendChat(verzik, "I'm not finished with you just yet!")
                for (p in fighters()) tornadoes += Tornado(p)
                if (doing == Doing.NOTHING && clock != nextAt) nextAt = clock + ENRAGED_EVERY
            }
            when (doing) {
                Doing.TO_WEBS -> toWebs()
                Doing.WEBS -> spin(clock - since)
                Doing.POOLS -> charge(clock - since)
                Doing.NOTHING -> roam()
            }
        }

        private fun roam() {
            if (tank !in fighters() || out >= LOSES) { tank = fighters().filter { it !== tank }.randomOrNull() ?: fighters().firstOrNull(); out = 0 }
            val t = tank ?: return
            val reach = beside(verzik, t.location)
            if (reach) out = 0 else out++
            if (clock - form >= 6) verzik.face(t)
            if (clock >= nextAt) attack(t, reach)
            if (doing == Doing.NOTHING && !reach && gap(verzik, t.location) > 0) close(verzik, t.location, ::floor)
        }

        private fun attack(t: Player, reach: Boolean) {
            nextAt = clock + if (enraged) ENRAGED_EVERY else SPIDER_EVERY
            if (autos < AUTOS) { autos++; auto(reach); return }
            autos = 0
            when (Special.values()[special++ % 4]) {
                Special.NYLOCAS -> { call(); auto(reach) }
                Special.WEBS -> { doing = Doing.TO_WEBS; tank = null; verzik.face(null) }
                Special.POOLS -> { doing = Doing.POOLS; since = clock; charge(0) }
                Special.BALL -> throwBall()
            }
        }

        fun next() = Special.values()[special % 4]

        /** A bite for all beside her or under her if the one she chases is in reach, or barbs or magic at everyone. */
        private fun auto(reach: Boolean) {
            if (reach && !first && RandomFunction.random(2) == 0) {
                act(verzik, ANIM_BITE)
                danger("she bites all beside her", 2)
                for (p in fighters()) if (gap(verzik, p.location) <= 1) hurt(p, CombatStyle.MELEE, rolled(verzik, p, CombatStyle.MELEE, level.bite), level.bite, 2)
                return
            }
            first = false
            if (RandomFunction.random(4) == 0) style = if (style == CombatStyle.MAGIC) CombatStyle.RANGE else CombatStyle.MAGIC
            val magic = style == CombatStyle.MAGIC; val s = style
            act(verzik, if (magic) ANIM_MAGIC else ANIM_RANGED)
            val most = if (enraged) level.shotEnraged else level.shot
            for (p in fighters()) {
                val goes = if (magic) 53 else 62
                val end = goes + (15 * cheb(middle, p.location)).coerceIn(15, if (magic) 126 else 117)
                Projectile.create(verzik, p, if (magic) MAGIC else BARBS, 90, 25, goes, end, 20, 100).send()
                val ticks = max(2, end / 30)
                danger(if (magic) "magic: pray against magic" else "barbs: pray against missiles", ticks, target = p)
                later(ticks - 1) { // the prayer counts a tick before it lands
                    if (p !in fighters()) return@later
                    val rolled = rolled(verzik, p, s, most)
                    hurt(p, s, if (prays(p, s)) rolled / 2 else rolled, most, 1)
                    if (magic) later(1) { p.graphics(Graphics(BOLT_HIT)) }
                }
            }
        }

        // webs

        private fun toWebs() {
            val at = local(29, 21)
            if (verzik.location != at) { step(verzik, at.x - verzik.location.x, at.y - verzik.location.y, ::floor); return }
            doing = Doing.WEBS; since = clock
            verzik.walkingQueue.reset()
            act(verzik, ANIM_WEBS, Priority.VERY_HIGH)
            danger("she spins webs about the room: keep running round her, one on your tile holds you", WEBS_TO)
            for (p in fighters()) if (gap(verzik, p.location) == 0) {
                val dx = p.location.x - middle.x; val dy = p.location.y - middle.y
                val out = if (abs(dx) >= abs(dy) && dx != 0) middle.transform(if (dx > 0) 4 else -4, 0, 0) else middle.transform(0, if (dy > 0) 4 else -4, 0)
                forceMove(p, p.location, out, 0, 15, null, 1114)
            }
        }

        private fun spin(t: Int) {
            if (t in WEBS_FROM..WEBS_TO) fighters().randomOrNull()?.let { p ->
                verzik.faceLocation(p.location)
                val from = middle
                val tiles = (-3..2).flatMap { dx -> (-3..2).map { dy -> p.location.transform(dx, dy, 0) } }.filter { floor(it) && gap(verzik, it) > 0 }.shuffled().take(3)
                for (w in tiles) {
                    val ticks = max(1, cheb(from, w) / 2)
                    Projectile.create(from, w, WEB_THROWN, 60, 0, 0, ticks * 30, 25, 64).send()
                    danger("a web", ticks, listOf(w))
                    later(ticks) { if (w !in webs) web(w) }
                }
            }
            if (t > WEBS_TO) { doing = Doing.NOTHING; out = 0; nextAt = clock + if (enraged) ENRAGED_EVERY else 10 }
        }

        fun web(at: Location) {
            val n = make(WEB, at)
            levels(n, 1, 1, 1, 1, 1, IntArray(15))
            add(n, 10)
            webs[at] = Web(n, addScenery(WEB_LOC, at, 0, 10))
        }

        /** A web holds whoever is on it till another breaks it, or till it snaps, and hurts by what is left of it. */
        private fun web(at: Location, w: Web) {
            w.age++
            val gone = !w.npc.isActive || w.npc.skills.lifepoints < 1
            for (p in fighters()) if (p.location == at && !gone) {
                if (w.held.add(p)) sendMessage(p, "You are caught in a web!")
                p.walkingQueue.reset()
                p.locks.lockMovement(ticks(2))
            }
            if (!gone && w.age < WEB_TICKS) return
            webs -= at
            removeScenery(w.loc)
            if (gone) return
            val left = w.npc.skills.lifepoints.toDouble() / w.npc.skills.maximumLifepoints
            for (p in w.held) if (p in fighters() && p.location == at) hurt(p, null, most((RandomFunction.random(26, 56) * left).toInt()), most(55))
            w.npc.clear()
        }

        // the blast

        private fun charge(t: Int) {
            if (t == 0) {
                act(verzik, ANIM_POOLS, Priority.VERY_HIGH)
                pools.clear()
                val free = FLOOR_X.flatMap { x -> FLOOR_Y.map { y -> local(x, y) } }.filter { gap(verzik, it) >= 2 }.shuffled()
                for (p in fighters()) (free.firstOrNull { l -> pools.none { cheb(it, l) < 3 } && fighters().none { cheb(it.location, l) < 2 } } ?: free.firstOrNull { it !in pools })?.let { pools += it }
                danger("a blast at everyone: onto a yellow pool, one to each", POOLS_BLAST, pools)
            }
            if (t < POOLS_BLAST && (t == 0 || t % 3 == 2)) for (l in pools) sendGraphics(Graphics(POOL), l)
            if (t == 9) for (p in fighters()) Projectile.create(verzik, p, BLAST, 100, 30, 0, 144, 30, 100).send()
            if (t < POOLS_BLAST) return
            val here = fighters().groupBy { it.location }
            for (p in fighters()) if (p.location in pools && here.getValue(p.location).size == 1) {
                p.graphics(Graphics(SHELTERED))
                sendMessage(p, "The power resonating here protects you from the blast.")
            } else {
                p.graphics(Graphics(140, 120))
                playGlobalAudio(p.location, SOUND_BLAST)
                hurt(p, null, most(RandomFunction.random(50, 81)), most(80))
            }
            pools.clear()
            doing = Doing.NOTHING
            nextAt = clock + if (enraged) ENRAGED_EVERY else SPIDER_EVERY
        }

        // the green ball

        private fun throwBall() {
            val p = fighters().randomOrNull() ?: return
            act(verzik, ANIM_RANGED)
            Projectile.create(verzik, p, GREEN, 90, 30, 62, 242, 20, 100).send()
            nextAt = clock + 12
            flies(p, BALL_FIRST, setOf(p))
        }

        private fun flies(p: Player, ticks: Int, had: Set<Player>) {
            ball = p to clock + ticks
            danger("a green ball at ${p.username}: another within two tiles of them passes it on, else it takes three quarters of their hitpoints", ticks, target = p)
            later(ticks) { ball = null; if (p in fighters()) caught(p, had) }
        }

        private fun caught(p: Player, had: Set<Player>) {
            val at = p.location
            val next = fighters().filter { it !in had && cheb(it.location, at) <= 2 }.randomOrNull()
            if (next == null) {
                p.graphics(Graphics(GREEN_HIT, 100))
                playGlobalAudio(at, SOUND_BLAST)
                val much = p.skills.getStaticLevel(Skills.HITPOINTS) * 3 / 4
                hurt(p, null, much, much)
                return
            }
            p.graphics(Graphics(GREEN_PASSED, 100))
            val much = most(RandomFunction.random(6, 11))
            for (q in fighters()) if (cheb(q.location, at) <= 1) hurt(q, null, much, most(10))
            Projectile.create(p, next, GREEN, 30, 30, 0, BALL_NEXT * 30, 20, 0).send()
            flies(next, BALL_NEXT, had + next)
        }

        // tornadoes

        private fun tornado(t: Tornado) {
            if (t.owner !in fighters()) { if (++t.lost == 8) t.npc?.clear(); return }
            if (t.wait > 0) { t.wait--; return }
            val n = t.npc ?: run {
                val at = t.owner.location
                val free = (-7..7).flatMap { dx -> (-7..7).map { dy -> at.transform(dx, dy, 0) } }.filter { cheb(it, at) >= 2 && floor(it) && (doing != Doing.WEBS || gap(verzik, it) > 0) }
                t.npc = make(TORNADO, free.random())
                return
            }
            if (n.location == t.owner.location) {
                val p = t.owner
                val much = max(5, p.skills.lifepoints / 2)
                p.graphics(Graphics(TORNADO_HIT))
                playGlobalAudio(n.location, SOUND_TORNADO)
                hurt(p, null, much, much, by = n)
                verzik.skills.heal(3 * much)
                n.clear()
                t.npc = null; t.wait = TORNADO_BACK - 1
                return
            }
            val dx = t.owner.location.x - n.location.x; val dy = t.owner.location.y - n.location.y
            walk(n, n.location.transform(if (2 * abs(dx) > abs(dy)) Integer.signum(dx) else 0, if (2 * abs(dy) > abs(dx)) Integer.signum(dy) else 0, 0))
        }

        // her death

        override fun dying(n: NPC, killer: Entity) {
            if (n === athanatos?.npc) { athanatos = null; return }
            if (n !== verzik) return
            for (p in players) setAttribute(p, ATTR_BEATEN, true)
            won()
        }

        override fun dead(n: NPC) {
            if (n !== verzik) return
            val bat = make(BAT, n.location.transform(2, 2, 0))
            act(bat, ANIM_BAT, Priority.VERY_HIGH)
            runWorldTask(ticks(6)) {
                if (bat.isActive) bat.clear()
                throne?.let { removeScenery(it) }
                throne = null
                addScenery(WAY, local(31, 36), 0, 10)
                pointOn()
            }
        }

        override fun clearUp() {
            for (s in pillars) if (s.standing) { s.npc.clear(); removeScenery(s.loc) }
            pillars.clear()
            dismiss()
            for (w in webs.values) { w.npc.clear(); removeScenery(w.loc) }
            webs.clear()
            for (t in tornadoes) t.npc?.clear()
            tornadoes.clear()
            pools.clear()
            if (!over) throne?.let { removeScenery(it); throne = null }
        }

        override fun seen(p: Player): Map<String, Any?> {
            fun who(q: Player?) = if (q === p) "you" else q?.username
            return linkedMapOf(
                "phase" to when { !started -> "Talk-to Verzik Vitur to begin"; changing >= 0 -> "changing form: can't be hurt"; phase == 1 -> "1, on her throne"; phase == 2 -> "2, flying"; else -> "3, a spider" },
                "nextAttackIn" to (nextAt - clock).takeIf { started && changing < 0 && doing == Doing.NOTHING && it >= 0 }?.let(::ticks),
                "shield" to "all but the Dawnbringer's special attack do at most $CAP_MELEE by melee, $CAP_OTHER else".takeIf { started && phase == 1 },
                "pillars" to pillars.filter { it.standing }.map { s -> at(s.npc.location) + mapOf("size" to 3, "hp" to s.npc.skills.lifepoints,
                    "hideAt" to (FLOOR_X.flatMap { x -> FLOOR_Y.map { y -> local(x, y) } }.filter { shelter(it) === s && open(it) }.minByOrNull { cheb(it, p.location) }?.let(::at))) }.takeIf { it.isNotEmpty() },
                "sheltered" to (shelter(p.location) != null).takeIf { started && phase == 1 },
                "urnbombs" to urns.map { (l, t) -> at(l) + mapOf("in" to ticks(t - clock)) }.takeIf { it.isNotEmpty() },
                "athanatos" to athanatos?.let { mapOf("index" to it.npc.index) + at(it.npc.location) + mapOf("hp" to it.npc.skills.lifepoints, "poisoned" to it.poisoned, "heals" to "Verzik, until hit with a poisoned weapon") },
                "matomenos" to reds.map { mapOf("index" to it.npc.index) + at(it.npc.location) + mapOf("hp" to it.npc.skills.lifepoints, "feedsHerIn" to ticks(redsAt + REDS_FEED - clock)) }.takeIf { it.isNotEmpty() },
                "hurtingHerHeals" to true.takeIf { phase == 2 && redsAt >= 0 && clock - redsAt <= REDS_HEAL },
                "nylocas" to crabs.map { mapOf("index" to it.npc.index, "name" to it.npc.name) + at(it.npc.location) + mapOf("hp" to it.npc.skills.lifepoints, "hunts" to who(it.target), "burstsIn" to it.fuse.takeIf { f -> f > 0 }?.let(::ticks)).filterValues { v -> v != null } }.takeIf { it.isNotEmpty() },
                "chases" to who(tank).takeIf { phase == 3 },
                "enraged" to true.takeIf { enraged },
                "special" to when { phase != 3 -> null; doing == Doing.NOTHING -> mapOf("next" to next().label, "afterAttacks" to AUTOS - autos)
                    doing == Doing.POOLS -> mapOf("now" to Special.POOLS.label, "in" to ticks(POOLS_BLAST - (clock - since)), "pools" to pools.map(::at)); else -> mapOf("now" to Special.WEBS.label) },
                "webs" to webs.map { (l, w) -> mapOf("index" to w.npc.index) + at(l) + mapOf("goneIn" to ticks(WEB_TICKS - w.age), "holds" to w.held.map { it.username }) }.takeIf { it.isNotEmpty() },
                "greenBall" to ball?.let { (q, t) -> mapOf("at" to who(q), "in" to ticks(t - clock), "passIt" to "another player within two tiles of them") },
                "tornado" to tornadoes.firstOrNull { it.owner === p }?.npc?.let { at(it.location) + mapOf("follows" to "you", "touch" to "half your hitpoints, and heals her thrice that") })
        }
    }

    private const val SOUND_PILLAR_HIT = 10281
    private const val SOUND_THROW = 1514
    private const val SOUND_URN = 1021
    private const val SOUND_ZAP = 1715
    private const val SOUND_ZAPPED = 581
    private const val SOUND_PURPLE = 205
    private const val SOUND_PURPLE_LANDS = 360
    private const val SOUND_PURPLE_LANDS2 = 684
    private const val SOUND_HEAL = 167
    private const val SOUND_VENOM = 1930
    private const val SOUND_BLOOD = 106
    private const val SOUND_BLAST = 1418
    private const val SOUND_TORNADO = 860

    /** Before the fight she speaks; it starts when one of the team says so. */
    class Talk : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player ?: return
            when (stage) {
                0 -> npcl(SEATED, FacialExpression.OLD_DEFAULT, if (core.api.getAttribute(p, ATTR_BEATEN, false)) "Back again for more? I admire your perseverance. Shall we begin?" else "Now that was quite the show! I haven't been that entertained in a long time.").also { stage = if (core.api.getAttribute(p, ATTR_BEATEN, false)) 2 else 1 }
                1 -> npcl(SEATED, FacialExpression.OLD_DEFAULT, "Of course, you know I can't let you leave here alive. Time for your final performance...").also { stage++ }
                2 -> options("Yes, let's begin.", "No, don't start yet.", title = "Is your party ready to fight?").also { stage++ }
                3 -> if (buttonID == 1) npcl(SEATED, FacialExpression.OLD_DEFAULT, "Oh I'm going to enjoy this...").also { stage++ } else end()
                else -> { end(); (Theatre.room(p) as? Fight)?.begin() }
            }
        }
    }

    fun configure() {
        fun set(id: Int, f: Form, speed: Int, style: CombatStyle, attack: Int, death: Int, examine: String) =
            KalphiteKing.stats(id, f.hitpoints, f.attack, f.strength, f.defence, f.range, f.magic, speed, style, f.bonuses, attack, attack, death, false, examine)
        val l = Level.NORMAL; val her = "The lady of the Theatre."
        for (id in listOf(SEATED, THRONED)) set(id, l.throned, BOLT_EVERY, CombatStyle.MAGIC, ANIM_BOLT, ANIM_SHIELD_GONE, her)
        for (id in listOf(LEAVING, FLYING)) set(id, l.flying, FLYING_EVERY, CombatStyle.RANGE, ANIM_THROW, ANIM_FALLS, her)
        for (id in listOf(CHANGING, SPIDER, BAT)) set(id, l.spider, SPIDER_EVERY, CombatStyle.MAGIC, ANIM_MAGIC, ANIM_DYING, her)
        val none = IntArray(15)
        for (s in Nylocas.Style.values()) set(CRAB + s.ordinal, Form(l.crab, 1, 1, 1, 1, 1, none), 4, s.combat, s.attack, s.death, "One of Verzik's pets.")
        set(ATHANATOS, Form(l.athanatos, 1, 1, 50, 50, 1, none), 4, CombatStyle.MAGIC, -1, ANIM_ATHANATOS_GOES, "This strain of nylocas does not die easily.")
        set(MATOMENOS, Form(200, 1, 1, 50, 50, 1, none), 4, CombatStyle.MELEE, -1, ANIM_GIVES, "Dripping with blood.")
        set(WEB, Form(10, 1, 1, 1, 1, 1, none), 4, CombatStyle.MELEE, -1, -1, "A sticky web.")
        for (id in listOf(PILLAR, COLLAPSING, RUBBLE, TORNADO)) set(id, Form(l.pillar, 1, 1, 1, 1, 1, none), 4, CombatStyle.MELEE, -1, -1, if (id == TORNADO) "A tornado of dark magic." else "An immense pillar supporting the roof.")
        for (id in SEATED..TORNADO) NPCDefinition.forId(id).handlers.remove(NPCConfigParser.DEFENCE_ANIMATION)
    }
}
