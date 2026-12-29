package content.minigame.theatreofblood

import content.boss.BossHits
import content.boss.hitpoints
import content.boss.kalphiteking.KalphiteKing
import content.minigame.theatreofblood.Theatre.Mode
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.Animator.Priority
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
import kotlin.math.max

/**
 * The Maiden of Sugadinti, the first room of the Theatre of Blood ([Theatre]).
 *
 * She stands in her pool at the room's west end, facing its one way in, and never moves or turns. Every
 * [ATTACK_SPEED] ticks she does one of two things:
 * - her tornado, at the player nearest her (the first in the party where several are as near): magic that always lands, up
 *   to [tornadoMax], halved by Protect from Magic, one time in two draining the level their best attack bonus goes by of a
 *   fifth of the damage;
 * - blood thrown at every player's tile and at two more round whoever stands farthest. It lies [SPLAT_TICKS] ticks,
 *   hurting whoever stands in it each tick, draining their prayer, and healing her for as much. She never throws it in the
 *   two attacks after a throw. Blood that lands may rise as a blood spawn (1 in 10, 1 in 5 where it caught someone;
 *   [SPAWNS_MOST] at once, one a throw where nobody was caught), which wanders the room leaving a trail that does the same.
 * As she first falls to 70%, 50% and 30% of her hitpoints Nylocas Matomenos come out of the gates in the north and south
 * walls, two for each player up to ten, and walk straight to her. One that gets there heals her twice the hitpoints it has
 * left, and her tornado and her blood hurt more for the rest of the fight. An ice spell holds one.
 *
 * Entry mode has half the damage and two Matomenos.
 */
object Maiden {
    /** Whole, then as she is from 70%, 50% and 30% of her hitpoints. */
    @JvmField val FORMS = intArrayOf(14473, 14474, 14475, 14476)
    const val DYING = 14477
    const val DEAD = 14478
    const val MATOMENOS = 14479
    const val BLOOD_SPAWN = 14480

    val PLACE = Theatre.Place("The Maiden of Sugadinti", "maiden", 54, 70, ::Fight, beside = 1)

    /** Her numbers in each mode. */
    enum class Level(val hitpoints: Int, val tornado: Double, val tornadoEach: Double, val splat: Int, val splatEach: Int, val trail: IntRange) {
        ENTRY(2000, 18.0, 1.75, 5, 1, 2..5),
        NORMAL(3500, 36.5, 3.5, 10, 2, 5..13),
    }

    /** The chance [spell] of [caster] holds a Matomenos: its magic roll against that of a bonus of 140, sure from there on. Null
     *  for any other target or spell, which roll as ever (MagicSwingHandler asks). OSRS adds 9 to the level and this engine 8. */
    fun holdChance(caster: Entity?, victim: Entity?, spell: core.game.node.entity.combat.spell.CombatSpell?): Double? {
        if (caster !is Player || victim?.id != MATOMENOS || (spell !is content.skill.magic.IceSpells && spell !is content.skill.magic.BindSpell)) return null
        val sure = (140 + 64) * (caster.skills.getStaticLevel(Skills.MAGIC) + 8.0)
        return (CombatStyle.MAGIC.swingHandler.calculateAccuracy(caster) / sure).coerceIn(0.0, 1.0)
    }

    fun level(mode: Mode) = Level.valueOf(mode.name)

    /** The most her tornado does once [healed] Matomenos have reached her. */
    fun tornadoMax(mode: Mode, healed: Int): Int = (level(mode).tornado + level(mode).tornadoEach * healed).toInt()

    const val ATTACK_SPEED = 10
    /** Her attacks after a throw of blood that can't be another. */
    const val BLOOD_REST = 2
    const val BLOOD_ODDS = 2
    const val TORNADO_TICKS = 4
    const val BLOOD_TICKS = 3
    const val SPLAT_TICKS = 11
    /** How long OSRS's own graphic for blood on the floor lasts. */
    private const val POOL_TICKS = 10
    val TRAIL_TICKS = 33..50
    const val SPAWNS_MOST = 8
    const val SPAWN_HITPOINTS = 120
    @JvmField val THRESHOLDS = intArrayOf(70, 50, 30)

    private const val TORNADO = 2523
    private const val BLOOD = 2524
    private const val POOL = 2525
    private const val ANIM_BLOOD = 12021
    private const val ANIM_TORNADO = 12022
    private const val ANIM_DYING = 12023
    private const val ANIM_DEAD = 12024
    private const val ANIM_HEAL = 12028
    private const val ANIM_MATOMENOS_DEATH = 12027
    private val SOUNDS_FLIGHT = listOf(10209, 10210, 10211)
    private val SOUNDS_ARRIVE = listOf(10212, 10213, 10214)

