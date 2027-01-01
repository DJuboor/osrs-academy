package content.minigame.theatreofblood

import content.boss.BossHits
import content.boss.hitpoints
import content.boss.sameTeam
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.command.Privilege
import core.game.system.task.Pulse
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
import core.tools.RandomFunction
import platform.scaling.Scaling
import kotlin.math.abs
import kotlin.math.ceil

/**
 * The Theatre of Blood (Old School RuneScape, 2018): a raid of one to five players through [PLACES], one boss a room, each
 * room the team's own copy of OSRS's (server/tools/cache TheatreOfBlood.kt has every id).
 *
 * A team comes in on the near side of a room's barrier; the first to pass it starts the fight, and the boss's hitpoints go
 * by how many came ([share]). Nobody goes back out while it lasts. A death puts the player behind the barrier until the
 * fight is over; beating the boss brings everyone back in, drops the barriers and opens the passage to the next room.
 * When nobody is left standing, entry mode starts the room afresh, and normal mode ends the raid.
 *
 * [Mode.ENTRY] is OSRS's entry mode: fewer hitpoints, down to a quarter of a full team's for one player, and gentler attacks. The OSRS wiki's
 * pages for the raid, its bosses and its strategies give the numbers; the ones they leave out are in content/open-notes.md.
 * Hitpoints grow with how fast this world's players attack, as every team boss's.
 *
 * Everything in it goes by the real game's 600 ms ticks, whatever this world's: what a room counts is counted on its own
 * clock ([Room.now]), so its attacks, its steps and what it throws come as fast in every world.
 */
object Theatre {
    const val BARRIER = 45010
    const val PASSAGE = 45011
    /** Out of Xarpus's room, into Verzik's. */
    const val DOOR = 45022
    private const val ATTR_ROOM = "theatreofblood:room"
    private const val LOGOUT = "theatreofblood"
    const val MOST_PLAYERS = 5
    /** Every NPC of the raid's. */
    val CREATURES = 14473..14516

    private val ENTRY_SHARE = doubleArrayOf(0.25, 0.475, 0.675, 0.85, 1.0)

    enum class Mode { ENTRY, NORMAL }

    /** One of the raid's rooms: its name for a player, for a command, and the map square it is, with [below] more south of it and [beside] more east of it that are part of it, and its floor on [plane]. */
    class Place(val title: String, val key: String, regionX: Int, regionY: Int, val make: (Raid, Location, Set<Int>) -> Room, below: Int = 0, val plane: Int = 0,
        /** Where its supply chest stands once it is won, and how it is turned. */
        val supplies: Triple<Int, Int, Int>? = null, beside: Int = 0) {
        val square = ZoneBorders(regionX shl 6, regionY - below shl 6, (regionX + beside shl 6) + 64, (regionY shl 6) + 64)
    }

    /** The rooms, in order. */
    val PLACES: List<Place> get() = listOf(Maiden.PLACE, Bloat.PLACE, Nylocas.PLACE, Sotetseg.PLACE, Xarpus.PLACE, Verzik.PLACE, Vault.PLACE)

    /** The hitpoints a boss and what it calls have of a full team's, for a team of [players]. Entry mode's are Jagex's: 90%, 80%, 70% and
     *  60% of the first player's more for each after them. */
    fun share(mode: Mode, players: Int): Double = when {
        mode == Mode.ENTRY -> ENTRY_SHARE[players.coerceIn(1, MOST_PLAYERS) - 1]
        players <= 3 -> 0.75
        players == 4 -> 0.875
        else -> 1.0
    }

