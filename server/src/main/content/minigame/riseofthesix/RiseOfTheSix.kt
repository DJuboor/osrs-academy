package content.minigame.riseofthesix

import content.boss.BossHits
import content.boss.Mark
import content.boss.hitpoints
import content.boss.sameTeam
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.combat.graves.GraveController
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.NPCConfigParser
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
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
import kotlin.math.min

/**
 * Rise of the Six (RuneScape, 2013), in 2009 combat: the six Barrows brothers' shadows, fought by a team below the
 * Barrows. A well among the huts (one Barrows totem an instance) drops the team into its own dungeon ([Dungeon], 2013's:
 * a corridor of rooms laid out anew each instance, its pressure pads the way through a barrier into the arena, west or
 * east), and the arena is a cave split by a rift (map square 7716, the Corporeal Beast's cave), a shadow portal in its
 * middle the one way across, three brothers either side: which three stand west changes from day to day, as 2013's did
 * ([west]), and the team is told as the fight begins, five ticks after its first player comes through. Every id is new
 * in server/tools/cache RiseOfTheSix.kt or 530's own.
 *
 * The numbers are the Kalphite King's scale (content.boss.kalphiteking): a hit is 2013's or 2014's over 82 (a player in
 * Torva had 8,160 life points then, 99 here), how often one lands is that player's chance to be hit then ([ACCURACY]),
 * and a brother's hitpoints are a hundredth at 2009's attack speed, as many times more where players attack faster
 * ([Fight.speed]).
 *
 * The rules: 500 hitpoints each, hits of up to 16 (melee, every 5 ticks), 10 (Ahrim's magic every 5 and Karil's bolts
 * every 4), Dharok's rising as he falls, half through the right protection prayer. A brother is fought
 * from his own side of the rift (anyone may, once no player stands on his side). Each kill heals the others 25; 50
 * ticks without a kill and the fallen rise again at half. Every [SPECIAL_EVERY] ticks a brother does a special (2013's
 * launch week), on his odd turns his own:
 * - Karil's shadow dash: a cloud where he stood bursts in its 9x9, for 97 at its middle and 58 at its edge, and he steps
 *   out beside his target;
 * - Torag's hammerhead: a player held and pummelled until the others deal him [PIN_BREAK], none of which he feels;
 * - Dharok's "Give me everything": 17 ticks soaking every hit, then all of it swung back, half through prayer;
 * - Verac's soul bind (prayer drained off the marked tile) or his deathcopter (his shadow follows a player and lands for
 *   [COPTER] where they stood);
 * - Guthan's spear in the farthest player on his side: 6 a tick till they reach him, 12 as it comes out;
 * - Ahrim takes flight (immune to melee, half damage from magic) and opens shadow pits under his side (up to 12);
 * and on his even turns one he shares: the spin (Dharok, Torag, Guthan: up to 30 a tick beside him for 10 ticks), the
 * meteor smash (Dharok, Torag, Verac: a leap onto a player's tile, up to 36 in its 5x5) or the energy blast (Ahrim,
 * Karil: up to 18 a tick within 3 for 6 ticks).
 * With the third kill the team is pulled into the shadow realm (7717, the cave unlit) for [REALM_TICKS]: there every
 * attack lands, and the brothers' do double but for Karil's cloud ([REALM_POWER]). The sixth kill leaves the chest;
 * opening it rolls four times, gives 1-2 unstable malevolent
 * energy (content.item.tier90: a Barrows totem settles it) and drops the player into the collapsing
 * tunnel (7718), purple gas behind them up to 12 a tick, the rope out [TUNNEL_TICKS] away. Dying, logging out or
 * teleporting in the tunnel loses the loot, the death itself safe. A death in the arena is an ordinary death: the
 * player wakes where they respawn, and their grave stands in the dungeon's graveyard (content.boss.graveOutside), as
 * 2013's, which the well's Enter-graveyard reaches without a totem while the team's instance lasts. When the instance
 * ends, its graves move to the well with their time and items ([Fight.end]), as 2013's first patch put them "right
 * outside the original Barrows entrance", and one saved while it lasts is saved by the well (content.boss.graveSaved).
 * An RL seat's arena ([open]) has no dungeon and takes its deaths safe. Logging out puts the player by the well, and
 * an instance ends once nobody is in it, arena or dungeon.
 * A team (one clan chat, or mutual friends) shares its instance; another team pays its own totem, which the Barrows
 * chest gives (content.minigame.barrows.RewardChest).
 */
object RiseOfTheSix {
    const val AHRIM = 8810
    const val DHAROK = 8811
    const val GUTHAN = 8812
    const val KARIL = 8813
    const val TORAG = 8814
    const val VERAC = 8815
    @JvmField val BROTHERS = intArrayOf(AHRIM, DHAROK, GUTHAN, KARIL, TORAG, VERAC)
    private val CLASSIC = mapOf(AHRIM to 2025, DHAROK to 2026, GUTHAN to 2027, KARIL to 2028, TORAG to 2029, VERAC to 2030)

    /** The well among the Barrows huts, 2013's own ("Well": Jump-in), where the water pump stood. */
    const val WELL = 58905
    const val PORTAL = 44811
    const val CHEST = 44812
    const val ROPE = 44813
    const val GAS = 44814
    // the shadow and the specials' effects: 2013's own spots where its were models, converted (tools/cache Effects2013.kt)
    const val SHADOW = 2280
    private const val SHADOW_TILE = 2281
    private const val SURGE = 2279 // Karil's dash, Ahrim's flight
    private const val GIVE_ME_EVERYTHING = 2282
    private const val SPEAR = 2283
    private const val SPIN = 2284
    private const val BIND_MARK = 2285
    private const val PIT = 2286
    private const val BLAST = 2287

    /** The entry fee: a Barrows totem. */
    const val TOTEM = content.item.tier90.Tier90.TOTEM
    /** The fight's own rare rewards, rolled beside the common table: 2013's level 90 kiteshields. */
    @JvmField val REWARDS = content.item.tier90.Tier90.KITESHIELDS

