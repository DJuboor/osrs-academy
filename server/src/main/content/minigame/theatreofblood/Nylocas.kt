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
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.NPCConfigParser
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import platform.scaling.Scaling

/**
 * The Nylocas, the third room of the Theatre of Blood ([Theatre]): [WAVES], and then their king, Nylocas Vasilias.
 *
 * They come down three webs, small ones and big ones, each of one combat style and hurt by that style alone. Most make for
 * one of the four supports that hold the roof up and gnaw at it; the rest go for the team. Some change style on their way.
 * One left alive [SMALL_LIFE] ticks bursts, and a big one leaves two small ones. A wave comes when the one before has had its time and
 * the room has space, looked at every [CYCLE] ticks. A support that falls hurts everyone, and when all four are down the roof comes in.
 *
 * Vasilias takes a new style every [Level.turns] ticks, never the same twice: an attack of any other goes back to who made
 * it, and heals him by as much.
 *
 * The waves, who goes for which support and the timings are those of recorded raids (blert.io's), and the numbers the OSRS wiki's.
 */
object Nylocas {
    const val SMALL = 14482
    const val BIG = 14485
    const val LANDING = 14488
    const val SUPPORT = 14515
    val PLACE = Theatre.Place("The Nylocas", "nylocas", 51, 66, ::Fight)

    /** A combat style as the Nylocas have it: after [SMALL] and [BIG], and as Vasilias; what it does, and what it leaves dead and burst. */
    enum class Style(val letter: Char, val combat: CombatStyle, val label: String, val vasilias: Int, val attack: Int, val burst: Int, val death: Int, val burstLeft: Int) {
        MELEE('m', CombatStyle.MELEE, "melee", 14489, 12050, 12052, 12051, 2542),
        RANGED('r', CombatStyle.RANGE, "ranged", 14491, 12045, 12046, 12044, 2543),
        MAGIC('g', CombatStyle.MAGIC, "magic", 14490, 12038, 12041, 12040, 2544),
    }

    /** One kind's numbers: its hitpoints for a full team, levels, magic attack bonus, and the most it hits for. */
    class Kind(val hitpoints: Int, val attack: Int, val strength: Int, val defence: Int, val magic: Int, val range: Int, val magicBonus: Int, val most: Int)

    /** The room's numbers in each mode: the kinds', the most a burst does to who is near, a falling support's hurt, a support's hitpoints for a full team, and Vasilias's ticks to a style. */
    enum class Level(val small: Kind, val big: Kind, val vasilias: Kind, val smallBurst: Int, val bigBurst: Int, val fall: IntRange, val support: Int, val turns: Int) {
        ENTRY(Kind(8, 80, 40, 1, 1, 80, 505, 5), Kind(12, 100, 90, 6, 6, 100, 400, 10), Kind(1440, 160, 140, 50, 20, 140, 380, 24), 8, 8, 20..30, 155, 15),
        NORMAL(Kind(11, 200, 160, 1, 1, 200, 1073, 17), Kind(22, 250, 230, 20, 20, 250, 500, 24), Kind(2500, 400, 350, 50, 50, 350, 600, 70), 18, 21, 30..50, 130, 10),
    }