    /** Which of the eight ways [to] is nearest to from [from]. */
    fun way(from: Location, to: Location) = listOf("east", "north-east", "north", "north-west", "west", "south-west", "south", "south-east")[
        Math.floorMod(Math.round(Math.atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble()) / (Math.PI / 4)), 8)]

    @JvmStatic fun room(e: Entity): Room? = getAttribute<Room?>(e, ATTR_ROOM, null)

    /** [p]'s room as observe shows it, or null outside the raid. */
    @JvmStatic fun observe(p: Player): Map<String, Any?>? = room(p)?.observe(p)

    /** One team's raid. The [party] is in the order they came. */
    class Raid(val mode: Mode) {
        val party = LinkedHashSet<Player>()
        /** Whether the Dawnbringer has been taken from the skeleton. */
        var dawnbringer = false
        /** Who fell in each room. */
        val fell = HashMap<Place, MutableSet<Player>>()
        /** What each has left for the supply chests. */
        val points = HashMap<Player, Int>()
        /** The least a room counts the team as: one, but on a test world. */
        internal var least = 1
            private set
        fun countAs(team: Int) { least = team.coerceIn(1, MOST_PLAYERS) }
        /** Who has hurt anything in the raid. */
        val helped = HashSet<Player>()
        /** Where each came from, and goes back to. */
        internal val from = HashMap<Player, Location>()
        val rooms = LinkedHashMap<Place, Room>()

        fun join(p: Player, place: Place, cameFrom: Location): Room {
            party += p
            from[p] = cameFrom
            registerLogoutListener(p, LOGOUT) { pl -> val back = from[pl]; leave(pl); if (back != null) pl.location = back }
            return go(p, place)
        }

        /** [p] into the raid's room at [place], the first there opening it. */
        fun go(p: Player, place: Place): Room {
            val old = room(p)
            val next = rooms.getOrPut(place) { open(this, place) }
            setAttribute(p, ATTR_ROOM, next)
            next.players += p
            clearHintIcon(p)
            teleport(p, next.arrive)
            next.arrived(p)
            old?.depart(p)
            return next
        }

        fun leave(p: Player) {
            val r = room(p)
            party.remove(p); from.remove(p)
            removeAttribute(p, ATTR_ROOM); clearLogoutListener(p, LOGOUT)
            clearHintIcon(p)
            Dawnbringer.crumble(p, false)
            Supplies.handIn(p)
            r?.depart(p)
            if (party.isEmpty()) end()
        }

        /** [p] out of the raid, back where they came from. */
        fun out(p: Player) {
            val back = from[p]
            leave(p)
            if (back != null) teleport(p, back)
        }

        /** The raid is lost: everyone back where they came from. */
        fun lost() {
            for (p in party.toList()) {
                out(p)
                sendMessage(p, "<col=c03030>Your party has fallen. The Theatre of Blood is over for you.</col>")
            }
        }

        fun end() {
            for (p in party.toList()) if (room(p)?.raid === this) { removeAttribute(p, ATTR_ROOM); clearLogoutListener(p, LOGOUT) }
            party.clear()
            for (r in rooms.values.toList()) r.end()
            rooms.clear()
            raids.remove(this)
        }
    }

    /** One room of a [raid]: the team, the barrier, the falls and the way on. What is in it and how it fights is each boss's own. */
    abstract class Room(val raid: Raid, val place: Place, val base: Location, val regionIds: Set<Int>) {
        val mode = raid.mode
        /** Those of the party in this room, in the party's order. */
        val players = LinkedHashSet<Player>()
        /** Those who died this fight: behind the barrier till it is over. */
        val fallen = HashSet<Player>()
        var started = false
            private set
        var over = false
            private set
        private var ended = false
        /** How many times as fast as in 2009 the team attacks. */
        private var speed = 1.0
        var team = 1
            private set
        /** Counts the fights in this room: a task sent in one does nothing in the next. */
        private var round = 0
        private val clock = Scaling.RealClock()
        /** The room's clock: the real game's ticks since it opened. */
        var now = 0
            private set
        /** What is to happen: on which tick of [now], and in which fight. */
        private val due = ArrayList<Triple<Int, Int, () -> Unit>>()
        /** The tiles each player has been on since the clock last ticked. */
        private val steps = HashMap<Player, LinkedHashSet<Location>>()

        /** Who the room is about, or null in the vault: its dangers are told as this one's, and its fall wins the fight. */
        abstract val boss: NPC?
        /** Where the team comes in. */
        abstract val arrive: Location
        /** Where who falls waits: behind the barrier. */
        open val back get() = arrive
        /** The scenery to Enter for the next room. */
        open val wayOn = PASSAGE
        /** Whether [l] is on the fight's side of the barrier. */
        abstract fun inside(l: Location): Boolean
        /** The tile past the barrier for one passing it from [from]. */
        protected abstract fun past(from: Location): Location
        /** The room as a team finds it. */
        protected abstract fun prepare()
        /** The fight begins, the team counted. */
        protected open fun begun() {}
        /** [p] comes into the room. */
        open fun arrived(p: Player) {}
        /** One tick of the fight, by the room's clock. */
        protected abstract fun fight()
        /** Everything the fight put in the room but the boss, gone. */
        protected abstract fun clearUp()
        /** What [p] sees of the fight that no NPC or object says. */
        protected abstract fun seen(p: Player): Map<String, Any?>

        // what happens to an NPC of the room's
        open fun attackable(n: NPC, attacker: Entity, style: CombatStyle): Boolean = attacker !is Player || attacker !in fallen && inside(attacker.location)
        open fun takes(n: NPC, hit: Int, state: BattleState?): Int = hit
        /** [attacker] swings at [n], before the hit lands. */
        open fun swung(n: NPC, attacker: Entity, state: BattleState) {}
        open fun struck(n: NPC, attacker: Entity, state: BattleState) {}
        /** [n] starts to die. */
        open fun dying(n: NPC, killer: Entity) { if (n === boss) won() }
        /** [n]'s death is over. */
        open fun dead(n: NPC) {}

        fun local(x: Int, y: Int, z: Int = 0): Location = base.transform(x, y, z)
        fun x(l: Location) = l.x - base.x
        fun y(l: Location) = l.y - base.y
        fun inRoom(e: Entity) = e.location.regionId in regionIds

        /** The players in the fight: past the barrier and standing. */
        fun fighters(): List<Player> = players.filter { it.isActive && it !in fallen && inside(it.location) && it.skills.lifepoints > 0 }

        /** [task] in [ticks] of the room's, if this fight is still on. */
        protected fun later(ticks: Int, task: () -> Unit) { due += Triple(now + ticks, round, task) }

        /** This world's ticks that last [n] of the room's: for what is counted in this world's own, and for what an agent is told. */
        protected fun ticks(n: Int) = Scaling.realTicks(n)

        /** [damage] on [p] from [n], landing in [delay] of the room's ticks. */
        protected fun strike(n: NPC, p: Player, style: CombatStyle?, damage: Int, delay: Int, most: Int, splat: HitsplatType = HitsplatType.NORMAL) = BossHits.strike(n, p, style, damage, ticks(delay), most, splat)

        internal fun open() {
            round++
            started = false
            prepare()
            if (round > 1) return
            GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean { if (!ended) tick(); return ended }
            })
        }

        internal fun depart(p: Player) {
            players.remove(p); fallen.remove(p); steps.remove(p)
            if (players.isEmpty()) { raid.rooms.remove(place, this); end() }
        }

        /** [p] through the barrier: the first starts the fight; nobody comes back out, and the fallen stay out, while it lasts. */
        fun pass(p: Player) {
            if (over) return
            if (inside(p.location)) { sendMessage(p, "You can't leave until the fight is over."); return }
            if (p in fallen) { sendMessage(p, "You have fallen. Your team fights on without you."); return }
            begin()
            teleport(p, past(p.location))
        }

        /** The fight begins, if it hasn't. */
        internal fun begin() {
            if (started || over) return
            started = true
            team = raid.party.count { it.isActive }.coerceAtLeast(raid.least)
            speed = Scaling.attackSpeed(raid.party.first())
            begun()
        }

        /** [n] hitpoints at 2009's attack speed, at this team's. */
        protected fun scaled(n: Double) = hitpoints(n.toInt(), speed)
        /** [n]'s hitpoints, [most] for a full team. */
        protected fun healthy(n: NPC, most: Int) = hitpoints(n, scaled(most * share(mode, team)))

        private fun tick() {
            for (p in players.toList()) if (!p.isActive || !inRoom(p) && p.properties.teleportLocation == null) raid.leave(p)
            if (ended) return
            for (p in players) if (p.properties.teleportLocation != null) steps.remove(p) else steps.getOrPut(p) { LinkedHashSet() } += stepped(p)
            if (!clock.due()) return
            now++
            if (!started || over) { steps.clear(); due.clear(); return }
            if (raid.party.all { it in fallen }) { wiped(); return }
            fight()
            steps.clear()
            val come = due.filter { it.first <= now }
            due.removeAll(come)
            for ((_, was, task) in come) if (!over && round == was) task()
        }

        /** An NPC of the room's, which moves and fights only as the room has it; there at once unless [now] is false. */
        protected fun make(id: Int, at: Location, facing: Direction = Direction.SOUTH, now: Boolean = true): NPC = NPC.create(id, at, facing).apply {
            isRespawn = false
            isWalks = false
            isNeverWalks = true
            isAggressive = false
            properties.isRetaliating = false
            setAttribute(this, ATTR_ROOM, this@Room)
            if (now) init() else isActive = false
            properties.defenceAnimation = null // none of them flinches in OSRS
        }

        /** [n]'s levels, and its bonuses as the engine orders them. */
        protected fun levels(n: NPC, attack: Int, strength: Int, defence: Int, magic: Int, range: Int, bonuses: IntArray) {
            for ((skill, level) in listOf(Skills.ATTACK to attack, Skills.STRENGTH to strength, Skills.DEFENCE to defence, Skills.MAGIC to magic, Skills.RANGE to range)) {
                n.skills.setStaticLevel(skill, level); n.skills.setLevel(skill, level)
            }
            n.properties.bonuses = bonuses
        }

        /** How far [l] is off [n], each way: 0 within its width. */
        fun off(n: NPC, l: Location): Pair<Int, Int> {
            fun out(v: Int, from: Int) = if (v < from) v - from else maxOf(0, v - from - n.size() + 1)
            return out(l.x, n.location.x) to out(l.y, n.location.y)
        }

        /** Tiles between [n] and [l], 1 beside it. */
        fun gap(n: NPC, l: Location) = off(n, l).let { (dx, dy) -> maxOf(abs(dx), abs(dy)) }

        /** Whether [n] can strike [l] up close: beside it, and not across a corner. */
        fun beside(n: NPC, l: Location) = off(n, l).let { (dx, dy) -> abs(dx) + abs(dy) == 1 }

        /** [n] a tile on, the way ([dx], [dy]) points, or along one of the two where a corner is in the way; [floor] has the tiles it may stand on. */
        protected fun step(n: NPC, dx: Int, dy: Int, floor: (Int, Int) -> Boolean): Boolean {
            if (hasTimerActive(n, "frozen")) return false
            val sx = Integer.signum(dx); val sy = Integer.signum(dy); val size = n.size()
            val (ax, ay) = x(n.location) to y(n.location)
            val way = listOf(sx to sy, sx to 0, 0 to sy).firstOrNull { (a, b) -> (a != 0 || b != 0) && (0 until size).all { i -> (0 until size).all { j -> floor(ax + a + i, ay + b + j) } } } ?: return false
            walk(n, n.location.transform(way.first, way.second, 0))
            return true
        }

        /** [n] a tile nearer to striking [l] up close. */
        protected fun close(n: NPC, l: Location, floor: (Int, Int) -> Boolean): Boolean {
            val (dx, dy) = off(n, l)
            return if (dx == 0 && dy == 0) listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).shuffled().any { (a, b) -> step(n, a, b, floor) }
                else if (abs(dx) == 1 && abs(dy) == 1) step(n, dx, 0, floor) || step(n, 0, dy, floor)
                else step(n, dx - Integer.signum(dx) * (if (dy == 0) 1 else 0), dy - Integer.signum(dy) * (if (dx == 0) 1 else 0), floor)
        }

        /** The tiles [p] has been on since the room's last tick. */
        protected fun trod(p: Player): Collection<Location> = steps[p].orEmpty()

        /** The tiles [p] was on this tick of the world's: the one they ran over, and the one they are on. */
        private fun stepped(p: Player): List<Location> {
            val q = p.walkingQueue
            val over = if (q.runDir != -1 && q.walkDir != -1) Direction.values()[q.walkDir].let { q.footPrint.transform(it.stepX, it.stepY, 0) } else null
            return listOfNotNull(over, p.location).distinct()
        }

        /** What [n]'s [style] attack does to [p] before prayer: nothing if it misses, else anything to [most]. */
        protected fun rolled(n: NPC, p: Player, style: CombatStyle, most: Int): Int =
            if (style.swingHandler.isAccurateImpact(n, p, style)) RandomFunction.random(1, most + 1) else 0

        /** Whether [p] prays against [style]. */
        fun prays(p: Player, style: CombatStyle) = p.prayer.get(when (style) {
            CombatStyle.MAGIC -> PrayerType.PROTECT_FROM_MAGIC
            CombatStyle.RANGE -> PrayerType.PROTECT_FROM_MISSILES
            else -> PrayerType.PROTECT_FROM_MELEE
        })

        protected fun walk(n: NPC, vararg to: Location) {
            n.walkingQueue.reset(to.size > 1)
            for (t in to) n.walkingQueue.addPath(t.x, t.y)
        }

        /** [n] does [seq], with the sounds OSRS's animation makes. */
        protected fun act(n: NPC, seq: Int, priority: Priority = Priority.HIGH) {
            n.animate(Animation(seq, priority))
            sound(n.centerLocation, seq)
        }

        /** The sounds [seq] makes, at [at]. */
        protected fun sound(at: Location, seq: Int, delay: Int = 0) {
            val s = SOUNDS[seq] ?: return
            for (i in s.indices step 2) playGlobalAudio(at, s[i], s[i + 1] + delay)
        }

        protected fun danger(what: String, ticks: Int, tiles: Collection<Location> = emptyList(), target: Player? = null) =
            platform.agent.Agents.danger(boss!!, players, what, ticks(ticks), tiles, target)

        /** [p] dies in the room: back behind the barrier. */
        fun died(p: Player) {
            fallen += p
            raid.fell.getOrPut(place) { HashSet() } += p
            p.properties.teleportLocation = back
            sendMessage(p, when {
                !raid.party.all { it in fallen } -> "You have fallen. Your team fights on without you."
                mode == Mode.ENTRY -> "Your team has fallen. ${boss?.name} waits for you to try again."
                else -> "Your team has fallen."
            })
        }

        /** Everyone has fallen: the room as it was, and all may pass the barrier again; or in normal mode the end of the raid. */
        private fun wiped() {
            if (mode != Mode.ENTRY) { raid.lost(); return }
            clearUp()
            boss?.let { if (it.isActive) it.clear() }
            fallen.clear()
            for (p in players) Supplies.again(p)
            open()
        }

        /** The boss is beaten: the barriers fall, and the way on is open. */
        protected fun won() {
            over = true
            clearUp()
            fallen.clear()
            for (x in 0..63) for (y in 0..63) for (z in 0..1) getScenery(local(x, y, z - place.plane))?.let { if (it.id == BARRIER) removeScenery(it) }
            val name = boss!!.name
            for (p in players) {
                sendMessage(p, "<col=c03030>$name has fallen.</col>")
                platform.agent.Copilot.killed(p, name)
                restore(p)
            }
            chest = place.supplies?.let { (x, y, rotation) -> Supplies.Chest(raid, local(x, y), rotation, PLACES.subList(PLACES.indexOf(place) - 1, PLACES.indexOf(place) + 1)) }
            pointOn()
        }

        /** An arrow over the way on, once it is there, and which way it is from each player. */
        protected fun pointOn() {
            val to = exit ?: return
            for (p in players) {
                registerHintIcon(p, to, 100)
                sendMessage(p, "The way on is open, to the ${way(p.location, to)}${if (chest == null) "." else ", and by it a chest of supplies."}")
            }
        }

        /** The supply chest, once the room is won, where it has one. */
        var chest: Supplies.Chest? = null
            private set

        /** [p]'s hitpoints, prayer, run energy and special attack full again, as each boss's fall makes them. */
        private fun restore(p: Player) {
            p.skills.lifepoints = maxOf(p.skills.lifepoints, p.skills.maximumLifepoints)
            p.skills.prayerPoints = maxOf(p.skills.prayerPoints, p.skills.getStaticLevel(Skills.PRAYER).toDouble())
            p.settings.updateRunEnergy(-100.0)
            p.settings.setSpecialEnergy(100)
        }

        /** [p] on to the next room, by the passage. */
        fun goOn(p: Player) {
            if (!over) { sendMessage(p, "The way is shut while ${boss?.name} lives."); return }
            val next = PLACES.getOrNull(PLACES.indexOf(place) + 1)
            if (next == null) sendMessage(p, "The passage is sealed.") else raid.go(p, next)
        }

        protected fun at(l: Location) = mapOf("x" to l.x, "y" to l.y)

        open fun observe(p: Player): Map<String, Any?> = (linkedMapOf<String, Any?>(
            "room" to place.key, "mode" to mode.name.lowercase(),
            "fight" to when { over -> "won: walk to wayOn and Enter the ${core.cache.def.impl.SceneryDefinition.forId(wayOn).name} to go on"; started -> "on"; else -> "not begun: walk to the Barrier and Pass it to start" },
            "you" to when { p in fallen -> "fallen, out until it ends"; inside(p.location) -> "inside"; else -> "outside the barrier" },
            "boss" to boss?.takeIf { !over && it.isActive }?.let { b -> mapOf("name" to b.name) + at(b.location) + mapOf("size" to b.size(), "hp" to b.skills.lifepoints, "maxHp" to b.skills.maximumLifepoints) },
            "supplies" to chest?.let { if (mode == Mode.ENTRY) "Open the Chest: ${it.left(p, Supplies.BANDAGES, Supplies.FULL_CHEST)} bandages in it for you" else "Open the Chest: you have ${raid.points[p] ?: 0} points" },
            "barrier" to if (!started && !over) barriers.minByOrNull { it.getDistance(p.location) }?.let { at(it) } else null,
        ) + if (over) mapOf("wayOn" to exit?.let { at(it) }) else seen(p)).filterValues { it != null }

        // the way on and the barrier are further off than an agent sees in the longest rooms
        private fun find(id: Int) = regionIds.asSequence().flatMap { r -> (0 until 64 * 64).asSequence().map { Location.create((r shr 8 shl 6) + it / 64, ((r and 0xff) shl 6) + it % 64, base.z) } }
            .filter { l -> getScenery(l)?.id == id }
        private val barriers by lazy { find(BARRIER).toList() }
        /** Where [wayOn] is. */
        private var exit: Location? = null
            get() = field ?: find(wayOn).firstOrNull().also { field = it }

        internal fun end() {
            if (ended) return
            ended = true; over = true
            clearUp()
            chest?.clear()
            boss?.let { if (it.isActive) it.clear() }
            players.clear()
            content.boss.release(regionIds)
        }
    }

    private val raids = ArrayList<Raid>()
    private var zoneConfigured = false

    private fun open(raid: Raid, place: Place): Room {
        val copies = DynamicRegion.create(place.square)
        if (!zoneConfigured) { ZoneBuilder.configure(RoomZone); zoneConfigured = true }
        copies.forEach { RoomZone.registerRegion(it.id); MultiwayCombatZone.getInstance().registerRegion(it.id) }
        return place.make(raid, copies.map { it.baseLocation }.let { at -> Location.create(at.minOf { it.x }, at.maxOf { it.y }, place.plane) }, copies.map { it.id }.toSet()).apply { open() }
    }

    /** [p] into their team's raid where its fight at [place] hasn't begun, else into a raid of their own starting there. */
    @JvmStatic fun enter(p: Player, mode: Mode, place: Place = PLACES.first()): Room {
        val cameFrom = room(p)?.raid?.from?.get(p) ?: p.location // not the raid they leave for this one
        room(p)?.raid?.leave(p)
        val raid = raids.lastOrNull { r -> r.mode == mode && r.party.size < MOST_PLAYERS && r.party.any { sameTeam(it, p) } && r.rooms.values.lastOrNull().let { it?.place === place && !it.started } }
            ?: Raid(mode).also { raids += it }
        return raid.join(p, place, cameFrom)
    }

    object RoomZone : MapZone("theatre of blood", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val p = e as? Player ?: return false
            (room(p) ?: return false).died(p)
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            val r = room(p) ?: return true
            if (!logout) runWorldTask(1) { if (room(p) === r && !r.inRoom(p)) r.raid.leave(p) }
            return true
        }
    }

    /**
     * A death that lasts as long as clients take to show it, whatever this world's tick: one that ends in a heap lies there
     * for [LIES] ticks more, one that doesn't is gone before its NPC would stand again.
     */
    private class Dying(id: Int) : Animation(id, Priority.VERY_HIGH) {
        override fun getDuration(): Int {
            val real = definition.cycles / Scaling.cyclesPerTick().toDouble()
            return if (definition.anInt2163 > 0) ceil(real).toInt() + LIES else maxOf(1, real.toInt())
        }
    }
    private const val LIES = 2

    /** Every NPC of the raid's: moved by its room, never by the combat pulse, and gone with it. */
    class Creatures : NPCBehavior(*CREATURES.toList().toIntArray()) {
        override fun tick(self: NPC): Boolean {
            if (room(self) != null) return true
            if (self.isActive && self.skills.lifepoints > 0) self.clear()
            return false
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val r = room(self) ?: return false
            if (attacker is Player && isStunned(attacker)) { if (shouldSendMessage) sendMessage(attacker, "You're stunned."); return false }
            return r.started && !r.over && r.attackable(self, attacker, style)
        }

        override fun takes(self: NPC, hit: Int, state: BattleState?): Int = room(self)?.takes(self, hit, state) ?: hit
        override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) { room(self)?.swung(self, attacker, state) }
        override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) { room(self)?.let { if (attacker is Player) it.raid.helped += attacker; it.struck(self, attacker, state) } }
        override fun onDeathStarted(self: NPC, killer: Entity) {
            room(self)?.let { if (!it.over) it.dying(self, killer) }
            self.properties.deathAnimation = Dying(self.properties.deathAnimation.id)
        }
        override fun onDeathFinished(self: NPC, killer: Entity) { room(self)?.dead(self) }
    }

    class Listeners : InteractionListener, Commands {
        override fun defineListeners() {
            Maiden.configure()
            Bloat.configure()
            Nylocas.configure()
            Sotetseg.configure()
            Xarpus.configure()
            Verzik.configure()
            Dawnbringer.configure()
            on(BARRIER, IntType.SCENERY, "pass") { p, _ -> room(p)?.pass(p); return@on true }
            on(Sotetseg.PORTAL, IntType.SCENERY, "enter") { p, _ -> (room(p) as? Sotetseg.Fight)?.leaveRealm(p); return@on true }
            on(Verzik.SEATED, IntType.NPC, "talk-to") { p, _ -> openDialogue(p, Verzik.Talk()); return@on true }
            on(Verzik.WAY, IntType.SCENERY, "enter") { p, _ -> room(p)?.goOn(p); return@on true }
            on(DOOR, IntType.SCENERY, "enter", "quick-enter") { p, _ -> room(p)?.goOn(p); return@on true }
            on(Dawnbringer.SKELETON, IntType.SCENERY, "search") { p, _ -> Dawnbringer.take(p); return@on true }
            on(Dawnbringer.ID, IntType.ITEM, "drop") { p, _ -> Dawnbringer.drop(p); return@on true }
            on(Supplies.CHEST, IntType.SCENERY, "open") { p, _ -> room(p)?.chest?.open(p); return@on true }
            on(intArrayOf(Vault.SHUT, Vault.OPEN), IntType.SCENERY, "open", "search") { p, n -> (room(p) as? Vault.Room)?.open(p, n.asScenery()); return@on true }
            on(Vault.STAIRS, IntType.SCENERY, "climb") { p, _ -> (room(p) as? Vault.Room)?.out(p); return@on true }
            on(Vault.CRYSTAL, IntType.SCENERY, "use") { p, _ -> (room(p) as? Vault.Room)?.out(p); return@on true }
            on(Vault.CLAIM, IntType.SCENERY, "open", "search", "claim") { p, _ -> Vault.claim(p); return@on true }
            on(PASSAGE, IntType.SCENERY, "enter") { p, _ -> room(p)?.goOn(p); return@on true }
        }

        override fun defineDestinationOverrides() {
            // the steps up to it can't be walked on: it is entered from their foot
            setDest(IntType.SCENERY, intArrayOf(Verzik.WAY), "enter") { p, n -> n.location.transform((p.location.x - n.location.x).coerceIn(0, 2), -2, 0) }
        }

        override fun defineCommands() {
            // straight to a room, on a test world
            define("tob", Privilege.STANDARD, "::tob <lt>room<gt> <lt>entry | normal<gt> <lt>team<gt> <lt>wave<gt>", "A test world's way into the Theatre of Blood: ${PLACES.joinToString { it.key }}. A team of up to $MOST_PLAYERS can be fought as one, and the Nylocas can start from a later wave.") { p, args ->
                if (!platform.agent.Fixtures.enabled) reject(p, "The way into the Theatre of Blood is in Ver Sinhaza.")
                val place = if (args.size < 2) PLACES.first() else PLACES.firstOrNull { it.key == args[1].lowercase() }
                if (place == null) reject(p, "No such room: ${PLACES.joinToString { it.key }}.")
                val r = enter(p, if (args.getOrNull(2).equals("normal", true)) Mode.NORMAL else Mode.ENTRY, place!!)
                args.getOrNull(3)?.toIntOrNull()?.let(r.raid::countAs)
                args.getOrNull(4)?.toIntOrNull()?.let { (r as? Nylocas.Fight)?.startAt(it) }
            }
        }
    }

    /** What each of the raid's animations sounds like: a sound, and the client cycle (30 a tick) it comes at, and so on; as OSRS's animations name them. */
    private val SOUNDS: Map<Int, IntArray> = mapOf(
        12021 to intArrayOf(10200, 15),
        12022 to intArrayOf(10201, 15, 10202, 85),
        12023 to intArrayOf(10203, 15, 10204, 15, 10205, 85),
        12024 to intArrayOf(10205, 4),
        12027 to intArrayOf(10206, 3, 10207, 21, 10208, 24),
        12032 to intArrayOf(10210, 9, 10211, 9, 10209, 9, 10213, 117, 10214, 117, 10212, 117),
        12038 to intArrayOf(10215, 14, 10215, 23),
        12039 to intArrayOf(10216, 23),
        12040 to intArrayOf(10217, 3, 10207, 20, 10208, 25),
        12041 to intArrayOf(10218, 2, 10219, 9, 10220, 11),
        12044 to intArrayOf(10221, 5, 10222, 35, 10223, 40),
        12045 to intArrayOf(10224, 8, 10225, 39),
        12046 to intArrayOf(10218, 2, 10219, 12, 10220, 14),
        12047 to intArrayOf(10226, 23),
        12050 to intArrayOf(10227, 23),
        12051 to intArrayOf(10206, 5, 10228, 35, 10229, 40),
        12052 to intArrayOf(10218, 2, 10219, 12, 10220, 14),
        12053 to intArrayOf(10230, 4),
        12056 to intArrayOf(10231, 3, 10232, 36, 10233, 62),
        12057 to intArrayOf(10234, 27),
        12059 to intArrayOf(10235, 4, 10236, 39),
        12060 to intArrayOf(10237, 3),
        12061 to intArrayOf(10238, 3),
        12070 to intArrayOf(10206, 3, 10207, 21, 10208, 24),
        12073 to intArrayOf(10239, 27, 10240, 60),
        12074 to intArrayOf(10240, 28, 10241, 104, 10241, 168, 10241, 232, 10241, 296, 10241, 360, 10241, 424, 10241, 488, 10241, 552, 10241, 616, 10241, 670, 10241, 724, 10242, 839, 10243, 888, 10239, 896),
        12080 to intArrayOf(10244, 15),
        12085 to intArrayOf(10245, 12, 10246, 31),
        12087 to intArrayOf(10247, 3, 10248, 67),
        12088 to intArrayOf(10249, 3, 10250, 81, 10250, 138, 10250, 198, 10250, 258, 10250, 318, 10250, 378),
        12090 to intArrayOf(10251, 3),
        12091 to intArrayOf(10252, 5, 10253, 44),
        12092 to intArrayOf(10245, 4, 10254, 36),
        12093 to intArrayOf(10255, 21),
        12094 to intArrayOf(10256, 5),
        12096 to intArrayOf(10257, 8, 10258, 17, 10259, 25, 10258, 37, 10257, 45, 10260, 55, 10259, 62, 10258, 74, 10257, 109, 10260, 102, 10259, 113, 10258, 128, 10257, 135, 10260, 147, 10259, 154, 10258, 169, 10257, 177, 10260, 192, 10259, 199, 10258, 210, 10257, 222, 10260, 233, 10259, 244, 10258, 255),
        12097 to intArrayOf(10261, 4, 10262, 51),
        12098 to intArrayOf(10245, 4, 10263, 42),
        12099 to intArrayOf(10264, 46),
        12100 to intArrayOf(10265, 4, 10266, 236),
        12101 to intArrayOf(10267, 48, 10257, 97, 10258, 115, 10259, 134, 10260, 152, 10257, 170, 10258, 188, 10259, 204, 10260, 222, 10257, 237, 10258, 255, 10259, 270, 10260, 289, 10257, 307, 10258, 325, 10259, 340, 10260, 359, 10257, 377, 10258, 398, 10259, 414, 10260, 432, 10257, 447, 10258, 465, 10259, 484, 10260, 502, 10257, 517, 10258, 532, 10259, 550, 10260, 569, 10257, 587, 10258, 605, 10259, 624, 10260, 642, 10257, 660, 10258, 678, 10259, 697, 10260, 715, 10257, 733, 10258, 751, 10259, 770, 10260, 788, 10257, 806, 10258, 824, 10259, 843, 10260, 861, 10257, 879, 10258, 897),
        12103 to intArrayOf(10268, 2, 10269, 14, 10269, 30, 10269, 42, 10269, 60, 10269, 72, 10269, 90, 10269, 100, 10269, 118, 10269, 130, 10269, 148, 10269, 160, 10269, 178, 10269, 190, 10269, 208, 10269, 220),
        12104 to intArrayOf(10270, 23, 10271, 23),
        12106 to intArrayOf(10272, 16),
    )
}
