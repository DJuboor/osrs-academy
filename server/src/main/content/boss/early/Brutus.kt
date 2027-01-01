package content.boss.early

import content.boss.early.EarlyBosses.anim
import content.boss.early.EarlyBosses.beside
import content.boss.early.EarlyBosses.distance
import content.boss.early.EarlyBosses.land
import content.boss.early.EarlyBosses.nearest
import content.boss.early.EarlyBosses.oneIn
import content.boss.early.EarlyBosses.roll
import content.data.BossKillCounter
import core.ServerStore
import core.api.*
import core.api.utils.PlayerCamera
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.path.Path
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * Brutus, the bull of Lumbridge's cow field, as OSRS's. His pen's gate lets him out into a private copy of the field,
 * which the south-west gate leaves, and so does running up to it or out of the fence; he comes back [RETURNS] ticks after each death ([RINGS] with the cowbell amulet rung),
 * and a death there loses nothing. Two blows, a special, two blows: the special is a charge or three stomps in turn, the
 * first of them by chance. Nobody's prayer helps against either; both can be stepped out of.
 */
object Brutus {
    const val MELEE = 3
    const val SPEED = 5
    const val SPECIAL_MAX = 19
    const val WINDUP = 4
    const val STOMP_APART = 8
    /** Ticks out of his reach before he charges through what is between, or goes round it (OSRS's 15). */
    const val OUT_OF_REACH = 15
    private const val ROUND = 30
    private const val RUSH = 14726
    private const val WINDED = 14727
    private const val BLOW = 14730
    private const val STOMP = 14732
    private const val STOMP_TILE = 3725
    private const val STOMP_SELF = 3726

    object Swing : BossSwing() {
        override fun reaches(npc: NPC, p: Entity): Boolean = beside(npc, p)
        override fun attack(npc: NPC, p: Player) { Field.of(npc)?.mind?.attack(npc, p) }
    }

    /** What one Brutus means to do: new with each of them. */
    class Mind(private val field: Field) {
        private var turn = 0
        private var charges = oneIn(2)
        /** In the middle of a special, or walking round: he takes no blow till then. */
        var busy = false; private set
        private var last = GameWorld.ticks

        private fun alive(npc: NPC) = !field.over && field.boss === npc && npc.isActive && npc.skills.lifepoints > 0 && field.here()

        fun attack(npc: NPC, p: Player) {
            if (busy) return
            last = GameWorld.ticks
            if (turn++ % 5 != 2) { blow(npc, p); return }
            val rush = charges && rush(npc.location, direction(npc.location, p.location), 4) >= LEAST
            charges = !rush
            if (rush) charge(npc, p) else stomp(npc, p, 3)
        }

        /** Out of his reach too long: he charges, or gets his breath and walks round. */
        fun tick(npc: NPC, p: Player) {
            if (busy || !alive(npc)) return
            if (beside(npc, p)) { last = GameWorld.ticks; return }
            if (GameWorld.ticks - last < OUT_OF_REACH) return
            last = GameWorld.ticks
            if (distance(npc, p) <= 1) { stomp(npc, p, 1); return } // at a corner, or something low between: OSRS's since March 2026
            if (rush(npc.location, direction(npc.location, p.location), 4) >= LEAST) { charges = false; charge(npc, p); return }
            sendChat(npc, "*huff*")
            npc.animate(anim(WINDED))
            hold(npc)
            round(npc, p)
        }