    /**
     * The waves: the ticks each has before the next, then its Nylocas. Each is the web it comes down (east, south or west) and which
     * side of it (0 north or east, 1 south or west); its styles in the order it takes them (m, r and g), in capitals for a big one;
     * and the support it goes for, or * for the team.
     */
    private val WAVE_TABLE = listOf(
        "4 e0m:NW s0g:NE w0r:*",
        "4 e0r:SE s0m:* w0g:NE",
        "4 e0g:* s0r:SE w0m:NE",
        "4 e0m:NE s0G:SW w0r:NW",
        "16 e0g:NE s0m:SE w0R:SW",
        "4 e0M:SE s0r:NW w0g:NE",
        "12 e0m:NW s0g:NE s1R:*",
        "4 e0r:SE s0m:NW w0G:*",
        "12 e0g:NW w0R:* w1m:NE",
        "8 e0r:* e1R:NE s0r:SE s1r:SW w0r:NW w1r:*",
        "8 e0g:* e1g:NE s0g:SE s1g:SW w0G:*",
        "8 e0m:* e1m:NE s0M:SW w0m:NW w1m:*",
        "8 e0M:* s0r:SE s1m:SW w0r:NW w1g:*",
        "8 e0R:* s0g:SE s1r:SW w0g:NW w1m:*",
        "8 e0g:* e1r:NE s0G:SW w0m:NW w1r:*",
        "4 e0gmr:NE s0mgr:SW w0rgr:NW",
        "12 e0GMG:NE s0GMG:SE w0GMG:SW",
        "8 e0RGR:NW s0RGR:SW w0RGR:*",
        "12 e0GMG:* s0GMG:SE w0GMG:NE",
        "16 e0MRM:NE s0GRM:* w0MRM:NW",
        "8 e0rmr:NE e1rmr:* s0mgm:SE s1mrm:* w0grg:NW w1gmr:SW",
        "12 e0GRM:* s0rgm:SE s1grm:SW w0MRM:SW",
        "8 e0GRM:NE s0RGM:* w0grm:NW w1rgr:SW",
        "8 e0M:* s0G:* w0RGM:*",
        "8 e0GMG:SE s0R:SW w0M:*",
        "4 e0G:NE s0MGM:SW w0G:*",
        "8 e0GMG:SE s0MGR:* w0G:NW",
        "4 e0gmg:NE e1rgm:SE s0mrm:SE s1gmr:SW w0mgm:NW w1rmg:*",
        "4 e0grm:NE e1rmg:* s0M:SE w0mrg:* w1rmr:SW",
        "4 e0G:* s0mrm:SE s1grm:SW w0RMR:SW",
        "0 e0grg:NE e1rmr:SE s0mgr:SE s1gmr:SW w0mrg:NW w1rgr:SW"
    )

    enum class Corner(val x: Int, val y: Int, val small: List<Pair<Int, Int>>, val big: List<Pair<Int, Int>>) {
        NW(25, 29, listOf(28 to 29, 28 to 30, 26 to 28, 27 to 28), listOf(28 to 29, 26 to 27)),
        NE(36, 29, listOf(35 to 29, 35 to 30, 36 to 28, 37 to 28), listOf(34 to 29, 36 to 27)),
        SW(25, 18, listOf(28 to 19, 28 to 20, 26 to 21, 27 to 21), listOf(28 to 19, 26 to 21)),
        SE(36, 18, listOf(35 to 19, 35 to 20, 36 to 21, 37 to 21), listOf(34 to 19, 36 to 21)),
    }

    class Spawn(val web: Char, val side: Int, val chain: List<Style>, val big: Boolean, val corner: Corner?)
    class Wave(val stall: Int, val spawns: List<Spawn>)

    val WAVES: List<Wave> = WAVE_TABLE.map { line ->
        val parts = line.split(' ')
        Wave(parts[0].toInt(), parts.drop(1).map { s ->
            val (what, goes) = s.split(':'); val styles = what.drop(2)
            Spawn(what[0], what[1] - '0', styles.lowercase().map { c -> Style.values().first { it.letter == c } }, styles[0].isUpperCase(), if (goes == "*") null else Corner.valueOf(goes))
        })
    }

    const val CYCLE = 4
    /** How many may be in the room for a wave to come, and once this many waves are out. */
    const val ROOM_FOR = 12
    const val ROOM_FOR_LATE = 24
    const val LATE = 20
    /** Ticks old at which one that changes style first does, and how long it keeps the second. */
    const val CHANGES_AT = 5
    const val CHANGE_HELD = 2
    const val SMALL_LIFE = 52
    const val BIG_LIFE = 53
    /** Ticks a big one takes to burst. */
    private const val BIG_BURSTING = 2
    const val BURST_REACH = 2
    const val ATTACK_SPEED = 3
    /** How far those with ranged and magic attacks reach. */
    const val REACH = 7
    /** What a bite takes off a support, each as likely: 0.875 on average, as recorded. */
    private val BITES = intArrayOf(0, 0, 0, 1, 1, 1, 2, 2)
    /** Added to a support for each player short of a full team. */
    const val SUPPORT_EACH = 50
    /** Vasilias lands on the first look at the room this long after the last of them is gone. */
    const val LANDS_AFTER = 16
    const val LANDING_TICKS = 2
    const val VASILIAS_SPEED = 4

    private const val ANIM_LANDING = 12053
    private const val ANIM_FALLING = 12055
    private const val FALLING_TICKS = 4
    private const val SHIELDED = 2535
    private const val SHOT_SMALL = 2536
    private const val SHOT_BIG = 2537
    private const val SHOT_VASILIAS = 2538
    private const val WHOLE = 45012
    private const val FALLING = 45013
    private const val BROKEN = 45014
    private const val SOUND_FALL = 10242
    private const val SOUND_BITE = 10281
    private const val BARRIER_Y = 31

