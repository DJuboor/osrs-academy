package platform.rl

import content.boss.BossHitListener
import content.boss.BossHits
import content.boss.Mark
import content.boss.kalphiteking.KalphiteKing
import content.data.Quests
import content.item.tier90.Tier90
import content.minigame.riseofthesix.RiseOfTheSix
import core.game.interaction.Clocks
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.net.packet.`in`.Packet
import org.rs09.consts.Items
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * The team fights as boss tasks: the Kalphite King (content.boss.kalphiteking) and Rise of the Six
 * (content.minigame.riseofthesix), each staged by its own content: its instance a team, its NPCs, its marked tiles, its
 * kill. A [Stage] reads one from outside (its public fields, its named constants) and Boss asks it where a chamber's
 * fight would ask the chamber: the way in, the NPCs, the kill, who may be fought, where a move goes.
 *
 * A team is env_reset's `room` (its players an instance; 1 fights alone). Its fight is one instance: every seat enters it
 * from outside (the content's own join), a seat that dies falls out of it (the chambers' death
 * rule: no death sequence) and comes back in on its next episode, in a new kit, charged the way back down ([LEG]); the
 * fight ends for every seat in it at the kill (success) or when the instance is [BUDGET] ticks old (truncated), and the
 * next episode's first seat makes a new one (the content's open(): an instance no one else is handed). The hits the
 * fights roll outside the combat pulse (content.boss.BossHits) are seen as a boss's swings are ([Boss.struck]).
 *
 * The space is `boss_team`: boss_seat's heads and entries with seven NPCs a fight (the King and six of his marauders;
 * the six brothers), two columns more an NPC ([NPC_COLS]), the two fights after the others in the `general` entry, the
 * boss's styles those it attacks in now (the King's stance), and two entries after the others: `team` and `hazard`.
 * No head is new: the tile head steps off a marked tile, the overhead prays the stance, the move head's fourth option
 * crosses the Six's rift by its portal.
 */
object Team {
    const val SPACE = "boss_team"
    /** The NPCs a fight shows: the boss and six others. */
    const val SLOTS = 7
    /** The teammates the `team` entry shows. */
    const val MATES = 3
    /** A fight's ticks: a scripted team in the best kit takes the King in 660-1150 (BossFightsTest). */
    const val BUDGET = 3000
    /**
     * The ticks a death or a leave costs before the seat stands in the fight again in a new kit, charged at the hour's
     * price (Boss.HOUR_TICK) when it happens: a death's way to a bank, a kit and the way in, as the Kalphite Queen's lair
     * beside the King's has them timed (72 + 27 + 308). rs_rl.route has timed neither of these two ways in.
     */
    const val LEG = 400

    val NPC_COLS = listOf("shielded", "reachable")
    const val NPC_DOC = "a hit on it now is wasted or helps it (the King burrowed or in his green aura; Dharok soaking damage to swing it " +
        "back; Ahrim in flight above a melee weapon), this player may fight it from where they stand (the Six's rift: a brother is fought from his own side, unless no player stands there)"
    private val MATE = listOf("present", "hitpoints", "dx", "dy", "distance", "held")
    val TEAM_COLS = (1..MATES).flatMap { k -> MATE.map { "mate_${k}_$it" } } + listOf("size", "fight_ticks")
    const val TEAM_DOC = "the fight's other players, the first $MATES as they came in, six each: there is one, health fraction, dx and dy from " +
        "this player / 16, distance / 16, held in place (the King's goo, Torag's pin, a stun); then the players in the fight / 4 and the fight's " +
        "age / its budget"
    private val OWN = listOf("clear_distance", "clear_dx", "clear_dy", "marks", "held", "held_ticks", "followed", "followed_ticks", "ally_held")
    private val STATE = listOf("aura_green", "aura_red", "burrowed", "realm", "west", "soaking", "flight", "rotation", "speared", "bound", "bind_dx", "bind_dy", "goo_swings")
    val HAZARD_COLS = Terrain.TILES.flatMap { listOf("${it}_lands", "${it}_damage") } + OWN + STATE
    const val HAZARD_DOC = "the fight's marked tiles and holds (the content's own marks). For the player's tile, then the eight a step away (the " +
        "tile head's order), two each: how soon a mark hurts there ((9 - ticks until it lands after the next, at most 8) / 9: 1 burning or next " +
        "tick, 0 no mark) and the most it does / 99. Then the nearest open tile under no mark: its distance / 8 (0 standing clear, 1 none within " +
        "8) and dx, dy / 8; marks in the fight / 8; this player is held in place (the King's goo, a bind, a stun, Torag's pin), for how long / 16; " +
        "Verac's shadow follows this player (it lands where they stand then: keep moving), for how long / 8; a teammate is held and the rest of " +
        "the team frees them (the goo: swings at the King; the pin: damage to Torag). Then the fight's state: the King's green aura (he heals " +
        "from the damage he takes), his red (from the damage he deals), he is burrowed; the Six's shadow realm is on (every attack lands, the brothers' doubled), this " +
        "player stands west of the rift, Dharok is soaking, Ahrim is in flight; where the King is in his stance's rotation (its share done), the " +
        "Six's ticks to the next special / 12; Guthan's spear is in this player (it comes out beside him), Verac's soul bind is on this player " +
        "(their prayer drains off the marked tile) and that tile's dx, dy / 8; the swings at the King since the goo set / the three that break it"
    const val ACTIONS_DOC = "In boss_team: target 1-7, the boss and the six others the npcs entry names (each open while it is alive and " +
        "reachable); move 1: the tile that saves this player's prayer under Verac's bind, else the nearest open tile under no mark, 2: five tiles from the boss (the Six: the nearest brother this player may " +
        "fight) on the line through this player, 3: beside it (Guthan, while his spear is in this player), 4: the King's lair: where the tunnel comes in; the Six: through the rift's " +
        "portal to the other side. The tile head is open while a mark covers this player's tile (no step while held): a step breaks the attack off. The leave head teleports out; a death or a leave is charged " +
        "the way back in."