    /** Her 6x6's south-west tile. */
    private const val MAIDEN_X = 26
    private const val MAIDEN_Y = 28
    private const val SIZE = 6
    /** The room's floor, wall to wall. */
    private val FLOOR_X = 24..51
    private val FLOOR_Y = 19..42
    /** The barrier across the way in, at the foot of the steps down from the door, whose sides reach this far into the room. */
    private const val BARRIER_X = 49
    private val DOOR_Y = 29..32
    /** The top of the steps down into the hall the raid begins in, whose corridor leads west to her door. */
    private const val ARRIVE_X = 83
    private const val ARRIVE_Y = 43
    /**
     * Where the Matomenos come out (each one's south-west tile): before the four gates of each wall east of her, the last
     * gate's in two places.
     */
    val NORTH = listOf(38 to 41, 42 to 41, 46 to 41, 50 to 41, 50 to 39)
    val SOUTH = listOf(38 to 19, 42 to 19, 46 to 19, 50 to 19, 50 to 21)
    /** The tile the Matomenos make for: her middle. */
    private const val HEART_X = 30
    private const val HEART_Y = 30

    /** Blood on the floor at [tile] till tick [until]: a splat, or a blood spawn's trail. */
    class Blood(val tile: Location, val until: Int, val splat: Boolean)

    class Fight(raid: Theatre.Raid, base: Location, regionIds: Set<Int>) : Theatre.Room(raid, PLACE, base, regionIds) {
        lateinit var maiden: NPC
        override val boss get() = maiden
        override val arrive = local(ARRIVE_X, ARRIVE_Y)
        override val back = local(BARRIER_X + 6, 30)
        private val level = level(mode)
        val matomenos = ArrayList<NPC>()
        val spawns = ArrayList<NPC>()
        val blood = ArrayList<Blood>()
        /** Blood in the air: where it lands, and at which tick. */
        private var thrown: Pair<Collection<Location>, Int>? = null
        /** The Matomenos that have reached her. */
        var healed = 0
        private var stage = 0
        private var wait = ATTACK_SPEED
        /** Attacks left before she may throw blood again. */
        var rest = 0

        /** Whether [l] is on her side of the barrier. */
        override fun inside(l: Location) = l.regionId in regionIds && x(l) in FLOOR_X && y(l) in FLOOR_Y && !(x(l) >= BARRIER_X && y(l) in DOOR_Y.first - 1..DOOR_Y.last + 1)
        override fun past(from: Location) = local(BARRIER_X - 1, y(from).coerceIn(DOOR_Y))

        /** Her whole, in her pool. */
        override fun prepare() {
            healed = 0; stage = 0; wait = ATTACK_SPEED; rest = 0
            maiden = make(FORMS[0], local(MAIDEN_X, MAIDEN_Y), Direction.EAST)
        }

        override fun begun() = healthy(maiden, level.hitpoints)

        override fun fight() {
            if (maiden.skills.lifepoints <= 0) return
            bleed()
            wander()
            march()
            val hp = maiden.skills.lifepoints * 100
            if (stage < THRESHOLDS.size && hp <= maiden.skills.maximumLifepoints * THRESHOLDS[stage]) {
                while (stage < THRESHOLDS.size && hp <= maiden.skills.maximumLifepoints * THRESHOLDS[stage]) { stage++; call() }
                val most = maiden.skills.maximumLifepoints
                val now = maiden.skills.lifepoints
                maiden.transform(FORMS[stage])
                hitpoints(maiden, most, now)
            }
            if (--wait > 0) return
            val targets = fighters()
            if (targets.isEmpty()) { wait = 1; return }
            wait = ATTACK_SPEED
            if (rest == 0 && RandomFunction.random(BLOOD_ODDS) == 0) throwBlood(targets) else { if (rest > 0) rest--; tornado(targets) }
        }

        /** Tiles from her 6x6 to [l]. */
        private fun gap(l: Location): Int = max(outside(x(l), MAIDEN_X), outside(y(l), MAIDEN_Y))
        private fun outside(at: Int, from: Int) = when { at < from -> from - at; at >= from + SIZE -> at - from - SIZE + 1; else -> 0 }

        /** Her tornado, at the nearest of [targets] (the party's first of those as near). Its damage is settled as it sets off. */
        fun tornado(targets: List<Player>) {
            val p = targets.minByOrNull { gap(it.location) } ?: return
            act(maiden, ANIM_TORNADO)
            for (s in SOUNDS_FLIGHT) playGlobalAudio(p.location, s, 30)
            for (s in SOUNDS_ARRIVE) playGlobalAudio(p.location, s, TORNADO_TICKS * 30)
            Projectile.create(maiden, p, TORNADO, 0, 0, 30, TORNADO_TICKS * 30, 0, 96).send()
            val most = tornadoMax(mode, healed)
            val rolled = RandomFunction.random(most + 1)
            val damage = if (p.prayer.get(PrayerType.PROTECT_FROM_MAGIC)) rolled / 2 else rolled
            BossHits.strike(maiden, p, CombatStyle.MAGIC, damage, TORNADO_TICKS, most)
            danger("tornado", TORNADO_TICKS, target = p)
            if (RandomFunction.random(2) == 0) {
                val skill = bestSkill(p)
                later(TORNADO_TICKS) { if (p in players && p !in fallen) p.skills.updateLevel(skill, -((damage + 1) / 5), 0) }
            }
        }

