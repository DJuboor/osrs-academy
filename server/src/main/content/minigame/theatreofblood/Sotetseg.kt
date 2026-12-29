package content.minigame.theatreofblood

import content.boss.BossHits
import content.boss.kalphiteking.KalphiteKing
import content.minigame.theatreofblood.Theatre.Mode
import content.skill.prayer.AncientCurses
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
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.NPCConfigParser
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs

/**
 * Sotetseg, the fourth room of the Theatre of Blood ([Theatre]).
 *
 * He never moves. Every [ATTACK_SPEED] ticks he strikes one of those beside him, or throws a red ball at one of the team, blocked by
 * Protect from Magic as it lands, which then breaks in two at others: a red one, and a grey one that Protect from Missiles
 * blocks. A ball that isn't blocked takes the protection prayers away for [NO_PRAYER_TICKS] ticks. After [BALLS] balls comes a great
 * one, which prayer does nothing to: its hurt is shared by everyone beside whoever it is for.
 *
 * At two thirds and at one third of his hitpoints he sends one of the team into the shadow realm, where a path lies lit
 * across the tiles, and the rest to the far side of the same tiles, where only the tile that one stands on is lit. Every tick on a
 * wrong tile hurts. A vortex follows the path once somebody is on its fourth row. When the one in the realm is out by its portal and the
 * rest are across, he fights on.
 *
 * The timings are those of recorded raids (blert.io's), and the numbers the OSRS wiki's.
 */
object Sotetseg {
    const val IDLE = 14495
    const val SOTETSEG = 14496
    const val VORTEX = 14497
    const val PORTAL = 45018
    /** His arena, and south of it the square the shadow realm is in. */
    val PLACE = Theatre.Place("Sotetseg", "sotetseg", 52, 68, ::Fight, 1, supplies = Triple(17, 5, 2))

    /** His numbers in each mode: hitpoints, levels, the most a blow and a ball do, a wrong tile's hurt besides its share, and the vortex's. */
    enum class Level(val hitpoints: Int, val attack: Int, val strength: Int, val defence: Int, val magic: Int, val range: Int, val melee: Int, val magicDefence: Int, val rangedDefence: Int,
                     val blow: Int, val ball: Int, val wrong: Int, val vortex: IntRange) {
        ENTRY(2240, 180, 140, 150, 150, 150, 30, 10, 120, 20, 22, 11, 10..20),
        NORMAL(4000, 250, 250, 200, 250, 250, 70, 30, 150, 45, 50, 15, 35..45),
    }

    const val ATTACK_SPEED = 5
    const val FIRST_ATTACK = 6
    /** Balls before a great one, the ticks that takes to land, and how far round its mark it is shared. */
    const val BALLS = 10
    const val GREAT_TICKS = 16
    const val NO_PRAYER_TICKS = 5
    /** His Defence never drains under this. */
    const val DEFENCE_LEAST = 100
    @JvmField val THRESHOLDS = doubleArrayOf(200 / 3.0, 100 / 3.0)
    /** The maze: 14 tiles wide and 15 deep, [TURNS] places on its even rows with runs between them, each within [MOST_ACROSS] of the last. */
    const val WIDE = 14
    const val DEEP = 15
    const val TURNS = 8
    const val MOST_ACROSS = 5
    /** The ticks from his call to the maze, and till anybody can move. */
    const val CALL_TICKS = 3
    const val STILL_TICKS = 5
    /** The row whose first step brings the vortex. */
    const val VORTEX_ROW = 3
    const val DRAIN_EVERY = 7
    val DRAIN = 1..3
    const val WRONG_SHARE = 0.0667
    /** The maze is looked at for its end every so many ticks. */
    const val CYCLE = 4

    private const val ANIM_MELEE = 12106
    private const val ANIM_THROW = 12107
    private const val ANIM_DEATH = 12108
    private const val ANIM_TAKEN = 1816
    private const val GREAT = 2581
    private const val GREAT_LANDS = 2582
    private const val RED = 2583
    private const val GREY = 2584
    private const val DRAINED = 2585
    private const val WRONG = 505
    private const val SOUND_THROW = 10282
    private const val SOUND_BALL_LANDS = 10283
    private const val SOUND_BREAKS = 10284
    private const val SOUND_GREAT = 10285
    private const val SOUND_GREAT_LANDS = 10286
    private const val SOUND_TAKEN = 10287
    private const val SOUND_WRONG = 10288
    private const val SOUND_VORTEX = 10289
    private const val SOUND_VORTEX_HITS = 10290
    private const val SOUND_DEATH = 10292
    /** The maze's tiles: as they lie in the fight, dark, and lit. */
    private const val TILE_PLAIN = 45015
    private const val TILE_LIT = 45016
    private const val TILE_DARK = 45055
    private const val TILE_KIND = 22