        /** Walks round what is between them, after [p] as they move, till he reaches them or has gone [ROUND] ticks. */
        private fun round(npc: NPC, p: Player) {
            val till = GameWorld.ticks + ROUND
            var after: Location? = null
            fun step(): Boolean {
                if (beside(npc, p) || GameWorld.ticks >= till) return false
                if (after != p.location) {
                    after = p.location
                    val way = way(npc, p) ?: return false
                    npc.unlock() // a path isn't walked by one locked
                    way.walk(npc)
                    npc.lock(60)
                }
                return npc.walkingQueue.isMoving || npc.walkingQueue.hasPath()
            }
            step()
            GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean {
                    if (!alive(npc)) return true
                    if (step()) return false
                    free(npc, 0)
                    return true
                }
            })
        }

        /** The shortest way round to a tile he can hit [p] from, his whole body clear of everything: null when there is none. */
        private fun way(npc: NPC, p: Player): Path? {
            val by = npc.size()
            val spots = (0 until by).flatMap { i -> listOf(-by to -i, 1 to -i, -i to -by, -i to 1) }.map { (x, y) -> p.location.transform(x, y, 0) }
            return spots.map { Pathfinder.find(npc, it, false, Pathfinder.SMART) }.filter { it.isSuccessful && !it.isMoveNear }.minByOrNull { it.points.size }
        }

        private fun hold(npc: NPC) {
            busy = true
            npc.properties.combatPulse.stop()
            npc.walkingQueue.reset(false)
            npc.lock(60)
        }

        private fun free(npc: NPC, wait: Int) {
            busy = false
            last = GameWorld.ticks
            npc.unlock()
            npc.walkingQueue.reset(false)
            npc.attack(field.player)
            npc.properties.combatPulse.setNextAttack(wait)
        }

        private fun later(npc: NPC, ticks: Int, then: () -> Unit) = runWorldTask(ticks) { if (alive(npc)) then() }

        private fun face(npc: NPC, dx: Int, dy: Int) {
            npc.face(null)
            npc.faceLocation(npc.centerLocation.transform(5 * dx, 5 * dy, 0))
        }

        private fun blow(npc: NPC, p: Player) {
            npc.animate(anim(BLOW))
            val hit = roll(npc, p, CombatStyle.MELEE, MELEE)
            p.animate(p.properties.defenceAnimation)
            land(npc, p, CombatStyle.MELEE, hit, 1, MELEE) { alive(npc) }
        }

        private fun hurt(npc: NPC, p: Player) = land(npc, p, null, special(p), 1, SPECIAL_MAX) { alive(npc) }

        fun charge(npc: NPC, p: Player) {
            val (dx, dy) = direction(npc.location, p.location)
            hold(npc)
            sendChat(npc, "*growls*")
            npc.animate(anim(RUSH, 60))
            playAudio(p, 11210)
            face(npc, dx, dy)
            later(npc, WINDUP) {
                val from = npc.location
                val tiles = rush(from, dx to dy, if (oneIn(4)) 5 else 4)
                if (tiles > 0) {
                    val to = from.transform(dx * tiles, dy * tiles, 0)
                    if (inLane(from, to, p.location)) hurt(npc, p)
                    // OSRS slides him there in two ticks: a run, here
                    npc.walkingQueue.reset(true)
                    npc.walkingQueue.addPath(to.x, to.y)
                }
                later(npc, 3) { free(npc, 1) }
            }
        }

        fun stomp(npc: NPC, p: Player, left: Int) {
            hold(npc)
            val (cx, cy) = aim(npc.location, p.location)
            face(npc, cx, cy)
            npc.animate(anim(STOMP, 30))
            sendChat(npc, "*snorts*")
            playAudio(p, 11213)
            later(npc, WINDUP) {
                npc.graphics(Graphics(STOMP_SELF))
                val tiles = tiles(npc.location, cx, cy)
                for (t in tiles) Graphics.send(Graphics(STOMP_TILE), t)
                if (p.location in tiles || p.location in beneath(npc.location, cx, cy)) hurt(npc, p)
                later(npc, 2) { npc.face(p) }
                later(npc, STOMP_APART - WINDUP) { if (left > 1 && distance(npc, p) <= 1) stomp(npc, p, left - 1) else free(npc, 0) } // no stamping at one who walked away
            }
        }
    }

    /** A charge's or a stomp's damage: a fifth to a quarter of [p]'s Hitpoints level, [SPECIAL_MAX] at most. */
    fun special(p: Player): Int {
        val level = p.skills.getStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS)
        return (RandomFunction.random(level * 20 / 100, level * 24 / 100 + 1)).coerceIn(1, SPECIAL_MAX)
    }

    private const val LAST = 2
    const val LEAST = 3
    const val FAR = 7

    /** Which way he charges from [sw]: along the longer axis to [at]. */
    fun direction(sw: Location, at: Location): Pair<Int, Int> {
        val dx = at.x - sw.x - 1; val dy = at.y - sw.y - 1
        return if (abs(dx) >= abs(dy)) dx.sign to 0 else 0 to dy.sign
    }

    /** How many tiles he can charge: a wall or a fence stops him, scenery doesn't. */
    fun room(sw: Location, dir: Pair<Int, Int>): Int {
        val (dx, dy) = dir
        if (dx == 0 && dy == 0) return 0
        // the walls on the side he comes in by, as RegionManager's flags have them: west 0x80, east 0x8, south 0x20, north 0x2
        val wall = when { dx > 0 -> 0x80; dx < 0 -> 0x8; dy > 0 -> 0x20; else -> 0x2 } or 0x200000
        for (n in 1..FAR) for (i in 0..LAST) {
            val t = sw.transform(if (dx == 0) i else if (dx > 0) LAST + n else -n, if (dy == 0) i else if (dy > 0) LAST + n else -n, 0)
            if (RegionManager.getClippingFlag(t) and wall != 0 || RegionManager.getObject(t)?.type == 9) return n - 1
        }
        return FAR
    }

    /** How far he charges from [sw], [most] at most: as far as [room] lets him, but never to end on top of scenery, where he would be stuck. */
    fun rush(sw: Location, dir: Pair<Int, Int>, most: Int): Int = (min(most, room(sw, dir)) downTo 1).firstOrNull { n ->
        (0..LAST).all { x -> (0..LAST).all { y -> !RegionManager.isClipped(sw.transform(dir.first * n + x, dir.second * n + y, 0)) } }
    } ?: 0

    /** Whether [at] lies in the way of a charge [from] to [to]; the tiles he starts on don't count. */
    fun inLane(from: Location, to: Location, at: Location): Boolean =
        at.x in min(from.x, to.x)..max(from.x, to.x) + LAST && at.y in min(from.y, to.y)..max(from.y, to.y) + LAST &&
            !(at.x in from.x..from.x + LAST && at.y in from.y..from.y + LAST)

    /** Where he stomps: a side (one of the two 0) when [at] is level with its middle tile, else the nearest corner. */
    fun aim(sw: Location, at: Location): Pair<Int, Int> {
        val x = at.x - sw.x; val y = at.y - sw.y
        val sx = if (x < 0) -1 else if (x > LAST) 1 else 0
        val sy = if (y < 0) -1 else if (y > LAST) 1 else 0
        val cx = if (sx != 0) sx else if (sy != 0 && x == 0) -1 else if (sy != 0 && x == LAST) 1 else 0
        val cy = if (sy != 0) sy else if (sx != 0 && y == 0) -1 else if (sx != 0 && y == LAST) 1 else 0
        return if (cx == 0 && cy == 0) 0 to -1 else cx to cy
    }

    /** The tiles round him a stomp hits: a side's three, or five round a corner. */
    fun tiles(sw: Location, cx: Int, cy: Int): List<Location> {
        fun at(x: Int, y: Int) = sw.transform(x, y, 0)
        val ex = if (cx < 0) -1 else LAST + 1; val ey = if (cy < 0) -1 else LAST + 1
        if (cx == 0) return (0..LAST).map { at(it, ey) }
        if (cy == 0) return (0..LAST).map { at(ex, it) }
        val ix = if (cx < 0) 0 else LAST; val iy = if (cy < 0) 0 else LAST
        return listOf(at(ex, ey), at(ix, ey), at(ix - cx, ey), at(ex, iy), at(ex, iy - cy))
    }

    /** The tiles under him it hits as well, his middle never. */
    fun beneath(sw: Location, cx: Int, cy: Int): List<Location> {
        fun at(x: Int, y: Int) = sw.transform(x, y, 0)
        val ix = if (cx < 0) 0 else LAST; val iy = if (cy < 0) 0 else LAST
        if (cx == 0) return (0..LAST).map { at(it, iy) } + at(0, 1) + at(LAST, 1)
        if (cy == 0) return (0..LAST).map { at(ix, it) } + at(1, 0) + at(1, LAST)
        return listOf(at(ix, iy), at(ix - cx, iy), at(ix, iy - cy))
    }

    const val RETURNS = 36
    const val RINGS = 13
    const val SONG = 859
    val OUTSIDE: Location = Location.create(3252, 3267, 0)
    val INSIDE: Location = Location.create(3262, 3294, 0)
    val SPAWN: Location = Location.create(3261, 3287, 0)
    const val ASKED = "/save:academy:brutus:asked"
    const val DEATHS = "/save:academy:brutus:deaths"
    const val BEST = "/save:academy:brutus:best"
    /** What each gate of the field is in a private copy of it: the south-west one leaves, the pen's does nothing. */
    private val GATE_TILES = mapOf((3253 to 3266) to (15514 to 59625), (3253 to 3267) to (15516 to 59626), (3262 to 3294) to (59622 to 59627), (3263 to 3294) to (59623 to 59628))
    /** The south-west gate's two halves standing open. */
    private val OPENED = intArrayOf(15515, 15517)
    private const val MOST_TILES = 2000
    /** Ticks out of the copy before the fight is over, whatever took them away. */
    private const val GONE = 2
    /** What Cow31337Killer wore: rune boots, platebody and plateskirt, Klank's gauntlets, Dharok's helm and greataxe. */
    private val OUTFIT = listOf(setOf(4131), setOf(1127), setOf(1093), setOf(1495), setOf(4716, 4880, 4881, 4882, 4883), setOf(4718, 4886, 4887, 4888, 4889))

    /** One player's private field. */
    class Field(val player: Player, private val base: Location, val regions: Set<Int>) {
        var boss: NPC? = null; private set
        var mind = Mind(this); private set
        var over = false; private set
        private var came = 0
        private var due = -1
        private var rung = false
        /** On their way out, in the dark: he is gone already. */
        var leaving = false; private set
        private var away = 0
        /** They stood by the gate when he came: they aren't running from him till they have left it once. */
        private var byGate = false
        /** Every tile inside the fence, its gates shut, as this copy has them. */
        private val fenced: Set<Location> by lazy {
            val seen = hashSetOf(at(INSIDE)); val queue = ArrayDeque(seen)
            while (queue.isNotEmpty() && seen.size < MOST_TILES) {
                val t = queue.removeFirst()
                for (d in core.game.world.map.Direction.values()) if (d.stepX == 0 || d.stepY == 0) {
                    val n = t.transform(d.stepX, d.stepY, 0)
                    if (n !in seen && d.canMove(n)) { seen.add(n); queue.add(n) }
                }
            }
            seen
        }

        /** Right inside the south-west gate. */
        fun nearGate(l: Location): Boolean { val x = l.x - base.x + WEST; val y = l.y - base.y + SOUTH; return x in 3253..3254 && y in 3265..3268 }

        /** Whether [l] is in the field: anywhere inside the fence, or on something that stands there. */
        fun inside(l: Location): Boolean = l in fenced || RegionManager.isClipped(l)

        /** Brutus and his blows stop now, whatever the way out. */
        fun leave() {
            leaving = true
            due = -1
            boss?.let { if (it.isActive) it.clear() }
            boss = null
        }

        /** Over for one who ran from him to the gate, or stands outside the fence; and for one gone from the copy any way at all. */
        private fun left(): Boolean {
            if (!has(player)) { if (++away >= GONE) end(); return true }
            away = 0
            if (leaving || player.skills.lifepoints <= 0) return true
            val gate = nearGate(player.location)
            if (!gate) byGate = false
            if (!inside(player.location) || gate && !byGate && boss != null) { Brutus.leave(player); return true }
            return false
        }

        fun at(l: Location): Location = base.transform(l.x - WEST, l.y - SOUTH, 0)
        fun has(e: Entity): Boolean = e.location.regionId in regions
        fun here(): Boolean = !over && !leaving && player.isActive && has(player)
        /** He is down and on his way back. */
        fun waiting(): Boolean = due >= 0

        fun arrive() {
            if (over || leaving) return
            due = -1; rung = false
            byGate = nearGate(player.location)
            val n = NPC.create(EarlyBosses.BRUTUS, at(SPAWN))
            n.isRespawn = false
            setAttribute(n, FIELD, this)
            n.init()
            boss = n; mind = Mind(this)
            came = GameWorld.ticks
            n.lock(5)
            n.animate(anim(14736))
            n.face(player)
            playAudio(player, 11212)
            runWorldTask(5) {
                if (boss !== n || !here() || n.skills.lifepoints <= 0) return@runWorldTask
                sendChat(n, "Moo")
                n.attack(player)
                n.properties.combatPulse.setNextAttack(1)
            }
        }

        fun tick() {
            if (left()) return
            if (due in 0..GameWorld.ticks) { arrive(); return }
            boss?.let { if (here()) mind.tick(it, player) }
        }

        fun killed(n: NPC) {
            if (n !== boss) return
            boss = null
            due = GameWorld.ticks + RETURNS + 6
            val ticks = GameWorld.ticks - came + 1
            sendChat(n, "m-moo...")
            BossKillCounter.addToBossKillCount(player, EarlyBosses.BRUTUS)
            val best = getAttribute(player, BEST, 0)
            if (best == 0 || ticks < best) { setAttribute(player, BEST, ticks); sendMessage(player, "Fight duration: <col=ff0000>${time(ticks)}</col> (new personal best).") }
            else sendMessage(player, "Fight duration: <col=ff0000>${time(ticks)}</col>. Personal best: ${time(best)}.")
            board("kills") { it + 1 }
            board("best") { if (it == 0L) ticks.toLong() else min(it, ticks.toLong()) }
            if (OUTFIT.all { o -> player.equipment.toArray().any { it != null && it.id in o } }) sendMessage(player, "You are but an imitation of a true legend.")
        }

        /** From the tick he is gone: [RETURNS] till the next. */
        fun gone() { if (due >= 0 && !rung) due = GameWorld.ticks + RETURNS }

        /** The cowbell rung: null with nothing to call, else whether it hurried him. */
        fun ring(): Boolean {
            if (due < 0 || rung) return false
            rung = true
            due = GameWorld.ticks + RINGS
            return true
        }

        fun end() {
            if (over) return
            over = true
            boss?.let { if (it.isActive) it.clear() }
            boss = null
            player.properties.isSafeZone = false
            player.properties.safeRespawn = core.ServerConstants.HOME_LOCATION
            if (of(player) === this) { removeAttribute(player, FIELD); clearLogoutListener(player, LOGOUT) }
            content.boss.release(regions)
        }

        companion object {
            @JvmStatic fun of(e: Entity): Field? = getAttribute<Field?>(e, FIELD, null)
        }
    }

    private const val FIELD = "academy:brutus:field"
    private const val LOGOUT = "academy-brutus"
    private const val WEST = 3200
    private const val SOUTH = 3200
    private var zoned = false

    /** The gate opened: a private field, the bull in it. */
    fun enter(p: Player) {
        if (!EarlyBosses.on || platform.live.Update.refuse(p, "boss fights")) return
        sendDialogue(p, "Brutus enters. The cows scatter.")
        Lair.fade(p) {
            Field.of(p)?.end()
            val copy = DynamicRegion.create(ZoneBorders(WEST, SOUTH, WEST + 128, SOUTH + 128))
            val ids = copy.map { it.id }.toSet()
            if (!zoned) { ZoneBuilder.configure(FieldZone); zoned = true }
            for (r in copy) { FieldZone.registerRegion(r.id); r.setMusicId(SONG) }
            for (n in Repository.npcs.toTypedArray()) if (n.location.regionId in ids) { n.isRespawn = false; n.clear(); Repository.npcs.remove(n); Repository.removeRenderableNPC(n) }
            val field = Field(p, copy.minByOrNull { it.x * 4096 + it.y }!!.baseLocation, ids)
            gates(field)
            setAttribute(p, FIELD, field)
            registerLogoutListener(p, LOGOUT) { it.location = OUTSIDE; Field.of(it)?.end() }
            p.properties.isSafeZone = true
            p.properties.safeRespawn = p.properties.spawnLocation ?: core.ServerConstants.HOME_LOCATION
            teleport(p, field.at(INSIDE))
            PlayerCamera(p).setPosition(1024, 280, 0)
            field.arrive()
            GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean { if (!field.over) field.tick(); return field.over }
            })
            runWorldTask(1) { if (field.here()) p.musicPlayer.unlock(SONG, true) }
            runWorldTask(2) { if (field.here()) sendDialogue(p, "Brutus enters. The cows scatter.") }
        }
    }

    /** The copy's gates, each its own kind and shut, however the world's stood when it was made: one left open there was copied open, with no way out. */
    private fun gates(field: Field) {
        for (x in 3251..3253) for (y in 3265..3268) {
            val at = field.at(Location.create(x, y, 0))
            for (open in OPENED) RegionManager.getObject(at.x, at.y, 0, open, 0)?.let { SceneryBuilder.remove(it) }
        }
        for ((tile, kinds) in GATE_TILES) {
            val at = field.at(Location.create(tile.first, tile.second, 0))
            val shut = RegionManager.getObject(at.x, at.y, 0, kinds.first, 0)
            if (shut != null) SceneryBuilder.replace(shut, shut.transform(kinds.second))
            else SceneryBuilder.add(Scenery(kinds.second, at, 0, if (tile.second < 3290) 0 else 1))
        }
    }

    fun leave(p: Player) {
        val field = Field.of(p) ?: return
        if (field.leaving || field.over || p.skills.lifepoints <= 0) return
        field.leave()
        p.walkingQueue.reset()
        Lair.fade(p) { if (field.has(p)) teleport(p, OUTSIDE) else field.end() }
    }

    /** A time in ticks, as OSRS's precise ones: 0:52.20. */
    fun time(ticks: Int): String { val hundredths = ticks * 60; return "${hundredths / 6000}:${"%02d.%02d".format(hundredths / 100 % 60, hundredths % 100)}" }

    private val store get() = ServerStore.getArchive("brutus")
    fun board(key: String): Long = (store[key] as? Number)?.toLong() ?: 0L
    @Suppress("UNCHECKED_CAST") fun board(key: String, to: (Long) -> Long) { (store as MutableMap<Any, Any>)[key] = to(board(key)) }

    fun scoreboard(p: Player) {
        fun n(v: Number) = "%,d".format(v.toLong())
        fun t(v: Int) = if (v == 0) "0:00.00" else time(v)
        sendDialogueLines(p, "Your kills: ${n(p.savedData.globalData.bossCounters[BossKillCounter.BRUTUS.ordinal])}   Deaths: ${n(getAttribute(p, DEATHS, 0))}   Best time: ${t(getAttribute(p, BEST, 0))}",
            "Everyone's kills: ${n(board("kills"))}   Deaths: ${n(board("deaths"))}   Best time: ${t(board("best").toInt())}")
    }

    object FieldZone : MapZone("Brutus's field", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun ignoreMultiBoundaries(attacker: Entity, victim: Entity): Boolean {
            val f = Field.of(attacker as? Player ?: victim as? Player ?: return false) ?: return false
            return f.has(attacker) && f.has(victim)
        }

        override fun startDeath(e: Entity, killer: Entity): Boolean {
            if (e is Player && Field.of(e) != null) { setAttribute(e, DEATHS, getAttribute(e, DEATHS, 0) + 1); board("deaths") { it + 1 } }
            return super.startDeath(e, killer)
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            val f = Field.of(p) ?: return true
            if (!logout) runWorldTask(1) { if (Field.of(p) === f && !f.has(p)) f.end() }
            return true
        }
    }
}