    /** At 2009's attack speed, as [KILL_HEAL] and [PIN_BREAK] are ([Fight.scaled]). */
    const val HITPOINTS = 500
    /**
     * Each brother's swing (the game's cache of 3 December 2013: 1,296 for the four with melee every 5 ticks, 864 for
     * Ahrim's magic and Karil's bolts every 2), whatever the 2009 formula makes of his levels.
     */
    @JvmField val MAX_HIT = mapOf(AHRIM to 10, DHAROK to 16, GUTHAN to 16, KARIL to 10, TORAG to 16, VERAC to 16)
    /** Dharok's at his last hitpoint: 5,500 (his infobox of 2014-08-18), his swing rising to it as he falls. */
    const val DHAROK_LAST = 67
    /**
     * Each brother's attack bonus on his level [OFFENCE], by the King's rule (KalphiteKing.ACCURACY; the cache's rating of
     * 2,458 is 2.5 F(90)): a 99 in Torva with Piety
     * is hit by 65% of the melee brothers' swings, 89% of Ahrim's spells and 47% of Karil's bolts, as in 2013.
     */
    @JvmField val ACCURACY = mapOf(AHRIM to 311, DHAROK to 703, GUTHAN to 703, KARIL to 440, TORAG to 703, VERAC to 703)
    /**
     * Ticks between swings: 2013's, but Ahrim's and Karil's are 530's own brothers' (5 and 4). 2013's every 2 was paced
     * for 2013's healing (soul split and the like), and the wiki has their two swings together below one melee brother's.
     */
    @JvmField val SPEED = mapOf(AHRIM to 5, DHAROK to 5, GUTHAN to 5, KARIL to 4, TORAG to 5, VERAC to 5)
    /**
     * Each brother's swing: his 530 namesake's, but Torag's and Verac's, whose 2013 weapons (one double-headed hammer, a
     * long spiked flail) are held in both hands: the granite maul's smash and the Tzhaar-ket-om's (tools/cache's
     * RiseOfTheSix.kt lays them over those weapons), both blocking as the maul.
     */
    @JvmField val ATTACK_ANIM = mapOf(AHRIM to 1162, DHAROK to 2066, GUTHAN to 2080, KARIL to 2075, TORAG to 1665, VERAC to 2661)
    private val BLOCK_ANIM = mapOf(TORAG to 1666, VERAC to 1666)
    /** 2013's levels (the strategy page: level 90 offence, level 80 defence): levels mean the same in both games. */
    const val OFFENCE = 90
    const val DEFENCE = 80
    /** A kill heals the others 2013's 5%. */
    const val KILL_HEAL = HITPOINTS / 20
    /**
     * Each brother's defence bonus in every style: 2013's shadows have one affinity to all styles (the wiki: 40 each), not
     * the Barrows armour 530's brothers wear (melee 220-260, magic -11).
     */
    const val DEFENCE_BONUS = 100
    const val REVIVE_TICKS = 50
    const val SPECIAL_EVERY = 12
    const val REALM_TICKS = 25
    const val TUNNEL_TICKS = 50
    const val GAS_MAX = 12
    /** Ahrim's pits: up to 500 every few ticks while stood in (2014-04-17); ours burst once, so two pulses' worth. */
    const val PIT_MAX = 12
    /**
     * Karil's shadow dash: the cloud's burst, 8,000 up close and 4,800 at the least (2014-04-17), by the distance from its
     * middle to its edge, [DASH_REACH] tiles out. It "explodes after a few ticks": [DASH_TICKS] leaves two to see it and
     * three to run clear from the middle.
     */
    const val DASH_MAX = 97
    const val DASH_MIN = 58
    const val DASH_REACH = 4
    const val DASH_TICKS = 5
    /**
     * Torag's hammerhead: how long it can hold, the pummelling meanwhile (2013's 250 a hit, every 2 ticks), and the damage
     * that makes him let go ("a set amount", 2014-04-17; about 3,000 by the wiki since), none of it off his hitpoints.
     */
    const val PIN_TICKS = 20
    const val PUMMEL = 3
    const val PIN_BREAK = 30
    /** Verac's deathcopter: 3,000 (the wiki's infobox now). */
    const val COPTER = 36
    /** Verac's soul bind: how long, and the prayer it drains a tick off the marked tile. */
    const val BIND_TICKS = 10
    const val BIND_DRAIN = 5
    /** Guthan's spear: 2013's 500 a tick till the player reaches him, 1,000 as it comes out. */
    const val SPEAR_TICKS = 15
    const val SPEAR_TICK = 6
    const val SPEAR_OUT = 12
    /** The spin (Dharok, Torag, Guthan): 2013's 2,000-2,500 a tick beside him. */
    const val SPIN_TICKS = 10
    const val SPIN_MAX = 30
    /** The meteor smash (Dharok, Torag, Verac): up to 3,000 in a 5x5. */
    const val METEOR_MAX = 36
    /** The energy blast (Ahrim, Karil): 1,500 a tick within 3. */
    const val BLAST_TICKS = 6
    const val BLAST_MAX = 18
    const val BLAST_REACH = 3
    /** In the shadow realm all they do but Karil's cloud is doubled (2014-11-26). */
    const val REALM_POWER = 2
    const val ROLLS = 4

    /** Above, by the well. */
    @JvmField val OUTSIDE: Location = Location.create(3541, 3307, 0)
    private const val BASE_X = 1920
    private const val BASE_Y = 2304
    private const val REALM_DY = 64
    private const val RIFT_X = 42
    /** The chasm down the middle (local x), all blocked: nothing of the fight lands in it. */
    private val CHASM = 41..44
    /** Where the portal puts one down on each side of the chasm, on its row. */
    private const val WEST_LANDING = 40
    private const val EAST_LANDING = 45
    /** The shadow portal's row across the rift. */
    private const val PORTAL_Y = 31
    private val COPY = ZoneBorders(1920, 2304, 1984, 2432)
    /** The three places either side of the rift, north to south. */
    private val WEST_SPAWNS = listOf(36 to 36, 35 to 30, 36 to 24)
    private val EAST_SPAWNS = listOf(49 to 36, 49 to 30, 48 to 24)
    /** Launch day's sides. */
    @JvmField val LAUNCH_WEST = listOf(AHRIM, DHAROK, GUTHAN)
    private val ARRIVE = listOf(33 to 30, 52 to 30)
    private val CHEST_AT = 37 to 31
    /** The tunnel (7718): where the chest drops a player, and the gas's way after them to the rope. */
    private const val TUNNEL_REGION = 7718
    private val TUNNEL_START = 20 to 30
    private val GAS_PATH = listOf(20 to 30, 26 to 30, 32 to 30, 39 to 29, 39 to 24, 39 to 19, 32 to 18, 25 to 18, 23 to 13, 23 to 8, 28 to 5, 35 to 5, 42 to 5)

    private const val ATTR_FIGHT = "riseofthesix:fight"
    /** A dev world's lever (setup's attributes): while a player has it, every special, by brother (ahrim, ..., verac) or "realm". */
    const val ATTR_NEXT = "riseofthesix:next"
    private const val LOGOUT = "riseofthesix"
    const val KC = "/save:riseofthesix:kc"

    private val fights = ArrayList<Fight>()

    @JvmStatic fun fight(player: Player): Fight? = getAttribute<Fight?>(player, ATTR_FIGHT, null)

    /** The three brothers west of the rift on game day [day] (platform.scaling.TimeGates), north to south: a day's own shuffle. */
    @JvmStatic fun west(day: Long = platform.scaling.TimeGates.day()): List<Int> = BROTHERS.toMutableList().apply { shuffle(java.util.Random(day)) }.take(3)

    fun name(id: Int): String = when (id) { AHRIM -> "Ahrim"; DHAROK -> "Dharok"; GUTHAN -> "Guthan"; KARIL -> "Karil"; TORAG -> "Torag"; else -> "Verac" }