    private const val X = 13
    private const val Y = 38
    private const val BARRIER_Y = 19
    /** Where the maze's south-west tile is in the arena, and in the realm. */
    private const val GRID_X = 9
    private const val GRID_Y = 22
    private const val REALM_X = 26
    private const val REALM_Y = 23 - 64
    private const val REALM_Z = 3
    private val PROTECTION = listOf(PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MELEE)

    /** A path across the maze, south to north: each tile's column and row, in the order it is walked. */
    fun path(): List<Pair<Int, Int>> {
        val at = ArrayList<Int>()
        for (i in 0 until TURNS) at += if (i == 0) RandomFunction.random(1, WIDE) else RandomFunction.random((at.last() - MOST_ACROSS).coerceAtLeast(0), (at.last() + MOST_ACROSS).coerceAtMost(WIDE - 1) + 1)
        return (0 until DEEP).flatMap { row ->
            val from = at[row / 2]
            if (row % 2 == 0) listOf(from to row) else { val to = at[row / 2 + 1]; (if (to >= from) from..to else from downTo to).map { it to row } }
        }
    }

    class Maze(val path: List<Pair<Int, Int>>, var runner: Player?) {
        val tiles = path.toSet()
        var begun = false
        var ticks = 0
        /** Whether the one in the realm is out of it, or never went on. */
        val out get() = runner == null
        /** The path as far as the runner has lit it for the rest. */
        val shown = LinkedHashSet<Pair<Int, Int>>()
        var vortex: NPC? = null
        var along = 0
    }

    class Fight(raid: Theatre.Raid, base: Location, regionIds: Set<Int>) : Theatre.Room(raid, PLACE, base, regionIds) {
        lateinit var sotetseg: NPC
        override val boss get() = sotetseg
        override val arrive = local(16, 9)
        override val back = local(15, BARRIER_Y - 3)
        private val level = Level.valueOf(mode.name)
        private var clock = 0
        private var attackIn = FIRST_ATTACK
        var balls = 0
        /** Whether his next attack may not be the great ball: the first after a maze. */
        private var held = false
        private var stage = 0
        var maze: Maze? = null
        /** Who can't pray for protection, and till which tick of the fight. */
        private val barred = HashMap<Player, Int>()
        /** The great ball's mark and the tick it lands. */
        var great: Pair<Player, Int>? = null
        /** The arena's tiles and the realm's as they are now, by column and row. */
        private val floor = HashMap<Pair<Int, Int>, Scenery>()
        private val realm = HashMap<Pair<Int, Int>, Scenery>()

        private fun inRealm(l: Location) = l.regionId in regionIds && y(l) < 0
        override fun inside(l: Location) = l.regionId in regionIds && (y(l) < 0 || l.z == base.z && y(l) > BARRIER_Y)
        override fun past(from: Location) = local(x(from).coerceIn(14, 17), BARRIER_Y + 1)

        override fun prepare() {
            clock = 0; attackIn = FIRST_ATTACK; balls = 0; held = false; stage = 0
            sotetseg = make(SOTETSEG, local(X, Y))
            armed()
            for (c in 0 until WIDE) for (r in 0 until DEEP) lay(floor, c to r, TILE_PLAIN)
        }

        override fun begun() = healthy(sotetseg, level.hitpoints)

        private fun armed() = level.let { levels(sotetseg, it.attack, it.strength, it.defence, it.magic, it.range, intArrayOf(0, 0, 0, -10, -10, it.melee, it.melee, it.melee, it.magicDefence, it.rangedDefence, 0, 0, 0, 0, 0)) }

        fun arenaTile(cell: Pair<Int, Int>) = local(GRID_X + cell.first, GRID_Y + cell.second)
        fun realmTile(cell: Pair<Int, Int>) = local(REALM_X + cell.first, REALM_Y + cell.second, REALM_Z)
        /** The maze's tile [l] is, or null off it. */
        fun cell(l: Location): Pair<Int, Int>? = (if (inRealm(l)) x(l) - REALM_X to y(l) - REALM_Y else x(l) - GRID_X to y(l) - GRID_Y).takeIf { it.first in 0 until WIDE && it.second in 0 until DEEP }