    /** A team's fight: the content's instance ([of]: a King's lair, a Six fight) and what a stage keeps of it. */
    class Room(val of: Any, val base: Location) {
        /** the tick it was made (a test ages it) */
        var started = GameWorld.ticks
        /** the Six: the rift's portal by the region it stands in (the arena's, the realm's); null where there is none */
        val portals = HashMap<Int, Scenery?>()
        /** the seats that died in it: at a one-life fight ([Stage.oneLife]) none comes back in */
        val fallen = HashSet<String>()
        /** its NPCs rose with its first player in */
        var begun = false
    }

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    /** The ticks a stun still locks [p]'s steps. */
    private fun stunned(p: Player) = if (p.locks.isMovementLocked) max(1, p.clocks[Clocks.STUN] - GameWorld.ticks) else 0

    /** One of the two fights, read from outside. */
    abstract class Stage {
        /** Where a seat's fixture stands it: outside, where a death in the fight puts a player. */
        abstract val outside: Location
        /** The quests a player who stands there has done (a fixture's `quests`). */
        open val quests: Map<String, Int> get() = emptyMap()
        /** A new instance of the fight, no one's but the team's that asked (the content's open()), and its south-west corner. */
        protected abstract fun open(): Pair<Any, Location>
        protected abstract fun regions(inst: Any): Set<Int>
        protected abstract fun over(inst: Any): Boolean
        protected abstract fun end(inst: Any)
        protected abstract fun players(inst: Any): Collection<Player>
        protected abstract fun join(inst: Any, p: Player)
        protected abstract fun begin(inst: Any)
        /** [p] out of the instance it is in, as the content takes a player out. */
        abstract fun leave(p: Player)
        /** The fight [p] is in as the content has it (any team's, however they came in) and its south-west corner; null: none, or it is over. */
        abstract fun instance(p: Player): Pair<Any, Location>?
        /** [p] into the fight [with] is in, as the content joins a player to a team's instance (a Group Finder member after its
         *  people: no totem, no instance of its own); false when [with] is in none. */
        fun follow(p: Player, with: Player): Boolean {
            val (inst, _) = instance(with) ?: return false
            if (instance(p)?.first !== inst) { leave(p); join(inst, p) }
            return true
        }
        /** A seat's room (env_seat): the fight [p] stands in already, nothing opened, joined or begun, and no region made
         *  Boss.Chamber's, so a death there is the game's own. */
        fun adopt(p: Player): Room? = instance(p)?.let { (inst, base) -> Room(inst, base) }
        /** [f]'s NPCs as they stand now, each in its slot. */
        abstract fun npcs(f: Boss.Fight)
        abstract fun won(f: Boss.Fight): Boolean
        /** The hitpoints the kill still has to take off boss [i]. */
        abstract fun left(f: Boss.Fight, i: Int): Int
        /** The hitpoints of the whole kill, at its players' attack speed. */
        abstract fun whole(f: Boss.Fight): Int
        /** The styles the boss attacks in now (melee, ranged, magic). */
        abstract fun styles(f: Boss.Fight): List<Boolean>
        abstract fun shielded(f: Boss.Fight, p: Player, i: Int): Boolean
        open fun reachable(f: Boss.Fight, p: Player, i: Int) = true
        /** The fight's own marks. */
        abstract fun marks(f: Boss.Fight): List<Mark>
        /** The ticks [p] is still held in place; 0 free. */
        abstract fun heldTicks(f: Boss.Fight, p: Player): Int
        /** The ticks a shadow still follows [p]; 0 none. */
        open fun followed(f: Boss.Fight, p: Player) = 0
        /** The held player the rest of the team frees, if any. */
        abstract fun freed(f: Boss.Fight): Player?
        /** [STATE]. */
        protected abstract fun state(f: Boss.Fight, p: Player): List<Double>
        /** Where the move head's option [m] takes [p], or null. */
        abstract fun destination(p: Player, f: Boss.Fight, m: Int): Location?
        /** One life a fight (the owner's rule, from the Six): a seat that died in it does not come back in; its next
         *  episodes wait outside, every head shut (Boss.Fight.benched), until the fight ends, and the team enters the next together. */
        open val oneLife: Boolean get() = false
        /** A move the stage makes itself (a click, not a walk): whether it did. */
        open fun move(a: Agent, p: Player, f: Boss.Fight, m: Int) = false