    /** The room's floor: a 12x12 whose corners the supports fill. */
    private val FLOOR_X = 26..37
    private val FLOOR_Y = 19..30
    fun floor(x: Int, y: Int) = x in FLOOR_X && y in 21..28 || x in 28..35 && y in FLOOR_Y
    /** The floor and the webs down to it, which only the Nylocas walk. */
    private fun webs(x: Int, y: Int) = floor(x, y) || y in 24..25 && x in 17..47 || x in 31..32 && y in 9..18

    /** A support: what gnaws at it, and the loc it is seen as. */
    class Support(val corner: Corner, val npc: NPC, var loc: Scenery) { var standing = true }

    class Nylo(val npc: NPC, val chain: List<Style>, val big: Boolean, val hunts: Boolean) {
        var age = 0
        var wait = 0
        /** The support it goes for, and where it stands at it. */
        var support: Support? = null
        var spot: Pair<Int, Int>? = null
        var target: Player? = null
        var style = chain[0]
        val bursting get() = age >= if (big) BIG_LIFE else SMALL_LIFE
    }

    class Fight(raid: Theatre.Raid, base: Location, regionIds: Set<Int>) : Theatre.Room(raid, PLACE, base, regionIds) {
        lateinit var vasilias: NPC
        override val boss get() = vasilias
        override val arrive = local(31, 58)
        override val back = local(31, BARRIER_Y + 2)
        private val level = Level.valueOf(mode.name)
        val nylos = ArrayList<Nylo>()
        val supports = ArrayList<Support>()
        /** Ticks of the fight, the waves out, and the first tick the next may come. */
        var clock = 0
        var wave = 0
        /** The waves passed over at the start: a test world's way to the later ones ([startAt]). */
        private var skipped = 0
        private var nextAt = CYCLE
        private var landsAt = 0
        /** Vasilias's style and the ticks he keeps it, null till he has landed. */
        var form: Style? = null
        var turnsIn = 0
        private var wait = 0
        private var target: Player? = null

        override fun inside(l: Location) = l.regionId in regionIds && l.z == base.z && x(l) in FLOOR_X && y(l) in FLOOR_Y
        override fun past(from: Location) = local(x(from).coerceIn(31, 32), BARRIER_Y - 1)

        /** The fight from its [n]th wave, and again after a wipe. */
        fun startAt(n: Int) { skipped = n.coerceIn(1, WAVES.size) - 1; wave = skipped }

        override fun prepare() {
            clock = 0; wave = skipped; nextAt = CYCLE; landsAt = 0; form = null; target = null
            vasilias = make(LANDING, local(30, 23), now = false)
            for (c in Corner.values()) {
                val loc = (0..1).mapNotNull { getScenery(local(c.x, c.y, it)) }.first { it.id in WHOLE..BROKEN }
                supports += Support(c, make(SUPPORT, local(c.x, c.y)), loc).also { if (loc.id != WHOLE) look(it, WHOLE) }
            }
        }

        override fun begun() { for (s in supports) hitpoints(s.npc, level.support + SUPPORT_EACH * (Theatre.MOST_PLAYERS - team).coerceAtLeast(0)) }

        private fun look(s: Support, id: Int) {
            val now = s.loc.transform(id, s.loc.rotation, s.loc.location)
            SceneryBuilder.replace(s.loc, now)
            s.loc = now
        }

        override fun fight() {
            clock++
            for (n in nylos.toList()) if (n.npc.isActive && n.npc.skills.lifepoints > 0) live(n)
            when {
                wave < WAVES.size -> if (clock % CYCLE == 0 && clock >= nextAt && nylos.count { it.npc.skills.lifepoints > 0 } < if (wave < LATE) ROOM_FOR else ROOM_FOR_LATE) next()
                form != null -> king()
                nylos.isNotEmpty() || vasilias.isActive -> {}
                landsAt == 0 -> landsAt = (clock + LANDS_AFTER + CYCLE - 1) / CYCLE * CYCLE
                clock >= landsAt -> land()
            }
        }

        fun next() {
            val w = WAVES[wave++]
            nextAt = clock + w.stall
            for (s in w.spawns) {
                val (x, y) = when (s.web) {
                    'e' -> if (s.big) 45 to 24 else 46 to 25 - s.side
                    's' -> if (s.big) 31 to 9 else 32 - s.side to 9
                    else -> if (s.big) 17 to 24 else 17 to 25 - s.side
                }
                add(local(x, y), s.chain, s.big, s.corner)
            }
        }