class BrutusBehavior : NPCBehavior(EarlyBosses.BRUTUS) {
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = Brutus.Swing
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target is Player
    /** His drops lie on his tile nearest the player. */
    override fun dropLocation(self: NPC): Location = Brutus.Field.of(self)?.takeIf { it.here() }?.let { f -> nearest(self, f.player.location).let { if (f.nearGate(it)) f.player.location else it } } ?: self.location
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val p = killer as? Player
        EarlyPets.claim(p, drops)
        if (p != null && drops.any { it.id == Cowbell.EMPTY }) setAttribute(p, Cowbell.GIVEN, true)
    }
    override fun onDeathStarted(self: NPC, killer: Entity) { Brutus.Field.of(self)?.killed(self) }
    override fun onDeathFinished(self: NPC, killer: Entity) { Brutus.Field.of(self)?.gone() }
}

class BrutusListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(59622, 59623), IntType.SCENERY, "release") { p, _ ->
            if (!EarlyBosses.on) { sendPlayerDialogue(p, "Releasing this bull into the cow pen is a bad idea."); return@on true }
            if (getAttribute(p, Brutus.ASKED, false)) { Brutus.enter(p); return@on true }
            sendDialogueOptions(p, "Release Brutus?", "Yes.", "Yes, and don't ask again.", "No.")
            addDialogueAction(p) { pl, button ->
                if (button == 3) setAttribute(pl, Brutus.ASKED, true)
                if (button == 2 || button == 3) Brutus.enter(pl)
            }
            true
        }
        on(intArrayOf(59625, 59626), IntType.SCENERY, "leave") { p, _ ->
            Brutus.leave(p) // OSRS asks first; here his blows closed the question before it was answered
            true
        }
        on(intArrayOf(59625, 59626), IntType.SCENERY, "quick-escape") { p, _ -> Brutus.leave(p); true }
        on(59621, IntType.SCENERY, "read") { p, _ -> Brutus.scoreboard(p); true }
        onUseAnyWith(IntType.NPC, EarlyBosses.BRUTUS) { p, used, _ ->
            sendMessage(p, if (used.id == 1925) "You do not want to do that." else "Brutus doesn't want that.")
            true
        }
    }
}