        private val rooms = HashMap<Int, Room>()
        protected fun room(f: Boss.Fight) = f.stage as Room
        /** The tick each seat that died or left is back from the bank (env_reset's `legs`: its way back in); till then it
         *  waits outside, every head shut (Boss.Fight.benched), and comes in once back if the fight still goes. */
        private val away = HashMap<String, Int>()
        fun away(p: Player, ticks: Int) { if (ticks > 0) away[p.username] = GameWorld.ticks + ticks }

        /** [p] into its team's fight (game thread): the one it has open, or a new one once that is won, ended or [budget]
         *  ticks old (never joined again: its last seats leave it as they start over). The player stands in it at once. */
        fun enter(team: Int, budget: Int, p: Player): Room {
            rooms[team]?.let { if (over(it.of) || GameWorld.ticks - it.started >= budget) { end(it.of); rooms.remove(team) } }
            // one life: a seat that died in the fight still going waits outside it, not joined (Boss.Fight.benched)
            // one on its way back from the bank waits outside the fight it finds, a new one opened for the team if need be
            val room = rooms[team] ?: open().let { (inst, base) -> Room(inst, base) }.also { r ->
                rooms[team] = r
                Boss.zone(); for (id in regions(r.of)) Boss.Chamber.registerRegion(id) // an RL player's death here: Boss.Chamber's
                Rolls.area(regions(r.of), p, each = true) // its NPCs and its own tick draw from the team's rolls when it has them (env_reset's rolls)
            }
            if (!benched(room, p)) come(room, p)
            return room
        }

        private fun come(room: Room, p: Player) {
            join(room.of, p)
            // the way in is a teleport that lands in the player's next tick; the Six's own tick comes before it and drops a
            // player not yet in its arena, and the first observation is taken from where the player stands
            p.walkingQueue.updateTeleport()
            if (!room.begun) { room.begun = true; Rolls.at(regions(room.of).first()) { begin(room.of) } } // with its first player in: a fight with nobody in it ends itself
        }

        /** A benched seat back from the bank, into its fight as it stands (Team.Stage.enter's way in); false while it waits. */
        fun back(f: Boss.Fight, p: Player): Boolean = !benched(room(f), p).also { if (!it) come(room(f), p) }

        /** Whether [p] waits outside [room]: on its way back from the bank, or dead in it and the fight having one life (till it ends). */
        fun benched(room: Room, p: Player) = oneLife && p.username in room.fallen || GameWorld.ticks < (away[p.username] ?: 0)
        /** The fight is won, ended or [budget] ticks old: a benched seat's wait is over. */
        fun ended(f: Boss.Fight, budget: Int) = over(room(f).of) || expired(f, budget)
        /** Every fight of this stage ended (a new set's world). */
        /** Every room's fight ended but those of the teams [keep] (another set's), and every seat's way back but [players]'. */
        fun reset(keep: Set<Int> = emptySet(), players: Set<String> = emptySet()) {
            rooms.entries.removeIf { (team, r) -> (team !in keep).also { if (it) end(r.of) } }
            away.keys.removeIf { it.lowercase().replace(' ', '_') !in players }
        }
        /** The regions of the teams [keep]'s fights. */
        fun held(keep: Set<Int>): Set<Int> = rooms.filterKeys { it in keep }.values.flatMapTo(HashSet()) { regions(it.of) }
        /** The ticks since the fight began. */
        fun age(f: Boss.Fight) = GameWorld.ticks - room(f).started
        fun expired(f: Boss.Fight, budget: Int) = age(f) >= budget
        /** Whether the fight no longer holds [p] (it teleported out, the content dropped it). */
        fun out(f: Boss.Fight, p: Player) = p !in players(room(f).of)
        fun held(f: Boss.Fight, p: Player) = heldTicks(f, p) > 0

        /** The fight's other players, in the order the content holds them. */
        fun mates(f: Boss.Fight, p: Player): List<Player> = players(room(f).of).filter { it !== p }

        fun team(f: Boss.Fight, p: Player): List<Double> {
            val all = players(room(f).of)
            val mates = all.filter { it !== p }
            return (0 until MATES).flatMap { k ->
                val m = mates.getOrNull(k) ?: return@flatMap List(MATE.size) { 0.0 }
                listOf(1.0, m.skills.lifepoints.toDouble() / max(1, m.skills.maximumLifepoints), (m.location.x - p.location.x) / 16.0,
                    (m.location.y - p.location.y) / 16.0, cheb(m.location, p.location) / 16.0, b(heldTicks(f, m) > 0))
            } + listOf(all.size / 4.0, min(1.0, age(f) / BUDGET.toDouble()))
        }

