package content.boss.kalphiteking

import content.boss.BossHits
import content.boss.Mark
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
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.NPCConfigParser
import core.cache.def.impl.NPCDefinition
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
 * The Kalphite King (RuneScape, 2013), in 2009 combat: the exiled king of the kalphite, fought by a team in their own copy
 * of his lair. The way in is a chitin spike in the desert south of the Jaldraocht Pyramid; below it the Exiled Kalphite
 * Hive (map square 7714, 2013's own): a ramp back up, a tunnel squeezed through the wall to the pit's cave, a small
 * obelisk, the guardians round the pit, and the pit down to the lair (7715, 2013's chamber), copied for each team; as
 * RuneScape's was public, a lair whose King still fights takes in whoever comes down after. Every id is new in
 * server/tools/cache (KalphiteKing.kt, the 2013 rooms' locs from 58900) or 530's own.
 *
 * The numbers are 2013's and 2014's by what they were of a player's life. A hit: a player in Torva had 8,160 life points
 * (the wiki's Constitution and Armour pages of December 2013: 40 a level, and 60 a tier of armour worn) and has 99 here,
 * so a hit is its source's over 82; a shark healed 1,600 of them, 20 here, so a hit costs the same food. How often he
 * hits ([ACCURACY]) is the Hit chance page's formula (2013-11-28) for that player, at the levels of the game's own
 * ratings (its cache of 3 December 2013, which holds each NPC's most and speed too). His hitpoints are a hundredth of 2013's:
 * at 2009's attack speed four players in the best gear take him in about four minutes, the page's average kill then
 * (3 to 4); where players attack faster he has as many times more ([Lair.speed]), his marauders and his own levels too.
 * Where no source gives a number, the constant says so.
 *
 * The fight: 2,600 hitpoints across three stances, the King's look and weakness changing with each: melee (yellow wings,
 * weak to magic), ranged (green, weak to stab) and magic (blue, weak to ranged). Each stance runs 2013's rotation, one step every 6 ticks
 * (melee) or 5, looping ([ROTATION]); before a step he may change stance (1 in [SWITCH_ODDS], never on the execute; the
 * rotation restarts) or raise an aura (1 in [AURA_ODDS]: green heals him 75% of hits on him, red all he would deal).
 * A protection prayer blocks half of a rolled hit, his marauders' too; bleeds and blasts are typeless.
 * - melee: Dismember and Slaughter (bleeds on his target, Slaughter's tripled on a moving player), Quake (melee round
 *   him), Shove (a push and a melee hit), Charge (a lane cleared at speed, or with no room an impale on his target), and
 *   Beetlejuice: green goo holds one player [GOO_TICKS], then he impales them for [GOO_IMPALE] unless the rest of the
 *   team draws him off first, [GOO_SWINGS] swings at him between them, hit or miss; he then turns the blow on the one who
 *   drew him, whom only Protect from Melee saves (2013's counter: Provoke, then Devotion or Resonance). A player alone
 *   in the lair has nobody to draw him off, so their own Protect from Melee turns it;
 * - ranged: Binding (most players held in place), Fragmentation (bleeds, tripled on the move), the stun aura, spines at
 *   everyone, Beetlejuice, Incendiary (a burst that prayer cuts), and Dig: he burrows and comes up through the 5x5 round
 *   his target;
 * - magic: Wrack (an orb on every player's tile, each bursting in its 5x5: a team stood together takes them all), Impact (magic at everyone, stunning on a hit), the
 *   stun aura, Combust (an orb that burns), Dig, Wild magic (two orbs a player) and Charge.
 * Coming up from a dig or a charge he shoves aside whoever is under him; standing under him hurts after [UNDER_AFTER] ticks. At 1,950 and 650 he stuns those near
 * him and calls his exiled marauders, 5 and then 10, out of the floor round the chamber's middle, each on a player of its own. Below 300 a killing blow has a one-in-five
 * chance, once, of failing as he revives to 350. A team (one clan chat, or mutual friends) shares its lair; another team
 * gets its own. A death in the lair is an ordinary death: the player wakes where they respawn, and their grave stands
 * in the hive's graveyard ([GRAVEYARD], content.boss.graveOutside), outside the lair, so it outlives it; an RL seat's
 * lair ([open]) takes its deaths safe. Logging out puts the player outside the spike, and a lair ends once nobody is in it.
 *
 * His loot ([Lair.loot]): everyone in the lair who hit him rolls his table (data/configs/drop_tables.json, the wiki's of
 * 2014-04-03: sharks, herbs and seeds, rune bars, onyx bolts, dragonhide, super restores, 20 charms), and a drygore
 * weapon at 1 in [DRYGORE_ONE_IN] over their share of the damage (Nex's rule), boosted by the drop dials as any rare
 * rolled outside a table (platform.scaling.Drops.roll). His always-drop, damaged chitin, comes as the 21-46 chitin
 * scraps it smashed into on an anvil (the table's always-drop: the scraps stack in ours); the starved ancient effigy is
 * very rare on it (content.activity.effigies); the elite clue is not in 530's cache and is left out.
 */
object KalphiteKing {
    const val MELEE = 8800
    const val RANGED = 8801
    const val MAGIC = 8802
    @JvmField val STANCES = intArrayOf(MELEE, RANGED, MAGIC)
    const val MARAUDER = 8803
    const val GUARDIAN = 8804
    /** The hive's own exiles, 2013's npcs 16700, 16703 and 16704 (the wiki's infoboxes of early 2014). */
    const val WORKER = 8805
    const val SOLDIER = 8806
    const val PARAGON = 8807

    const val SPIKE = 44800
    /** The hive's locs, 2013's: the ramp up out of it ("Exit": Climb-up), the pit down to the King ("Tunnel": Enter) and the tunnel through the wall ("Tunnel": Squeeze-through). */
    const val HIVE_EXIT = 58901
    const val HIVE_PIT = 58902
    const val HIVE_SQUEEZE = 58903
    /** The lair's way out: 2013's tunnel mouth (the rooms' loc), 5x5 at template (1948,2253)..(1952,2257). */
    const val LAIR_EXIT = 58900
    const val DIG_SPIKE = 44807

    // his attacks' effects: 2013's own spots, converted (tools/cache Effects2013.kt)
    const val GOO = 2264 // in flight
    const val GOO_HIT = 2265
    private const val GOO_CAST = 2263 // gathering at him
    const val ORB = 2258 // in flight, and over its tile till it bursts
    const val ORB_BURST = 2259
    private const val ORB_CAST = 2257
    private const val IMPACT_CAST = 2260
    private const val IMPACT = 2261
    private const val IMPACT_HIT = 2262
    const val AURA_GREEN = 2267
    const val AURA_RED = 2266
    private const val QUAKE_GFX = 2268
    private const val RUSH = 2269 // the charge and the wall impale
    private const val DUST = 2270 // his dig and emerging, a marauder rising
    private const val DUST_TILE = 2271 // the same on one tile: the charge's lane, the dig's cracks
    private const val SPINE = 2275
    private const val FRAG_BLEED = 2276
    private const val INCENDIARY_BURST = 2277
    private const val BLEED = 2278 // Dismember's and Slaughter's
    /** The stance switch's glow, by the stance he takes. */
    private fun transformGfx(to: Int) = Graphics(when (to) { RANGED -> 2273; MAGIC -> 2274; else -> 2272 })

    // RuneScape 2013's own (the cache tool's KING_ANIMS: seq 11400 + its index there): the melee swing (19449), the spit
    // (19450), the cast (19448), the quake's stomp (19435), the stun aura (19462), Beetlejuice (19464), the wings folding as
    // the stance turns (19483), sinking into the sand (19455), rising out of it (19451), a flinch (19446), the collapse
    // (19480); the exiles' bite (19439), flinch (19441) and fall (19442), the guardian bites, the marauder casts like the paragon on the same rig
    private const val KING_MELEE = 11405
    private const val KING_RANGED = 11406
    private const val KING_MAGIC = 11404
    private const val KING_DEFEND = 11402
    private const val KING_DEATH = 11419
    private const val GUARDIAN_BITE = 11427
    private const val MARAUDER_DEFEND = 11429
    private const val MARAUDER_DEATH = 11430

    /** Tape actors are plain NPCs. Their default human sequences do not fit either skeleton. */
    internal fun replayAnimation(id: Int, action: String?, death: Boolean): Int? = when (id) {
        MARAUDER -> if (death) MARAUDER_DEATH else if (action != null) PARAGON_ANIMS.first else MARAUDER_DEFEND
        in STANCES -> when {
            death -> KING_DEATH
            action == null -> KING_DEFEND
            action == "quake" -> ANIM_QUAKE.id
            action == "stun" -> ANIM_STUN.id
            action == "goo" -> ANIM_GOO.id
            action == "transform" -> ANIM_TRANSFORM.id
            action == "burrow" -> ANIM_BURROW.id
            id == MELEE -> KING_MELEE
            id == RANGED -> KING_RANGED
            else -> KING_MAGIC
        }
        else -> null
    }
    // the hive's worker, soldier and paragon (seq 11425 + the index in the cache tool's EXILE_SEQS_2013): 2013 names no
    // npc for the exiles' other attacks, flinches and falls (one rig), so each takes a set of its own by length: the
    // worker 19487, 19494, 19486; the soldier 19473, 19492, 19479; the paragon's cast 19475, 19492, 19472
    private val WORKER_ANIMS = Triple(11445, 11450, 11444)
    private val SOLDIER_ANIMS = Triple(11437, 11449, 11443)
    private val PARAGON_ANIMS = Triple(11439, 11449, 11436)
    private val ANIM_MELEE = Animation(KING_MELEE, Priority.HIGH)
    private val ANIM_RANGED = Animation(KING_RANGED, Priority.HIGH)
    private val ANIM_MAGIC = Animation(KING_MAGIC, Priority.HIGH)
    private val ANIM_QUAKE = Animation(11400, Priority.HIGH)
    private val ANIM_STUN = Animation(11417, Priority.VERY_HIGH)
    private val ANIM_GOO = Animation(11418, Priority.VERY_HIGH)
    private val ANIM_TRANSFORM = Animation(11420, Priority.VERY_HIGH)
    private val ANIM_BURROW = Animation(11411, Priority.VERY_HIGH)
    private val ANIM_EMERGE = Animation(11407, Priority.VERY_HIGH)

    /** At 2009's attack speed, as [MARAUDER_AT], [MARAUDER_HP], [REVIVE_BELOW] and [REVIVE_TO] are ([Lair.scaled]). */
    const val HITPOINTS = 2600
    /**
     * 2013's Defence level (the wiki's infobox: 85; levels mean the same in both games).
     */
    const val DEFENCE = 85
    /**
     * The attack bonus on his level 300 that lands his hits on a 99 in Torva with Piety as often as 2013's did: the Hit
     * chance page's F(level) x 1.65 (melee on melee armour), 1.2 (ranged) or 2.25 (magic), over that player's armour of
     * 2,482 (F(99) and Torva's 1,270). His rating of 2,343 in the cache is 2.5 F(88): 62%, 45% and 85%.
     */
    @JvmField val ACCURACY = mapOf(MELEE to 161, RANGED to 90, MAGIC to 23)
    /** Ticks between his steps, by stance. */
    @JvmField val SPEED = mapOf(MELEE to 6, RANGED to 5, MAGIC to 5)
    const val SWITCH_ODDS = 31
    const val AURA_ODDS = 21
    const val AURA_TICKS = 8
    /** 2,560 (the cache). */
    const val QUAKE_MAX = 31
    const val QUAKE_REACH = 3
    /** The wiki: "minor melee damage", no number; ours. */
    const val SHOVE_MAX = 12
    /**
     * A bleed: [BLEED_HITS] hits, one every 2 ticks, of up to its max (Dismember's, Slaughter's, Fragmentation's,
     * Combust's). Dismember's are up to 620 (2014-11-30), the last two taken to be its size; Slaughter's 1,000, and up to
     * 3,000 on a moving player (2014-02-05).
     */
    const val BLEED_HITS = 5
    const val DISMEMBER_MAX = 8
    const val SLAUGHTER_MAX = 12
    const val FRAG_MAX = 8
    const val MOVING = 3
    const val CHARGE_TILES = 9
    const val CHARGE_WINDUP = 4
    /** Up to 3,600 (2014-02-05). */
    const val CHARGE_MIN = 22
    const val CHARGE_MAX = 44
    /** The wall impale, Charge with no room: 5,200 (2014-02-05) at once on his target. */
    const val IMPALE_MAX = 63
    const val GOO_TICKS = 12
    /**
     * Beetlejuice's counter: 2013's Provoke, which always took his attention, as swings at him by the rest of the team
     * inside the window, hit or miss (a damage total would be a dice roll against his defence).
     */
    const val GOO_SWINGS = 3
    /** 24,060 (the infobox of 2014-04-24). */
    const val GOO_IMPALE = 292
    const val BIND_TICKS = 12
    const val BIND_PERCENT = 60
    const val STUN_TICKS = 3
    /** 1,280 (the cache). */
    const val RANGED_MAX = 16
    const val INCENDIARY_TICKS = 5
    /** Up to 5,000, usually about 3,000 and 1,500 to 2,000 through prayer (2014-02-05). */
    const val INCENDIARY_MIN = 12
    const val INCENDIARY_MAX = 61
    /** The blue orb: up to 4,000 (2014-02-05). */
    const val IMPACT_MAX = 49
    const val ORB_TICKS = 7
    /** The yellow-green orb: up to 4,000 through any prayer, usually 2,000 (2014-02-05). */
    const val ORB_MIN = 1
    const val ORB_MAX = 49
    /** Wild magic's pair, one burst of the two: up to half a player's life points (the wiki). */
    const val WILD_MAX = 50
    const val COMBUST_BURN = 8
    const val DIG_TICKS = 5
    /** Up to 5,000 (2014-02-05). */
    const val DIG_DAMAGE = 61
    const val UNDER_AFTER = 8
    /** "Rapid hits of 1,000" after 5 seconds (2014-02-05). */
    const val UNDER_MAX = 12
    @JvmField val MARAUDER_AT = intArrayOf(1950, 650)
    @JvmField val MARAUDER_WAVES = intArrayOf(5, 10)
    const val MARAUDER_HP = 50
    /** 720 (the cache; the wiki saw 689), which his level's spell reaches 8 of, and 1,000 to 2,200 as one rises under a player (2014-02-05). */
    const val MARAUDER_MAX = 8
    const val SPAWN_MIN = 12
    const val SPAWN_MAX = 27
    const val REVIVE_BELOW = 300
    /** A drygore: 1 in 42 a kill (each of the six 1 in 252: the wiki's rates, from Mod Timbo's of 2014), by share. */
    const val DRYGORE_ONE_IN = 42
    @JvmField val DRYGORES = (16300..16305).toList().toIntArray()
    const val REVIVE_TO = 350

    /** The desert outside: the tile south of the spike. */
    @JvmField val OUTSIDE: Location = Location.create(3223, 2868, 0)
    /** The hive (map square 7714, shared): the tile east of the ramp up, and the tile south of the pit down to the lair. */
    @JvmField val HIVE_ARRIVE: Location = Location.create(1925, 2235, 0)
    @JvmField val HIVE_TUNNEL_SIDE: Location = Location.create(1947, 2232, 0)
    @JvmField val HIVE = ZoneBorders(1920, 2176, 1983, 2239)
    /** The ends of the tunnel through the wall between the ramp's cave and the pit's: a squeeze at one comes out at the other. */
    @JvmField val SQUEEZE_WEST: Location = Location.create(1937, 2234, 0)
    @JvmField val SQUEEZE_EAST: Location = Location.create(1943, 2234, 0)
    /**
     * Where a death to the King leaves its grave: the middle of the hive's graveyard, west of the way from the ramp (2013's
     * Kalphite Graveyard, where the wiki's hive map sets its gravestone): in the shared hive, not the team's lair. The
     * wiki's hive page of 2014-08-03: "If a player dies while fighting the Kalphite King their gravestone will appear in
     * the Kalphite Graveyard."
     */
    @JvmField val GRAVEYARD: Location = Location.create(1926, 2213, 0)
    /**
     * The graveyard's four guards (south-west tiles of their 4x4), two down either side of its pillars, each
     * where the wiki's hive map of 2014 sets one: the hive page of 2014-08-03, "it's guarded by 4
     * spell-firing exiled kalphite marauders (level 140)". They stay; the lair's come and go with its King.
     */
    @JvmField val GRAVEYARD_MARAUDERS = hive(64 to 29, 65 to 40, 73 to 29, 73 to 40)
    /**
     * The hive's other exiles (south-west tiles), each where the wiki's hive map of 2014 (map 45) sets one: the guardians
     * in the middle halls, marauders in the big east hall, soldiers and paragons in the north-east, workers up the west
     * halls and, most of them, in 2013's tunnels shut off from the rest (south and south-west: the wiki's worker page,
     * they "escape into the inaccessible parts of the hive").
     */
    @JvmField val HIVE_SPAWNS: Map<Int, List<Location>> = mapOf(
        GUARDIAN to hive(83 to 14, 83 to 26, 83 to 41, 93 to 13, 94 to 26, 94 to 41, 108 to 13, 109 to 19, 119 to 12, 122 to 24),
        MARAUDER to hive(109 to 27, 116 to 26, 117 to 18),
        SOLDIER to hive(107 to 45, 108 to 58, 114 to 58, 115 to 42, 119 to 51),
        PARAGON to hive(107 to 50, 109 to 54, 114 to 46, 115 to 50, 118 to 56),
        WORKER to hive(66 to 10, 66 to 26, 67 to 38, 67 to 46, 68 to 12, 68 to 15, 70 to 9, 71 to 15, 71 to 36, 72 to 7, 74 to 4, 74 to 13,
            74 to 26, 75 to 16, 75 to 38, 75 to 46, 85 to 4, 88 to 3, 91 to 3, 94 to 3, 96 to 2, 98 to 4, 100 to 2, 103 to 4,
            106 to 3, 109 to 4, 113 to 4, 115 to 2, 117 to 3, 118 to 1),
    )

    /** Tiles of the wiki's hive map (map 45: 2013's square 46,25 starts at its x 64), in the hive (7714) where 2013 has it. */
    private fun hive(vararg at: Pair<Int, Int>) = at.map { (x, y) -> Location.create(1920 + x - 64, 2176 + y, 0) }
    /**
     * The lair's template (map square 7715: 2013's chamber, square 46,27, unshifted) and its places, in template
     * coordinates. Its floor is one level walkable area, local x 16-46 and y 19-46 with the corners cut, and the strip
     * y 18, x 23-32, before the exit tunnel.
     */
    private val LAIR = ZoneBorders(1920, 2240, 1984, 2304)
    private const val BASE_X = 1920
    private const val BASE_Y = 2240
    /** Just inside, north of the tunnel mouth. */
    val LAIR_ARRIVE: Location = Location.create(1950, 2259, 0)
    /** The south-west tile of his 5x5, centring him on the floor. */
    val KING_SPAWN: Location = Location.create(1949, 2270, 0)
    /** Where the marauders come in from, along the west wall (local). */
    private val MARAUDER_WEST = listOf(17 to 30, 17 to 26, 18 to 34, 17 to 22)

    private const val ATTR_LAIR = "kalphiteking:lair"
    /** A dev world's lever (setup's attributes): while a player in the lair has it, the King's every move, by name. */
    const val ATTR_NEXT = "kalphiteking:next"
    private const val LOGOUT = "kalphiteking"
    const val KC = "/save:kalphiteking:kc"

    private val lairs = ArrayList<Lair>()

    @JvmStatic fun lair(player: Player): Lair? = getAttribute<Lair?>(player, ATTR_LAIR, null)

    enum class Move { RANGED, DISMEMBER, QUAKE, SHOVE, SLAUGHTER, CHARGE, GOO, BINDING, FRAG, STUN, INCENDIARY, DIG, WRACK, IMPACT, COMBUST, WILD, GREEN, RED, SWITCH, MARAUDERS }

    /**
     * Each stance's rotation, 2013's (the strategy page of 2014-09-26; the current wiki's table agrees), looping: melee
     * ends on Beetlejuice, ranged on Dig with Beetlejuice in its middle, magic on Charge.
     */
    @JvmField val ROTATION: Map<Int, List<Move>> = mapOf(
        MELEE to listOf(Move.DISMEMBER, Move.QUAKE, Move.SHOVE, Move.SLAUGHTER, Move.DISMEMBER, Move.CHARGE, Move.QUAKE, Move.SLAUGHTER, Move.GOO),
        RANGED to listOf(Move.BINDING, Move.FRAG, Move.STUN, Move.RANGED, Move.RANGED, Move.GOO, Move.INCENDIARY, Move.BINDING, Move.FRAG, Move.DIG),
        MAGIC to listOf(Move.WRACK, Move.IMPACT, Move.STUN, Move.IMPACT, Move.COMBUST, Move.DIG, Move.WILD, Move.WRACK, Move.CHARGE))

    /** A danger he sets on the floor: [tiles] and [radius] round each, landing at [lands] (up to [max]) on those on it, [gfx] marking it till then. */
    private class Hazard(val tiles: List<Location>, val radius: Int, val lands: Int, val max: Int, val gfx: Int, val land: (List<Player>) -> Unit) {
        fun covers(l: Location) = tiles.any { abs(it.x - l.x) <= radius && abs(it.y - l.y) <= radius && it.z == l.z }
    }

    /** One team's lair: its copy of the chamber, the King and what he has made. [private]: an RL seat's, never handed out by [enter]. */
    class Lair(val base: Location, val regionIds: Set<Int>, val private: Boolean = false) {
        val players = LinkedHashSet<Player>()
        var king: NPC? = null
        /** Where in his stance's rotation he is. */
        var step = 0
        private var wait = 8
        var burrowed = false
        var goo: Player? = null
        var gooEnds = 0
        /** Swings at him by the rest of the team since the goo set. */
        var gooSwings = 0
        private val hazards = ArrayList<Hazard>()
        var aura: Int? = null
        var auraEnds = 0
        var waves = 0
        var revived = false
        var over = false
        private var released = false
        val marauders = ArrayList<NPC>()
        private val spikes = ArrayList<Pair<Scenery, Int>>()
        /** How many times as fast as in 2009 its players attack: the world's, or the seats' own as an RL set has it. */
        var speed = 1.0
        /** [n] of his hitpoints at 2009's attack speed, at [speed]. */
        fun scaled(n: Int) = hitpoints(n, speed)
        /** Ticks each player has stood under him. */
        private val under = LinkedHashMap<Player, Int>()
        /** How many times each player has left: a world task at one made before it left does nothing. */
        private val left = HashMap<Player, Int>()

        /** A world task at [p] in [ticks]: nothing once the lair is over or [p] has left it since (its way back takes far
         *  longer than any task here; an RL seat's restart leaves and comes in again at once). */
        private fun later(p: Player, ticks: Int, task: () -> Unit) {
            val was = left[p] ?: 0
            runWorldTask(ticks) { if (!over && p in players && (left[p] ?: 0) == was) task() }
        }

        fun local(x: Int, y: Int): Location = base.transform(x - BASE_X, y - BASE_Y, 0)
        fun local(l: Location): Location = local(l.x, l.y)
        fun inLair(e: Entity) = e.location.regionId in regionIds

        fun join(player: Player) {
            if (king == null) speed = platform.scaling.Scaling.attackSpeed(player)
            players += player
            setAttribute(player, ATTR_LAIR, this)
            registerLogoutListener(player, LOGOUT) { p -> leave(p); p.location = OUTSIDE }
            teleport(player, local(LAIR_ARRIVE))
        }

        fun leave(player: Player) {
            players.remove(player)
            left.merge(player, 1, Int::plus)
            under.remove(player)
            if (lair(player) === this) { removeAttribute(player, ATTR_LAIR); clearLogoutListener(player, LOGOUT) }
            if (goo === player) goo = null
            if (players.isEmpty()) end()
        }

        /** Rises in a random stance. */
        fun begin() {
            val k = NPC(STANCES[RandomFunction.random(STANCES.size)], local(KING_SPAWN))
            k.isRespawn = false
            k.isWalks = false
            k.isNeverWalks = true
            k.properties.isRetaliating = false
            k.isAggressive = false
            setAttribute(k, ATTR_LAIR, this)
            k.init()
            hitpoints(k, scaled(HITPOINTS))
            king = k
            k.visualize(ANIM_TRANSFORM, transformGfx(k.id))
        }

        val stance: Int get() = king?.id ?: MELEE

        /** Every danger on the floor now: orbs, the dig's cracks, a charge's lane, and his own 5x5 once someone stands under him. */
        fun marks(): List<Mark> {
            val k = king
            val now = GameWorld.ticks
            val all = hazards.flatMap { h -> h.tiles.map { Mark(it, h.radius, h.lands, h.max) } }
            return if (k != null && !burrowed && under.isNotEmpty()) all + Mark(k.location.transform(2, 2, 0), 2, now + 1, UNDER_MAX) else all
        }

        /** Whether [p] cannot move now: the goo, a bind or a stun. */
        fun held(p: Player): Boolean = goo === p || p.locks.isMovementLocked

        /** Whether hitting [n] now does nothing or helps him: underground, or in his green aura. */
        fun shielded(n: NPC): Boolean = n === king && (burrowed || aura == AURA_GREEN)

        fun tick() {
            if (over) return
            val k = king ?: return
            players.removeAll { p -> (!p.isActive || !inLair(p)).also { if (it && lair(p) === this) { removeAttribute(p, ATTR_LAIR); clearLogoutListener(p, LOGOUT) } } }
            if (players.isEmpty()) { end(); return }
            if (k.skills.lifepoints <= 0) return
            val now = GameWorld.ticks
            hazards.removeAll { h -> land(h, now) }
            spikes.removeAll { (s, until) -> if (now >= until) { removeScenery(s); true } else false }
            goo?.let { p -> if (now >= gooEnds) impale(p) }
            if (aura != null) {
                if (now >= auraEnds) aura = null else if (now % 3 == 0) k.graphics(Graphics(aura!!))
            }
            marauders.removeAll { !it.isActive || it.skills.lifepoints <= 0 }
            if (burrowed) return
            underHim(k)
            target()?.let { k.face(it) }
            if (wait > 0) { wait--; return }
            wait = act(next())
        }

        /** A hazard's tick: its warning, or its landing on whoever is on it; true once landed. */
        private fun land(h: Hazard, now: Int): Boolean {
            if (now < h.lands) {
                if (h.gfx >= 0 && (h.lands - now) % 2 == 0) for (t in h.tiles) sendGraphics(Graphics(h.gfx), t)
                return false
            }
            h.land(players.filter { inLair(it) && h.covers(it.location) })
            return true
        }

        /** Under him too long: rapid small hits. */
        private fun underHim(k: NPC) {
            for (p in players) if (gap(k, p.location) == 0) under.merge(p, 1, Int::plus) else under.remove(p)
            for ((p, t) in under) if (t >= UNDER_AFTER) strike(p, null, RandomFunction.random(1, UNDER_MAX + 1), 0, UNDER_MAX)
        }

        /** What he does next: a dev world's lever, a marauder call due, a stance change or aura, or his rotation's next step. */
        private fun next(): Move {
            for (p in players) {
                val forced = getAttribute<String?>(p, ATTR_NEXT, null) ?: continue
                Move.values().firstOrNull { it.name.equals(forced, true) }?.let { return it }
            }
            val hp = king?.skills?.lifepoints ?: 0
            if (waves < MARAUDER_AT.size && hp <= scaled(MARAUDER_AT[waves])) { step++; return Move.MARAUDERS }
            val rotation = ROTATION.getValue(stance)
            val move = rotation[step % rotation.size]
            if (move != Move.GOO && RandomFunction.random(SWITCH_ODDS) == 0) return Move.SWITCH
            if (aura == null && RandomFunction.random(AURA_ODDS) == 0) return if (RandomFunction.random(2) == 0) Move.GREEN else Move.RED
            step++
            return move
        }

        /** Each move, done; the ticks till the next. */
        fun act(move: Move): Int {
            val speed = SPEED.getValue(stance)
            return when (move) {
                Move.RANGED -> { ranged(); speed }
                Move.DISMEMBER -> reached()?.let { bleed(it, DISMEMBER_MAX, 1); it.graphics(Graphics(BLEED)); king?.animate(ANIM_MELEE); speed } ?: 1
                Move.QUAKE -> { quake(); speed }
                Move.SHOVE -> reached()?.let { shove(it); speed } ?: 1
                Move.SLAUGHTER -> reached()?.let { bleed(it, SLAUGHTER_MAX, MOVING); it.graphics(Graphics(BLEED)); king?.animate(ANIM_MELEE); speed } ?: 1
                Move.CHARGE -> charge()
                Move.GOO -> goo()
                Move.BINDING -> { binding(); speed }
                Move.FRAG -> { frag(); speed }
                Move.STUN -> { stunAura(STUN_TICKS); speed }
                Move.INCENDIARY -> { incendiary(); speed }
                Move.DIG -> dig()
                Move.WRACK -> { orbs(players.map { listOf(it.location) }, ORB_MAX); speed }
                Move.IMPACT -> { impact(); speed }
                Move.COMBUST -> { combust(); speed }
                Move.WILD -> { orbs(players.map { listOf(it.location.transform(-1, 0, 0), it.location.transform(1, 0, 0)) }, WILD_MAX); speed }
                Move.GREEN -> aura(AURA_GREEN)
                Move.RED -> aura(AURA_RED)
                Move.SWITCH -> switch()
                Move.MARAUDERS -> marauders()
            }
        }

        /** The player he goes for: the nearest. */
        fun target(): Player? {
            val k = king ?: return null
            return players.filter { it.isActive && inLair(it) }.minByOrNull { k.centerLocation.getDistance(it.location) }
        }

        /** Tiles from his 5x5 to [l]: 0 under him, 1 beside him. */
        private fun gap(k: NPC, l: Location): Int {
            val sw = k.location
            val dx = when { l.x < sw.x -> sw.x - l.x; l.x > sw.x + 4 -> l.x - sw.x - 4; else -> 0 }
            val dy = when { l.y < sw.y -> sw.y - l.y; l.y > sw.y + 4 -> l.y - sw.y - 4; else -> 0 }
            return max(dx, dy)
        }

        /** His target if beside him; else he steps toward them, the step put back. */
        private fun reached(): Player? {
            val k = king ?: return null
            val p = target() ?: return null
            if (gap(k, p.location) <= 1) return p
            forceWalk(k, p.location.transform(-2, -2, 0), "smart")
            step--
            return null
        }

        private fun randomPlayers(n: Int): List<Player> {
            val left = players.filter { inLair(it) }.toMutableList()
            return (1..min(n, left.size)).map { left.removeAt(RandomFunction.random(left.size)) }
        }

        /** Every hit he rolls outside the combat pulse: told to the listeners, and healing him in his red aura what it was before prayer. */
        private fun strike(p: Player, style: CombatStyle?, dmg: Int, delay: Int, max: Int, rolled: Int = dmg) {
            val k = king ?: return
            BossHits.strike(k, p, style, dmg, delay, max)
            if (aura == AURA_RED && rolled > 0) runWorldTask(max(1, delay)) { if (!over) k.skills.heal(scaled(rolled)) }
        }

        /** A hit of up to [maxHit] by [style], half through its protection prayer, landing in [delay] ticks; what landed. */
        fun hit(p: Player, style: CombatStyle, maxHit: Int, delay: Int): Int {
            val k = king ?: return 0
            val rolled = if (style.swingHandler.isAccurateImpact(k, p, style)) RandomFunction.random(maxHit + 1) else 0
            val dmg = if (p.prayer.get(protection(style))) rolled / 2 else rolled
            strike(p, style, dmg, delay, maxHit, rolled)
            return dmg
        }

        /** A bleed on [p]: [BLEED_HITS] hits every 2 ticks of up to [max], [moving] times that on a hit after they moved. */
        private fun bleed(p: Player, max: Int, moving: Int) {
            var last = p.location
            for (i in 1..BLEED_HITS) later(p, i * 2) {
                val m = if (p.location != last) max * moving else max
                last = p.location
                strike(p, null, RandomFunction.random(m + 1), 0, m)
            }
        }

        private fun quake() {
            val k = king ?: return
            k.animate(ANIM_QUAKE)
            k.graphics(Graphics(QUAKE_GFX))
            for (p in players) if (gap(k, p.location) <= QUAKE_REACH) hit(p, CombatStyle.MELEE, QUAKE_MAX, 1)
        }

        /** Shove: his target and whoever stands beside them pushed a tile back, a light melee hit, a swing lost. */
        private fun shove(t: Player) {
            val k = king ?: return
            k.animate(ANIM_MELEE)
            for (p in players.filter { gap(k, it.location) <= 1 && max(abs(it.location.x - t.location.x), abs(it.location.y - t.location.y)) <= 1 }) {
                hit(p, CombatStyle.MELEE, SHOVE_MAX, 1)
                val c = k.centerLocation
                val back = p.location.transform(Integer.signum(p.location.x - c.x), Integer.signum(p.location.y - c.y), 0)
                if (RegionManager.isTeleportPermitted(back)) teleport(p, back)
                p.properties.combatPulse.delayNextAttack(2)
            }
        }

        /**
         * Charge: along one axis toward his target, up to [CHARGE_TILES], hitting those in the lane (marked through the
         * wind-up); with room for two tiles or fewer, the wall impale on his target at once instead.
         */
        fun charge(): Int {
            val k = king ?: return 1
            val p = target() ?: return 1
            val sw = k.location
            val dx = p.location.x - (sw.x + 2)
            val dy = p.location.y - (sw.y + 2)
            val (sx, sy) = when {
                abs(dx) >= abs(dy) && dx != 0 -> Integer.signum(dx) to 0
                dy != 0 -> 0 to Integer.signum(dy)
                else -> 1 to 0
            }
            fun edge(d: Int, i: Int) = if (sx != 0) sw.transform(if (sx > 0) 4 + d else -d, i, 0) else sw.transform(i, if (sy > 0) 4 + d else -d, 0)
            var room = 0
            while (room < CHARGE_TILES && (0..4).all { RegionManager.isTeleportPermitted(edge(room + 1, it)) }) room++
            k.animate(ANIM_MELEE)
            k.graphics(Graphics(RUSH))
            if (room <= 2) {
                strike(p, null, RandomFunction.random(IMPALE_MAX / 2, IMPALE_MAX + 1), 1, IMPALE_MAX)
                sendMessage(p, "<col=c08040>With no room to charge, the King impales you against the wall!</col>")
                return SPEED.getValue(stance)
            }
            val lane = (1..room).flatMap { d -> (0..4).map { edge(d, it) } }
            hazards += Hazard(lane, 0, GameWorld.ticks + CHARGE_WINDUP, CHARGE_MAX, DUST_TILE) { hit ->
                teleport(k, sw.transform(sx * room, sy * room, 0))
                for (q in hit) strike(q, null, RandomFunction.random(CHARGE_MIN, CHARGE_MAX + 1), 0, CHARGE_MAX)
                shoveAside(sw.transform(sx * room, sy * room, 0))
            }
            for (q in players) sendMessage(q, "<col=c08040>The King lowers his head to charge!</col>")
            return CHARGE_WINDUP + 2
        }

        /** Beetlejuice: green goo holds one player till it sets, then he impales them, unless the team hurts him enough first. */
        fun goo(): Int {
            val k = king ?: return 1
            val p = target() ?: return 1
            k.animate(ANIM_GOO)
            k.graphics(Graphics(GOO_CAST))
            Projectile.magic(k, p, GOO, 41, 0, 40, 15).send()
            later(p, 2) {
                p.graphics(Graphics(GOO_HIT))
                stun(p, GOO_TICKS, false)
                goo = p
                gooEnds = GameWorld.ticks + GOO_TICKS
                gooSwings = 0
                for (q in players) sendMessage(q, "<col=3fa030>${if (q === p) "You are" else p.username + " is"} stuck in green goo! ${if (players.size == 1) "Pray against his melee." else "Attack the King to draw him off."}</col>")
            }
            return 5
        }

        /** A swing at the King by [by], landing [amount]: what draws him off the goo, and what the green aura heals. */
        fun damaged(by: Entity, amount: Int) {
            val k = king ?: return
            goo?.let { p ->
                if (by is Player && by !== p && ++gooSwings >= GOO_SWINGS) {
                    goo = null
                    p.locks.unlockMovement()
                    for (q in players) sendMessage(q, "<col=3fa030>The King turns on ${by.username}, and the goo holding ${p.username} breaks.</col>")
                    val turned = by.prayer.get(PrayerType.PROTECT_FROM_MELEE)
                    k.animate(ANIM_MELEE)
                    strike(by, CombatStyle.MELEE, if (turned) 0 else GOO_IMPALE, 1, GOO_IMPALE)
                    sendMessage(by, if (turned) "You turn the King's blow with your prayer." else "The King impales you in the goo's place.")
                }
            }
            if (aura == AURA_GREEN && amount > 0) k.skills.heal(amount * 3 / 4)
        }

        private fun impale(p: Player) {
            goo = null
            if (!players.contains(p) || !inLair(p)) return
            p.graphics(Graphics(GOO_HIT))
            // alone in the lair, nobody can draw him off: the player's own prayer turns it, as it does for one who drew him
            val alone = players.size == 1
            val turned = alone && p.prayer.get(PrayerType.PROTECT_FROM_MELEE)
            strike(p, if (alone) CombatStyle.MELEE else null, if (turned) 0 else GOO_IMPALE, 0, GOO_IMPALE)
            sendMessage(p, if (turned) "You turn the King's blow with your prayer." else "The goo hardens and the King impales you.")
        }

        private fun ranged() {
            val k = king ?: return
            k.animate(ANIM_RANGED)
            for (p in players) {
                Projectile.ranged(k, p, SPINE, 41, 36, 50, 15).send()
                hit(p, CombatStyle.RANGE, RANGED_MAX, 2 + (k.location.getDistance(p.location) / 6).toInt())
            }
        }

        /** Binding: darts that hold most of the team in place. */
        private fun binding() {
            val k = king ?: return
            k.animate(ANIM_RANGED)
            for (p in players) {
                Projectile.ranged(k, p, SPINE, 41, 36, 50, 15).send()
                if (RandomFunction.random(100) < BIND_PERCENT) later(p, 2) {
                    p.walkingQueue.reset()
                    p.locks.lockMovement(BIND_TICKS)
                    sendMessage(p, "<col=c08040>A binding dart pins you in place!</col>")
                }
            }
        }

        /** Fragmentation: bleeding darts in three players, tripled on the move. */
        private fun frag() {
            val k = king ?: return
            k.animate(ANIM_RANGED)
            for (p in randomPlayers(3)) {
                Projectile.ranged(k, p, SPINE, 41, 36, 50, 15).send()
                later(p, 2) { p.graphics(Graphics(FRAG_BLEED)) }
                bleed(p, FRAG_MAX, MOVING)
            }
        }

        /** The stun aura: those near him stunned. */
        private fun stunAura(ticks: Int) {
            val k = king ?: return
            k.animate(ANIM_STUN)
            for (p in players) if (gap(k, p.location) <= QUAKE_REACH) stun(p, ticks, false)
        }

        /** Incendiary: a light shot at three players, then a burst a protection prayer cuts to under half. */
        private fun incendiary() {
            val k = king ?: return
            k.animate(ANIM_RANGED)
            for (p in randomPlayers(3)) {
                Projectile.ranged(k, p, SPINE, 41, 36, 50, 15).send()
                later(p, INCENDIARY_TICKS) {
                    p.graphics(Graphics(INCENDIARY_BURST))
                    val rolled = RandomFunction.random(INCENDIARY_MIN, INCENDIARY_MAX + 1)
                    strike(p, CombatStyle.RANGE, if (p.prayer.get(PrayerType.PROTECT_FROM_MISSILES)) rolled * 2 / 5 else rolled, 0, INCENDIARY_MAX, rolled)
                }
            }
        }

        /**
         * [orbs], each on its tiles (Wrack's one a player, Wild magic's a pair), bursting together in [ORB_TICKS] in the 5x5
         * round each tile: one hit of up to [max] from every orb that catches a player ("getting hit by multiple of these
         * orbs at once is almost instant death": spread out, and off the marks).
         */
        private fun orbs(orbs: List<List<Location>>, max: Int, burn: Boolean = false) {
            val k = king ?: return
            val tiles = orbs.flatten()
            k.visualize(ANIM_MAGIC, Graphics(ORB_CAST))
            for (tile in tiles) Projectile.create(k.centerLocation, tile, ORB, 60, 0, 30, 60, 16, 0).send()
            hazards += Hazard(tiles, 2, GameWorld.ticks + ORB_TICKS, max, ORB) { hit ->
                for (tile in tiles) sendGraphics(Graphics(ORB_BURST), tile)
                for (p in hit) {
                    for (orb in orbs) if (orb.any { Mark(it, 2, 0, max).covers(p.location) }) strike(p, null, RandomFunction.random(ORB_MIN, max + 1), 0, max)
                    if (burn) bleed(p, COMBUST_BURN, 1)
                }
            }
            for (p in players) sendMessage(p, "<col=8040c0>Orbs of magic land around you!</col>")
        }

        private fun combust() = orbs(randomPlayers(1).map { listOf(it.location) }, ORB_MAX, burn = true)

        /** Impact: magic at everyone, stunning those it hits. */
        private fun impact() {
            val k = king ?: return
            k.visualize(ANIM_MAGIC, Graphics(IMPACT_CAST))
            for (p in players) {
                Projectile.magic(k, p, IMPACT, 41, 36, 50, 15).send()
                val delay = 2 + (k.location.getDistance(p.location) / 5).toInt()
                if (hit(p, CombatStyle.MAGIC, IMPACT_MAX, delay) > 0) later(p, delay) { p.graphics(Graphics(IMPACT_HIT)); stun(p, STUN_TICKS, false) }
            }
        }

        /** Dig: down into the sand, the 5x5 round his target's tile cracking, then up through it in a burst of spikes. */
        fun dig(): Int {
            val k = king ?: return 1
            val p = target() ?: return 1
            k.animate(ANIM_BURROW)
            sendGraphics(Graphics(DUST), k.centerLocation)
            burrowed = true
            val at = p.location
            runWorldTask(2) {
                if (over) return@runWorldTask
                k.isInvisible = true
                for (q in players) sendMessage(q, "<col=c08040>The ground cracks as the King burrows beneath it!</col>")
            }
            hazards += Hazard(listOf(at), 2, GameWorld.ticks + 2 + DIG_TICKS, DIG_DAMAGE, DUST_TILE) { hit ->
                k.isInvisible = false
                val up = emergeAt(at)
                teleport(k, up)
                k.visualize(ANIM_EMERGE, Graphics(DUST))
                for (dx in -2..2) for (dy in -2..2) if ((dx + dy) % 2 == 0) spikes += addScenery(DIG_SPIKE, at.transform(dx, dy, 0), RandomFunction.random(4), 10) to GameWorld.ticks + 4
                for (q in hit) strike(q, null, RandomFunction.random(DIG_DAMAGE / 2, DIG_DAMAGE + 1), 0, DIG_DAMAGE)
                shoveAside(up)
                burrowed = false
            }
            return 2 + DIG_TICKS + 3
        }

        /** Whoever is under his 5x5 at [sw], shoved aside to the nearest tile clear of it. */
        private fun shoveAside(sw: Location) {
            val under = { l: Location -> l.x in sw.x..sw.x + 4 && l.y in sw.y..sw.y + 4 }
            for (p in players) if (under(p.location)) {
                val out = (1..4).asSequence().flatMap { r -> (-r..r).asSequence().flatMap { dx -> (-r..r).asSequence().map { dy -> p.location.transform(dx, dy, 0) } } }
                    .firstOrNull { !under(it) && RegionManager.isTeleportPermitted(it) } ?: continue
                teleport(p, out)
            }
        }

        /** Where he comes up: centred on [at] if his 5x5 fits there, else where he went down. */
        private fun emergeAt(at: Location): Location {
            val sw = at.transform(-2, -2, 0)
            val fits = (0..4).all { dx -> (0..4).all { dy -> RegionManager.isTeleportPermitted(sw.transform(dx, dy, 0)) } }
            return if (fits) sw else king!!.location
        }

        fun aura(gfx: Int): Int {
            val k = king ?: return 1
            aura = gfx
            auraEnds = GameWorld.ticks + AURA_TICKS
            k.graphics(Graphics(gfx))
            for (p in players) sendMessage(p, if (gfx == AURA_GREEN) "<col=3fa030>A green aura surrounds the King: he heals from the damage he takes.</col>"
                else "<col=c03030>A red aura surrounds the King: he heals from the damage he deals.</col>")
            return 2
        }

        /** The Queen's transformation into another stance; its rotation starts over. */
        fun switch(to: Int = STANCES.filter { it != stance }.let { it[RandomFunction.random(it.size)] }): Int {
            val k = king ?: return 1
            step = 0
            k.visualize(ANIM_TRANSFORM, transformGfx(to))
            runWorldTask(2) { if (!over && k.skills.lifepoints > 0) { k.transformWithHpCarryover(to); hitpoints(k, scaled(HITPOINTS), k.skills.lifepoints) } }
            return 6
        }

        /**
         * The marauders: the stun aura, then a wave (5, then 10) rising out of the floor all over the chamber (2013's: a
         * random tile of the 20 by 20 round its middle), each going for a player of its own, as an aggressive monster
         * picks among those already fighting; one that rises on a player's tile hits them.
         */
        fun marauders(): Int {
            val k = king ?: return 1
            val count = MARAUDER_WAVES[min(waves, MARAUDER_WAVES.size - 1)]
            waves++
            stunAura(1)
            for (p in players) sendMessage(p, "<col=c08040>The King roars, and his exiles answer!</col>")
            val middle = local(KING_SPAWN).transform(2, 2, 0)
            val west = MARAUDER_WEST.map { (x, y) -> local(BASE_X + x, BASE_Y + y) }
            for (i in 0 until count) {
                val at = (1..10).asSequence().map { middle.transform(RandomFunction.random(-10, 10), RandomFunction.random(-10, 10), 0) }
                    .firstOrNull { RegionManager.isTeleportPermitted(it) && gap(k, it) > 0 } ?: free(west[i % west.size], i / west.size)
                val m = Exile(at)
                m.isRespawn = false
                setAttribute(m, ATTR_LAIR, this)
                m.init()
                hitpoints(m, scaled(MARAUDER_HP))
                sendGraphics(Graphics(DUST), at)
                marauders += m
                val near = players.filter { inLair(it) }
                for (p in near) if (p.location == at) strike(p, null, RandomFunction.random(SPAWN_MIN, SPAWN_MAX + 1), 1, SPAWN_MAX)
                if (near.isNotEmpty()) m.attack(near[RandomFunction.random(near.size)])
            }
            return 4
        }

        /** A walkable tile [ring] tiles out from [at] (or [at] itself). */
        private fun free(at: Location, ring: Int): Location {
            if (ring == 0) return at
            for (dx in -ring..ring) for (dy in -ring..ring) {
                val t = at.transform(dx, dy, 0)
                if (max(abs(dx), abs(dy)) == ring && RegionManager.isTeleportPermitted(t)) return t
            }
            return at
        }

        /** A killing blow below [REVIVE_BELOW] fails one time in five, once a fight, as he revives. */
        fun cheatsDeath(hit: Int): Boolean {
            val k = king ?: return false
            if (revived || k.skills.lifepoints > scaled(REVIVE_BELOW) || hit < k.skills.lifepoints || RandomFunction.random(5) != 0) return false
            revived = true
            k.skills.lifepoints = scaled(REVIVE_TO)
            k.visualize(ANIM_TRANSFORM, transformGfx(k.id))
            for (p in players) sendMessage(p, "<col=c03030>The Kalphite King refuses to die!</col>")
            return true
        }

        /** Each fighter's share of the damage on him: who hit him and is still here (no bots, as Nex's). */
        fun shares(): Map<Player, Double> {
            val log = king?.impactHandler?.playerImpactLog ?: return emptyMap()
            val total = log.values.sum().coerceAtLeast(1)
            return players.filter { !it.isArtificial && (log[it.details.uid] ?: 0) > 0 }.associateWith { log.getValue(it.details.uid).toDouble() / total }
        }

        /** The fighters while his table is dealt out, each with their share. */
        private var dealing: Map<Player, Double>? = null

        /**
         * His table's roll ([drops]): the killer's becomes one roll for each fighter, each with its drygore chance by share,
         * dropped through the table as any NPC's (collection log, LootShare, drop messages).
         */
        fun loot(k: NPC, looter: Entity, drops: ArrayList<Item>) {
            val deal = dealing
            if (deal != null) {
                val share = deal[looter] ?: return
                if (platform.scaling.Drops.roll((DRYGORE_ONE_IN / share).toInt().coerceAtLeast(1))) drops += Item(DRYGORES[RandomFunction.random(DRYGORES.size)])
                return
            }
            drops.clear()
            val shares = shares()
            dealing = shares
            try { for (p in shares.keys) k.definition.dropTables.drop(k, p) } finally { dealing = null }
        }

        fun killed() {
            over = true
            clearUp()
            for (p in players) {
                val kc = getAttribute(p, KC, 0) + 1
                setAttribute(p, KC, kc)
                sendMessage(p, "Your Kalphite King kill count is: <col=ff0000>$kc</col>.")
            }
        }

        private fun clearUp() {
            for (m in marauders) if (m.isActive) m.clear()
            marauders.clear()
            for ((s, _) in spikes) removeScenery(s)
            spikes.clear()
            hazards.clear()
            under.clear()
            goo?.locks?.unlockMovement()
            goo = null
        }

        fun end() {
            if (!over) over = true
            clearUp()
            king?.let { if (it.isActive && it.skills.lifepoints > 0) it.clear() }
            for (p in players.toList()) if (lair(p) === this) { removeAttribute(p, ATTR_LAIR); clearLogoutListener(p, LOGOUT) }
            lairs.remove(this)
            if (!released) { released = true; content.boss.release(regionIds) } // the copy goes once its last player is out
        }

        /** Template coordinates of a live tile, for tests. */
        fun template(l: Location): Location = Location.create(l.x - base.x + BASE_X, l.y - base.y + BASE_Y, l.z)
    }

    fun protection(style: CombatStyle): PrayerType = when (style) {
        CombatStyle.MELEE -> PrayerType.PROTECT_FROM_MELEE
        CombatStyle.RANGE -> PrayerType.PROTECT_FROM_MISSILES
        else -> PrayerType.PROTECT_FROM_MAGIC
    }

    private var zoneConfigured = false

    /** Down the hive's tunnel: into the lair where the player's team still fights the King, else one of their own. */
    @JvmStatic fun enter(player: Player): Lair {
        lair(player)?.leave(player)
        val team = lairs.lastOrNull { l -> !l.private && !l.over && l.players.any { sameTeam(it, player) } }
        if (team != null) { team.join(player); return team }
        val lair = create(false)
        lair.join(player)
        runWorldTask(4) { if (!lair.over && lair.king == null) lair.begin() }
        return lair
    }

    /** A lair of its own (an RL seat's): no one in it till join(), no King till begin(), and never one [enter] hands out. */
    @JvmStatic fun open(): Lair = create(true)

    private fun create(private: Boolean): Lair {
        val regions = DynamicRegion.create(LAIR)
        if (!zoneConfigured) { ZoneBuilder.configure(LairZone); zoneConfigured = true }
        regions.forEach { LairZone.registerRegion(it.id); MultiwayCombatZone.getInstance().registerRegion(it.id) }
        val lair = Lair(regions.first().baseLocation, regions.map { it.id }.toSet(), private)
        lairs += lair
        return lair
    }

    object LairZone : MapZone("kalphite king's lair", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        /** An ordinary death, its grave in the hive's graveyard (content.boss.graveOutside); an RL seat's is safe. */
        override fun death(e: Entity, killer: Entity?): Boolean {
            val p = e as? Player ?: return false
            val l = lair(p) ?: return false
            if (!l.private) return false
            l.leave(p)
            p.properties.teleportLocation = OUTSIDE
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            val l = lair(p) ?: return true
            if (!logout) runWorldTask(1) { if (lair(p) === l && !l.inLair(p)) l.leave(p) }
            return true
        }
    }

    /** The King: driven by his lair's tick, never by the combat pulse. */
    class Behavior : NPCBehavior(*STANCES) {
        private fun lair(self: NPC): Lair? = getAttribute<Lair?>(self, ATTR_LAIR, null)

        override fun tick(self: NPC): Boolean {
            val l = lair(self)
            if (l == null || l.king !== self || (l.over && self.skills.lifepoints > 0)) {
                if (self.isActive && self.skills.lifepoints > 0) self.clear()
                return false
            }
            l.tick()
            return true
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val l = lair(self) ?: return false
            return !l.burrowed && (attacker !is Player || l.players.contains(attacker))
        }

        override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
            val l = lair(self) ?: return
            val total = max(0, state.estimatedHit) + max(0, state.secondaryHit)
            if (l.cheatsDeath(total)) { state.estimatedHit = 0; state.secondaryHit = -1 }
        }

        override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
            lair(self)?.damaged(attacker, max(0, state.estimatedHit) + max(0, state.secondaryHit))
        }

        override fun onDeathStarted(self: NPC, killer: Entity) {
            lair(self)?.killed()
        }

        override val lootsEachPlayer get() = true

        override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
            lair(self)?.loot(self, killer, drops) ?: drops.clear()
        }
    }

    /**
     * One of the King's own marauders: Protect from Magic turns half its spell, not all, as 2013's prayers did every
     * monster's (the wiki's page of 2013-08-22); his minions were "stronger and more accurate" from June 2013 on.
     */
    class Exile(at: Location) : NPC(MARAUDER, at) {
        override fun getFormattedHit(state: BattleState, hit: Int): Double =
            (if ((state.victim as? Player)?.hasProtectionPrayer(state.style) == true) hit / 2 else hit).toDouble()
    }

    /** The marauders: magic to [MARAUDER_MAX], a weak poison; a lair's gone with their King, the graveyard's guards stay. */
    class MarauderBehavior : NPCBehavior(MARAUDER) {
        override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
            // a spell's hit is on its target's state, not the swing's
            val hits = state.targets ?: arrayOf(state)
            for (s in hits) {
                if (s.estimatedHit > 0 && s.maximumHit > MARAUDER_MAX) s.estimatedHit = s.estimatedHit * MARAUDER_MAX / s.maximumHit
                s.maximumHit = MARAUDER_MAX
            }
            if (hits.any { it.estimatedHit > 0 } && RandomFunction.random(4) == 0) applyPoison(victim, self, 20)
        }

        override fun tick(self: NPC): Boolean {
            val l = getAttribute<Lair?>(self, ATTR_LAIR, null) ?: return true
            if (l.over) { if (self.isActive) self.clear(); return false }
            return true
        }

        /** 2013's table (data/configs/drop_tables.json): the King's own marauders drop only its sharks and the two potions dropped only at him; the hive's never those potions. */
        override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
            if (getAttribute<Lair?>(self, ATTR_LAIR, null) != null) drops.retainAll { it.id in KING_MARAUDER_DROPS }
            else drops.removeAll { it.id in KING_ONLY_DROPS }
        }
    }

    /** The hive's worker, soldier and paragon: 2013's max hits (188 and 240 life points, 19 and 24 here); the soldier's and paragon's hits poison. */
    class HiveBehavior : NPCBehavior(WORKER, SOLDIER, PARAGON) {
        override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
            val max = if (self.id == WORKER) 19 else 24
            if (state.estimatedHit > 0 && state.maximumHit > max) state.estimatedHit = state.estimatedHit * max / state.maximumHit
            state.maximumHit = max
            if (self.id != WORKER && state.estimatedHit > 0 && RandomFunction.random(4) == 0) applyPoison(victim, self, 30)
        }
    }

    /** The potions 2013's marauders drop only at the King (prayer potion (3), super restore (4)), and his marauders' whole drop. */
    private val KING_ONLY_DROPS = setOf(139, 3024)
    private val KING_MARAUDER_DROPS = KING_ONLY_DROPS + 385

    /** An NPC's stats on its definition, before any is spawned (as content.boss.nex.Prison sets Nex's). */
    @JvmStatic fun stats(id: Int, hp: Int, att: Int, str: Int, def: Int, range: Int, magic: Int, speed: Int, style: CombatStyle, bonuses: IntArray,
                         attack: Int, defend: Int, death: Int, aggressive: Boolean, examine: String, extra: Map<String, Any> = emptyMap()) {
        NPCDefinition.forId(id).handlers.apply {
            this[NPCConfigParser.LIFEPOINTS] = hp
            this[NPCConfigParser.ATTACK_LEVEL] = att
            this[NPCConfigParser.STRENGTH_LEVEL] = str
            this[NPCConfigParser.DEFENCE_LEVEL] = def
            this[NPCConfigParser.RANGE_LEVEL] = range
            this[NPCConfigParser.MAGIC_LEVEL] = magic
            this[NPCConfigParser.ATTACK_SPEED] = speed
            this[NPCConfigParser.COMBAT_STYLE] = style
            this[NPCConfigParser.BONUSES] = bonuses
            for (key in listOf(NPCConfigParser.MELEE_ANIMATION, NPCConfigParser.RANGE_ANIMATION, NPCConfigParser.MAGIC_ANIMATION))
                this[key] = Animation(attack, Priority.HIGH)
            this[NPCConfigParser.DEFENCE_ANIMATION] = Animation(defend, Priority.HIGH)
            this[NPCConfigParser.DEATH_ANIMATION] = Animation(death, Priority.HIGH)
            this[NPCConfigParser.AGGRESSIVE] = aggressive
            this[NPCConfigParser.AGGRESSIVE_RADIUS] = 8
            this[NPCConfigParser.RESPAWN_DELAY] = 25
            this[NPCConfigParser.POISON_IMMUNE] = true
            this[NPCConfigParser.EXAMINE] = examine
            putAll(extra)
        }
    }

    /** Each stance's accuracy, and its defences (stab, slash, crush, magic, ranged): low against its weakness. */
    private fun stanceBonuses(id: Int, weak: Int) = IntArray(15) { if (it < 5) ACCURACY.getValue(id) else if (it < 10) 300 else 0 }.also { it[5 + weak] = 40 }

    fun configure() {
        stats(MELEE, HITPOINTS, 300, 300, DEFENCE, 300, 300, 6, CombatStyle.MELEE, stanceBonuses(MELEE, 3), KING_MELEE, KING_DEFEND, KING_DEATH, false,
            "The exiled king of the kalphite. His wings are yellow: he fights up close, and fire burns him.")
        stats(RANGED, HITPOINTS, 300, 300, DEFENCE, 300, 300, 5, CombatStyle.RANGE, stanceBonuses(RANGED, 0), KING_RANGED, KING_DEFEND, KING_DEATH, false,
            "The exiled king of the kalphite. His wings are green: he spits spines, and a stab finds the gaps in his shell.")
        stats(MAGIC, HITPOINTS, 300, 300, DEFENCE, 300, 300, 5, CombatStyle.MAGIC, stanceBonuses(MAGIC, 4), KING_MAGIC, KING_DEFEND, KING_DEATH, false,
            "The exiled king of the kalphite. His wings are blue: he casts, and arrows pierce him.")
        // 2013's: level 155, a mage of Magic 70 and Defence 70 (the wiki's infobox of 2014-04-25; levels mean the same in
        // both games), 5,000 life points, weak to arrows; the cache's swing every 6 ticks and rating of 2,178,
        // 2.5 F(85), which lands 79% on a 99 in Torva by the King's rule; the guardian 7,000, melee
        stats(MARAUDER, MARAUDER_HP, 1, 1, 70, 1, 70, 6, CombatStyle.MAGIC, intArrayOf(0, 0, 0, 180, 0, 60, 60, 60, 100, 0, 0, 0, 0, 0, 0),
            PARAGON_ANIMS.first, MARAUDER_DEFEND, MARAUDER_DEATH, true, "An exile of the hive, loyal to its King.")
        stats(GUARDIAN, 70, 110, 110, 110, 1, 1, 4, CombatStyle.MELEE, intArrayOf(0, 0, 0, 0, 0, 25, 25, 5, 50, 50, 0, 0, 0, 0, 0),
            GUARDIAN_BITE, MARAUDER_DEFEND, MARAUDER_DEATH, true, "It guards the way to the exiled King.")
        // the wiki's infoboxes of early 2014: the worker 5,400 life points, Attack and Defence 54, melee, not aggressive;
        // the soldier and the paragon 6,000, Attack, Defence and Magic 60, aggressive, melee and magic; weak to water
        // spells (magic) but the paragon, weak to arrows
        fun exile(id: Int, hp: Int, style: CombatStyle, anims: Triple<Int, Int, Int>, aggressive: Boolean, examine: String) =
            stats(id, hp, hp, hp, hp, 1, if (id == WORKER) 1 else hp, 4, style,
                intArrayOf(0, 0, 0, 0, 0, 40, 40, 40, 40, 40, 0, 0, 0, 0, 0).also { it[if (id == PARAGON) 9 else 8] = 10 },
                anims.first, anims.second, anims.third, aggressive, examine)
        exile(WORKER, 54, CombatStyle.MELEE, WORKER_ANIMS, false, "Loyal to the Exiled Kalphite Queen.")
        exile(SOLDIER, 60, CombatStyle.MELEE, SOLDIER_ANIMS, true, "A fierce warrior for the Exiled Kalphite Queen.")
        exile(PARAGON, 60, CombatStyle.MAGIC, PARAGON_ANIMS, true, "This kalphite can fling bolts of raw magical energy.")
    }

    /** The shared hive's exiles: the graveyard's guards and [HIVE_SPAWNS], each where 2013 has it. */
    @JvmStatic fun spawnHive(): List<NPC> =
        (HIVE_SPAWNS.flatMap { (id, at) -> at.map { id to it } } + GRAVEYARD_MARAUDERS.map { MARAUDER to it })
            .map { (id, at) -> NPC(id, at).apply { isWalks = true; walkRadius = 3; init() } }


    class Listeners : InteractionListener {
        override fun defineListeners() {
            configure()
            spawnHive()
            on(SPIKE, IntType.SCENERY, "enter") { player, _ ->
                sendMessage(player, "You squeeze down into the burrow beneath the spike.")
                teleport(player, HIVE_ARRIVE)
                return@on true
            }
            on(HIVE_EXIT, IntType.SCENERY, "climb-up") { player, _ -> teleport(player, OUTSIDE); return@on true }
            // 2013's is blocked until cleared once; ours is always open
            on(HIVE_SQUEEZE, IntType.SCENERY, "squeeze-through") { player, _ ->
                teleport(player, if (player.location.x <= (SQUEEZE_WEST.x + SQUEEZE_EAST.x) / 2) SQUEEZE_EAST else SQUEEZE_WEST)
                return@on true
            }
            on(HIVE_PIT, IntType.SCENERY, "enter") { player, _ ->
                if (platform.live.Update.refuse(player, "boss fights")) return@on true
                val lair = enter(player)
                sendMessage(player, if (lair.players.size == 1) "You crawl down into the King's lair." else "You crawl down into the lair after your team.")
                return@on true
            }
            on(LAIR_EXIT, IntType.SCENERY, "exit") { player, _ ->
                lair(player)?.leave(player)
                teleport(player, HIVE_TUNNEL_SIDE)
                return@on true
            }
        }
    }
}
