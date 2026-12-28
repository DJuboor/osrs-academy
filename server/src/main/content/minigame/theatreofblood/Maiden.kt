package content.minigame.theatreofblood

import content.boss.BossHits
import content.boss.hitpoints
import content.boss.kalphiteking.KalphiteKing
import content.boss.sameTeam
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.command.Privilege
import core.game.system.config.NPCConfigParser
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.map.zone.impl.MultiwayCombatZone
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs
import kotlin.math.max

/**
 * The Maiden of Sugadinti (Old School RuneScape, 2018), the first room of the Theatre of Blood, fought by one to five
 * players in their own copy of her room (map square 12613, OSRS's own; server/tools/cache TheatreOfBlood.kt has every id).
 *
 * She stands in her pool at the room's west end, facing its one way in, and never moves or turns. The team comes in on
 * the east side of a barrier; the first to pass it starts the fight, and her hitpoints go by how many came ([share]).
 * Every [ATTACK_SPEED] ticks she does one of two things:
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
 * [Mode.ENTRY] is OSRS's entry mode: fewer hitpoints down to a fifth for one player, half the damage, and two Matomenos.
 * The OSRS wiki's pages for her, the Matomenos, the blood spawn and the raid's strategies give the numbers; the ones they
 * leave out are in content/open-notes.md. Hitpoints grow with how fast this world's players attack, as every team boss's.
 *
 * A death puts the player back behind the barrier, out of the fight until it is over; when nobody is left the room starts
 * afresh.
 */
object Maiden {
    /** Whole, then as she is from 70%, 50% and 30% of her hitpoints. */
    @JvmField val FORMS = intArrayOf(14473, 14474, 14475, 14476)
    const val DYING = 14477
    const val DEAD = 14478
    const val MATOMENOS = 14479
    const val BLOOD_SPAWN = 14480
    const val BARRIER = 45010

    enum class Mode(val hitpoints: Int, val tornado: Double, val tornadoEach: Double, val splat: Int, val splatEach: Int, val trail: IntRange) {
        ENTRY(2000, 18.0, 1.75, 5, 1, 2..5),
        NORMAL(3500, 36.5, 3.5, 10, 2, 5..13),
    }

    /** The hitpoints she and the Matomenos have of a full team's, for a team of [players]. */
    fun share(mode: Mode, players: Int): Double = when {
        mode == Mode.ENTRY -> 0.2 * players.coerceIn(1, 5)
        players <= 3 -> 0.75
        players == 4 -> 0.875
        else -> 1.0
    }

    /** The chance [spell] of [caster] holds a Matomenos: its magic roll against that of a bonus of 140, sure from there on. Null
     *  for any other target or spell, which roll as ever (MagicSwingHandler asks). OSRS adds 9 to the level and this engine 8. */
    fun holdChance(caster: Entity?, victim: Entity?, spell: core.game.node.entity.combat.spell.CombatSpell?): Double? {
        if (caster !is Player || victim?.id != MATOMENOS || (spell !is content.skill.magic.IceSpells && spell !is content.skill.magic.BindSpell)) return null
        val sure = (140 + 64) * (caster.skills.getStaticLevel(Skills.MAGIC) + 8.0)
        return (CombatStyle.MAGIC.swingHandler.calculateAccuracy(caster) / sure).coerceIn(0.0, 1.0)
    }

    /** The most her tornado does once [healed] Matomenos have reached her. */
    fun tornadoMax(mode: Mode, healed: Int): Int = (mode.tornado + mode.tornadoEach * healed).toInt()

    const val ATTACK_SPEED = 10
    /** Her attacks after a throw of blood that can't be another. */
    const val BLOOD_REST = 2
    const val BLOOD_ODDS = 2
    const val TORNADO_TICKS = 4
    const val BLOOD_TICKS = 3
    /** As long as OSRS's own graphic for it lasts. */
    const val SPLAT_TICKS = 10
    val TRAIL_TICKS = 33..50
    const val SPAWNS_MOST = 8
    const val SPAWN_HITPOINTS = 120
    @JvmField val THRESHOLDS = intArrayOf(70, 50, 30)