        fun hazard(f: Boss.Fight, p: Player): List<Double> {
            val now = GameWorld.ticks; val at = p.location
            val marks = marks(f)
            val out = ArrayList<Double>(HAZARD_COLS.size)
            for (k in 0..8) {
                val t = if (k == 0) at else Terrain.COMPASS[k - 1].let { (dx, dy) -> at.transform(dx, dy, 0) }
                val on = marks.filter { it.covers(t) }
                out += on.maxOfOrNull { (9 - (it.lands - now - 1).coerceIn(0, 8)) / 9.0 } ?: 0.0
                out += min(4.0, (on.maxOfOrNull { it.max } ?: 0) / 99.0)
            }
            val clear = clear(p, marks); val held = heldTicks(f, p); val shadow = followed(f, p)
            out += listOf(if (clear == null) 1.0 else cheb(clear, at) / 8.0, ((clear?.x ?: at.x) - at.x) / 8.0, ((clear?.y ?: at.y) - at.y) / 8.0,
                min(1.0, marks.size / 8.0), b(held > 0), min(1.0, held / 16.0), b(shadow > 0), min(1.0, shadow / 8.0),
                b(freed(f).let { it != null && it !== p }))
            return out + state(f, p)
        }

        /** The nearest open tile to [p] under none of [marks] (its own when it stands clear); null: none within 8. */
        protected fun clear(p: Player, marks: List<Mark>): Location? {
            val at = p.location
            if (marks.none { it.covers(at) }) return at
            for (r in 1..8) for (dx in -r..r) for (dy in -r..r) {
                if (max(abs(dx), abs(dy)) != r) continue
                val t = at.transform(dx, dy, 0)
                if (marks.none { it.covers(t) } && RegionManager.isTeleportPermitted(t)) return t
            }
            return null
        }

        /** [d] tiles off [n]'s footprint on the line from its middle through [p] (nearer where that is not open). */
        protected fun away(p: Player, n: NPC, d: Int): Location? {
            val c = n.centerLocation; val half = n.size() / 2
            val sy = (p.location.y - c.y).sign
            val sx = (p.location.x - c.x).sign.takeIf { it != 0 || sy != 0 } ?: 1
            return (d downTo 1).map { c.transform(sx * (half + it), sy * (half + it), 0) }.firstOrNull { RegionManager.isTeleportPermitted(it) }
        }

        /** The open tile beside [n]'s footprint (a side, not a corner) nearest [p]: where melee reaches it. */
        protected fun beside(p: Player, n: NPC): Location? {
            val s = n.size(); val x = n.location.x; val y = n.location.y; val z = n.location.z
            return ((0 until s).flatMap { listOf(Location.create(x + it, y - 1, z), Location.create(x + it, y + s, z), Location.create(x - 1, y + it, z), Location.create(x + s, y + it, z)) })
                .filter { RegionManager.isTeleportPermitted(it) }.minByOrNull { cheb(it, p.location) }
        }
    }

    object King : Stage() {
        override val outside: Location get() = KalphiteKing.OUTSIDE
        private fun lair(f: Boss.Fight) = room(f).of as KalphiteKing.Lair
        override fun open(): Pair<Any, Location> = KalphiteKing.open().let { it to it.base }
        override fun regions(inst: Any) = (inst as KalphiteKing.Lair).regionIds
        override fun over(inst: Any) = (inst as KalphiteKing.Lair).over
        override fun end(inst: Any) = (inst as KalphiteKing.Lair).end()
        override fun players(inst: Any): Collection<Player> = (inst as KalphiteKing.Lair).players
        override fun join(inst: Any, p: Player) = (inst as KalphiteKing.Lair).join(p)
        override fun begin(inst: Any) = (inst as KalphiteKing.Lair).begin()
        override fun leave(p: Player) { KalphiteKing.lair(p)?.leave(p) }
        override fun instance(p: Player) = KalphiteKing.lair(p)?.takeIf { !it.over }?.let { it to it.base }

        /** The King, and his marauders as they come: one keeps its slot while it lives. */
        override fun npcs(f: Boss.Fight) {
            val l = lair(f)
            f.npcs[0] = l.king
            val live = l.marauders.filter { Boss.alive(it) }
            for (i in 1 until f.npcs.size) if (f.npcs[i] != null && live.none { it === f.npcs[i] }) f.npcs[i] = null
            for (m in live) if (f.npcs.none { it === m }) f.npcs[(1 until f.npcs.size).firstOrNull { f.npcs[it] == null } ?: break] = m
        }