        /** The tile at [cell] of [of] as [id], or dark as the map has it. */
        private fun lay(of: HashMap<Pair<Int, Int>, Scenery>, cell: Pair<Int, Int>, id: Int?) {
            val at = if (of === realm) realmTile(cell) else arenaTile(cell)
            val was = of[cell]
            val now = Scenery(id ?: TILE_DARK, at, TILE_KIND, 0)
            if (now.id == (was?.id ?: TILE_DARK)) return
            of[cell] = now
            // the server keeps no tile of the map's own, having nothing to click
            if (was == null) SceneryBuilder.add(now) else SceneryBuilder.replace(was, now)
        }

        override fun fight() {
            clock++
            keepPrayersOff()
            val m = maze
            if (m != null) { run(m); return }
            if (sotetseg.skills.lifepoints <= 0) return
            if (stage < THRESHOLDS.size && sotetseg.skills.lifepoints * 100.0 / sotetseg.skills.maximumLifepoints <= THRESHOLDS[stage]) { stage++; call(); return }
            if (--attackIn <= 0) attack()
        }

        private fun attack() {
            attackIn = ATTACK_SPEED
            val p = fighters().randomOrNull() ?: return
            sotetseg.face(p)
            if (balls >= BALLS && !held) { great(p); return }
            held = false
            if (gap(sotetseg, p.location) <= 1 && RandomFunction.nextBool()) blow(p) else ball(p)
        }

        private fun blow(p: Player) {
            act(sotetseg, ANIM_MELEE)
            val hit = rolled(sotetseg, p, CombatStyle.MELEE, level.blow)
            BossHits.strike(sotetseg, p, CombatStyle.MELEE, if (prays(p, CombatStyle.MELEE)) hit / 2 else hit, 1, level.blow)
        }

        private fun ball(p: Player) {
            balls++
            act(sotetseg, ANIM_THROW)
            playGlobalAudio(sotetseg.centerLocation, SOUND_THROW)
            throwAt(sotetseg, p, CombatStyle.MAGIC, 1 + (gap(sotetseg, p.location) + 2) / 3) { breaks(p) }
        }

        /** A ball of [style] from [by] to [p], prayed against or not as it lands, in [ticks]. */
        private fun throwAt(by: Entity, p: Player, style: CombatStyle, ticks: Int, landed: () -> Unit = {}) {
            Projectile.create(by, p, if (style == CombatStyle.MAGIC) RED else GREY, if (by === sotetseg) 60 else 30, 30, 0, ticks * 30, 10, 64).send()
            later(ticks) {
                if (maze != null || p !in fighters()) return@later
                playAudio(p, if (by === sotetseg) SOUND_BALL_LANDS else SOUND_BREAKS)
                val blocked = prays(p, style)
                BossHits.strike(sotetseg, p, style, if (blocked) 0 else rolled(sotetseg, p, style, level.ball), 0, level.ball)
                if (!blocked) { barred[p] = clock + NO_PRAYER_TICKS; keepPrayersOff(); sendMessage(p, "The blow keeps you from praying for protection.") }
                landed()
            }
        }

        /** A ball breaks in two on [p]: one of each colour, at two others. */
        private fun breaks(p: Player) {
            val others = fighters().filter { it !== p }.shuffled()
            for ((q, style) in others.zip(listOf(CombatStyle.MAGIC, CombatStyle.RANGE).shuffled())) throwAt(p, q, style, 1 + p.location.getDistance(q.location).toInt() / 3)
        }

        private fun keepPrayersOff() {
            for ((p, until) in barred.entries.toList()) {
                if (clock >= until || p !in players) { barred.remove(p); continue }
                PROTECTION.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }
            }
        }

        /** The great ball at [p]: a hurt no prayer stops, shared by all who stand within a tile of them. */
        fun great(p: Player) {
            balls = 0
            attackIn = ATTACK_SPEED * 2
            act(sotetseg, ANIM_THROW)
            playGlobalAudio(sotetseg.centerLocation, SOUND_GREAT)
            Projectile.create(sotetseg, p, GREAT, 60, 30, 0, GREAT_TICKS * 30, 10, 64).send()
            sendMessage(p, "<col=bf0000>A large ball of energy is shot your way...</col>")
            great = p to clock + GREAT_TICKS
            danger("a great ball at ${p.username}: its hurt is shared by all within a tile of them", GREAT_TICKS, target = p)
            later(GREAT_TICKS) {
                great = null
                if (maze != null || p !in fighters()) return@later
                val near = fighters().filter { !inRealm(it.location) && it.location.z == p.location.z && maxOf(abs(it.location.x - p.location.x), abs(it.location.y - p.location.y)) <= 1 }
                val whole = greatHurt()
                for (q in near) {
                    q.graphics(Graphics(GREAT_LANDS))
                    playAudio(q, SOUND_GREAT_LANDS)
                    BossHits.strike(sotetseg, q, null, whole / near.size, 0, whole)
                }
            }
        }