        /** One into the room at [at], for the support at [corner] or, with none, for the team. */
        fun add(at: Location, chain: List<Style>, big: Boolean, corner: Corner?): Nylo {
            val n = Nylo(make((if (big) BIG else SMALL) + chain[0].ordinal, at), chain, big, corner == null)
            levels(n)
            val kind = if (big) level.big else level.small
            healthy(n.npc, kind.hitpoints)
            if (corner != null) assign(n, supports.first { it.corner == corner })
            nylos += n
            return n
        }

        private fun levels(n: Nylo) = (if (n.big) level.big else level.small).let { levels(n.npc, it.attack, it.strength, it.defence, it.magic, it.range, bonuses(it)) }
        private fun bonuses(k: Kind) = IntArray(15).also { it[3] = k.magicBonus }

        /** [n] to [to], or with that one down to another, at its side with the most room. */
        private fun assign(n: Nylo, to: Support) {
            val s = if (to.standing) to else supports.filter { it.standing }.randomOrNull()
            n.support = s
            n.spot = s?.let { if (n.big) it.corner.big else it.corner.small }?.minByOrNull { spot -> nylos.count { it !== n && it.spot == spot } }
        }

        private fun live(n: Nylo) {
            n.age++
            if (n.wait > 0) n.wait--
            if (n.chain.size > 1) {
                if (n.age == CHANGES_AT) turn(n, n.chain[1])
                if (n.age == CHANGES_AT + CHANGE_HELD) turn(n, n.chain[2])
            }
            if (n.bursting) { burst(n); return }
            if (n.hunts) hunt(n) else gnaw(n)
        }

        private fun turn(n: Nylo, to: Style) {
            if (n.style == to) return
            n.style = to
            become(n.npc, (if (n.big) BIG else SMALL) + to.ordinal)
            levels(n)
        }

        /** [n] as [id], with the hitpoints and the drained Defence it had. */
        private fun become(n: NPC, id: Int) {
            val most = n.skills.maximumLifepoints; val left = n.skills.lifepoints; val defence = n.skills.getLevel(Skills.DEFENCE)
            n.transform(id)
            hitpoints(n, most, left)
            n.skills.setLevel(Skills.DEFENCE, defence)
            n.isAggressive = false
            n.properties.isRetaliating = false
            n.properties.defenceAnimation = null
        }

        private fun gnaw(n: Nylo) {
            val s = n.support ?: return
            if (!s.standing) { assign(n, s); return }
            val (x, y) = n.spot ?: return
            val dx = x - x(n.npc.location); val dy = y - y(n.npc.location)
            if (dx != 0 || dy != 0) { step(n.npc, dx, dy, ::webs); return }
            if (n.wait > 0) return
            n.wait = ATTACK_SPEED
            n.npc.faceLocation(s.npc.centerLocation)
            act(n.npc, n.style.attack)
            bite(s, n.npc, BITES.random())
        }

        fun bite(s: Support, by: NPC, much: Int) {
            if (much == 0 || !s.standing) return
            if (much >= s.npc.skills.lifepoints) { fall(s); return }
            playGlobalAudio(s.npc.centerLocation, SOUND_BITE)
            s.npc.impactHandler.manualHit(by, much, HitsplatType.NORMAL)
        }

        /** A support comes down on everyone; the last of the four brings the roof with it. */
        private fun fall(s: Support) {
            s.standing = false
            s.npc.clear()
            look(s, FALLING)
            animateScenery(s.loc, ANIM_FALLING)
            playGlobalAudio(s.npc.centerLocation, SOUND_FALL)
            later(FALLING_TICKS) { look(s, BROKEN) }
            val all = supports.none { it.standing }
            for (p in fighters()) {
                sendMessage(p, if (all) "<col=c03030>The last support has collapsed, and the roof with it!</col>" else "<col=c03030>A support has collapsed!</col>")
                BossHits.strike(vasilias, p, null, if (all) p.skills.lifepoints else RandomFunction.random(level.fall.first, level.fall.last + 1), 1, level.fall.last)
            }
        }

        private fun hunt(n: Nylo) {
            val p = n.target?.takeIf { it in fighters() } ?: fighters().minByOrNull { gap(n.npc, it.location) }.also { n.target = it } ?: return
            val melee = n.style == Style.MELEE
            val out = !floor(x(n.npc.location), y(n.npc.location))
            if (out || if (melee) !beside(n.npc, p.location) else gap(n.npc, p.location) > REACH) { close(n.npc, p.location, ::webs); return }
            if (n.wait > 0) return
            n.wait = ATTACK_SPEED
            val most = (if (n.big) level.big else level.small).most
            strike(n.npc, p, n.style, most, if (n.big) SHOT_BIG else SHOT_SMALL) { 0 }
        }