    /** One team's instance: its dungeon (none for an RL seat), the arena and its shadow copy, later the tunnel. */
    class Fight(val base: Location, val regionIds: Set<Int>, val private: Boolean = false, val dungeon: Dungeon? = null) {
        /** How many times as fast as in 2009 its players attack: the world's, or the seats' own as an RL set has it. */
        var speed = 1.0
        /** [n] of a brother's hitpoints at 2009's attack speed, at [speed]. */
        fun scaled(n: Int) = hitpoints(n, speed)
        /** Who is in the arena. */
        val players = LinkedHashSet<Player>()
        /** Who is in the dungeon (the corridor or the graveyard), not in the arena. */
        val below = LinkedHashSet<Player>()
        val alive = LinkedHashMap<Int, NPC>()
        val dead = LinkedHashSet<Int>()
        var lastKill = GameWorld.ticks
        /** The three west of the rift, north to south (the day's, [west]); the other three stand east. Set before [begin]. */
        var west: List<Int> = RiseOfTheSix.west()
        var started = false
        var over = false
        private var released = false
        var kills = 0
        var nextSpecial = GameWorld.ticks + SPECIAL_EVERY
        private var rotation = 0
        var realmEnds = 0
        var realmDone = false
        var flightEnds = 0
        var soakEnds = 0
        var soaked = 0
        var pinned: Player? = null
        var pinEnds = 0
        /** The damage on Torag since he pinned, toward [PIN_BREAK]. */
        var pinDealt = 0
        /** Each brother's specials so far: odd turns his own, even ones shared. */
        private val turns = HashMap<Int, Int>()
        /** Verac's soul bind: whose, the tile that saves their prayer, till when. */
        var bound: Player? = null
        var bindTile: Location? = null
        var bindEnds = 0
        /** Guthan's spear: in whom, till when. */
        var speared: Player? = null
        var spearEnds = 0
        var chest: Scenery? = null
        val loot = HashMap<Player, List<Item>>()
        var tunnel: Tunnel? = null
        /** The marked tiles still to burst (or burning): what a player steps off. */
        val hazards = ArrayList<Hazard>()
        /** Whom Verac's shadow follows, till when: they keep moving. */
        var followed: Player? = null
        var followEnds = 0

        /** Marked tiles: they hurt whoever is within [radius] of one at [at] (or every tick until [until]), up to [max]; [landed] when they land. */
        class Hazard(val by: NPC, val tiles: List<Location>, val at: Int, val until: Int, val max: Int, val damage: (Player) -> Int, val gfx: Boolean, val radius: Int = 0, val spot: Int = SHADOW_TILE, val landed: () -> Unit = {})

        fun local(x: Int, y: Int, realm: Boolean = inRealm()): Location = base.transform(x, y + if (realm) REALM_DY else 0, 0)
        fun inRealm() = GameWorld.ticks < realmEnds
        /** What a brother's damage is multiplied by now. */
        private fun power() = if (inRealm()) REALM_POWER else 1
        fun inFight(e: Entity) = e.location.regionId in regionIds
        /** Where a death in the arena leaves its grave: the graveyard; by the well for a fight without one. */
        fun graveAt(): Location = dungeon?.grave ?: OUTSIDE
        fun westOf(l: Location) = l.x - base.x < RIFT_X
        fun side(e: Entity) = westOf(e.location)

        /** Into the arena: west of the rift or east ([west]; by turns when null). The brothers rise five ticks after the first. */
        fun join(player: Player, west: Boolean? = null) {
            if (!started) speed = platform.scaling.Scaling.attackSpeed(player)
            below.remove(player)
            players += player
            setAttribute(player, ATTR_FIGHT, this)
            registerLogoutListener(player, LOGOUT) { p -> leave(p); p.location = OUTSIDE }
            val (x, y) = ARRIVE[when (west) { true -> 0; false -> 1; null -> (players.size - 1) % 2 }]
            teleport(player, local(x, y))
            if (!private && !rising) { rising = true; runWorldTask(5) { if (!over && !started) begin() } }
        }

        private var rising = false

        /** Down into the dungeon: the rope's room at the corridor's start, or the graveyard. */
        fun descend(player: Player, graveyard: Boolean) {
            val d = dungeon ?: return
            players.remove(player)
            below += player
            setAttribute(player, ATTR_FIGHT, this)
            registerLogoutListener(player, LOGOUT) { p -> leave(p); p.location = OUTSIDE }
            teleport(player, if (graveyard) d.graveyardArrival else d.start)
        }

        /** The dungeon's tick: a player on a pressure pad goes through its barrier; whoever left the dungeon is let go. */
        fun belowTick() {
            val d = dungeon ?: return
            below.removeAll { p -> (!p.isActive || !d.inside(p.location)).also { if (it && fight(p) === this && p !in players) { removeAttribute(p, ATTR_FIGHT); clearLogoutListener(p, LOGOUT) } } }
            for (p in below.toList()) d.pads[p.location]?.let { west ->
                sendMessage(p, "The barrier lets you through as the pad sinks under you.")
                join(p, west)
            }
            if (players.isEmpty() && below.isEmpty() && tunnel == null) end()
        }

        fun leave(player: Player) {
            below.remove(player)
            players.remove(player)
            loot.remove(player)
            tunnel?.players?.remove(player)
            if (pinned === player) pinned = null
            if (bound === player) bound = null
            if (speared === player) speared = null
            if (fight(player) === this) { removeAttribute(player, ATTR_FIGHT); clearLogoutListener(player, LOGOUT) }
            if (players.isEmpty() && below.isEmpty()) end()
        }