    private const val TORNADO = 2523
    private const val BLOOD = 2524
    private const val POOL = 2525
    private val ANIM_BLOOD = Animation(12021, Priority.HIGH)
    private val ANIM_TORNADO = Animation(12022, Priority.HIGH)
    private val ANIM_DYING = Animation(12023, Priority.VERY_HIGH)
    private val ANIM_DEAD = Animation(12024, Priority.VERY_HIGH)
    private val ANIM_HEAL = Animation(12028, Priority.HIGH)
    // OSRS's sounds, as its animations name them (the cache tool's TOB_SYNTHS)
    private const val SOUND_BLOOD = 10200
    private val SOUNDS_TORNADO = listOf(10201 to 3, 10202 to 17)
    private val SOUNDS_DYING = listOf(10203 to 3, 10204 to 3, 10205 to 17)
    private const val SOUND_DEAD = 10205
    private val SOUNDS_FLIGHT = listOf(10209, 10210, 10211)
    private val SOUNDS_ARRIVE = listOf(10212, 10213, 10214)
    private val SOUNDS_MATOMENOS_DEATH = listOf(10206 to 1, 10207 to 7, 10208 to 8)

    /** The room's map square, and its places on it (0-63 from its south-west corner). */
    private val SQUARE = ZoneBorders(3136, 4416, 3200, 4480)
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
    private const val ARRIVE_X = 55
    /**
     * Where the Matomenos come out (each one's south-west tile): before the four gates of each wall east of her, the last
     * gate's in two places.
     */
    val NORTH = listOf(38 to 41, 42 to 41, 46 to 41, 50 to 41, 50 to 39)
    val SOUTH = listOf(38 to 19, 42 to 19, 46 to 19, 50 to 19, 50 to 21)
    /** The tile the Matomenos make for: her middle. */
    private const val HEART_X = 30
    private const val HEART_Y = 30

    private const val ATTR_FIGHT = "theatreofblood:maiden"
    private const val LOGOUT = "theatreofblood"

    @JvmStatic fun fight(p: Player): Fight? = getAttribute<Fight?>(p, ATTR_FIGHT, null)

    /** [p]'s fight as observe shows it, or null outside her room. */
    @JvmStatic fun observe(p: Player): Map<String, Any?>? = fight(p)?.observe(p)

    /** Blood on the floor at [tile] till tick [until]: a splat, or a blood spawn's trail. */
    class Blood(val tile: Location, val until: Int, val splat: Boolean)

    /** One team's room. [players] are in the party's order. */
    class Fight(val base: Location, val regionIds: Set<Int>, val mode: Mode) {
        val players = LinkedHashSet<Player>()
        /** Where each came from, and goes back to. */
        private val from = HashMap<Player, Location>()
        /** Those who died this fight: behind the barrier till it is over. */
        val fallen = HashSet<Player>()
        lateinit var maiden: NPC
        var started = false
        var over = false
        private var ended = false
        /** How many times as fast as in 2009 the team attacks. */
        private var speed = 1.0
        private var team = 1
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
        /** Counts the fights in this room: a task sent in one does nothing in the next. */
        private var round = 0

        fun local(x: Int, y: Int): Location = base.transform(x, y, 0)
        private fun x(l: Location) = l.x - base.x
        private fun y(l: Location) = l.y - base.y
        fun inRoom(e: Entity) = e.location.regionId in regionIds
        /** Whether [l] is on her side of the barrier. */
        fun inside(l: Location) = l.regionId in regionIds && x(l) in FLOOR_X && y(l) in FLOOR_Y && !(x(l) >= BARRIER_X && y(l) in DOOR_Y.first - 1..DOOR_Y.last + 1)
        /** The players in the fight: past the barrier and standing. */
        fun fighters(): List<Player> = players.filter { it.isActive && it !in fallen && inside(it.location) && it.skills.lifepoints > 0 }

        private fun later(ticks: Int, task: () -> Unit) {
            val was = round
            runWorldTask(ticks) { if (!over && round == was) task() }
        }

        fun join(p: Player) {
            players += p
            from[p] = p.location
            setAttribute(p, ATTR_FIGHT, this)
            registerLogoutListener(p, LOGOUT) { pl -> val back = from[pl]; leave(pl); if (back != null) pl.location = back }
            teleport(p, local(ARRIVE_X, 30))
        }

        fun leave(p: Player) {
            players.remove(p); fallen.remove(p); from.remove(p)
            if (fight(p) === this) { removeAttribute(p, ATTR_FIGHT); clearLogoutListener(p, LOGOUT) }
            if (players.isEmpty()) end()
        }

        /** The room as a team finds it: her whole in her pool. */
        fun prepare() {
            round++
            started = false; healed = 0; stage = 0; wait = ATTACK_SPEED; rest = 0
            maiden = make(FORMS[0], local(MAIDEN_X, MAIDEN_Y), Direction.EAST)
        }