        /** [n]'s [style] attack on [p], [prayed] what is left of a hit through the right prayer. */
        private fun strike(n: NPC, p: Player, style: Style, most: Int, shot: Int, prayed: (Int) -> Int) {
            n.face(p)
            act(n, style.attack)
            var delay = 0
            if (style != Style.MELEE) {
                delay = 1 + (gap(n, p.location) + 1) / 4
                Projectile.create(n, p, shot, 30, 30, 20, 30 + delay * 30, 10, 32).send()
            }
            val rolled = rolled(n, p, style.combat, most)
            BossHits.strike(n, p, style.combat, if (prays(p, style.combat)) prayed(rolled) else rolled, delay, most)
        }

        /** It bursts on whoever is within [BURST_REACH] tiles; a big one a moment before it is gone. */
        private fun burst(n: Nylo) {
            val since = n.age - if (n.big) BIG_LIFE else SMALL_LIFE
            if (since == 0) {
                val most = if (n.big) level.bigBurst else level.smallBurst
                for (p in fighters()) if (gap(n.npc, p.location) <= BURST_REACH) BossHits.strike(n.npc, p, null, RandomFunction.random(1, most + 1), 0, most)
                if (n.big) act(n.npc, n.style.burst, Priority.VERY_HIGH) else {
                    sound(n.npc.location, n.style.burst)
                    sendGraphics(Graphics(n.style.burstLeft), n.npc.location)
                }
            }
            if (n.big && since < BIG_BURSTING) return
            nylos -= n
            n.npc.clear()
            if (n.big) split(n)
        }

        private fun split(n: Nylo) {
            for ((dx, dy) in listOf(0 to 0, 1 to 1)) {
                val at = n.npc.location.transform(dx, dy, 0)
                val s = add(at, listOf(Style.values().random()), false, supports.filter { it.standing }.randomOrNull()?.corner)
                s.wait = ATTACK_SPEED
            }
        }

        // Vasilias

        /** He drops from the ceiling into the middle of the room, and is up on his legs in [LANDING_TICKS]. */
        fun land() {
            vasilias.init()
            vasilias.properties.defenceAnimation = null
            healthy(vasilias, level.vasilias.hitpoints)
            act(vasilias, ANIM_LANDING, Priority.VERY_HIGH)
            val lands = Scaling.realTicks(LANDING_TICKS) // as long as clients show it
            danger("Nylocas Vasilias lands: hurt by melee first", lands)
            later(lands) {
                take(Style.MELEE)
                level.vasilias.let { levels(vasilias, it.attack, it.strength, it.defence, it.magic, it.range, bonuses(it)) }
                turnsIn = level.turns - 1
            }
        }

        /** He takes the style [to]: no attack on the tick he does, and another of the team to go for. */
        fun take(to: Style) {
            form = to
            become(vasilias, to.vasilias)
            level.vasilias.let { v -> vasilias.properties.bonuses = bonuses(v) }
            turnsIn = level.turns
            wait = if (RandomFunction.random(3) == 0) 3 else 2
            target = fighters().randomOrNull()
            danger("Vasilias is ${to.label} now: pray against it, and hit him with it alone", level.turns)
        }

        private fun king() {
            val now = form ?: return
            if (vasilias.skills.lifepoints <= 0) return
            if (--turnsIn <= 0) { take(Style.values().filter { it != now }.random()); return }
            if (wait > 0) wait--
            val p = target?.takeIf { it in fighters() } ?: fighters().randomOrNull().also { target = it } ?: return
            if (now == Style.MELEE && !beside(vasilias, p.location)) { close(vasilias, p.location, Nylocas::floor); return }
            if (wait > 0) return
            wait = VASILIAS_SPEED
            strike(vasilias, p, now, level.vasilias.most, SHOT_VASILIAS) { if (now == Style.MELEE) 0 else it / 4 }
        }

        // what happens to them

        override fun attackable(n: NPC, attacker: Entity, style: CombatStyle) = n.id != SUPPORT && n.id != LANDING && super.attackable(n, attacker, style)