        /** Blood at every one of [targets], and two more tiles in the 5x5 round the farthest. */
        fun throwBlood(targets: List<Player>) {
            rest = BLOOD_REST
            act(maiden, ANIM_BLOOD)
            val far = targets.maxByOrNull { gap(it.location) }!!.location
            val tiles = targets.map { it.location }.toMutableSet()
            val near = (-2..2).flatMap { dx -> (-2..2).map { dy -> far.transform(dx, dy, 0) } }.filter { open(it) && it !in tiles }.shuffled()
            tiles += near.take(2)
            for (t in tiles) Projectile.create(maiden.centerLocation, t, BLOOD, 85, 0, 15, BLOOD_TICKS * 30, 16, 96).send()
            thrown = tiles to GameWorld.ticks + BLOOD_TICKS
            danger("blood", BLOOD_TICKS, tiles)
            later(BLOOD_TICKS) { thrown = null; land(tiles) }
        }

        /** The thrown blood lands on [tiles]; some of it rises. */
        fun land(tiles: Collection<Location>) {
            val caught = tiles.filter { t -> fighters().any { it.location == t } }
            var most = if (caught.isEmpty()) 1 else SPAWNS_MOST
            for (t in tiles) {
                spill(t, SPLAT_TICKS, true)
                if (most > 0 && spawns.size < SPAWNS_MOST && RandomFunction.random(if (t in caught) 5 else 10) == 0) { most--; rise(t) }
            }
        }

        /** Whether [l] is floor of the room she doesn't stand on. */
        private fun open(l: Location) = inside(l) && gap(l) > 0

        private fun rise(at: Location) {
            val s = make(BLOOD_SPAWN, at)
            hitpoints(s, scaled(SPAWN_HITPOINTS.toDouble()))
            spawns += s
        }

        private fun spill(at: Location, ticks: Int, splat: Boolean) {
            blood.removeAll { it.tile == at && it.splat == splat }
            blood += Blood(at, GameWorld.ticks + ticks, splat)
            sendGraphics(Graphics(POOL), at)
        }

        /** The blood on the floor: gone when its time is up; until then it hurts whoever stands in it, and heals her as much. */
        private fun bleed() {
            val now = GameWorld.ticks
            blood.removeAll { now >= it.until }
            for (b in blood) if (now < b.until && (b.until - now) % POOL_TICKS == 0 && !b.splat) sendGraphics(Graphics(POOL), b.tile)
            for (p in fighters()) {
                val here = blood.filter { it.tile == p.location }.maxByOrNull { it.splat } ?: continue
                val most = if (here.splat) level.splat + level.splatEach * healed else level.trail.last
                val damage = (if (here.splat) most else RandomFunction.random(level.trail.first, level.trail.last + 1)).coerceAtMost(p.skills.lifepoints)
                BossHits.strike(maiden, p, null, damage, 0, most)
                p.skills.decrementPrayerPoints(damage / 2.0)
                maiden.skills.heal(damage)
            }
        }

        /** The blood spawns: each wanders a tile a tick, leaving its blood behind it. */
        private fun wander() {
            spawns.removeAll { !it.isActive || it.skills.lifepoints <= 0 }
            for (s in spawns) {
                val last = getAttribute<Location>(s, "theatreofblood:last", s.location)
                if (last != s.location) spill(last, RandomFunction.random(TRAIL_TICKS.first, TRAIL_TICKS.last + 1), false)
                setAttribute(s, "theatreofblood:last", s.location)
                if (hasTimerActive(s, "frozen")) continue
                var to: Location? = getAttribute<Location?>(s, "theatreofblood:to", null)
                if (to == null || to == s.location || step(s, to) == null) {
                    to = local(RandomFunction.random(FLOOR_X.first, FLOOR_X.last + 1), RandomFunction.random(FLOOR_Y.first, FLOOR_Y.last + 1))
                    setAttribute(s, "theatreofblood:to", to)
                }
                step(s, to)?.let { walk(s, it) }
            }
        }

        /** The next tile straight toward [to], or null where that is no floor. */
        private fun step(n: NPC, to: Location): Location? =
            n.location.transform((to.x - n.location.x).coerceIn(-1, 1), (to.y - n.location.y).coerceIn(-1, 1), 0).takeIf { it != n.location && open(it) }