        /** The King is down: dying, or dead and gone. His lifepoints alone do not say it: finalizeDeath restores them, and a
         *  death that starts and finishes between two of a seat's steps read as a King at full health, the kill a timeout. */
        private fun slain(k: NPC?) = k != null && (k.skills.lifepoints <= 0 || DeathTask.isDead(k) || k.isRespawning)
        override fun won(f: Boss.Fight) = slain(lair(f).king)
        override fun left(f: Boss.Fight, i: Int) = lair(f).let { l -> if (slain(l.king)) 0 else l.king?.skills?.lifepoints?.coerceAtLeast(0) ?: if (l.over) 0 else l.scaled(KalphiteKing.HITPOINTS) }
        override fun whole(f: Boss.Fight) = lair(f).scaled(KalphiteKing.HITPOINTS)
        override fun styles(f: Boss.Fight) = lair(f).stance.let { listOf(it == KalphiteKing.MELEE, it == KalphiteKing.RANGED, it == KalphiteKing.MAGIC) }
        override fun shielded(f: Boss.Fight, p: Player, i: Int) = f.npcs.getOrNull(i)?.let { lair(f).shielded(it) } == true
        override fun marks(f: Boss.Fight) = lair(f).marks()
        override fun heldTicks(f: Boss.Fight, p: Player) = lair(f).let { l -> if (l.goo === p) max(1, l.gooEnds - GameWorld.ticks) else if (l.held(p)) stunned(p) else 0 }
        override fun freed(f: Boss.Fight) = lair(f).goo

        override fun state(f: Boss.Fight, p: Player) = lair(f).let { l ->
            val turn = KalphiteKing.ROTATION[l.stance]?.size ?: 1
            listOf(b(l.aura == KalphiteKing.AURA_GREEN), b(l.aura == KalphiteKing.AURA_RED), b(l.burrowed), 0.0, 0.0, 0.0, 0.0, Math.floorMod(l.step, turn) / turn.toDouble(),
                0.0, 0.0, 0.0, 0.0, if (l.goo != null) min(1.0, l.gooSwings / KalphiteKing.GOO_SWINGS.toDouble()) else 0.0) }

        override fun destination(p: Player, f: Boss.Fight, m: Int): Location? {
            val l = lair(f); val k = l.king?.takeIf { Boss.alive(it) }
            return when (m) {
                1 -> clear(p, l.marks())
                2 -> k?.let { away(p, it, 5) }
                3 -> k?.let { beside(p, it) }
                4 -> l.local(KalphiteKing.LAIR_ARRIVE)
                else -> null
            }?.takeIf { it.x != p.location.x || it.y != p.location.y }
        }
    }

    object Six : Stage() {
        override val oneLife get() = true
        override val outside: Location get() = RiseOfTheSix.OUTSIDE
        /** The well is in Morytania, which sends back whoever has not done Priest in Peril (MorytaniaArea: a lock and a dialogue). */
        override val quests get() = mapOf(Quests.PRIEST_IN_PERIL.questName to 100)
        private fun fight(f: Boss.Fight) = room(f).of as RiseOfTheSix.Fight
        private val MELEE = setOf(RiseOfTheSix.DHAROK, RiseOfTheSix.GUTHAN, RiseOfTheSix.TORAG, RiseOfTheSix.VERAC)

        /** The game day whose sides a set's fights rise on (env_reset six_day, set at each seat's begin); null the world's day. */
        var day: Long? = null
        override fun open(): Pair<Any, Location> = RiseOfTheSix.open().also { x -> day?.let { x.west = RiseOfTheSix.west(it) } }.let { it to it.base }
        override fun regions(inst: Any) = (inst as RiseOfTheSix.Fight).regionIds
        override fun over(inst: Any) = (inst as RiseOfTheSix.Fight).over
        override fun end(inst: Any) = (inst as RiseOfTheSix.Fight).end()
        override fun players(inst: Any): Collection<Player> = (inst as RiseOfTheSix.Fight).players
        override fun join(inst: Any, p: Player) = (inst as RiseOfTheSix.Fight).join(p)
        override fun begin(inst: Any) = (inst as RiseOfTheSix.Fight).begin()
        override fun leave(p: Player) { RiseOfTheSix.fight(p)?.leave(p) }
        override fun instance(p: Player) = RiseOfTheSix.fight(p)?.takeIf { !it.over }?.let { it to it.base }