        private fun make(id: Int, at: Location, facing: Direction = Direction.SOUTH): NPC = NPC.create(id, at, facing).apply {
            isRespawn = false
            isWalks = false
            isNeverWalks = true
            isAggressive = false
            properties.isRetaliating = false
            setAttribute(this, ATTR_FIGHT, this@Fight)
            init()
            properties.defenceAnimation = null // none of them flinches in OSRS
        }

        /** [p] through the barrier: the first starts the fight; nobody comes back out, and the fallen stay out, while it lasts. */
        fun pass(p: Player) {
            if (over) return
            if (inside(p.location)) { sendMessage(p, "You can't leave while the Maiden lives."); return }
            if (p in fallen) { sendMessage(p, "You have fallen. Your team fights on without you."); return }
            if (!started) begin()
            teleport(p, local(BARRIER_X - 1, y(p.location).coerceIn(DOOR_Y)))
        }

        fun begin() {
            started = true
            team = players.count { it.isActive }.coerceAtLeast(1)
            speed = platform.scaling.Scaling.attackSpeed(players.first())
            hitpoints(maiden, scaled(mode.hitpoints * share(mode, team)))
        }

        /** [n] hitpoints at 2009's attack speed, at this team's. */
        private fun scaled(n: Double) = hitpoints(n.toInt(), speed)