        private fun greatHurt(): Int = when {
            mode == Mode.ENTRY -> if (team == 1) 15 else 80
            team >= 5 -> RandomFunction.random(121, 189)
            team == 4 -> RandomFunction.random(121, 156)
            else -> 121
        }

        // the maze

        /** He calls one of the team into the shadow realm, and sends the rest to the far side of its tiles. */
        fun call() {
            val chosen = fighters().randomOrNull() ?: return
            val m = Maze(path(), chosen)
            maze = m; great = null
            val left = sotetseg.skills.lifepoints; val most = sotetseg.skills.maximumLifepoints
            sotetseg.transform(IDLE)
            content.boss.hitpoints(sotetseg, most, left)
            armed()
            for (c in 0 until WIDE) for (r in 0 until DEEP) { lay(floor, c to r, null); lay(realm, c to r, if (c to r in m.tiles) TILE_LIT else null) }
            for (p in fighters()) {
                p.walkingQueue.reset(); p.pulseManager.clear()
                p.lock(STILL_TICKS)
                p.animate(Animation(ANIM_TAKEN))
                playAudio(p, SOUND_TAKEN)
                sendMessage(p, if (p === chosen) "<col=bf0000>Sotetseg chooses you to walk the shadow realm...</col>" else "<col=bf0000>Sotetseg chooses ${p.username} to walk the shadow realm. Follow in their steps.</col>")
            }
            danger("Sotetseg's maze: only the lit path is safe", CALL_TICKS)
            later(CALL_TICKS) {
                if (maze !== m) return@later
                m.begun = true
                for (p in fighters()) teleport(p, if (p === chosen) realmTile(m.path.first().first to -1) else local(14 + players.indexOf(p) % 4, GRID_Y - 1))
            }
        }

        private fun run(m: Maze) {
            if (!m.begun) return
            m.ticks++
            m.runner?.let { if (it !in fighters() || !inRealm(it.location) && m.ticks > 1) m.runner = null }
            val runner = m.runner
            for (p in fighters()) if (p === runner || !inRealm(p.location)) for (cell in trod(p).mapNotNull(::cell)) {
                if (p === runner) light(m, cell)
                if (cell !in m.tiles) wrong(p, cell)
                // for one alone the vortex comes in the realm, else in the arena
                if (cell.second == VORTEX_ROW && m.vortex == null && cell in m.tiles && (p === runner) == (team == 1)) vortex(m)
            }
            if (runner != null && m.ticks % DRAIN_EVERY == 0) {
                runner.graphics(Graphics(DRAINED))
                BossHits.strike(sotetseg, runner, null, RandomFunction.random(DRAIN.first, DRAIN.last + 1), 0, DRAIN.last)
            }
            spin(m)
            if (clock % CYCLE == 0 && m.out && fighters().all { y(it.location) >= GRID_Y + DEEP }) across()
        }

        /** The runner's tile glows in the arena, and the last goes dark. */
        private fun light(m: Maze, cell: Pair<Int, Int>) {
            m.shown.lastOrNull()?.let { if (it != cell) lay(floor, it, null) }
            if (cell in m.tiles) { m.shown.remove(cell); m.shown += cell; lay(floor, cell, TILE_LIT) }
        }

        private fun wrong(p: Player, cell: Pair<Int, Int>) {
            val at = if (inRealm(p.location)) realmTile(cell) else arenaTile(cell)
            sendGraphics(Graphics(WRONG), at)
            for (q in fighters()) if (q.location.z == at.z && maxOf(abs(q.location.x - at.x), abs(q.location.y - at.y)) <= 1) {
                playAudio(q, SOUND_WRONG)
                val hurt = level.wrong + (q.skills.lifepoints * WRONG_SHARE).toInt()
                BossHits.strike(sotetseg, q, null, hurt, 0, hurt)
            }
        }

        private fun vortexTile(cell: Pair<Int, Int>) = if (team == 1) realmTile(cell) else arenaTile(cell)
        private fun vortex(m: Maze) {
            m.along = 0
            m.vortex = make(VORTEX, vortexTile(m.path[0]).transform(-1, -1, 0))
            playGlobalAudio(vortexTile(m.path[0]), SOUND_VORTEX)
            danger("a vortex follows the path from its start", 0)
        }