        override fun npcs(f: Boss.Fight) { val x = fight(f); for ((i, id) in RiseOfTheSix.BROTHERS.withIndex()) f.npcs[i] = x.alive[id] }
        /** The chest stands only once the sixth has fallen. */
        override fun won(f: Boss.Fight) = fight(f).chest != null
        override fun left(f: Boss.Fight, i: Int) = fight(f).let { x -> x.alive[RiseOfTheSix.BROTHERS[i]]?.skills?.lifepoints?.coerceAtLeast(0) ?: if (x.started) 0 else x.scaled(RiseOfTheSix.HITPOINTS) }
        override fun whole(f: Boss.Fight) = fight(f).scaled(RiseOfTheSix.HITPOINTS) * RiseOfTheSix.BROTHERS.size
        override fun styles(f: Boss.Fight) = fight(f).alive.keys.let { up -> listOf(up.any { it in MELEE }, RiseOfTheSix.KARIL in up, RiseOfTheSix.AHRIM in up) }
        override fun shielded(f: Boss.Fight, p: Player, i: Int) = f.npcs.getOrNull(i)?.let {
            fight(f).shielded(it, if (f.kit.ranged) CombatStyle.RANGE else if (f.kit.spell >= 0) CombatStyle.MAGIC else CombatStyle.MELEE) } == true
        override fun reachable(f: Boss.Fight, p: Player, i: Int) = f.npcs.getOrNull(i)?.let { fight(f).reachable(it, p) } ?: true
        override fun marks(f: Boss.Fight) = fight(f).marks()
        override fun heldTicks(f: Boss.Fight, p: Player) = fight(f).let { x -> if (x.pinned === p) max(1, x.pinEnds - GameWorld.ticks) else if (x.held(p)) stunned(p) else 0 }
        override fun followed(f: Boss.Fight, p: Player) = fight(f).let { x -> if (x.followed === p) max(0, x.followEnds - GameWorld.ticks) else 0 }
        override fun freed(f: Boss.Fight) = fight(f).pinned

        /** The tile that saves [p]'s prayer while Verac's bind is on them. */
        private fun bind(x: RiseOfTheSix.Fight, p: Player): Location? = x.bindTile?.takeIf { x.bound === p && GameWorld.ticks < x.bindEnds }

        override fun state(f: Boss.Fight, p: Player) = fight(f).let { x -> val now = GameWorld.ticks; val tile = bind(x, p)
            listOf(0.0, 0.0, 0.0, b(x.inRealm()), b(x.side(p)), b(x.soakEnds != 0), b(now < x.flightEnds),
                (x.nextSpecial - now).coerceIn(0, RiseOfTheSix.SPECIAL_EVERY) / RiseOfTheSix.SPECIAL_EVERY.toDouble(),
                b(x.speared === p), b(tile != null), ((tile?.x ?: p.location.x) - p.location.x) / 8.0, ((tile?.y ?: p.location.y) - p.location.y) / 8.0, 0.0) }

        /** The brother a move reads: Guthan while his spear is in [p] (it comes out beside him), the one [p] fights, else
         *  the nearest it may. */
        private fun foe(f: Boss.Fight, p: Player): NPC? {
            val x = fight(f)
            if (x.speared === p) x.alive[RiseOfTheSix.GUTHAN]?.let { return it }
            val up = f.npcs.filterNotNull().filter { Boss.alive(it) && x.reachable(it, p) }
            return up.firstOrNull { it === p.properties.combatPulse.getVictim() } ?: up.minByOrNull { cheb(it.location, p.location) }
        }

        /** The rift's portal in the region [p] stands in, found once a region. */
        private fun portal(f: Boss.Fight, p: Player): Scenery? {
            val known = room(f).portals; val id = p.location.regionId
            if (id !in known) {
                val x0 = (p.location.x shr 6) shl 6; val y0 = (p.location.y shr 6) shl 6
                known[id] = (0 until 64).firstNotNullOfOrNull { dx -> (0 until 64).firstNotNullOfOrNull { dy ->
                    RegionManager.getObject(x0 + dx, y0 + dy, p.location.z)?.takeIf { it.id == RiseOfTheSix.PORTAL } } }
            }
            return known[id]
        }

        override fun destination(p: Player, f: Boss.Fight, m: Int): Location? = when (m) {
            1 -> fight(f).let { x -> val marks = x.marks(); bind(x, p)?.takeIf { t -> marks.none { it.covers(t) } } ?: clear(p, marks) }
            2 -> foe(f, p)?.let { away(p, it, 5) }
            3 -> foe(f, p)?.let { beside(p, it) }
            4 -> portal(f, p)?.location
            else -> null
        }?.takeIf { it.x != p.location.x || it.y != p.location.y }

        override fun move(a: Agent, p: Player, f: Boss.Fight, m: Int): Boolean {
            val o = (if (m == 4) portal(f, p) else null) ?: return false
            val i = o.interaction.options.indexOfFirst { it != null && it.name.equals("enter", true) }
            if (i < 0) return false
            a.send(Packet.SceneryAction(p, i, o.id, o.location.x, o.location.y))
            return true
        }
    }

    // ---- kits (budget, mid and bis a boss; these two share one table until a read says a fight wants its own) ----