        /** Only its own style hurts a Nylocas; any other goes back from Vasilias, who feeds on it. */
        override fun takes(n: NPC, hit: Int, state: BattleState?): Int {
            if (n.id == SUPPORT) return hit
            val style = state?.style
            if (n !== vasilias) {
                if (nylos.firstOrNull { it.npc === n }?.style?.combat == style) return hit
                if (hit > 0) sendGraphics(Graphics(SHIELDED), n.location)
                return 0
            }
            if (style == null || style == form?.combat || hit <= 0) return hit
            vasilias.skills.heal(hit)
            val back = if (mode == Mode.ENTRY) hit.coerceAtMost(level.vasilias.most) else hit
            (state.attacker as? Player ?: (state.attacker as? content.skill.summoning.Familiar)?.owner)?.let { BossHits.strike(vasilias, it, null, back, 0, back) }
            return 0
        }

        override fun dying(n: NPC, killer: Entity) {
            if (n === vasilias) { form?.let { sound(n.centerLocation, it.death) }; won(); return }
            nylos.firstOrNull { it.npc === n }?.let { sound(n.location, it.style.death) }
        }

        override fun dead(n: NPC) {
            val was = nylos.firstOrNull { it.npc === n } ?: return
            nylos -= was
            if (was.big && !over) split(was)
        }

        override fun clearUp() {
            for (n in nylos) if (n.npc.isActive) n.npc.clear()
            nylos.clear()
            for (s in supports) if (s.npc.isActive) s.npc.clear()
            supports.clear()
        }

        override fun seen(p: Player): Map<String, Any?> = linkedMapOf(
            "wave" to if (started && form == null) "$wave of ${WAVES.size}" else null,
            "supports" to supports.map { s -> mapOf("corner" to s.corner.name) + at(s.npc.location) + (if (s.standing) mapOf("hp" to s.npc.skills.lifepoints, "maxHp" to s.npc.skills.maximumLifepoints) else mapOf("down" to true)) },
            "nylocas" to nylos.filter { it.npc.skills.lifepoints > 0 }.map { n -> mapOf("index" to n.npc.index, "name" to n.npc.name, "hurtBy" to n.style.label,
                "becomes" to n.chain.drop(1).takeIf { it.isNotEmpty() && n.age < CHANGES_AT + CHANGE_HELD }?.last()?.label, "size" to if (n.big) 2 else 1) + at(n.npc.location) + mapOf("hp" to n.npc.skills.lifepoints,
                "goesFor" to if (n.hunts) (if (n.target === p) "you" else n.target?.username ?: "the team") else "the ${n.support?.corner?.name} support", "burstsIn" to ((if (n.big) BIG_LIFE else SMALL_LIFE) - n.age).coerceAtLeast(0)).filterValues { it != null } },
            "vasilias" to form?.let { mapOf("hurtBy" to it.label, "attacksWith" to it.label, "changesIn" to turnsIn, "wrongStyle" to "comes back to you and heals him", "goesFor" to if (target === p) "you" else target?.username) })
    }

    fun configure() {
        val l = Level.NORMAL
        for (s in Style.values()) {
            for ((first, k) in listOf(SMALL to l.small, BIG to l.big))
                KalphiteKing.stats(first + s.ordinal, k.hitpoints, k.attack, k.strength, k.defence, k.range, k.magic, ATTACK_SPEED, s.combat, IntArray(15), s.attack, s.attack, s.death, false, "One of Verzik's pets.")
            val v = l.vasilias
            KalphiteKing.stats(s.vasilias, v.hitpoints, v.attack, v.strength, v.defence, v.range, v.magic, VASILIAS_SPEED, s.combat, IntArray(15), s.attack, s.attack, s.death, false, "One of Verzik's rather large pets.")
        }
        val v = l.vasilias
        KalphiteKing.stats(LANDING, v.hitpoints, v.attack, v.strength, v.defence, v.range, v.magic, VASILIAS_SPEED, CombatStyle.MELEE, IntArray(15), Style.MELEE.attack, Style.MELEE.attack, Style.MELEE.death, false, "One of Verzik's rather large pets.")
        KalphiteKing.stats(SUPPORT, l.support, 1, 1, 1, 1, 1, 10, CombatStyle.MELEE, IntArray(15), -1, -1, -1, false, "It holds the roof up.")
        for (id in listOf(LANDING, SUPPORT) + Style.values().flatMap { listOf(SMALL + it.ordinal, BIG + it.ordinal, it.vasilias) }) NPCDefinition.forId(id).handlers.remove(NPCConfigParser.DEFENCE_ANIMATION)
    }
}