        /** The vortex, a tile of the path a tick; it goes when it is through, or when nobody is past the third row. */
        private fun spin(m: Maze) {
            val v = m.vortex ?: return
            val on = fighters().filter { inRealm(it.location) == (team == 1) }
            if (m.along >= m.path.size - 1 || on.none { (cell(it.location)?.second ?: if (y(it.location) >= GRID_Y + DEEP || inRealm(it.location) && y(it.location) >= REALM_Y + DEEP) DEEP else -1) >= VORTEX_ROW }) {
                v.clear(); m.vortex = null
                return
            }
            val at = vortexTile(m.path[++m.along])
            walk(v, at.transform(-1, -1, 0))
            if (on.any { it.location == at }) for (q in on) {
                playAudio(q, SOUND_VORTEX_HITS)
                BossHits.strike(sotetseg, q, null, RandomFunction.random(level.vortex.first, level.vortex.last + 1), 0, level.vortex.last)
            }
        }

        /** [p] out of the realm by its portal, to his side. */
        fun leaveRealm(p: Player) {
            if (maze?.runner !== p) return
            maze?.runner = null
            maze?.shown?.lastOrNull()?.let { lay(floor, it, null) }
            teleport(p, local(X - 2, Y + 1))
        }

        /** All are across: he fights on. */
        private fun across() {
            val m = maze ?: return
            m.vortex?.clear()
            maze = null
            for (c in 0 until WIDE) for (r in 0 until DEEP) lay(floor, c to r, TILE_PLAIN)
            val left = sotetseg.skills.lifepoints; val most = sotetseg.skills.maximumLifepoints
            sotetseg.transform(SOTETSEG)
            content.boss.hitpoints(sotetseg, most, left)
            armed()
            sotetseg.properties.defenceAnimation = null
            sotetseg.properties.isRetaliating = false
            attackIn = 1; held = true
        }

        override fun attackable(n: NPC, attacker: Entity, style: CombatStyle) = n === sotetseg && maze == null && super.attackable(n, attacker, style)

        override fun struck(n: NPC, attacker: Entity, state: BattleState) {
            if (n === sotetseg && n.skills.getLevel(Skills.DEFENCE) < DEFENCE_LEAST) n.skills.setLevel(Skills.DEFENCE, DEFENCE_LEAST)
        }

        override fun dying(n: NPC, killer: Entity) {
            if (n !== sotetseg) return
            playGlobalAudio(n.centerLocation, SOUND_DEATH)
            won()
        }

        override fun clearUp() {
            maze?.vortex?.clear()
            maze = null; great = null; barred.clear()
        }

        override fun seen(p: Player): Map<String, Any?> {
            val m = maze
            return linkedMapOf(
                "ballsToTheGreatOne" to if (m == null) BALLS - balls else null,
                "greatBall" to great?.let { (q, tick) -> mapOf("at" to if (q === p) "you" else q.username, "landsIn" to tick - clock, "share" to "stand within a tile of them") + at(q.location) },
                "noProtectionPrayersFor" to barred[p]?.let { (it - clock).coerceAtLeast(0) }?.takeIf { it > 0 },
                "maze" to m?.takeIf { it.begun }?.let {
                    val mine = it.runner === p
                    if (mine) mapOf("you" to "in the shadow realm: walk the path tile by tile, never running over a corner, then Enter the Portal", "path" to it.path.map { c -> at(realmTile(c)) }, "portal" to at(local(32, 42 - 64, REALM_Z)))
                    else mapOf("you" to "follow the tiles the one in the realm has lit, then stand past the last row", "runner" to it.runner?.username, "litSoFar" to it.shown.map { c -> at(arenaTile(c)) }, "lastRow" to at(arenaTile(0 to DEEP - 1))["y"])
                },
                "vortex" to m?.vortex?.let { at(it.centerLocation) })
        }
    }

    fun configure() {
        val l = Level.NORMAL
        for (id in listOf(IDLE, SOTETSEG)) KalphiteKing.stats(id, l.hitpoints, l.attack, l.strength, l.defence, l.range, l.magic, ATTACK_SPEED, CombatStyle.MAGIC, IntArray(15), ANIM_THROW, ANIM_THROW, ANIM_DEATH, false,
            "An intruder from the Shadow Realm, corrupted through haemalchemy.")
        KalphiteKing.stats(VORTEX, 1, 1, 1, 1, 1, 1, ATTACK_SPEED, CombatStyle.MAGIC, IntArray(15), -1, -1, -1, false, "It follows in your steps.")
        for (id in listOf(IDLE, SOTETSEG, VORTEX)) NPCDefinition.forId(id).handlers.remove(NPCConfigParser.DEFENCE_ANIMATION)
    }
}