    private const val BGS = Items.BANDOS_GODSWORD_11696
    private const val ELYSIAN = 13742
    private val MAX_WORN = listOf(Tier90.HELM, Items.FIRE_CAPE_6570, Items.AMULET_OF_FURY_6585, Tier90.RAPIER, Tier90.CUIRASS, Tier90.OFF_RAPIER, Tier90.GREAVES,
        Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737)
    private fun stats(a: Int, s: Int, d: Int, h: Int, p: Int) = mapOf("Attack" to a, "Strength" to s, "Defence" to d, "Hitpoints" to h, "Prayer" to p, "Ranged" to 70, "Magic" to 70)
    private const val SUPPLIES = "a Bandos godsword for its special; one super attack, strength and defence, one super antipoison (the marauders poison)"

    val KITS: Map<String, Boss.Kit> = mapOf(
        "budget" to Boss.Kit("team_budget", false, Boss.WD, listOf(BGS), 100, PrayerType.ULTIMATE_STRENGTH, listOf(1, 1, 1, 6, 0, 0, 0, 1), 13, 3, Boss.BUDGET_MELEE,
            text = "A team fight's budget kit: 77 Attack, 82 Strength, 75 Defence, 80 Hitpoints, 43 Prayer; abyssal whip and rune defender, helm of " +
                "neitiznot, obsidian cape, amulet of glory, fighter torso, rune platelegs, rune gloves, climbing boots; $SUPPLIES, six prayer potions, " +
                "13 sharks, three karambwans; one slot free. Ultimate Strength is the boost.", stats = stats(77, 82, 75, 80, 43)),
        "mid" to Boss.Kit("team_mid", false, Boss.WD, listOf(BGS), 100, PrayerType.PIETY, listOf(1, 1, 1, 5, 3, 2, 0, 1), 9, 3, Boss.MID_MELEE,
            text = "A team fight's mid kit: 85 Attack, Strength, Defence and Hitpoints, 70 Prayer; abyssal whip and rune defender, helm of neitiznot, " +
                "fire cape, amulet of fury, Bandos chestplate and tassets, Barrows gloves, dragon boots; $SUPPLIES, five prayer potions, three " +
                "Saradomin brews, two super restores, nine sharks, three karambwans; one slot free. Piety is the boost.", stats = stats(85, 85, 85, 85, 70)),
        // the kit BossFightsTest's scripted teams win the King in
        "bis" to Boss.Kit("team_bis", false, listOf(Items.ABYSSAL_WHIP_4151, content.item.Defenders.AVERNIC), listOf(BGS), 100, PrayerType.PIETY, listOf(1, 1, 1, 5, 3, 2, 0, 1), 9, 3,
            listOf(16006, Items.FIRE_CAPE_6570, Items.AMULET_OF_FURY_6585, Items.ABYSSAL_WHIP_4151, 16007, content.item.Defenders.AVERNIC, 16008, Items.GLOVES_7462,
                Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737),
            text = "A team fight's best kit: 99 in every combat skill; abyssal whip and avernic defender, Torva full helm, platebody and platelegs, fire " +
                "cape, amulet of fury, Barrows gloves, dragon boots, berserker ring; $SUPPLIES, five prayer potions, three Saradomin brews, two super " +
                "restores, nine sharks, three karambwans; one slot free. Piety is the boost."),
        // the fights' own tier-90 rewards on a maxed team, three of it and a tank. The rapier: the King's
        // ranged stance is weak to stab, the brothers' defences are one bonus
        "max" to Boss.Kit("team_max", false, listOf(Tier90.RAPIER, Tier90.OFF_RAPIER), listOf(BGS), 100, PrayerType.PIETY, listOf(1, 1, 1, 5, 3, 2, 0, 1), 9, 3, MAX_WORN,
            text = "A team fight's max kit: 99 in every combat skill; a drygore rapier and its off-hand (a roll for each hand, split two to one), the malevolent " +
                "helm, cuirass and greaves, fire cape, amulet of fury, Barrows gloves, dragon boots, berserker ring; $SUPPLIES, five prayer potions, three " +
                "Saradomin brews, two super restores, nine sharks, three karambwans; one slot free. Piety is the boost."),
        "tank" to Boss.Kit("team_tank", false, listOf(Tier90.RAPIER, ELYSIAN), listOf(BGS), 100, PrayerType.PIETY, listOf(1, 1, 1, 5, 3, 2, 0, 1), 9, 3,
            MAX_WORN.map { if (it == Tier90.OFF_RAPIER) ELYSIAN else it },
            text = "A team fight's tank kit: the max kit with the Elysian spirit shield (a quarter off seven hits in ten) for the off-hand rapier."))

    // ---- the two fights ----

    /** A staged fight has no chamber in the world: its borders and door are counted from its instance's corner. */
    private val NOWHERE = ZoneBorders(0, 0, 63, 63)
    private val ORIGIN: Location = Location.create(0, 0, 0)