        /** How many Matomenos come at once: two for each player, ten at most; two in entry mode. */
        fun called(): Int = if (mode == Mode.ENTRY) 2 else (team * 2).coerceAtMost(10)

        /** The Matomenos out of the gates: from every place with five players, else from places drawn at random; one from each wall in entry mode. */
        fun call() {
            val places = if (mode == Mode.ENTRY) listOf(NORTH.random(), SOUTH.random()) else (NORTH + SOUTH).shuffled().take(called())
            for ((x, y) in places) {
                val n = make(MATOMENOS, local(x, y))
                healthy(n, if (mode == Mode.ENTRY) 64 else 200)
                matomenos += n
            }
            danger("Nylocas Matomenos walking to heal her", 0, matomenos.map { it.location })
        }

        /** The Matomenos: a tile a tick straight for her, unless held; one beside her heals her and is gone. */
        private fun march() {
            matomenos.removeAll { !it.isActive || it.skills.lifepoints <= 0 }
            for (n in matomenos.toList()) {
                val nx = x(n.location); val ny = y(n.location)
                val apart = max(if (nx >= MAIDEN_X + SIZE) nx - MAIDEN_X - SIZE + 1 else 0, max(if (ny >= MAIDEN_Y + SIZE) ny - MAIDEN_Y - SIZE + 1 else 0, MAIDEN_Y - ny - 1))
                if (apart <= 1) { reach(n); continue }
                if (hasTimerActive(n, "frozen")) continue
                walk(n, n.location.transform((HEART_X - nx).coerceIn(-1, 1), (HEART_Y - ny).coerceIn(-1, 1), 0))
            }
        }

        private fun reach(n: NPC) {
            matomenos -= n
            healed++
            maiden.skills.heal(n.skills.lifepoints * 2)
            n.lock(3)
            n.walkingQueue.reset()
            act(n, ANIM_HEAL)
            runWorldTask(2) { if (n.isActive) n.clear() }
        }

        /** She sinks where she stood; a Matomenos or a blood spawn only dies. */
        override fun dying(n: NPC, killer: Entity) {
            when (n.id) {
                MATOMENOS -> sound(n.location, ANIM_MATOMENOS_DEATH)
                BLOOD_SPAWN -> playGlobalAudio(n.location, 538)
                else -> {
                    won()
                    maiden.transform(DYING)
                    maiden.skills.lifepoints = 0
                    maiden.animator.forceAnimation(Animation(ANIM_DYING, Priority.VERY_HIGH))
                    sound(maiden.centerLocation, ANIM_DYING)
                }
            }
        }

        /** Her last form, when the first has sunk. */
        override fun dead(n: NPC) {
            if (n !== maiden) return
            val last = make(DEAD, local(MAIDEN_X, MAIDEN_Y), Direction.EAST)
            act(last, ANIM_DEAD, Priority.VERY_HIGH)
            runWorldTask(4) { if (last.isActive) last.clear() }
        }

        override fun clearUp() {
            for (n in matomenos + spawns) if (n.isActive) n.clear()
            matomenos.clear(); spawns.clear(); blood.clear(); thrown = null
        }

        override fun seen(p: Player): Map<String, Any?> = linkedMapOf(
            "changesAt" to THRESHOLDS.drop(stage).map { "$it%" },
            "healedHer" to healed,
            "bloodLanding" to thrown?.let { (tiles, tick) -> mapOf("ticks" to tick - GameWorld.ticks, "tiles" to tiles.map(::at)) },
            "bloodOnFloor" to blood.map { it.tile }.distinct().map(::at))
    }

    /** The skill [p]'s best attack bonus goes by. */
    fun bestSkill(p: Player): Int {
        val b = p.properties.bonuses
        return when ((0..4).maxByOrNull { b[it] }) { 3 -> Skills.MAGIC; 4 -> Skills.RANGE; else -> Skills.ATTACK }
    }

    fun configure() {
        fun stats(id: Int, hp: Int, level: Int, defence: Int, anim: Int, death: Int, examine: String) {
            KalphiteKing.stats(id, hp, level, level, defence, level, level, ATTACK_SPEED, CombatStyle.MAGIC, IntArray(15), anim, anim, death, false, examine)
            NPCDefinition.forId(id).handlers.remove(NPCConfigParser.DEFENCE_ANIMATION)
        }
        val fate = "This is the fate of those who cross the vampyres."
        for (id in FORMS + DYING + DEAD) stats(id, Level.NORMAL.hitpoints, 350, 200, 12022, 12023, fate)
        stats(MATOMENOS, 200, 100, 100, 12028, 12027, "Dripping with blood.")
        stats(BLOOD_SPAWN, SPAWN_HITPOINTS, 1, 1, 12030, 12031, "The power of blood.")
    }
}