        fun begin() {
            started = true
            for (id in BROTHERS) rise(id, scaled(HITPOINTS))
            val east = BROTHERS.filter { it !in west }
            say("<col=8040c0>${west.joinToString(", ", transform = ::name)} rise west of the rift; ${east.joinToString(", ", transform = ::name)} east.</col>")
            lastKill = GameWorld.ticks
            nextSpecial = GameWorld.ticks + SPECIAL_EVERY // the first special a fight's length in, however long the team took to come down
            GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean { tick(); return over && tunnel == null }
            })
        }

        private fun rise(id: Int, hp: Int) {
            val (x, y) = if (id in west) WEST_SPAWNS[west.indexOf(id)] else EAST_SPAWNS[BROTHERS.filter { it !in west }.indexOf(id)]
            val n = Shadow(id, local(x, y), this)
            n.isRespawn = false
            n.isWalks = true
            n.walkRadius = 4
            setAttribute(n, ATTR_FIGHT, this)
            n.init()
            hitpoints(n, scaled(HITPOINTS), hp)
            n.graphics(Graphics(SHADOW))
            alive[id] = n
            dead.remove(id)
        }

        fun tick() {
            tunnel?.tick()
            if (over) return
            val now = GameWorld.ticks
            players.removeAll { p -> (!p.isActive || !inFight(p)).also { if (it && fight(p) === this && tunnel?.players?.contains(p) != true && p !in below) { removeAttribute(p, ATTR_FIGHT); clearLogoutListener(p, LOGOUT) } } }
            if (players.isEmpty() && below.isEmpty() && tunnel == null) { end(); return }
            if (alive.isEmpty()) return
            if (realmEnds != 0 && now == realmEnds) shift(false)
            hazards.removeAll { h -> hazard(h, now) }
            pinned?.let { p -> if (now >= pinEnds) unpin(p) }
            soulBindTick(now)
            spearTick(now)
            if (soakEnds != 0 && now >= soakEnds) dharokSwings()
            if (dead.isNotEmpty() && now - lastKill >= REVIVE_TICKS) {
                for (id in dead.toList()) rise(id, scaled(HITPOINTS) / 2)
                lastKill = now
                for (p in players) sendMessage(p, "<col=8040c0>No one has fallen for too long: the fallen brothers rise again!</col>")
            }
            for ((_, n) in alive) if (!n.inCombat()) targetFor(n)?.let { n.attack(it) }
            if (now >= nextSpecial) {
                nextSpecial = now + SPECIAL_EVERY
                special(next())
            }
        }

        /** A brother's target: the nearest player on his side, else the nearest. */
        fun targetFor(n: NPC): Player? {
            val near = players.filter { inFight(it) && tunnel?.players?.contains(it) != true }
            return (near.filter { side(it) == side(n) }.ifEmpty { near }).minByOrNull { it.location.getDistance(n.location) }
        }

        /** Whether [attacker] may fight [n] now: from his side, unless no player stands there. */
        fun reachable(n: NPC, attacker: Player): Boolean = side(attacker) == side(n) || players.none { side(it) == side(n) }

        private fun next(): String {
            for (p in players) {
                val forced = getAttribute<String?>(p, ATTR_NEXT, null) ?: continue
                return forced.lowercase()
            }
            val ids = alive.keys.toList()
            return name(ids[rotation++ % ids.size]).lowercase()
        }

        /**
         * A brother's special: on his odd turns his own, on his even ones what he shares with others (2013's launch week:
         * Dharok and Torag spin and smash by turns, Guthan spins, Verac smashes, Ahrim and Karil blast).
         */
        fun special(what: String) {
            if (what == "realm") { shift(true); return }
            val id = BROTHERS.firstOrNull { name(it).equals(what, true) } ?: return
            val n = alive[id] ?: return
            val target = targetFor(n) ?: return
            val turn = turns.merge(id, 1, Int::plus)!!
            if (turn % 2 == 1) {
                when (id) {
                    KARIL -> karil(n, target)
                    TORAG -> torag(n, target)
                    DHAROK -> dharok(n)
                    VERAC -> if (turn % 4 == 1) soulBind(n, target) else verac(n, target)
                    GUTHAN -> guthan(n)
                    AHRIM -> ahrim(n)
                }
            } else {
                when (id) {
                    GUTHAN -> spin(n)
                    VERAC -> meteor(n, target)
                    DHAROK, TORAG -> if (turn % 4 == 0) meteor(n, target) else spin(n)
                    else -> blast(n)
                }
            }
        }

        private fun say(msg: String) { for (p in players) sendMessage(p, msg) }

        /** Karil's shadow dash: a cloud where he stood bursts in its 9x9, for [DASH_MAX] down to [DASH_MIN] at its edge, and he steps out beside [p]. */
        fun karil(n: NPC, p: Player) {
            val from = n.location
            n.animate(Animation(ATTACK_ANIM.getValue(KARIL), Priority.HIGH))
            sendGraphics(Graphics(SURGE), from)
            hazards += Hazard(n, listOf(from), GameWorld.ticks + DASH_TICKS, 0, DASH_MAX, { q -> DASH_MAX - (DASH_MAX - DASH_MIN) * max(abs(q.location.x - from.x), abs(q.location.y - from.y)) / DASH_REACH }, true, radius = DASH_REACH)
            val beside = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).map { (dx, dy) -> p.location.transform(dx, dy, 0) }
                .firstOrNull { RegionManager.isTeleportPermitted(it) && westOf(it) == side(n) && it.x - base.x !in CHASM }
            if (beside != null) teleport(n, beside)
            say("<col=8040c0>Karil dashes through the shadows, leaving a cloud behind him!</col>")
        }

        /** Torag's hammerhead: [p] held and pummelled until the others deal him [PIN_BREAK] (or [PIN_TICKS] pass). */
        fun torag(n: NPC, p: Player) {
            n.animate(Animation(ATTACK_ANIM.getValue(TORAG), Priority.HIGH))
            stun(p, PIN_TICKS, false)
            pinned = p
            pinEnds = GameWorld.ticks + PIN_TICKS
            pinDealt = 0
            for (i in 1..PIN_TICKS / 2) runWorldTask(i * 2) {
                if (over || pinned !== p || alive[TORAG] !== n) return@runWorldTask
                BossHits.strike(n, p, CombatStyle.MELEE, PUMMEL * power(), 0, PUMMEL * power())
            }
            say("<col=8040c0>Torag pins ${p.username} beneath his hammer! Hit him hard to free them.</col>")
        }

        private fun unpin(p: Player) {
            pinned = null
            p.locks.unlockMovement()
            sendMessage(p, "You struggle free of Torag's hammer.")
        }

        /** Dharok's "Give me everything": for 17 ticks every hit on him is soaked, then swung back at his target, half through prayer. */
        fun dharok(n: NPC) {
            soakEnds = GameWorld.ticks + 17
            soaked = 0
            n.graphics(Graphics(GIVE_ME_EVERYTHING))
            say("<col=8040c0>Dharok roars: \"Give me everything!\"</col>")
        }

        private fun dharokSwings() {
            soakEnds = 0
            val n = alive[DHAROK] ?: return
            val p = targetFor(n) ?: return
            n.animate(Animation(ATTACK_ANIM.getValue(DHAROK), Priority.HIGH))
            if (soaked > 0) BossHits.strike(n, p, CombatStyle.MELEE, if (p.prayer.get(PrayerType.PROTECT_FROM_MELEE)) soaked / 2 else soaked, 1, soaked)
            say("<col=8040c0>Dharok swings back all $soaked damage he soaked!</col>")
            soaked = 0
        }

        /** Verac's deathcopter: his shadow follows [p] for 6 ticks, then lands where they stood two ticks before. */
        fun verac(n: NPC, p: Player) {
            n.animate(Animation(ATTACK_ANIM.getValue(VERAC), Priority.HIGH))
            val trail = ArrayList<Location>()
            followed = p
            followEnds = GameWorld.ticks + 7
            sendMessage(p, "<col=8040c0>Verac's shadow follows you! Keep moving.</col>")
            for (t in 0 until 6) runWorldTask(t) {
                if (over) return@runWorldTask
                trail += p.location
                sendGraphics(Graphics(SHADOW_TILE), p.location)
            }
            runWorldTask(7) {
                if (over || trail.size < 3) return@runWorldTask
                hazards += Hazard(n, listOf(trail[trail.size - 3]), GameWorld.ticks, 0, COPTER * power(), { COPTER * power() }, false, radius = 1)
            }
        }

        /** Verac's soul bind: [p]'s prayer drains [BIND_DRAIN] a tick for [BIND_TICKS] unless they stand on the marked tile. */
        fun soulBind(n: NPC, p: Player) {
            n.animate(Animation(ATTACK_ANIM.getValue(VERAC), Priority.HIGH))
            val tile = (1..20).map { p.location.transform(RandomFunction.random(-3, 4), RandomFunction.random(-3, 4), 0) }
                .firstOrNull { it != p.location && RegionManager.isTeleportPermitted(it) && westOf(it) == side(p) && it.x - base.x !in CHASM } ?: p.location
            bound = p
            bindTile = tile
            bindEnds = GameWorld.ticks + BIND_TICKS
            sendMessage(p, "<col=8040c0>Verac binds your soul! Stand on the marked ground or lose your prayer.</col>")
        }

        private fun soulBindTick(now: Int) {
            val p = bound ?: return
            val tile = bindTile ?: return
            if (now >= bindEnds || p !in players) { bound = null; bindTile = null; return }
            if (now % 2 == 0) sendGraphics(Graphics(BIND_MARK), tile)
            if (p.location != tile) p.skills.decrementPrayerPoints(BIND_DRAIN.toDouble())
        }

        /** Guthan's spear: thrown at the farthest player on his side, [SPEAR_TICK] a tick till they reach him, then ripped out for [SPEAR_OUT]. */
        fun guthan(n: NPC) {
            val p = players.filter { side(it) == side(n) && inFight(it) }.maxByOrNull { it.location.getDistance(n.location) } ?: return
            n.animate(Animation(ATTACK_ANIM.getValue(GUTHAN), Priority.HIGH))
            Projectile.ranged(n, p, SPEAR, 41, 36, 30, 15).send()
            speared = p
            spearEnds = GameWorld.ticks + SPEAR_TICKS
            sendMessage(p, "<col=8040c0>Guthan's spear pierces you! Get to him to pull it free.</col>")
        }

        private fun spearTick(now: Int) {
            val p = speared ?: return
            val n = alive[GUTHAN]
            if (n == null || p !in players || now >= spearEnds) { speared = null; return }
            if (max(abs(p.location.x - n.location.x), abs(p.location.y - n.location.y)) <= 1) {
                BossHits.strike(n, p, null, SPEAR_OUT * power(), 0, SPEAR_OUT * power())
                sendMessage(p, "You rip Guthan's spear out.")
                speared = null
                return
            }
            BossHits.strike(n, p, null, SPEAR_TICK * power(), 0, SPEAR_TICK * power())
        }

        /** Ahrim's flight: 12 ticks above melee's reach, and shadow pits round everyone on his side. */
        fun ahrim(n: NPC) {
            val x = power()
            n.animate(Animation(ATTACK_ANIM.getValue(AHRIM), Priority.HIGH))
            n.graphics(Graphics(SURGE))
            flightEnds = GameWorld.ticks + 12
            val tiles = players.filter { side(it) == side(n) }.flatMap { p -> listOf(p.location) + (1..2).map { p.location.transform(RandomFunction.random(-2, 3), RandomFunction.random(-2, 3), 0) } }
                .filter { westOf(it) == side(n) && it.x - base.x !in CHASM }
            hazards += Hazard(n, tiles, GameWorld.ticks + 3, 0, PIT_MAX * x, { RandomFunction.random(PIT_MAX / 2 * x, PIT_MAX * x + 1) }, true, spot = PIT)
            say("<col=8040c0>Ahrim rises into the air, and shadow pits open below!</col>")
        }

        /** The spin: rooted for [SPIN_TICKS], his weapon sweeping everyone beside him for up to [SPIN_MAX] a tick. */
        fun spin(n: NPC) {
            val x = power()
            n.animate(Animation(ATTACK_ANIM.getValue(n.id), Priority.HIGH))
            n.graphics(Graphics(SPIN))
            n.locks.lockMovement(SPIN_TICKS + 2)
            n.properties.combatPulse.delayNextAttack(SPIN_TICKS + 2)
            hazards += Hazard(n, listOf(n.location), GameWorld.ticks + 2, GameWorld.ticks + 2 + SPIN_TICKS, SPIN_MAX * x, { RandomFunction.random(SPIN_MAX * 4 / 5 * x, SPIN_MAX * x + 1) }, true, radius = 1)
            say("<col=8040c0>${name(n.id)} begins to spin! Stand clear of him.</col>")
        }

        /** The meteor smash: a leap onto where [p] stood, crushing its 5x5 for up to [METEOR_MAX]. */
        fun meteor(n: NPC, p: Player) {
            val x = power()
            val at = p.location
            n.animate(Animation(ATTACK_ANIM.getValue(n.id), Priority.HIGH))
            n.graphics(Graphics(SHADOW))
            hazards += Hazard(n, listOf(at), GameWorld.ticks + 4, 0, METEOR_MAX * x, { RandomFunction.random(METEOR_MAX / 2 * x, METEOR_MAX * x + 1) }, true, radius = 2) {
                if (alive[n.id] === n && RegionManager.isTeleportPermitted(at)) teleport(n, at)
            }
            say("<col=8040c0>${name(n.id)} leaps high into the air!</col>")
        }

        /** The energy blast: Ahrim or Karil spins out shadow, up to [BLAST_MAX] a tick to everyone within [BLAST_REACH]. */
        fun blast(n: NPC) {
            val x = power()
            n.animate(Animation(ATTACK_ANIM.getValue(n.id), Priority.HIGH))
            n.graphics(Graphics(BLAST))
            n.locks.lockMovement(BLAST_TICKS + 2)
            n.properties.combatPulse.delayNextAttack(BLAST_TICKS + 2)
            hazards += Hazard(n, listOf(n.location), GameWorld.ticks + 2, GameWorld.ticks + 2 + BLAST_TICKS, BLAST_MAX * x, { RandomFunction.random(BLAST_MAX * 2 / 3 * x, BLAST_MAX * x + 1) }, true, radius = BLAST_REACH)
            say("<col=8040c0>${name(n.id)} gathers a blast of shadow energy!</col>")
        }

        /** Every danger on the floor now: each hazard's tiles, and where Verac's shadow will land on whom it follows. */
        fun marks(): List<Mark> {
            val now = GameWorld.ticks
            val all = hazards.flatMap { h -> h.tiles.map { Mark(it, h.radius, if (now < h.at) h.at else now + 1, h.max) } }
            val f = followed
            return if (f != null && now < followEnds) all + Mark(f.location, 1, followEnds, COPTER * power()) else all
        }

        /** Whether [p] cannot move now: Torag's hammer, or a stun. */
        fun held(p: Player): Boolean = pinned === p || p.locks.isMovementLocked

        /** Whether hitting [n] now by [style] does nothing or helps him: Dharok soaking, Ahrim in flight against melee. */
        fun shielded(n: NPC, style: CombatStyle = CombatStyle.MELEE): Boolean =
            (n.id == DHAROK && soakEnds != 0) || (n.id == AHRIM && GameWorld.ticks < flightEnds && style == CombatStyle.MELEE)

        /** One hazard's tick; true once it is spent. */
        private fun hazard(h: Hazard, now: Int): Boolean {
            if (now < h.at) {
                if (h.gfx && (h.at - now) % 2 == 1) for (t in h.tiles) sendGraphics(Graphics(h.spot), t)
                return false
            }
            val on = { p: Player -> h.tiles.any { abs(it.x - p.location.x) <= h.radius && abs(it.y - p.location.y) <= h.radius && it.z == p.location.z } }
            if (h.until == 0 || now == h.at) { for (t in h.tiles) sendGraphics(Graphics(h.spot), t); if (now == h.at) h.landed() }
            for (p in players) if (on(p)) BossHits.strike(h.by, p, null, h.damage(p), 0, h.max)
            return h.until == 0 || now >= h.until
        }

        /** Into the shadow realm (or back out): the team and the brothers alike. */
        fun shift(into: Boolean) {
            realmEnds = if (into) GameWorld.ticks + REALM_TICKS else 0
            if (into) realmDone = true
            val dy = if (into) REALM_DY else -REALM_DY
            for (p in players) if (tunnel?.players?.contains(p) != true) { teleport(p, p.location.transform(0, dy, 0)); p.graphics(Graphics(SHADOW)) }
            for ((_, n) in alive) { teleport(n, n.location.transform(0, dy, 0)); n.graphics(Graphics(SHADOW)) }
            // what is marked on the floor goes with it; they land at their own tick, so a special due now waits for that
            hazards.clear()
            bound = null
            bindTile = null
            nextSpecial = max(nextSpecial, GameWorld.ticks + 1)
            say(if (into) "<col=8040c0>You are pulled into the shadow realm! Here, every attack lands, and the brothers hit twice as hard.</col>" else "<col=8040c0>The shadow realm releases you.</col>")
        }

        /** Damage to a brother: what Dharok soaks, Ahrim's flight turns aside, and Torag's pin counts. */
        fun damage(n: NPC, attacker: Entity, state: BattleState) {
            if (inRealm() && state.estimatedHit <= 0 && attacker is Player) state.estimatedHit = RandomFunction.random(1, max(2, state.maximumHit + 1))
            if (n.id == AHRIM && GameWorld.ticks < flightEnds) when (state.style) {
                CombatStyle.MELEE -> { state.estimatedHit = 0; state.secondaryHit = -1 }
                CombatStyle.MAGIC -> state.estimatedHit = state.estimatedHit / 2
                else -> {}
            }
            val hit = max(0, state.estimatedHit) + max(0, state.secondaryHit)
            if (n.id == DHAROK && soakEnds != 0) { soaked += hit; state.estimatedHit = 0; state.secondaryHit = -1 }
            if (n.id == TORAG && pinned != null && (attacker !== pinned || players.none { it !== pinned && side(it) == side(n) })) {
                // held there, he feels none of it: it counts toward letting go
                pinDealt += hit
                state.estimatedHit = 0; state.secondaryHit = -1
                if (pinDealt >= scaled(PIN_BREAK)) unpin(pinned!!)
            }
        }

        /**
         * A brother's swing, before it lands (the combat pulse may ask twice, so this holds if asked again): its hit to
         * his own max hit, and in the realm a miss lands. A spell's hit is on its target's state, not the swing's.
         */
        fun attacked(n: NPC, state: BattleState) {
            val max = maxHit(n)
            for (s in state.targets ?: arrayOf(state)) {
                if (s.estimatedHit > 0 && s.maximumHit > 0) s.estimatedHit = s.estimatedHit * max / s.maximumHit
                s.maximumHit = max
                if (inRealm() && s.estimatedHit <= 0) s.estimatedHit = RandomFunction.random(1, max + 1).let { if ((s.victim as? Player)?.hasProtectionPrayer(state.style) == true) it / 2 else it }
            }
        }

        /** A brother's max hit now: his own, Dharok's rising to [DHAROK_LAST] as he falls, doubled in the realm. */
        fun maxHit(n: NPC): Int = MAX_HIT.getValue(n.id).let { if (n.id == DHAROK) it + (DHAROK_LAST - it) * (scaled(HITPOINTS) - n.skills.lifepoints) / scaled(HITPOINTS) else it } * power()

        /** A brother down: the others heal, the realm opens on the third, the chest on the sixth. */
        fun killed(n: NPC) {
            if (alive[n.id] !== n) return
            alive.remove(n.id)
            dead += n.id
            kills++
            lastKill = GameWorld.ticks
            if (n.id == DHAROK) soakEnds = 0
            if (n.id == TORAG) pinned?.let { unpin(it) }
            for ((_, o) in alive) o.skills.heal(scaled(KILL_HEAL))
            say("<col=8040c0>${n.name} falls${if (alive.isNotEmpty()) ", and his brothers grow stronger" else ""}.</col>")
            if (alive.isEmpty()) { won(); return }
            if (!realmDone && dead.size == 3) runWorldTask(3) { if (!over) shift(true) }
        }

        private fun won() {
            over = true
            if (inRealm()) shift(false)
            hazards.clear()
            val (x, y) = CHEST_AT
            chest = addScenery(CHEST, local(x, y, false), 0, 10)
            for (p in players) {
                val kc = getAttribute(p, KC, 0) + 1
                setAttribute(p, KC, kc)
                sendMessage(p, "The six fall. Your Rise of the Six kill count is: <col=ff0000>$kc</col>.")
            }
        }

        /** The chest: four rolls each and four charms, then down into the collapsing tunnel to carry them out. */
        fun open(p: Player) {
            if (loot.containsKey(p) || tunnel?.escaped?.contains(p) == true) { sendMessage(p, "The chest is empty for you."); return }
            loot[p] = (1..ROLLS).map { roll() } + charms() + Item(content.item.tier90.Tier90.UNSTABLE_ENERGY, RandomFunction.random(1, 3))
            val t = tunnel ?: Tunnel(this).also { tunnel = it }
            t.join(p)
        }

        fun end() {
            over = true
            for ((_, n) in alive) if (n.isActive) n.clear()
            alive.clear()
            chest?.let { removeScenery(it) }
            tunnel?.end()
            tunnel = null
            for (p in players.toList() + below) if (fight(p) === this) { removeAttribute(p, ATTR_FIGHT); clearLogoutListener(p, LOGOUT) }
            for (p in below.toList()) teleport(p, OUTSIDE)
            below.clear()
            moveGraves()
            fights.remove(this)
            // the copies go once nobody is in any of them, and the graveyard only once its graves are out
            if (!released) { released = true; content.boss.release(regionIds + listOfNotNull(dungeon?.corridor?.id, dungeon?.graveyard?.id)) { moveGraves() } }
        }

        /** The graveyard goes with the instance: its graves stand again by the well, their time and items kept (2013's patch). */
        private fun moveGraves() {
            val d = dungeon ?: return
            for (g in GraveController.activeGraves.values.toList()) if (g.location.regionId == d.graveyard.id) GraveController.move(g, OUTSIDE)
        }
    }

    /** The collapsing tunnel: the gas follows the path to the rope; the loot is paid at the top. */
    class Tunnel(val fight: Fight) {
        val start = GameWorld.ticks
        val base: Location = DynamicRegion.create(TUNNEL_REGION).also { TunnelZone.registerRegion(it.id) }.baseLocation
        private var released = false
        val players = LinkedHashSet<Player>()
        val escaped = HashSet<Player>()
        private val gas = ArrayList<Scenery>()
        private var front = 0

        fun local(x: Int, y: Int): Location = base.transform(x, y, 0)

        fun join(p: Player) {
            players += p
            val (x, y) = TUNNEL_START
            teleport(p, local(x, y))
            sendMessage(p, "<col=8040c0>The cave shakes as you lift the loot. Run for the rope!</col>")
        }

        fun tick() {
            val now = GameWorld.ticks - start
            if (now % (TUNNEL_TICKS / GAS_PATH.size) == 0 && front < GAS_PATH.size) {
                val (x, y) = GAS_PATH[front++]
                gas += addScenery(GAS, local(x - 1, y - 1), 0, 10)
            }
            val strength = min(GAS_MAX, 2 + now * GAS_MAX / TUNNEL_TICKS)
            for (p in players.toList()) {
                if (!p.isActive || p.location.regionId != base.regionId) { lose(p, "You lose your grip on the loot."); continue }
                if (gas.any { abs(it.location.x + 1 - p.location.x) <= 3 && abs(it.location.y + 1 - p.location.y) <= 3 }) p.impactHandler.manualHit(p, RandomFunction.random(strength / 2, strength + 1), HitsplatType.POISON)
            }
            if (now >= TUNNEL_TICKS) {
                for (p in players.toList()) { lose(p, "The tunnel collapses, burying the loot."); teleport(p, OUTSIDE) }
                end()
                fight.tunnel = null
                if (fight.players.isEmpty() && fight.below.isEmpty()) fight.end()
            }
        }

        fun escape(p: Player) {
            val items = fight.loot.remove(p) ?: emptyList()
            players.remove(p)
            escaped += p
            fight.leave(p)
            teleport(p, OUTSIDE)
            for (i in items) addItemOrDrop(p, i.id, i.amount)
            sendMessage(p, "You haul the loot out of the collapsing tunnel.")
        }

        fun lose(p: Player, why: String) {
            players.remove(p)
            fight.loot.remove(p)
            fight.leave(p)
            sendMessage(p, why)
        }

        fun end() {
            for (g in gas) removeScenery(g)
            gas.clear()
            players.clear()
            if (!released) { released = true; content.boss.release(listOf(base.regionId)) }
        }
    }

    /**
     * One roll of the chest, 2013's table (the wiki of 2013-11-21): a noted stack of one of [COMMON], or, 1 in the preset's
     * kiteshield_one_in, one of the three kiteshields. Its Barrows amulets are Missing, Presumed Death's
     * (October 2013), used at the Barrows to skip a brother, which this world lacks: they are left out.
     */
    fun roll(): Item {
        val shields = REWARDS.filter { it > 0 }
        if (shields.isNotEmpty() && RandomFunction.random(platform.scaling.Preset.long("kiteshield_one_in").toInt()) == 0) return Item(shields.random())
        val (id, lo, hi) = COMMON.random()
        return note(Item(id, RandomFunction.random(lo, hi + 1)))
    }
    /** Four charms, 2013's (the same wiki's charm log of 27 kills: none without, 6 green, 9 crimson, 12 blue). */
    fun charms(): Item = Item(RandomFunction.random(27).let { if (it < 6) 12159 else if (it < 15) 12160 else 12163 }, 4)
    /** Rune platebodies, magic logs, raw rocktails, black dragonhide, onyx bolts, battlestaves, runite ore, grimy dwarf weed and lantadyme, magic and dwarf weed seeds. */
    private val COMMON = listOf(Triple(1127, 6, 10), Triple(1513, 190, 210), Triple(16528, 120, 150), Triple(1747, 60, 80), Triple(9342, 50, 60),
        Triple(1391, 35, 45), Triple(451, 30, 34), Triple(217, 6, 10), Triple(2485, 6, 10), Triple(5316, 2, 4), Triple(5303, 9, 9))

    private var zoneConfigured = false

    /** The instance where [player]'s team still fights. */
    private fun teamFight(player: Player): Fight? = fights.lastOrNull { f -> !f.private && !f.over && (f.players + f.below).any { sameTeam(it, player) } }

    /** Down the well into the dungeon: the instance where the player's team still fights (its totem paid), else a new one for a totem. */
    @JvmStatic fun enter(player: Player): Fight? {
        fight(player)?.leave(player)
        val team = teamFight(player)
        if (team != null) { team.descend(player, false); return team }
        if (!removeItem(player, TOTEM)) {
            sendMessage(player, "The well's shadows want a Barrows totem before they let you down.")
            return null
        }
        val fight = create(false)
        fight.descend(player, false)
        return fight
    }

    /** The well's Enter-graveyard: into the graveyard of the instance holding the player's grave, else of their team's; no totem. */
    @JvmStatic fun graveyard(player: Player): Fight? {
        val grave = GraveController.activeGraves[player.details.uid]?.location
        val f = fights.lastOrNull { !it.over && grave != null && grave.regionId == it.dungeon?.graveyard?.id } ?: teamFight(player)
        if (f == null) { sendMessage(player, "No graveyard of yours lies below: your team has no fight under the Barrows."); return null }
        fight(player)?.takeIf { it !== f }?.leave(player)
        f.descend(player, true)
        return f
    }

    /** Whether [at] is in a team's graveyard (a grave there is saved by the well: content.boss.graveSaved). */
    @JvmStatic fun inGraveyard(at: Location): Boolean = fights.any { it.dungeon?.graveyard?.id == at.regionId }

    /** An arena of its own (an RL seat's): no totem, no one in it till join(), no brothers till begin(), and never one [enter] hands out. */
    @JvmStatic fun open(): Fight = create(true)

    private fun create(private: Boolean): Fight {
        val regions = DynamicRegion.create(COPY)
        if (!zoneConfigured) { ZoneBuilder.configure(ArenaZone); ZoneBuilder.configure(TunnelZone); zoneConfigured = true }
        regions.forEach { ArenaZone.registerRegion(it.id); MultiwayCombatZone.getInstance().registerRegion(it.id) }
        val base = regions.minByOrNull { it.baseLocation.x * 100000 + it.baseLocation.y }!!.baseLocation
        val dungeon = if (private) null else Dungeon(RandomFunction.random(Int.MAX_VALUE).toLong())
        // the copies last while anyone is in any of them: the graveyard's graves must not go when the arena empties
        dungeon?.let { d ->
            for (r in listOf(d.corridor, d.graveyard)) ArenaZone.registerRegion(r.id)
            regions[0].link(*(regions.drop(1) + d.corridor + d.graveyard).toTypedArray())
        }
        val fight = Fight(base, regions.map { it.id }.toSet(), private, dungeon)
        fights += fight
        if (dungeon != null) GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean { if (!fight.over) fight.belowTick(); return fight.over }
        })
        return fight
    }

    /** The arena, the realm and the dungeon: an ordinary death, its grave in the graveyard (content.boss.graveOutside); an RL seat's is safe. */
    object ArenaZone : MapZone("rise of the six", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val p = e as? Player ?: return false
            val f = fight(p) ?: return false
            if (!f.private) return false
            f.leave(p)
            p.properties.teleportLocation = OUTSIDE
            return true
        }
    }

    /** The tunnel: a death is safe, but the loot is lost. */
    object TunnelZone : MapZone("rise of the six tunnel", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val p = e as? Player ?: return false
            fight(p)?.tunnel?.lose(p, "You die in the tunnel, and the loot with you.") ?: fight(p)?.leave(p)
            p.properties.teleportLocation = OUTSIDE
            return true
        }
    }

    /**
     * A brother's shadow: a protection prayer turns half his hit, not all (as 2013's bosses: the Kalphite King's strategy
     * page calls half the usual).
     */
    class Shadow(id: Int, at: Location, val fight: Fight) : NPC(id, at) {
        override fun getFormattedHit(state: BattleState, hit: Int): Double {
            val v = state.victim as? Player ?: return hit.toDouble()
            return (if (v.hasProtectionPrayer(state.style)) hit / 2 else hit).toDouble()
        }
    }

    class Behavior : NPCBehavior(*BROTHERS) {
        private fun fight(self: NPC): Fight? = getAttribute<Fight?>(self, ATTR_FIGHT, null)

        override fun tick(self: NPC): Boolean {
            val f = fight(self)
            if (f == null || f.alive[self.id] !== self && self.skills.lifepoints > 0) { if (self.isActive) self.clear(); return false }
            if (f.over && self.skills.lifepoints > 0) { self.clear(); return false }
            return true
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val f = fight(self) ?: return false
            if (attacker !is Player) return true
            if (!f.players.contains(attacker)) return false
            if (!f.reachable(self, attacker)) {
                if (shouldSendMessage) sendMessage(attacker, "The rift is between you: fight ${self.name} from his side.")
                return false
            }
            return true
        }

        override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) { fight(self)?.damage(self, attacker, state) }

        override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) { fight(self)?.attacked(self, state) }

        override fun onDeathStarted(self: NPC, killer: Entity) { fight(self)?.killed(self) }
    }

    /** The shadows: the brothers' own combat (2025-2030's definitions: their styles and gear's bonuses), 2013's levels and speeds. */
    fun configure() {
        for ((id, from) in CLASSIC) NPCDefinition.forId(id).handlers.apply {
            putAll(NPCDefinition.forId(from).handlers)
            this[NPCConfigParser.LIFEPOINTS] = HITPOINTS
            for (key in listOf(NPCConfigParser.ATTACK_LEVEL, NPCConfigParser.STRENGTH_LEVEL, NPCConfigParser.RANGE_LEVEL, NPCConfigParser.MAGIC_LEVEL))
                if ((this[key] as? Int ?: 1) > 1) this[key] = OFFENCE
            this[NPCConfigParser.DEFENCE_LEVEL] = DEFENCE
            this[NPCConfigParser.BONUSES] = (this[NPCConfigParser.BONUSES] as IntArray).copyOf().also { b -> for (i in 0..4) b[i] = ACCURACY.getValue(id); for (i in 5..9) b[i] = DEFENCE_BONUS }
            this[NPCConfigParser.ATTACK_SPEED] = SPEED.getValue(id)
            for (key in listOf(NPCConfigParser.MELEE_ANIMATION, NPCConfigParser.RANGE_ANIMATION, NPCConfigParser.MAGIC_ANIMATION))
                this[key] = Animation(ATTACK_ANIM.getValue(id), Priority.HIGH)
            BLOCK_ANIM[id]?.let { this[NPCConfigParser.DEFENCE_ANIMATION] = Animation(it, Priority.HIGH) }
            this[NPCConfigParser.AGGRESSIVE] = false
            this[NPCConfigParser.RESPAWN_DELAY] = 25
            this[NPCConfigParser.POISON_IMMUNE] = true
            this[NPCConfigParser.EXAMINE] = "A shadow of ${name(id)}, risen from the dark beneath the Barrows."
        }
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            configure()
            on(WELL, IntType.SCENERY, "jump-in") { player, _ ->
                if (platform.live.Update.refuse(player, "boss fights")) return@on true
                val f = enter(player) ?: return@on true
                sendMessage(player, if (f.players.size + f.below.size == 1) "You jump down into the dark below the Barrows." else "You jump down after your team.")
                return@on true
            }
            // the portal's east face is the chasm's edge, no tile to stand on: one walks to his own side's landing and goes through from there
            setDest(IntType.SCENERY, intArrayOf(PORTAL), "enter") { e, node ->
                val f = (e as? Player)?.let { fight(it) } ?: return@setDest node.location
                f.local(if (f.westOf(e.location)) WEST_LANDING else EAST_LANDING, PORTAL_Y)
            }
            on(PORTAL, IntType.SCENERY, "enter") { player, _ ->
                val f = fight(player) ?: return@on true
                val west = f.westOf(player.location)
                teleport(player, f.local(if (west) EAST_LANDING else WEST_LANDING, PORTAL_Y))
                player.graphics(Graphics(SHADOW))
                return@on true
            }
            on(CHEST, IntType.SCENERY, "open") { player, _ ->
                val f = fight(player)
                if (f == null || !f.over || f.alive.isNotEmpty()) { sendMessage(player, "The chest is sealed by shadow."); return@on true }
                f.open(player)
                return@on true
            }
            on(WELL, IntType.SCENERY, "enter-graveyard") { player, _ ->
                graveyard(player) ?: return@on true
                sendMessage(player, "You climb down into the graveyard below the Barrows.")
                return@on true
            }
            on(Dungeon.ROPE, IntType.SCENERY, "climb") { player, _ ->
                fight(player)?.let { f -> if (player in f.below) f.leave(player) }
                teleport(player, OUTSIDE)
                return@on true
            }
            on(ROPE, IntType.SCENERY, "climb-up") { player, _ ->
                val t = fight(player)?.tunnel
                if (t == null || !t.players.contains(player)) { teleport(player, OUTSIDE); return@on true }
                t.escape(player)
                return@on true
            }
        }
    }
}