    val KING = Boss.General("kalphiteking", "the Kalphite King", "boss_kalphiteking", "", KalphiteKing.MELEE, List(SLOTS - 1) { KalphiteKing.MARAUDER },
        List(SLOTS - 1) { "Exiled Kalphite Marauder" }, NOWHERE, ORIGIN, listOf(true, true, true), true, KITS.getValue("bis"), KalphiteKing.MELEE..KalphiteKing.MARAUDER,
        "the Kalphite King (${KalphiteKing.HITPOINTS} hitpoints at 2009's attack speed, as many times more as the players attack faster; a melee, ranged or magic stance, each its own rotation of attacks, a rolled hit " +
            "halved by its protection prayer, bleeds and blasts through every prayer; green goo that holds a player until he impales them, unless the " +
            "rest of the team swings at him ${KalphiteKing.GOO_SWINGS} times first: the blow then turns on the one who drew him, whom only Protect from " +
            "Melee saves; orbs that burst round where each player stood; a dig that comes up through the ground round his target; a charge down a " +
            "lane; a green aura that heals him from the damage he takes and a red one from the damage he deals) and the Exiled Kalphite Marauders " +
            "he calls",
        hp = KalphiteKing.HITPOINTS, where = "lair under the desert", door = "tunnel from the hive", stage = King, kits = KITS)

    val SIX = Boss.General("six", "Rise of the Six", "boss_six", "", RiseOfTheSix.BROTHERS[0], RiseOfTheSix.BROTHERS.drop(1),
        RiseOfTheSix.BROTHERS.drop(1).map { RiseOfTheSix.name(it) }, NOWHERE, ORIGIN, listOf(true, true, true), true, KITS.getValue("bis"),
        RiseOfTheSix.BROTHERS.min()..RiseOfTheSix.BROTHERS.max(),
        "the six Barrows brothers' shadows (${RiseOfTheSix.HITPOINTS} hitpoints each at 2009's attack speed, as many times more as the players attack faster: ${RiseOfTheSix.BROTHERS.joinToString { RiseOfTheSix.name(it) }}, in that " +
            "order; three either side of a rift, a portal the one way across, each fought from his own side until no player stands on it; a kill " +
            "heals the others and the fallen rise again at half after ${RiseOfTheSix.REVIVE_TICKS} ticks without one; every " +
            "${RiseOfTheSix.SPECIAL_EVERY} ticks a brother's special: Karil's dash and the cloud he leaves, Torag's pin until the others deal him ${RiseOfTheSix.PIN_BREAK} (by the same speed), none of which he feels, " +
            "Dharok's soak and swing back, Verac's soul bind or his following shadow, Guthan's spear until its player reaches him, Ahrim's flight " +
            "and pits, a spin, a meteor smash, an energy blast; the third kill pulls everyone into the shadow realm, where every attack lands and the brothers' do double but for Karil's cloud)",
        kings = RiseOfTheSix.BROTHERS.size, hp = RiseOfTheSix.HITPOINTS, where = "arena under the Barrows", door = "well", stage = Six, kits = KITS)

    val GENERALS = listOf(KING, SIX)
    /** The Group Finder's keys for the two (content.system.groupfinder.Activities). */
    private val FINDER = mapOf("kk" to KING, "rots" to SIX)
    /** A fight by its key here or in the Group Finder. */
    fun general(key: String): Boss.General? = GENERALS.firstOrNull { it.key == key } ?: FINDER[key]

    val LAYOUT: Boss.Layout by lazy { Boss.Layout(SPACE, true, pvm = true, five = true, trip = true, seat = true, more = GENERALS, team = true) }

    val tasks: List<Episodes.Task> by lazy { GENERALS.map { g -> Episodes.Task(g.task,
        "${g.title.replaceFirstChar { it.uppercase() }} as a team's fight (env_reset's room: its players an instance): ${g.doc}. Each seat " +
            "comes in from outside, in env_reset's boss_kit (budget, mid, bis, max; default bis: ${g.kit.text}), with no familiar " +
            "unless env_reset names one. Ends for every seat in the fight at the kill (success) or when the fight is $BUDGET ticks old; for one seat " +
            "at its death or its leave: its next episode joins the fight as it stands, in a new kit (the Six: one life, a seat that died there waits outside, every head shut, until the fight ends, and the team enters the next together). Pays ${Boss.KILL} for the kill, ${Boss.DAMAGE} x the " +
            "fall in the share of hitpoints the kill still needs (the team's damage; a heal or a brother risen again takes it back), ${Boss.DEATH} for " +
            "dying, ${Boss.SUPPLY} a piece of food or dose used, ${"%.4f".format(Boss.TIME)} a tick, and a death or a leave the way back in ($LEG ticks at " +
            "${"%.4f".format(Boss.HOUR_TICK)}). The space is `$SPACE`.",
        g.stage!!.outside, 16, BUDGET, g.kit.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SPACE) } }

    init { BossHits.listeners += BossHitListener { npc, p, style, damage, delay, most -> Boss.struck(npc, p, style, damage, delay, most) } }

    /** [p] out of whichever fight holds it. */
    fun clear(p: Player) { for (g in GENERALS) g.stage!!.leave(p) }
}