        /** Once a tick, from the Maiden's own. */
        fun tick() {
            if (over) return
            for (p in players.toList()) if (!p.isActive || !inRoom(p) && p.properties.teleportLocation == null) leave(p)
            if (ended || !started || maiden.skills.lifepoints <= 0) return
            if (players.all { it in fallen }) { wiped(); return }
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

        private fun sounds(at: Location, of: List<Pair<Int, Int>>) { for ((id, cycles) in of) playGlobalAudio(at, id, cycles) }

        /** Her tornado, at the nearest of [targets] (the party's first of those as near). Its damage is settled as it sets off. */
        fun tornado(targets: List<Player>) {
            val p = targets.minByOrNull { gap(it.location) } ?: return
            maiden.animate(ANIM_TORNADO)
            sounds(maiden.centerLocation, SOUNDS_TORNADO)
            for (s in SOUNDS_FLIGHT) playGlobalAudio(p.location, s, 30)
            for (s in SOUNDS_ARRIVE) playGlobalAudio(p.location, s, TORNADO_TICKS * 30)
            Projectile.create(maiden, p, TORNADO, 0, 0, 30, TORNADO_TICKS * 30, 0, 96).send()
            val most = tornadoMax(mode, healed)
            val rolled = RandomFunction.random(most + 1)
            val damage = if (p.prayer.get(PrayerType.PROTECT_FROM_MAGIC)) rolled / 2 else rolled
            BossHits.strike(maiden, p, CombatStyle.MAGIC, damage, TORNADO_TICKS, most)
            platform.agent.Agents.danger(maiden, players, "tornado", TORNADO_TICKS, target = p)
            if (RandomFunction.random(2) == 0) {
                val skill = bestSkill(p)
                later(TORNADO_TICKS) { if (p in players && p !in fallen) p.skills.updateLevel(skill, -((damage + 1) / 5), 0) }
            }
        }

        /** Blood at every one of [targets], and two more tiles in the 5x5 round the farthest. */
        fun throwBlood(targets: List<Player>) {
            rest = BLOOD_REST
            maiden.animate(ANIM_BLOOD)
            playGlobalAudio(maiden.centerLocation, SOUND_BLOOD, 2)
            val far = targets.maxByOrNull { gap(it.location) }!!.location
            val tiles = targets.map { it.location }.toMutableSet()
            val near = (-2..2).flatMap { dx -> (-2..2).map { dy -> far.transform(dx, dy, 0) } }.filter { open(it) && it !in tiles }.shuffled()
            tiles += near.take(2)
            for (t in tiles) Projectile.create(maiden.centerLocation, t, BLOOD, 85, 0, 15, BLOOD_TICKS * 30, 16, 96).send()
            thrown = tiles to GameWorld.ticks + BLOOD_TICKS
            platform.agent.Agents.danger(maiden, players, "blood", BLOOD_TICKS, tiles)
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
            for (b in blood) if (now < b.until && (b.until - now) % SPLAT_TICKS == 0 && !b.splat) sendGraphics(Graphics(POOL), b.tile)
            for (p in fighters()) {
                val here = blood.filter { it.tile == p.location }.maxByOrNull { it.splat } ?: continue
                val most = if (here.splat) mode.splat + mode.splatEach * healed else mode.trail.last
                val damage = (if (here.splat) most else RandomFunction.random(mode.trail.first, mode.trail.last + 1)).coerceAtMost(p.skills.lifepoints)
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

        private fun walk(n: NPC, to: Location) {
            n.walkingQueue.reset()
            n.walkingQueue.addPath(to.x, to.y)
        }

        /** How many Matomenos come at once: two for each player, ten at most; two in entry mode. */
        fun called(): Int = if (mode == Mode.ENTRY) 2 else (team * 2).coerceAtMost(10)

        /** The Matomenos out of the gates: from every place with five players, else from places drawn at random; one from each wall in entry mode. */
        fun call() {
            val places = if (mode == Mode.ENTRY) listOf(NORTH.random(), SOUTH.random()) else (NORTH + SOUTH).shuffled().take(called())
            for ((x, y) in places) {
                val n = make(MATOMENOS, local(x, y))
                hitpoints(n, scaled(if (mode == Mode.ENTRY) 64.0 else 200 * share(mode, team)))
                matomenos += n
            }
            platform.agent.Agents.danger(maiden, players, "Nylocas Matomenos walking to heal her", 0, matomenos.map { it.location })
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
            n.animate(ANIM_HEAL)
            runWorldTask(2) { if (n.isActive) n.clear() }
        }

        /** [p] dies in the room: back behind the barrier. */
        fun died(p: Player) {
            fallen += p
            p.properties.teleportLocation = local(ARRIVE_X, 30)
            sendMessage(p, if (players.all { it in fallen }) "Your team has fallen. The Maiden waits for you to try again." else "You have fallen. Your team fights on without you.")
        }

        /** Everyone has fallen: the room as it was, and all may pass the barrier again. */
        private fun wiped() {
            clearUp()
            maiden.clear()
            fallen.clear()
            prepare()
        }

        /** She is beaten: her fall, and the way open. */
        fun killed() {
            over = true
            maiden.transform(DYING)
            maiden.skills.lifepoints = 0
            maiden.animator.forceAnimation(ANIM_DYING)
            sounds(maiden.centerLocation, SOUNDS_DYING)
            clearUp()
            fallen.clear()
            for (y in DOOR_Y) getScenery(local(BARRIER_X, y))?.let { if (it.id == BARRIER) removeScenery(it) }
            for (p in players) { sendMessage(p, "<col=c03030>The Maiden of Sugadinti has fallen.</col>"); platform.agent.Copilot.killed(p, "The Maiden of Sugadinti") }
        }

        /** Her last form, when the first has sunk. */
        fun sunk() {
            if (ended) return
            val last = make(DEAD, local(MAIDEN_X, MAIDEN_Y), Direction.EAST)
            last.animate(ANIM_DEAD)
            playGlobalAudio(last.centerLocation, SOUND_DEAD)
            runWorldTask(4) { if (last.isActive) last.clear() }
        }

        private fun clearUp() {
            for (n in matomenos + spawns) if (n.isActive) n.clear()
            matomenos.clear(); spawns.clear(); blood.clear(); thrown = null
        }

        /** What [p] sees of the fight that no NPC or object says, for platform.agent.Tools' observe. */
        fun observe(p: Player): Map<String, Any?> {
            fun at(l: Location) = mapOf("x" to l.x, "y" to l.y)
            return linkedMapOf("mode" to mode.name.lowercase(),
                "fight" to when { over -> "won"; started -> "on"; else -> "not begun: Pass the Barrier to start it" },
                "you" to when { p in fallen -> "fallen, out until it ends"; inside(p.location) -> "inside"; else -> "outside the barrier" },
                "her" to if (over) null else at(maiden.location) + mapOf("size" to maiden.size(), "hp" to maiden.skills.lifepoints, "maxHp" to maiden.skills.maximumLifepoints),
                "changesAt" to THRESHOLDS.drop(stage).map { "$it%" },
                "healedHer" to healed,
                "bloodLanding" to thrown?.let { (tiles, tick) -> mapOf("ticks" to tick - GameWorld.ticks, "tiles" to tiles.map(::at)) },
                "bloodOnFloor" to blood.map { it.tile }.distinct().map(::at)).filterValues { it != null }
        }

        fun end() {
            if (ended) return
            ended = true; over = true
            clearUp()
            if (maiden.isActive) maiden.clear()
            for (p in players.toList()) if (fight(p) === this) { removeAttribute(p, ATTR_FIGHT); clearLogoutListener(p, LOGOUT) }
            players.clear()
            rooms.remove(this)
            content.boss.release(regionIds)
        }
    }

    /** The skill [p]'s best attack bonus goes by. */
    fun bestSkill(p: Player): Int {
        val b = p.properties.bonuses
        return when ((0..4).maxByOrNull { b[it] }) { 3 -> Skills.MAGIC; 4 -> Skills.RANGE; else -> Skills.ATTACK }
    }

    private val rooms = ArrayList<Fight>()
    private var zoneConfigured = false

    /** [p] into their team's room where the fight hasn't begun, else into one of their own. */
    @JvmStatic fun enter(p: Player, mode: Mode): Fight {
        fight(p)?.leave(p)
        rooms.lastOrNull { r -> !r.started && !r.over && r.mode == mode && r.players.size < 5 && r.players.any { sameTeam(it, p) } }?.let { it.join(p); return it }
        val copies = DynamicRegion.create(SQUARE)
        if (!zoneConfigured) { ZoneBuilder.configure(RoomZone); zoneConfigured = true }
        copies.forEach { RoomZone.registerRegion(it.id); MultiwayCombatZone.getInstance().registerRegion(it.id) }
        val fight = Fight(copies.first().baseLocation, copies.map { it.id }.toSet(), mode)
        rooms += fight
        fight.join(p)
        fight.prepare()
        return fight
    }

    object RoomZone : MapZone("theatre of blood", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val p = e as? Player ?: return false
            (fight(p) ?: return false).died(p)
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            val f = fight(p) ?: return true
            if (!logout) runWorldTask(1) { if (fight(p) === f && !f.inRoom(p)) f.leave(p) }
            return true
        }
    }

    private fun room(n: NPC): Fight? = getAttribute<Fight?>(n, ATTR_FIGHT, null)

    /** The Maiden, driven by her room's tick and never by the combat pulse. */
    class Behavior : NPCBehavior(*FORMS, DYING) {
        override fun tick(self: NPC): Boolean {
            val f = room(self)
            if (f == null || f.maiden !== self) { if (self.isActive && self.skills.lifepoints > 0) self.clear(); return false }
            f.tick()
            return true
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val f = room(self) ?: return false
            return f.started && !f.over && (attacker !is Player || f.inside(attacker.location))
        }

        override fun onDeathStarted(self: NPC, killer: Entity) { room(self)?.killed() }

        override fun onDeathFinished(self: NPC, killer: Entity) { room(self)?.sunk() }
    }

    /** The Matomenos and the blood spawns: walked by the room, and never fight back. */
    class Brood : NPCBehavior(MATOMENOS, BLOOD_SPAWN) {
        override fun tick(self: NPC): Boolean {
            val f = room(self)
            if (f == null || f.over) { if (self.isActive && self.skills.lifepoints > 0) self.clear(); return false }
            return true
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
            attacker !is Player || room(self)?.inside(attacker.location) == true

        override fun onDeathStarted(self: NPC, killer: Entity) {
            if (self.id == MATOMENOS) for ((id, cycles) in SOUNDS_MATOMENOS_DEATH) playGlobalAudio(self.location, id, cycles)
            else playGlobalAudio(self.location, 538)
        }
    }

    fun configure() {
        fun stats(id: Int, hp: Int, level: Int, defence: Int, anim: Int, death: Int, examine: String) {
            KalphiteKing.stats(id, hp, level, level, defence, level, level, ATTACK_SPEED, CombatStyle.MAGIC, IntArray(15), anim, anim, death, false, examine)
            NPCDefinition.forId(id).handlers.remove(NPCConfigParser.DEFENCE_ANIMATION)
        }
        val fate = "This is the fate of those who cross the vampyres."
        for (id in FORMS + DYING + DEAD) stats(id, Mode.NORMAL.hitpoints, 350, 200, 12022, 12023, fate)
        stats(MATOMENOS, 200, 100, 100, 12028, 12027, "Dripping with blood.")
        stats(BLOOD_SPAWN, SPAWN_HITPOINTS, 1, 1, 12030, 12031, "The power of blood.")
    }

    class Listeners : InteractionListener, Commands {
        override fun defineListeners() {
            configure()
            on(BARRIER, IntType.SCENERY, "pass") { p, _ -> fight(p)?.pass(p); return@on true }
        }

        override fun defineCommands() {
            // the raid's own way in comes with its lobby; until then, a test world's
            define("maiden", Privilege.STANDARD, "::maiden <lt>entry | normal<gt>", "A test world's way into the Maiden's room.") { p, args ->
                if (!platform.agent.Fixtures.enabled) reject(p, "The Theatre of Blood is closed.")
                enter(p, if (args.getOrNull(1).equals("normal", true)) Mode.NORMAL else Mode.ENTRY)
            }
        }
    }
}
