package platform.rl

import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsClock
import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsGameArea
import content.minigame.castlewars.CastleWarsListeners
import content.minigame.castlewars.CastleWarsTeam
import content.minigame.castlewars.CastleWarsWaitingArea
import content.minigame.castlewars.FlagState
import core.api.MapArea
import core.game.container.impl.EquipmentContainer
import core.game.global.action.ClimbActionHandler
import core.game.global.action.DoorActionHandler
import core.game.global.action.SpecialLadders
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Castle Wars as an RL task: `castlewars`, the set's players (2 to [MAX], seats alternating Saradomin
 * and Zamorak, seat 0 Saradomin's) in the engine's own game (content.minigame.castlewars: CastleWarsGame's clock, flags
 * and score, the arena's multi-combat and safe death, the respawn rooms, the castles' doors and stairs). Kits are
 * duel_macro_mixed draws without their hats and capes (the portal lets nobody in wearing either, and the arena takes any
 * put on: content.minigame.castlewars.CastleWarsGame.noHeadgear), so each wears its team's hooded cloak and hood. The
 * game starts as the waiting rooms' would (CastleWarsGame.startGame: each to its respawn room), with no wait.
 *
 * The space is the Fight Pit's shape over two teams: duel_macro's fight against one enemy, the side's focus, with a walk
 * in place of the move, a target head choosing the focus among the enemies, an act head for the game's clicks (the
 * standard on a stand or the ground, the bandages, a door) and a `castlewars` entry that sees the game as the player's
 * client would: the team overlay's clock and score, and the players and barricades its view holds ([Sight]). The walk's
 * goes take the castles' ways one hop at a time ([route]: a respawn room's energy barrier, a large door opened when
 * shut, a castle's stairs between its floors); a focus out of view is out of reach, its opponent and fight entries zero
 * and the attack closed.
 *
 * The game is the episode of all its players: it ends for everyone at the game's end (CastleWarsGame.endGame) or at the
 * budget. A capture pays its team's seats +1 and the other team's -1 (zero-sum; a game's return is its score's margin).
 * The castles' tools are in it too: breaking a large door down and mending it, the catapults and the
 * explosive potions, the climbing ropes, the barricades, and the tunnels under the field: their ladders and trapdoors
 * (act 10), the rocks at their four mouths (a pickaxe's Mine, an explosive potion twice) and the cave walls that bring
 * them down again (act 11). The tunnels are a level of their own ([level] -1, under the ground floor); the entry reads
 * their tiles laid under the field ([flatY]), and the walk's goes do not go there: steps and the climb do.
 */
object Castle {
    const val SPACE = "castlewars"
    /** The game's twenty minutes (CastleWars.gameTimeMinutes) and a little: the game's end comes first. */
    const val BUDGET = 2100
    /** The most seats a game takes: CastleWarsGame has no cap of its own (it balances its sides on people), so 25 a team. */
    const val MAX = 50
    /** The entry's slots: every other player a game holds, those the seat sees ([Sight]) filling them. */
    const val SLOTS = MAX - 1
    /** The attackers column's scale. */
    const val ATTACKERS = 7.0
    const val LEG = 16
    /** The lobby by the bank, where a game's players are kitted (CastleWars.lobbyBankArea's corner), five a row. */
    val LOBBY: Location = Location.create(2440, 3086, 0)
    /** The field's middle (the arena's point of symmetry), which the pit-like entry's tiles count from, and their scale. */
    val MIDDLE: Location = Location.create(2400, 3104, 0)
    const val SPAN = 32.0

    val task = Episodes.Task("castlewars", "Castle Wars: the set's players (2 to $MAX, seats alternating Saradomin and Zamorak) in the engine's " +
        "game, multi-combat and safe, a death back in the team's respawn room. Kits are duel_macro_mixed draws without hats or capes. A capture " +
        "pays the capturing team's seats +1 and the other's -1; the game is everyone's episode and ends at the game's clock. The space is `$SPACE`.",
        LOBBY, 50, BUDGET, emptyMap(), success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, spaceName = SPACE)

    fun owns(task: Episodes.Task) = task.space == SPACE

    /** The game's content, which a world's startup loads and a lean test world does not. */
    internal fun ready() {
        if ("CastleWarsGameAreaMapArea" in MapArea.zoneMaps) return
        for (c in listOf(CastleWarsClock(), CastleWarsListeners(), CastleWarsWaitingArea(), CastleWarsGameArea())) core.plugin.ClassScanner.loadContentInterface(c)
    }

    fun team(i: Int) = if (i % 2 == 0) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
    fun first(i: Int, n: Int) = (i + 1) % n

    /** A hat or cape slot's item (head 0, cape 1): the arena's rule. */
    private fun hatOrCape(id: Int) = Duel.slot(id) == EquipmentContainer.SLOT_HAT || Duel.slot(id) == EquipmentContainer.SLOT_CAPE

    /** [b] as the arena has it: its sets without their hats and capes, so a switch puts on the rest under the team's hood
     *  and cloak (a pure's whip set, its obsidian cape left out, is still its melee). */
    fun kit(b: Duel.Build): Duel.Build = Duel.Build(b.name, b.stats, b.sets.map { s -> s.filter { !hatOrCape(it) } }, b.food, b.foods, b.combo, b.combos,
        b.potions, b.boosts, quests = b.quests, spellbook = b.spellbook, steps = b.steps, ammo = b.ammo, runes = b.runes, arenaRules = b.arenaRules,
        smite = b.smite, styleBoosts = b.styleBoosts, items = b.items, attributes = b.attributes, tierDown = b.tierDown, ring = b.ring, clicks = b.clicks,
        tierOf = b.tierOf, curses = b.curses)

    /** [b]'s fixture in the lobby, the set's [i]th player: its hats and capes left out, worn or carried. */
    fun fixture(b: Duel.Build, i: Int): Map<String, Any?> {
        ready()
        val f = b.fixture(LOBBY.transform(i % 5, i / 5, 0)).toMutableMap()
        @Suppress("UNCHECKED_CAST") fun strip(k: String) { f[k] = (f[k] as List<Map<String, Any?>>).filter { !hatOrCape(it["id"] as Int) } }
        strip("worn"); strip("inventory")
        return f
    }

    // ---- the arena's ways (both teams' as the cache has them; CwSurvey's walk of the map) ----

    /** A castle's stairs: from [at] on its floor, up or down a floor (the listener's Climb-up on Steps, Climb-down on a Staircase). */
    class Stair(val at: Location, val up: Boolean) {
        val option get() = if (up) "climb-up" else "climb-down"
        fun scenery(): Scenery? = RegionManager.getObject(at)
        /** where a click on it walks to (ClimbActionHandler.getDestination) */
        fun front(): Location = ClimbActionHandler.getDestination(scenery()!!) ?: at
        /** where it lands (ClimbActionHandler.climbLadder's) */
        fun dest(): Location = SpecialLadders.getDestination(at) ?: ClimbActionHandler.getDestination(ClimbActionHandler.getLadder(scenery()!!, !up)!!)
    }
    /** Each team's stairs by floor: [0] up from the ground, [1] down from 1, [2] up from 1, [3] down from 2, [4] up from 2, [5] down from the top. */
    val STAIRS = mapOf(
        CastleWarsTeam.SARADOMIN to listOf(Stair(Location(2419, 3078, 0), true), Stair(Location(2419, 3080, 1), false), Stair(Location(2428, 3081, 1), true),
            Stair(Location(2430, 3081, 2), false), Stair(Location(2425, 3076, 2), true), Stair(Location(2425, 3074, 3), false)),
        CastleWarsTeam.ZAMORAK to listOf(Stair(Location(2380, 3129, 0), true), Stair(Location(2380, 3127, 1), false), Stair(Location(2371, 3126, 1), true),
            Stair(Location(2369, 3126, 2), false), Stair(Location(2374, 3131, 2), true), Stair(Location(2374, 3133, 3), false)))
    /** Each respawn room's energy barriers (the room's side of each is the barrier's own tile). */
    val BARRIERS = mapOf(CastleWarsTeam.SARADOMIN to listOf(Location(2423, 3076, 1), Location(2426, 3080, 1)),
        CastleWarsTeam.ZAMORAK to listOf(Location(2373, 3127, 1), Location(2376, 3131, 1)))
    /** Each castle's large doors (the leaf a click opens first), the tile inside each leaf's and outside it. */
    val DOORS = mapOf(CastleWarsTeam.SARADOMIN to listOf(Location(2426, 3088, 0), Location(2427, 3088, 0)), CastleWarsTeam.ZAMORAK to listOf(Location(2373, 3119, 0), Location(2372, 3119, 0)))
    fun outside(t: CastleWarsTeam) = DOORS.getValue(t)[0].transform(0, if (t == CastleWarsTeam.SARADOMIN) 1 else -1, 0)
    fun inside(t: CastleWarsTeam) = DOORS.getValue(t)[0]
    val SIDE_DOORS = mapOf(CastleWarsTeam.SARADOMIN to Location(2415, 3073, 0), CastleWarsTeam.ZAMORAK to Location(2385, 3134, 0))
    /** Each castle's supply room (its ground floor's corner of six tables): the tile a go heads for, each table's tile by
     *  the item a take gives; a take reaches a table within [REACH] tiles (the walk of a click on it left out). */
    val SUPPLIES = mapOf(CastleWarsTeam.SARADOMIN to Location(2427, 3074, 0), CastleWarsTeam.ZAMORAK to Location(2372, 3133, 0))
    val SUPPLY_TABLES = mapOf(
        CastleWarsTeam.SARADOMIN to mapOf(CastleWars.cwToolkit to Location(2429, 3075, 0), CastleWars.cwBarricade to Location(2429, 3073, 0), CastleWars.cwExplosivePotion to Location(2426, 3075, 0),
            CastleWars.cwClimbingRope to Location(2426, 3073, 0), CastleWars.cwRock to Location(2423, 3075, 0), org.rs09.consts.Items.BRONZE_PICKAXE_1265 to Location(2423, 3073, 0)),
        CastleWarsTeam.ZAMORAK to mapOf(CastleWars.cwToolkit to Location(2370, 3131, 0), CastleWars.cwBarricade to Location(2370, 3133, 0), CastleWars.cwExplosivePotion to Location(2373, 3131, 0),
            CastleWars.cwClimbingRope to Location(2373, 3133, 0), CastleWars.cwRock to Location(2376, 3131, 0), org.rs09.consts.Items.BRONZE_PICKAXE_1265 to Location(2376, 3133, 0)))
    const val REACH = 4
    /** Each respawn room's bandage table. */
    val TABLES = mapOf(CastleWarsTeam.SARADOMIN to Location(2423, 3078, 1), CastleWarsTeam.ZAMORAK to Location(2376, 3128, 1))
    /** A castle's ground floor inside its walls. */
    private fun inner(t: CastleWarsTeam, l: Location) = if (t == CastleWarsTeam.SARADOMIN) l.x in 2414..2431 && l.y in 3072..3088 else l.x in 2368..2385 && l.y in 3119..3135

    /** Where [l] is on the castles' ways: (castle, floor) with floor 4 a respawn room, or null for the field (-1, 0), or the tunnels and anything off the arena. */
    fun area(l: Location): Pair<Int, Int>? {
        if (l.y > 9000 || l.x !in 2368..2431 || l.y !in 3072..3135) return null
        for (t in CastleWarsTeam.values()) {
            if (t.respawnRoom.insideBorder(l)) return t.ordinal to 4
            if (l.z > 0 && (l.x >= 2400) == (t == CastleWarsTeam.SARADOMIN)) return t.ordinal to l.z
            if (l.z == 0 && inner(t, l)) return t.ordinal to 0
        }
        return -1 to 0
    }

    /** One hop of the way from [from] toward [to]: a walk, a climb, a pass through a barrier, a door to open. */
    sealed class Hop {
        class Walk(val to: Location) : Hop()
        class Climb(val stair: Stair) : Hop()
        class Pass(val barrier: Location) : Hop()
        class Open(val team: CastleWarsTeam) : Hop()
    }

    fun doorOpen(t: CastleWarsTeam) = (RegionManager.getObject(DOORS.getValue(t)[0])?.id ?: -1) !in CastleWars.largeDoorsClosed

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))

    /** The castles' ways as a graph (a respawn room to its floor 1, the floors by their stairs, the ground floor to the field
     *  by the large doors): the first hop from [from] to [to], null where there is none (the tunnels, off the arena). */
    fun route(from: Location, to: Location): Hop? {
        val a = area(from) ?: return null
        val b = area(to) ?: return null
        if (a == b) return Hop.Walk(to)
        val (c, z) = a
        if (c >= 0) {
            val t = CastleWarsTeam.values()[c]
            if (z == 4) return BARRIERS.getValue(t).minByOrNull { cheb(it, from) }!!.let { if (from == it) Hop.Pass(it) else Hop.Walk(it) }
            val st = STAIRS.getValue(t)
            val stair = when {
                b.first == c && b.second in 1..3 && b.second > z -> st[2 * z]     // up a floor
                b.first == c && b.second == 4 && z == 0 -> st[0]                  // the respawn room is floor 1's
                z > 0 && !(b.first == c && b.second == 4 && z == 1) -> st[2 * z - 1] // down a floor
                else -> null
            }
            if (stair != null) return stair.front().let { if (from == it) Hop.Climb(stair) else Hop.Walk(it) }
            if (z == 4 || (b.first == c && b.second == 4)) return null
            // the ground floor out to the field: through the large doors, opened when shut
            return door(t, from, out = true)
        }
        return door(CastleWarsTeam.values()[b.first], from, out = false)
    }

    private fun door(t: CastleWarsTeam, from: Location, out: Boolean): Hop {
        if (doorOpen(t)) return Hop.Walk(if (out) outside(t) else inside(t))
        if (DOORS.getValue(t).any { cheb(it, from) <= 1 }) return Hop.Open(t)
        return Hop.Walk(if (out) inside(t) else outside(t))
    }

    // ---- a game ----

    /** A game: its players in seat order, how it went. */
    class Game(val players: List<Player>, val eps: List<Episodes.Episode>) {
        var at = -1
        var over = false
        val score = IntArray(2)
        /** each seat's captures and standards taken, this step's */
        val captured = IntArray(players.size); val took = IntArray(players.size)
        /** each seat's entry slots as its last row showed them (the target head names a slot) */
        val shown = arrayOfNulls<List<Int>>(players.size)
        /** each seat's way along the stepping stones it last jumped onto (1 north, -1 south) */
        val stoneDir = IntArray(players.size)
        /** each seat's role ([ROLES]' index, -1 none), as env_reset's roles name them */
        val roles = IntArray(players.size) { i -> ROLES.index((eps[i].params["roles"] as? List<*>)?.getOrNull(i) as? String) }
        fun seat(p: Player) = players.indexOf(p)
    }
    private val games = java.util.WeakHashMap<Episodes.Episode, Game>()
    fun game(e: Episodes.Episode): Game? = games[e]
    private const val ATTR = "rl:castlewars"

    /** The world's own clocks (twenty minutes of its ticks, a dropped standard's two), which a set's `cw_ticks` stands in for. */
    private fun worldClocks() { CastleWarsGame.gameTicks = CastleWars.gameTimeMinutes * core.tools.ticksPerMinute; CastleWarsGame.droppedFlagTicks = 2 * core.tools.ticksPerMinute }

    /** Starts a game of [players] (game thread, their fixtures on, each side made with its [first] focus). A set's
     *  `cw_ticks` is its game's clock in ticks, as the kernel's game_ticks, whatever the world's tick (a dropped standard
     *  lies a tenth of it, the game's two minutes); the world's own clocks come back at the game's end ([update]). */
    fun start(players: List<Player>, eps: List<Episodes.Episode>) {
        ready()
        CastleWarsGame.reset()
        (eps[0].params["cw_ticks"] as? Int)?.takeIf { it > 0 }?.let { CastleWarsGame.gameTicks = it; CastleWarsGame.droppedFlagTicks = it / 10 }
        val g = Game(players, eps)
        for ((i, p) in players.withIndex()) {
            val t = team(i)
            p.setAttribute(ATTR, true)
            Sight.watch(p)
            p.settings.setRunToggled(true)
            // as the waiting room's areaEnter: the team's set, what was brought, its colours
            CastleWarsGame.waiting.getValue(t).add(p)
            CastleWarsGame.noteBrought(p)
            p.equipment.replace(Item(t.cloak), EquipmentContainer.SLOT_CAPE)
            CastleWarsGame.wearHood(p, t)
            games[eps[i]] = g
        }
        Rolls.with(players[0]) { CastleWarsGame.startGame() }
    }

    /** The people other than [names] in the world's game (playing while it runs, or waiting; a bot is the world's crowd),
     *  or a set's whose episode [live] says stands: a set left without its logout landing yet is no one's. */
    fun others(names: List<String>, live: (String) -> Boolean): List<String> =
        ((if (CastleWarsGame.running) CastleWarsGame.playing.values.flatten() else emptyList()) + CastleWarsGame.waiting.values.flatten())
            .filter { !it.isArtificial }.map { it to it.username.lowercase().replace(' ', '_') }
            .filter { (p, n) -> n !in names && (live(n) || p.getAttribute(ATTR, false) != true) }.map { it.second }

    /** A player put back before its next game: out of the game's sets without a walk to the lobby. */
    fun clear(p: Player) {
        p.removeAttribute(ATTR)
        Sight.forget(p)
        CastleWarsGame.carrying(p)?.let { CastleWarsGame.flagCarrier.remove(it) }
        CastleWarsGame.playing.values.forEach { it.remove(p) }
        CastleWarsGame.waiting.values.forEach { it.remove(p) }
        p.properties.isSafeZone = false
        p.properties.safeRespawn = null
    }

    // ---- a live game's seat ----

    /** The live game's roster as it last stood. */
    private var lives: Game? = null

    /** The game being played as its roster stands (game thread, once a tick): Saradomin's players, then Zamorak's, each
     *  with an episode of this task in its gear as it stood when it came in (kept over a changed roster); null between games. */
    fun live(): Game? {
        if (!CastleWarsGame.running) { lives?.players?.forEach(Sight::forget); return null }
        val players = CastleWarsTeam.values().flatMap { CastleWarsGame.playing.getValue(it) }
        players.forEach(Sight::keep) // a member has no client to render for it: each player's view kept as a seat's
        val cur = lives
        if (cur != null && cur.players == players) return cur
        cur?.players?.filter { it !in players }?.forEach(Sight::forget)
        val eps = players.map { q -> cur?.seat(q)?.takeIf { it >= 0 }?.let { cur.eps[it] } ?: Episodes.Episode(q.username, task, 0L, 1.0, null).also { it.build = Duel.read(q) } }
        return Game(players, eps).also { g ->
            if (cur != null) for ((i, q) in players.withIndex()) cur.seat(q).takeIf { it >= 0 }?.let { g.roles[i] = cur.roles[it]; g.stoneDir[i] = cur.stoneDir[it] }
            lives = g
        }
    }

    /** The role nearest a person's kit as it stands (the table's fighting roles; the tunneller, the catapult's and the
     *  medic are kits of their own): the runner with 90 Defence and Hitpoints, the freezer on the Ancient book with 94
     *  Magic, the ranger with a ranged weapon in hand, else the defender. */
    fun roleOf(p: Player): Int {
        val lv = { s: Int -> p.skills.getStaticLevel(s) }
        return ROLES.index(when {
            lv(core.game.node.entity.skill.Skills.DEFENCE) >= 90 && lv(core.game.node.entity.skill.Skills.HITPOINTS) >= 90 -> "runner"
            lv(core.game.node.entity.skill.Skills.MAGIC) >= 94 && p.spellBookManager.spellBook == core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT.interfaceId -> "freezer"
            Duel.style(p)[1] == 1.0 -> "ranger"
            else -> "defender"
        })
    }

    /**
     * A person's character in the game being played, handed to the policy by its own AI (platform.agent.Fights,
     * Seats.playPerson): its rows in this space and its acts through [act], on the side the game gave it, in its own gear
     * as the portal left it, with [role]'s token ([roleOf]), from the game's start (or its joining) to its end. Its
     * focus is kept as [update] keeps a set's: one out of the game, in its death or on another floor replaced by the
     * nearest enemy on its floor. The game is the lobby's own, so its clock is the world's twenty minutes: the row's
     * time left is its share of that ([arrays]).
     */
    class Live(val p: Player, val role: Int = roleOf(p)) : Seats.Play {
        override val space = SPACE
        private val fight = Seats.Fight(p, task)

        override fun row(): Map<String, Any?>? {
            val g = live() ?: return null
            val me = g.seat(p)
            if (me < 0) return null
            games[fight.e] = g
            g.roles[me] = role
            fun pick(seen: Boolean) = g.players.filter { enemy(p, it) && !dying(it) && (!seen || sees(p, it)) }
                .minWithOrNull(compareBy<Player> { cheb(it.location, p.location) }.thenBy { g.seat(it) })
            if (fight.side == null) (pick(true) ?: pick(false))?.let { fight.begin(it, g.eps[g.seat(it)].build!!) }
            val side = fight.side ?: return waiting()
            fight.step()
            val f = Duel.partner(p)
            if (f == null || !inGame(f) || dying(f) || !sees(p, f)) pick(true)?.let { fight.focus(it, g.eps[g.seat(it)].build!!) }
            return arrays(fight.e, p, side, 1, CastleWarsGame.gameTicks.toDouble() / core.tools.ticksPerMinute)
        }

        override fun act(a: Agent, act: List<Int>): String = fight.side?.let { Castle.act(a, p, it, fight.e, act) } ?: "nobody to fight"

        override fun release() = fight.release()
    }

    // ---- the roles ----

    /*
     * The roles as Castle Wars is played and each one's usual kit, from the OSRS wiki's Castle Wars page (its Positions,
     * Useful battle tactics, Flag-holding tactics and Flag holder killing tactics:
     * https://oldschool.runescape.wiki/w/Castle_Wars) and the RuneScape wiki's strategy guide
     * (https://runescape.wiki/w/Castle_Wars/Strategies), both read 2026-12-02. Quoted there: "The player that holds the
     * flag will often be someone with high Hitpoints, high Defence and defensive bonuses"; scorers wear high magic defence
     * ("Ganodermic poncho, Pernix body, Armadyl chestplate", "Divine spirit shield, Elysian spirit shield, Spectral spirit
     * shield", "Torva or Barrows melee armour to swap in"); "Ice Barrage is the most effective method" (94 Magic) and
     * "Those with freeze spells make good defenders"; "Mages and rangers tend to stand inside the castle near the spawn
     * room, or outside on top of the castle near the catapult"; defenders "bring swaps for different combat styles and
     * fill up on barricades", barricades "at choke points such as staircases"; "Lower-level players can stay in the
     * underground with a pickaxe and collapse the tunnels with explosive potions"; catapulters are "a lower-level team
     * role"; "Medics: Players who use bandages to heal other players", and toolkits are "Used to repair broken catapults
     * or doors". A kit is what a player brings (worn, carried, its levels); the castles' tables give the barricades,
     * explosive potions, rocks, ropes, toolkits and bandages in the game. 2009's items stand in for later ones: an Armadyl
     * chestplate and plateskirt for Ganodermic or Pernix, mystic boots for Ragefire, Barrows gloves for Goliath or
     * Spellcaster, a seers' ring for its imbued one, an ancient staff for a chaotic staff or staff of light (not in this
     * cache), the Bandos for Torva; Barrows armour is left out (its pieces change id in a fight, and a set switches by
     * id). No kit trains Mining, so the tunneller's pickaxe is the tables' bronze one (a rune pickaxe asks 41 Mining).
     * The tinderbox and buckets are a player's own (the floors respawn them too).
     */
    private fun stats(att: Int, str: Int, def: Int, hp: Int, prayer: Int, ranged: Int, magic: Int) =
        mapOf("Attack" to att, "Strength" to str, "Defence" to def, "Hitpoints" to hp, "Prayer" to prayer, "Ranged" to ranged, "Magic" to magic)
    /** [Duel.TRIBRID]'s potion kinds at [n] 4-dose potions each (super attack, super strength, prayer, ranging, brew, restore). */
    private fun pots(vararg n: Int) = Duel.TRIBRID.potions.mapIndexed { k, (ids, _) -> ids to n[k] }
    private val MELEE_BOOSTS = listOf(core.game.node.entity.player.link.prayer.PrayerType.ULTIMATE_STRENGTH, core.game.node.entity.player.link.prayer.PrayerType.INCREDIBLE_REFLEXES)
    private val PIETY = listOf(core.game.node.entity.player.link.prayer.PrayerType.PIETY)
    private val EAGLE = core.game.node.entity.player.link.prayer.PrayerType.EAGLE_EYE
    private val MYSTIC = core.game.node.entity.player.link.prayer.PrayerType.MYSTIC_MIGHT
    private val DBOLTS = org.rs09.consts.Items.DIAMOND_BOLTS_E_9243 to 100
    private object I { const val STAFF = org.rs09.consts.Items.ANCIENT_STAFF_4675; const val WHIP = org.rs09.consts.Items.ABYSSAL_WHIP_4151
        const val RCB = org.rs09.consts.Items.RUNE_CROSSBOW_9185; const val SCIM = org.rs09.consts.Items.RUNE_SCIMITAR_1333
        const val SHARK = org.rs09.consts.Items.SHARK_385; const val KARAMBWAN = org.rs09.consts.Items.COOKED_KARAMBWAN_3144 }

    /** The flag runner or tank: high Defence and Hitpoints in magic-defence armour (the scorer's), a melee swap. */
    val RUNNER = Duel.Build("cw_runner", stats(75, 90, 99, 99, 70, 70, 94),
        listOf(listOf(I.STAFF, org.rs09.consts.Items.ARMADYL_CHESTPLATE_11720, org.rs09.consts.Items.ARMADYL_PLATESKIRT_11722, org.rs09.consts.Items.SPECTRAL_SPIRIT_SHIELD_13744,
            org.rs09.consts.Items.AMULET_OF_FURY_6585, org.rs09.consts.Items.GLOVES_7462, org.rs09.consts.Items.MYSTIC_BOOTS_4097, org.rs09.consts.Items.SEERS_RING_6731),
            listOf(I.WHIP, org.rs09.consts.Items.BANDOS_CHESTPLATE_11724, org.rs09.consts.Items.BANDOS_TASSETS_11726)),
        I.SHARK, 8, I.KARAMBWAN, 2, pots(0, 0, 2, 0, 3, 1), PIETY, quests = listOf("Desert Treasure", "Summer's End"), spellbook = "ancient", steps = true,
        smite = true, styleBoosts = listOf(MYSTIC), runes = Duel.TRIBRID.runes, attributes = Duel.MAIN.attributes, ring = true)
    /** The freezer: Ice Barrage on the Ancient book (94 Magic) in mystic with a mage's book, a scimitar to finish. */
    val FREEZER = Duel.Build("cw_freezer", stats(60, 60, 70, 90, 70, 70, 94),
        listOf(listOf(I.STAFF, org.rs09.consts.Items.MYSTIC_ROBE_TOP_4091, org.rs09.consts.Items.MYSTIC_ROBE_BOTTOM_4093, org.rs09.consts.Items.MAGES_BOOK_6889,
            org.rs09.consts.Items.AMULET_OF_FURY_6585, org.rs09.consts.Items.GLOVES_7462, org.rs09.consts.Items.INFINITY_BOOTS_6920, org.rs09.consts.Items.SEERS_RING_6731),
            listOf(I.SCIM, org.rs09.consts.Items.RUNE_DEFENDER_8850)),
        I.SHARK, 10, I.KARAMBWAN, 2, pots(0, 0, 2, 0, 2, 2), MELEE_BOOSTS, quests = listOf("Desert Treasure"), spellbook = "ancient", steps = true, smite = true,
        styleBoosts = listOf(MYSTIC), runes = Duel.TRIBRID.runes, ring = true)
    /** The ranger on the walls: rune crossbow and diamond bolts (e) in black d'hide, an archers' ring, a scimitar swap. */
    val RANGER = Duel.Build("cw_ranger", stats(60, 60, 70, 90, 52, 99, 1),
        listOf(listOf(I.RCB, org.rs09.consts.Items.BLACK_DHIDE_BODY_2503, org.rs09.consts.Items.BLACK_DHIDE_CHAPS_2497, org.rs09.consts.Items.BLACK_DHIDE_VAMB_2491,
            org.rs09.consts.Items.SNAKESKIN_BOOTS_6328, org.rs09.consts.Items.AMULET_OF_GLORY4_1712, org.rs09.consts.Items.ARCHERS_RING_6733, org.rs09.consts.Items.RUNE_KITESHIELD_1201),
            listOf(I.SCIM)),
        I.SHARK, 12, I.KARAMBWAN, 2, pots(0, 0, 2, 2, 1, 1), MELEE_BOOSTS, steps = true, ammo = DBOLTS, smite = true, styleBoosts = listOf(EAGLE), ring = true)
    /** The defender and barricader: melee in rune with mage (Ancients) and range swaps, a bucket of water for its barricades. */
    val DEFENDER = Duel.Build("cw_defender", stats(75, 90, 70, 99, 70, 70, 94),
        listOf(listOf(I.WHIP, org.rs09.consts.Items.RUNE_PLATEBODY_1127, org.rs09.consts.Items.RUNE_PLATELEGS_1079, org.rs09.consts.Items.RUNE_DEFENDER_8850,
            org.rs09.consts.Items.DRAGON_BOOTS_11732, org.rs09.consts.Items.GLOVES_7462, org.rs09.consts.Items.AMULET_OF_FURY_6585, org.rs09.consts.Items.BERSERKER_RING_6737),
            listOf(I.STAFF, org.rs09.consts.Items.MYSTIC_ROBE_TOP_4091, org.rs09.consts.Items.MYSTIC_ROBE_BOTTOM_4093),
            listOf(I.RCB, org.rs09.consts.Items.BLACK_DHIDE_BODY_2503, org.rs09.consts.Items.BLACK_DHIDE_CHAPS_2497)),
        I.SHARK, 6, I.KARAMBWAN, 2, pots(1, 1, 1, 0, 2, 1), PIETY, quests = listOf("Desert Treasure", "Dragon Slayer"), spellbook = "ancient", steps = true,
        ammo = DBOLTS, smite = true, styleBoosts = listOf(EAGLE, MYSTIC), runes = Duel.TRIBRID.runes, items = listOf(org.rs09.consts.Items.BUCKET_OF_WATER_1929), attributes = Duel.MAIN.attributes, ring = true)
    /** The tunneller and sapper, a lower level: rune scimitar and armour, the bronze pickaxe and a tinderbox. */
    val TUNNELER = Duel.Build("cw_tunneler", stats(60, 70, 45, 75, 43, 50, 1),
        listOf(listOf(I.SCIM, org.rs09.consts.Items.RUNE_CHAINBODY_1113, org.rs09.consts.Items.RUNE_PLATELEGS_1079, org.rs09.consts.Items.RUNE_KITESHIELD_1201,
            org.rs09.consts.Items.CLIMBING_BOOTS_3105, org.rs09.consts.Items.LEATHER_GLOVES_1059, org.rs09.consts.Items.AMULET_OF_STRENGTH_1725)),
        I.SHARK, 14, I.KARAMBWAN, 2, pots(1, 1, 0, 0, 0, 0), MELEE_BOOSTS, steps = true, items = listOf(org.rs09.consts.Items.BRONZE_PICKAXE_1265, org.rs09.consts.Items.TINDERBOX_590), ring = true)
    /** The catapult operator, a lower level: rune scimitar and armour, a maple shortbow, a bucket of water for its catapult. */
    val CATAPULT_OPERATOR = Duel.Build("cw_catapult", stats(50, 50, 40, 70, 31, 60, 1),
        listOf(listOf(I.SCIM, org.rs09.consts.Items.RUNE_CHAINBODY_1113, org.rs09.consts.Items.RUNE_PLATELEGS_1079, org.rs09.consts.Items.RUNE_KITESHIELD_1201,
            org.rs09.consts.Items.CLIMBING_BOOTS_3105, org.rs09.consts.Items.LEATHER_GLOVES_1059, org.rs09.consts.Items.AMULET_OF_STRENGTH_1725),
            listOf(org.rs09.consts.Items.MAPLE_SHORTBOW_853)),
        I.SHARK, 14, I.KARAMBWAN, 0, pots(0, 0, 0, 0, 0, 0),
        listOf(core.game.node.entity.player.link.prayer.PrayerType.ULTIMATE_STRENGTH, core.game.node.entity.player.link.prayer.PrayerType.IMPROVED_REFLEXES),
        steps = true, ammo = org.rs09.consts.Items.ADAMANT_ARROW_890 to 100, items = listOf(org.rs09.consts.Items.BUCKET_OF_WATER_1929), ring = true)
    /** The medic and engineer: rune crossbow in black d'hide, room for the tables' bandages and toolkits, a bucket of water. */
    val SUPPORT = Duel.Build("cw_support", stats(60, 60, 60, 85, 52, 70, 1),
        listOf(listOf(I.RCB, org.rs09.consts.Items.BLACK_DHIDE_BODY_2503, org.rs09.consts.Items.BLACK_DHIDE_CHAPS_2497, org.rs09.consts.Items.BLACK_DHIDE_VAMB_2491,
            org.rs09.consts.Items.RUNE_KITESHIELD_1201, org.rs09.consts.Items.CLIMBING_BOOTS_3105, org.rs09.consts.Items.AMULET_OF_GLORY4_1712), listOf(I.SCIM)),
        I.SHARK, 8, I.KARAMBWAN, 0, pots(0, 0, 2, 0, 1, 1), MELEE_BOOSTS, steps = true, ammo = DBOLTS, smite = true, styleBoosts = listOf(EAGLE),
        items = listOf(org.rs09.consts.Items.BUCKET_OF_WATER_1929), ring = true)

    /** Castle Wars' role table (research/rl/kernel's ids 17-23 for its kits, in this order) and the team mixes rosters come from:
     *  the wikis' positions weighed into four team shapes (the owner's call: no source gives counts), a balanced team
     *  the most often. */
    val ROLES = Roles.Table(SPACE, listOf(
        Roles.Role("runner", RUNNER, "takes the enemy's standard and carries it home"),
        Roles.Role("freezer", FREEZER, "freezes the enemy's runner and holds the stairs with Ice Barrage"),
        Roles.Role("ranger", RANGER, "fights from the walls and the spawn room"),
        Roles.Role("defender", DEFENDER, "barricades the stairs and narrow ways and guards its standard"),
        Roles.Role("tunneler", TUNNELER, "clears and collapses the tunnels, blows up barricades and catapults"),
        Roles.Role("catapult", CATAPULT_OPERATOR, "fires the catapult and keeps it whole"),
        Roles.Role("support", SUPPORT, "bandages its team and mends doors and catapults")),
        listOf(Roles.Mix("balanced", 4, listOf(0.2, 0.2, 0.15, 0.2, 0.1, 0.05, 0.1)),
            Roles.Mix("rush", 2, listOf(0.35, 0.25, 0.1, 0.1, 0.05, 0.0, 0.15)),
            Roles.Mix("turtle", 2, listOf(0.1, 0.25, 0.2, 0.3, 0.05, 0.05, 0.05)),
            Roles.Mix("low_levels", 2, listOf(0.1, 0.1, 0.1, 0.15, 0.2, 0.15, 0.2))))

    // ---- the space ----

    val GLOBAL = listOf("zamorak", "respawn_room", "dying", "time_left", "own_score", "their_score", "own_safe", "own_taken", "own_dropped",
        "their_safe", "their_taken", "their_dropped", "carrying_theirs", "carrying_own", "x", "y", "floor", "in_own_castle", "in_their_castle",
        "own_flag_dx", "own_flag_dy", "own_flag_dz", "their_flag_dx", "their_flag_dy", "their_flag_dz", "locked", "own_doors_open",
        "their_doors_open", "own_side_open", "their_side_open", "attackers", "focus_seen", "bandages", "own_door_broken", "their_door_broken", "toolkits", "rocks", "explosive_potions", "own_catapult_broken", "their_catapult_broken", "ropes", "rope_here", "barricades", "barricade_near", "barricade_dx", "barricade_dy",
        "pickaxes", "in_tunnels", "rocks_0", "rocks_1", "rocks_2", "rocks_3", "climb_dx", "climb_dy",
        "own_catapult_burning", "their_catapult_burning", "tinderboxes", "buckets_of_water", "buckets", "stone_dx", "stone_dy") + ROLES.columns()
    val SLOT = listOf("present", "teammate", "focus", "dx", "dy", "dz", "distance", "hitpoints", "protect_melee", "protect_missiles", "protect_magic",
        "weapon_melee", "weapon_ranged", "weapon_magic", "attacking_me", "carrying", "dying", "frozen", "combat")
    val CW_COLS = GLOBAL + (0 until SLOTS).flatMap { k -> SLOT.map { "p${k}_$it" } }
    internal val CW = Duel.Entry("castlewars", CW_COLS.size, "the game as this player's client shows it (the players and barricades its " +
        "view holds: within 15 tiles on its floor, kept to 17): its team (1 Zamorak), in its respawn room, in its death, " +
        "the overlay's minutes left / ${CastleWars.gameTimeMinutes}, each team's captures / 5, each standard safe, taken or dropped (own, then " +
        "theirs), carrying theirs, carrying its own, its tile from the field's middle / ${SPAN.toInt()} and floor / 3, in its own castle, in theirs, " +
        "where each standard is (its stand, where it lies or its carrier; 0 while the carrier is out of view) dx, dy / ${SPAN.toInt()} and dz / 3, locked (a climb or a barrier), each " +
        "castle's large doors open, each side door open, the enemies in view attacking it / ${ATTACKERS.toInt()}, its focus in view, bandages carried / 10, " +
        "each castle's large door broken (its own, then theirs), toolkits, rocks and explosive potions carried, each " +
        "catapult broken (its own, then theirs), climbing ropes carried, a rope over the battlements it stands on, barricades " +
        "carried, an enemy barricade within a tile, the " +
        "nearest enemy barricade in view on its floor dx, dy / ${SPAN.toInt()} (0, 0 for none), pickaxes carried, in the tunnels (its floor -1, its tiles " +
        "read as under the field: y - 6400), each tunnel mouth's rocks (1 whole, 0.5 loosened, 0 cleared), the nearest ladder or trapdoor " +
        "on its floor dx, dy / ${SPAN.toInt()} (0, 0 for none), each catapult on fire (its own, then theirs), tinderboxes, buckets of water and " +
        "empty buckets carried, the nearest stepping stone dx, dy / ${SPAN.toInt()} (0, 0 off the ground floor), ${ROLES.doc()}; " +
        "then the other players in view in $SLOTS slots (a standard's carriers first, then its enemies before its teammates, each on its floor first, by distance, then the lower seat): there is one, a teammate, this player's " +
        "focus, its dx, dy / ${SPAN.toInt()} and dz / 3, its " +
        "distance / ${SPAN.toInt()} (1 on another floor), hitpoints fraction, protect from melee, missiles, magic on, its weapon's style (melee, " +
        "ranged, magic), attacking this player, carrying a standard, in its death, frozen, combat level / 126", CW_COLS)
    val HEADS = linkedMapOf("attack" to 4, "melee" to 6, "mage" to 3, "potion" to 7, "food" to 2, "karambwan" to 2, "prayer" to 5, "walk" to 19, "target" to 1 + SLOTS, "act" to 20)
    private val OBS get() = DuelMacro.observation() + CW
    val sizes: Pair<Int, Int> get() = (OBS.sumOf { it.n } + Duel.PRIVILEGED.n) to HEADS.values.sum()
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)

    fun contract(): Map<String, Any?> {
        val macro = DuelMacro.contract()
        @Suppress("UNCHECKED_CAST") val obs = (macro["observation"] as List<Map<String, Any?>>).filter { it["name"] != DuelMacro.VENGE.name && it["name"] != DuelMacro.CLICKS.name && it["name"] != DuelMacro.GEAR.name }
        return linkedMapOf(
            "observation" to obs + linkedMapOf("name" to CW.name, "shape" to listOf(CW.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to CW.doc, "columns" to CW.columns),
            "privileged" to macro["privileged"],
            "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
                "dependencies" to DuelMacro.DEPENDENCIES.filterKeys { it != "farcast" && it != "move" }.mapValues { (h, opts) -> opts.filterKeys { it < HEADS[h]!! }.entries.associate { (k, req) -> k.toString() to req.mapValues { (_, l) -> l.map { listOf(it.first, it.second) } } } },
                "doc" to "act is one integer per head. attack, melee, mage, potion, food, karambwan and prayer are duel_macro's, against the focus " +
                    "(closed while it carries a standard or its focus is on another floor). walk: 1-8 two tiles north, north-east, east, south-east, " +
                    "south, south-west, west, north-west; 9 toward the focus, 10 away from it (a leg of at most $LEG tiles, its floor only); goes, a hop " +
                    "a step by the castles' ways (a respawn room's barrier, a large door opened when shut, the stairs): 11 the enemy's standard (its " +
                    "stand, where it lies or its carrier; this player's own stand while it carries it), 12 its own stand, 13 its own standard where " +
                    "it is (11 and 13: a carrier out of view's stand, where it takes the standard), 14 the field's middle, 15 its own supply room (the ground floor's tables), 16 outside the enemy's large door (the enemy's " +
                    "battlements nearest it while it carries a climbing rope), 17 inside " +
                    "its own, 18 a catapult (the enemy's while it carries an explosive potion or a tinderbox and no rock, else its own). target: 0 keep the focus, k the entry's slot k - 1 (an enemy in the game) as the focus. act: 1 the " +
                    "standard (take it off the enemy's stand, capture at its own, pick one up where it lies, each within a tile), 2 bandages (four " +
                    "from the respawn room's table within two tiles, else one used on itself), 3 a door within a tile (a large door opened or shut, " +
                    "its own side door unlocked or locked, the enemy's lock picked; a broken large door neither), 4 attack the enemy's shut large " +
                    "door within a tile (a hit every 4 ticks of 1 to 10 + Strength / 5 off its 100 until it breaks open; any other click, walk " +
                    "or attack on this player stops it), 5 a toolkit (used on its own broken large door within a tile, else on its own broken catapult " +
                    "within 3 tiles, which mends it, else one from its supply room's table within $REACH tiles), 6 a rock (fired from its own " +
                    "whole catapult within 3 tiles at the pad's step nearest its focus: it lands a tile or none short of it each way and " +
                    "hits everyone on the ground within a tile of where it lands for 8 to 23, friend or foe; else one from the table), 7 an " +
                    "explosive potion (used on the enemy's catapult within 3 tiles, which breaks it, else on an enemy barricade within a " +
                    "tile, which it blows up, else one from the table), 8 a climbing " +
                    "rope (climbed where one hangs over the battlements it stands on, a tile over the wall; else set over them for " +
                    "${CastleWars.ropeAliveTicks} ticks; else one from the table), 9 a barricade (set up where it stands: its team's " +
                    "${CastleWars.maxBarricades} at most, one a tile, not in a respawn room; it blocks the tile to everyone's steps and " +
                    "the enemy's area spells hit it; else one from the table), 10 climb the ladder or trapdoor within a tile (not the " +
                    "castles' stairs: the field's trapdoors down to the tunnels, the castles' cellars, their ladders), 11 a pickaxe (mine a " +
                    "tunnel mouth's rocks within a tile: from the third swing every 4 ticks a 20 + 10 x its tier + Mining / 4 in 100 chance " +
                    "to clear them, any other click, walk or attack on this player stopping it; else collapse the cave wall within a tile, " +
                    "which brings its mouth's rocks down 3 ticks on, or 1 with an explosive potion and no pickaxe, killing whoever stands " +
                    "there, a walk away stopping it; else one from the table); an explosive potion (act 7) also loosens a mouth's rocks " +
                    "within a tile, and clears loosened ones. 12 a tinderbox (the enemy's whole catapult within 3 tiles set alight: broken ${CastleWars.catapultBurnTicks} " +
                    "ticks on unless doused, its tiles blocked while it burns; else an enemy barricade within a tile, gone ${CastleWars.barricadeBurnTicks} ticks on unless doused), " +
                    "13 a bucket (of water on its own burning catapult within 3 tiles, else its own burning barricade within a tile, the fire out; else an empty " +
                    "one filled at its castle's tap within a tile), 14 a bandage on the teammate in the first of its slots within a tile who is hurt or short of " +
                    "run energy (a tenth of its hitpoints, its poison cured, 30 run energy), 15 the standard it carries dropped where it stands, 16 an explosive " +
                    "potion dropped (15 at most on itself, every barricade within a tile gone), 17 the field's stepping stones (off them, onto a crossing's end " +
                    "within a tile; on them, the next stone the way it came on, none at the far end, where a step takes it off; a jump lands a tick and its " +
                    "distance on, locked and taking no hit till then), 18 the floors' tinderbox or bucket within a tile picked up (the first by x, y; it " +
                    "respawns), 19 an attack on the enemy barricade within a tile (a large door's Attack: a hit every 4 ticks of 1 to 10 + Strength / 5 till " +
                    "it is down, any other click, walk or attack on this player stopping it). In the tunnels only the steps and the climb travel. Masks close what the game would refuse."),
            "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })
    }

    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(Duel.PRIVILEGED.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun dying(p: Player) = DeathTask.isDead(p) || p.skills.lifepoints <= 0
    fun inGame(p: Player) = CastleWarsGame.teamOf(p) != null
    private fun locked(p: Player) = p.locks.isMovementLocked
    /** Whether [p] can act this step: in the running game, not dying, not locked by a climb or a barrier. */
    private fun live(g: Game, p: Player) = !g.over && CastleWarsGame.running && inGame(p) && !dying(p) && !locked(p)
    private fun attacking(o: Player, v: Player?) = v != null && o.properties.combatPulse.let { it.isAttacking && it.getVictim() === v }
    private fun enemy(p: Player, o: Player) = CastleWarsGame.teamOf(o).let { it != null && it != CastleWarsGame.teamOf(p) }
    /** Whether [p]'s view holds [o] this tick (its client's, or [Sight]'s for a set's seat). */
    private fun sees(p: Player, o: Player?) = Sight.sees(p, o)
    /** In the tunnels under the field (y 9472-9535, plane 0). */
    fun inTunnels(l: Location) = l.y > 9000
    /** A tile's floor, the tunnels -1 (under the ground floor). */
    fun level(l: Location) = if (inTunnels(l)) -1 else l.z
    /** A tile's y with the tunnels laid under the field (they lie 6400 north of it on the map): the entry's tiles. */
    fun flatY(l: Location) = if (inTunnels(l)) l.y - 6400 else l.y
    private fun bandages(p: Player) = p.inventory.getAmount(CastleWars.cwBandages)

    /** Where [t]'s standard is: its stand, where it lies, its carrier. */
    fun flagAt(t: CastleWarsTeam): Location = when (CastleWarsGame.flagState.getValue(t)) {
        FlagState.SAFE -> t.standLocation
        FlagState.DROPPED -> CastleWarsGame.droppedAt(t) ?: t.standLocation
        FlagState.TAKEN -> CastleWarsGame.flagCarrier[t]?.location ?: t.standLocation
    }

    /** A leg toward (1) or away from (-1) [o], at most [LEG] tiles. */
    private fun leg(p: Player, o: Location, sign: Int): Location {
        val dx = (o.x - p.location.x) * sign; val dy = (o.y - p.location.y) * sign
        val d = max(abs(dx), abs(dy))
        if (d <= LEG) return p.location.transform(dx, dy, 0)
        return p.location.transform((dx * LEG.toDouble() / d).roundToInt(), (dy * LEG.toDouble() / d).roundToInt(), 0)
    }

    /** Where a go of walk option [w] heads for. */
    /** Where [p] knows [t]'s standard to be: where it is, or, while a carrier [p] does not see holds it, the stand
     *  that carrier takes it to. */
    fun flagFor(p: Player, t: CastleWarsTeam): Location =
        CastleWarsGame.flagCarrier[t]?.takeIf { CastleWarsGame.flagState.getValue(t) == FlagState.TAKEN && it !== p && !sees(p, it) }
            ?.let { t.other.standLocation } ?: flagAt(t)

    fun goal(p: Player, w: Int): Location? {
        val t = CastleWarsGame.teamOf(p) ?: return null
        return when (w) {
            11 -> if (CastleWarsGame.carrying(p) == t.other) t.standLocation else flagFor(p, t.other)
            12 -> t.standLocation
            13 -> flagFor(p, t)
            14 -> MIDDLE
            15 -> SUPPLIES.getValue(t)
            16 -> if (p.inventory.contains(CastleWars.cwClimbingRope, 1)) battlements(t.other).minByOrNull { cheb(it, p.location) } else outside(t.other)
            17 -> inside(t)
            18 -> if ((p.inventory.contains(CastleWars.cwExplosivePotion, 1) || p.inventory.contains(TINDERBOX, 1)) && !p.inventory.contains(CastleWars.cwRock, 1)) t.other.catapult else t.catapult
            else -> null
        }
    }

    /** What act 1 would do now: 1 take the enemy's standard off its stand, 2 capture, 3 pick a standard up where it lies, 0 nothing. */
    fun standard(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        val carrying = CastleWarsGame.carrying(p)
        val free = core.api.freeSlots(p)
        val hands = (if (p.equipment[EquipmentContainer.SLOT_WEAPON] != null) 1 else 0) + (if (p.equipment[EquipmentContainer.SLOT_SHIELD] != null) 1 else 0)
        if (carrying == null && CastleWarsGame.flagState[t.other] == FlagState.SAFE && cheb(p.location, t.other.standLocation) <= 1 && p.location.z == 3 && free >= hands) return 1
        if (carrying == t.other && CastleWarsGame.flagState[t] == FlagState.SAFE && cheb(p.location, t.standLocation) <= 1 && p.location.z == 3) return 2
        if (carrying == null) for (ft in CastleWarsTeam.values()) {
            val at = CastleWarsGame.droppedAt(ft) ?: continue
            if (at.z == p.location.z && cheb(at, p.location) <= 1 && (free >= hands || (ft == t && t.castle.insideBorder(at)))) return 3
        }
        return 0
    }

    /** What act 3 would do now: the door within a tile (a large door's team, a side door's team + 2), or -1. */
    fun doorNear(p: Player): Int {
        if (p.location.z != 0) return -1
        for (t in CastleWarsTeam.values()) {
            if (DOORS.getValue(t).any { cheb(it, p.location) <= 1 } && !broken(t)) return t.ordinal
            val side = SIDE_DOORS.getValue(t)
            if (cheb(side, p.location) <= 1) {
                val open = RegionManager.getObject(side)?.id != (if (t == CastleWarsTeam.SARADOMIN) CastleWars.saradominSideDoor else CastleWars.zamorakSideDoor)
                if (!open || CastleWarsGame.teamOf(p) == t) return 2 + t.ordinal
            }
        }
        return -1
    }

    private fun bandageOk(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        if (t.respawnRoom.insideBorder(p.location) && cheb(p.location, TABLES.getValue(t)) <= 2 && p.location.z == 1) return if (core.api.freeSlots(p) > 0) 1 else 0
        return if (bandages(p) > 0 && (p.skills.lifepoints < p.skills.maximumLifepoints || p.settings.runEnergy < 100.0)) 2 else 0
    }

    fun masks(g: Game, p: Player, ds: Duel.Side): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        if (!inGame(p)) return HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } }
        val live = live(g, p)
        val o = Duel.partner(p)
        val fight = live && CastleWarsGame.carrying(p) == null && o != null && sees(p, o) && inGame(o) && !dying(o)
        val m = DuelMacro.masks(p, ds)
        val out = linkedMapOf<String, List<Int>>()
        for (h in listOf("attack", "melee", "mage")) out[h] = if (fight) m[h]!!.take(HEADS[h]!!) else List(HEADS[h]!!) { if (it == 0) 1 else 0 }
        for (h in listOf("potion", "food", "karambwan", "prayer")) out[h] = if (live) m[h]!!.take(HEADS[h]!!) else List(HEADS[h]!!) { if (it == 0) 1 else 0 }
        if (live) { val a = out["attack"]!!.toMutableList(); a[0] = 1; out["attack"] = a }
        val walk = live && Duel.frozen(p) == 0
        val near = walk && sees(p, o)
        out["walk"] = listOf(1) + List(8) { i(walk) } + listOf(i(near), i(near)) + (11..18).map { w -> i(walk && goal(p, w)?.let { route(p.location, it) } != null) }
        val me = g.seat(p)
        val shown = g.shown[me] ?: nearest(g, p)
        out["target"] = listOf(1) + (0 until SLOTS).map { k -> i(live && shown.getOrNull(k)?.let { g.players[it] }?.let { enemy(p, it) && !dying(it) } == true) }
        out["act"] = listOf(1, i(live && standard(p) > 0), i(live && bandageOk(p) > 0), i(live && doorNear(p) >= 0), i(live && breakOk(p)), i(live && toolkitOk(p) > 0), i(live && rockOk(p) > 0), i(live && potionOk(p) > 0), i(live && ropeOk(p) > 0), i(live && barricadeOk(p) > 0),
            i(live && climbNear(p) != null), i(live && pickaxeOk(p) > 0), i(live && tinderboxOk(p) > 0), i(live && bucketOk(p) > 0), i(live && mate(g, p) != null),
            i(live && CastleWarsGame.carrying(p) != null), i(live && p.inventory.contains(CastleWars.cwExplosivePotion, 1)), i(live && stoneTo(g, p) != null), i(live && floorItem(p) != null), i(live && enemyBarricadeNear(p) != null))
        return out
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, ds: Duel.Side, e: Episodes.Episode, act: List<Int>): String {
        val g = games[e] ?: return "no game"
        if (!live(g, p)) return "waiting"
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        // a fight across floors breaks off (the engine's pulse would chase the victim's tile on its own floor)
        val pc = p.properties.combatPulse
        if (pc.isAttacking && pc.getVictim()?.location?.let { level(it) } != level(p.location)) pc.stop()
        val t = head("target")
        if (t in 1..SLOTS) {
            val j = (g.shown[g.seat(p)] ?: nearest(g, p)).getOrNull(t - 1) ?: -1
            g.players.getOrNull(j)?.takeIf { enemy(p, it) && !dying(it) }?.let { refocus(g, p, ds, it); did.add("focus $j") }
        }
        val team = CastleWarsGame.teamOf(p)!!
        var climbed = false
        when (head("act")) {
            1 -> when (standard(p)) {
                1 -> { RegionManager.getObject(team.other.standLocation)?.let { CastleWarsGame.takeFlag(p, team.other, it) }; g.took[g.seat(p)]++; did.add("take") }
                2 -> { CastleWarsGame.captureFlag(p, team); g.captured[g.seat(p)]++; did.add("capture") }
                3 -> for (ft in CastleWarsTeam.values()) { val at = CastleWarsGame.droppedAt(ft) ?: continue
                    if (at.z == p.location.z && cheb(at, p.location) <= 1) { RegionManager.getObject(at)?.let { CastleWarsGame.pickUpFlag(p, ft, it) }; did.add("pick up"); break } }
            }
            2 -> when (bandageOk(p)) {
                1 -> { core.api.addItem(p, CastleWars.cwBandages, minOf(4, core.api.freeSlots(p))); did.add("bandages") } // the table's Take-4
                2 -> { // CastleWarsListeners.bandage on itself, then the bandage used
                    core.api.heal(p, max(1, p.skills.maximumLifepoints / 10)); core.api.curePoison(p); p.settings.updateRunEnergy(-30.0)
                    p.animate(core.game.world.update.flag.context.Animation(881)); core.api.removeItem(p, CastleWars.cwBandages); did.add("bandage")
                }
            }
            3 -> when (val d = doorNear(p)) {
                0, 1 -> { largeDoor(p, CastleWarsTeam.values()[d]); did.add("door") }
                2, 3 -> { sideDoor(p, CastleWarsTeam.values()[d - 2]); did.add("side door") }
            }
            // a click: what it queued before goes (InteractionListeners.run's removeWeakScripts)
            4 -> if (breakOk(p)) { p.scripts.removeWeakScripts(); p.scripts.removeNormalScripts()
                RegionManager.getObject(DOORS.getValue(team.other)[0])?.let { CastleWarsListeners.attackDoor(p, it) }; did.add("attack door") }
            5 -> when (toolkitOk(p)) {
                2 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.repairDoor(p, Item(CastleWars.cwToolkit), openLeaf(team)!!); did.add("repair door") }
                3 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.repairCatapult(p, catapult(team)!!); did.add("repair catapult") }
                1 -> { p.scripts.removeWeakScripts(); core.api.addItem(p, CastleWars.cwToolkit); did.add("toolkit") } // the table's take-from
            }
            // the catapult's Operate and its pad's Fire (CastleWarsCatapult: the rock taken, then fired)
            6 -> when (rockOk(p)) {
                2 -> { p.scripts.removeWeakScripts(); val (x, y) = aim(team, Duel.partner(p)!!.location)
                    core.api.removeItem(p, CastleWars.cwRock); content.minigame.castlewars.CastleWarsCatapult.fire(p, team, team.catapult, x, y); did.add("fire $x,$y") }
                1 -> { p.scripts.removeWeakScripts(); core.api.addItem(p, CastleWars.cwRock); did.add("rock") }
            }
            9 -> when (barricadeOk(p)) {
                2 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.setUpBarricade(p, Item(CastleWars.cwBarricade)); did.add("barricade up") }
                1 -> { p.scripts.removeWeakScripts(); core.api.addItem(p, CastleWars.cwBarricade); did.add("barricade") }
            }
            8 -> when (ropeOk(p)) {
                3 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.climbRope(p, ropeAt(p.location)!!); did.add("climb") }
                2 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.setRope(p, Item(CastleWars.cwClimbingRope), wallAt(p.location)!!); did.add("rope over") }
                1 -> { p.scripts.removeWeakScripts(); core.api.addItem(p, CastleWars.cwClimbingRope); did.add("rope") }
            }
            7 -> when (potionOk(p)) {
                2 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.explodeCatapult(p, Item(CastleWars.cwExplosivePotion), catapult(team.other)!!); did.add("blow up catapult") }
                3 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.explodeBarricade(p, Item(CastleWars.cwExplosivePotion), enemyBarricadeNear(p)!!); did.add("blow up barricade") }
                4 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.explodeRocks(p, Item(CastleWars.cwExplosivePotion), rocksNear(p)!!); did.add("blow up rocks") }
                1 -> { p.scripts.removeWeakScripts(); core.api.addItem(p, CastleWars.cwExplosivePotion); did.add("explosive potion") }
            }
            // a ladder's or trapdoor's climb as the stairs' (ClimbActionHandler.climbLadder: a 2-tick lock, the landing a tick on)
            10 -> climbNear(p)?.let { c -> p.scripts.removeWeakScripts(); pc.stop(); p.walkingQueue.reset(); ClimbActionHandler.climbLadder(p, c.scenery()!!, c.option); climbed = true; did.add("climb ${c.option}") }
            11 -> when (pickaxeOk(p)) {
                2 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.mineRocks(p, rocksNear(p)!!); did.add("mine") }
                3 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.collapse(p, wallNear(p)!!, content.data.skill.SkillingTool.getPickaxe(p) == null); did.add("collapse") }
                1 -> { p.scripts.removeWeakScripts(); core.api.addItem(p, org.rs09.consts.Items.BRONZE_PICKAXE_1265); did.add("pickaxe") }
            }
            12 -> when (tinderboxOk(p)) {
                2 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.burnCatapult(p, catapult(team.other)!!); did.add("catapult alight") }
                3 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.burnBarricade(p, barricadeNear(p, own = false, lit = false)!!); did.add("barricade alight") }
            }
            13 -> when (bucketOk(p)) {
                2 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.douseCatapult(p, held(p, WATER), catapult(team)!!); did.add("douse catapult") }
                3 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.douseBarricade(p, held(p, WATER), barricadeNear(p, own = true, lit = true)!!); did.add("douse barricade") }
                4 -> { p.scripts.removeWeakScripts(); CastleWarsListeners.fillBucket(p, held(p, BUCKET)); did.add("fill bucket") }
            }
            14 -> mate(g, p)?.let { o -> p.scripts.removeWeakScripts(); if (CastleWarsListeners.bandage(p, o)) core.api.removeItem(p, CastleWars.cwBandages); did.add("bandage ${g.seat(o)}") }
            15 -> CastleWarsGame.carrying(p)?.let { p.scripts.removeWeakScripts(); CastleWarsGame.dropFlag(p, it); did.add("drop standard") }
            16 -> if (p.inventory.contains(CastleWars.cwExplosivePotion, 1)) { p.scripts.removeWeakScripts(); CastleWarsListeners.dropPotion(p, Item(CastleWars.cwExplosivePotion)); did.add("drop potion") }
            17 -> stoneTo(g, p)?.let { (dir, s) -> p.scripts.removeWeakScripts(); pc.stop(); p.walkingQueue.reset(); g.stoneDir[g.seat(p)] = dir; CastleWarsListeners.jumpStone(p, s); climbed = true; did.add("jump ${s.location.x},${s.location.y}") }
            18 -> floorItem(p)?.let { p.scripts.removeWeakScripts(); core.game.global.action.PickupHandler.take(p, it); did.add("pick up ${it.id}") }
            19 -> enemyBarricadeNear(p)?.let { p.scripts.removeWeakScripts(); p.scripts.removeNormalScripts(); CastleWarsListeners.attackBarricade(p, it); did.add("attack barricade") }
        }
        val o = Duel.partner(p)
        val w = head("walk")
        var to: Location? = null
        var moved = climbed
        if (Duel.frozen(p) == 0 && !climbed) when {
            w in 1..8 -> to = DIRS[w - 1].let { (dx, dy) -> p.location.transform(dx, dy, 0) }
            w == 9 && sees(p, o) -> to = leg(p, o!!.location, 1)
            w == 10 && sees(p, o) -> to = leg(p, o!!.location, -1)
            w in 11..18 -> when (val hop = goal(p, w)?.let { route(p.location, it) }) {
                is Hop.Walk -> to = hop.to
                is Hop.Climb -> { pc.stop(); p.walkingQueue.reset(); ClimbActionHandler.climbLadder(p, hop.stair.scenery()!!, hop.stair.option); moved = true; did.add("climb") }
                is Hop.Pass -> { pc.stop(); p.walkingQueue.reset(); core.api.forceMove(p, p.location, DoorActionHandler.getEndLocation(p, RegionManager.getObject(hop.barrier)!!), 0, 30); moved = true; did.add("pass") }
                is Hop.Open -> { largeDoor(p, hop.team); did.add("open") }
                null -> {}
            }
        }
        val fight = CastleWarsGame.carrying(p) == null && sees(p, o) && !moved
        val macro = DuelMacro.HEADS.keys.map { k -> if (k == "move" || k == "farcast" || (!fight && k in listOf("attack", "melee", "mage"))) 0 else head(k) }
        did.add(DuelMacro.act(a, p, ds, macro, walk = to))
        return did.joinToString(", ")
    }

    /** A large door's Open or Close (the listener's DoorActionHandler.handleDoor on the leaf in [DOORS], or its open leaf). */
    private fun largeDoor(p: Player, t: CastleWarsTeam) {
        val leaf = DOORS.getValue(t)[0]
        val shut = RegionManager.getObject(leaf)?.takeIf { it.id in CastleWars.largeDoorsClosed }
        val door = shut ?: openLeaf(t) ?: return
        if (broken(t)) return // the listener's Open ("The door is broken.") and Close ("it needs a toolkit")
        DoorActionHandler.handleDoor(p, door)
    }

    private fun openLeaf(t: CastleWarsTeam): core.game.node.scenery.Scenery? = DOORS.getValue(t)[0].let { leaf ->
        (-2..2).flatMap { dx -> (-2..2).map { dy -> leaf.transform(dx, dy, 0) } }.firstNotNullOfOrNull { l -> RegionManager.getObject(l)?.takeIf { it.id in CastleWars.largeDoorsOpen } } }
    /** [t]'s large door's health (CastleWarsListeners.doorHealth, by the leaf an Attack hits: [DOORS]' first). */
    fun doorHealth(t: CastleWarsTeam) = max(0, CastleWarsListeners.doorHealth[DOORS.getValue(t)[0]] ?: 100)
    private fun broken(t: CastleWarsTeam) = (CastleWarsListeners.doorHealth[DOORS.getValue(t)[0]] ?: 100) <= 0
    private fun supplyNear(p: Player, item: Int) = CastleWarsGame.teamOf(p)?.let { t -> cheb(SUPPLY_TABLES.getValue(t).getValue(item), p.location) <= REACH } == true && p.location.z == 0

    /** Whether act 4 would attack the enemy's large door: it stands shut within a tile. */
    fun breakOk(p: Player): Boolean {
        val t = CastleWarsGame.teamOf(p)?.other ?: return false
        return p.location.z == 0 && DOORS.getValue(t).any { cheb(it, p.location) <= 1 } && (RegionManager.getObject(DOORS.getValue(t)[0])?.id ?: -1) in CastleWars.largeDoorsClosed
    }

    /** The catapult on [t]'s side (its south-west tile is CastleWarsTeam.catapult). */
    private fun catapult(t: CastleWarsTeam) = RegionManager.getObject(t.catapult)
    fun catapultBroken(t: CastleWarsTeam) = (catapult(t)?.id ?: -1) in CastleWars.catapultsBroken
    /** Where a rock fired at [o] is aimed: the catapult pad's step nearest it (CastleWarsCatapult.target's inverse). */
    fun aim(t: CastleWarsTeam, o: Location): Pair<Int, Int> =
        if (t == CastleWarsTeam.SARADOMIN) Math.floorDiv(o.x - 2369 + 1, 2).coerceIn(0, CastleWars.catapultRange) to Math.floorDiv(o.y - 3073 + 1, 2).coerceIn(0, CastleWars.catapultRange)
        else Math.floorDiv(2430 - o.x + 1, 2).coerceIn(0, CastleWars.catapultRange) to Math.floorDiv(3134 - o.y + 1, 2).coerceIn(0, CastleWars.catapultRange)

    /** Each side's battlements (a rope goes over them): the tiles of the map's 4446 (Saradomin's) and 4447 (Zamorak's). */
    private val battlementTiles by lazy {
        CastleWarsTeam.values().associateWith { t -> val id = if (t == CastleWarsTeam.SARADOMIN) 4446 else 4447
            (2368..2431).flatMap { x -> (3072..3135).mapNotNull { y -> RegionManager.getObject(x, y, 0, id)?.location } } }
    }
    fun battlements(t: CastleWarsTeam) = battlementTiles.getValue(t)
    private fun ropeAt(l: Location) = if (l.z == 0) RegionManager.getObject(l.x, l.y, 0, CastleWars.cwCastleClimbingRope) else null
    private fun wallAt(l: Location) = if (l.z == 0) CastleWars.cwCastleBattlementsMap.keys.firstNotNullOfOrNull { RegionManager.getObject(l.x, l.y, 0, it) } else null

    /** A ladder or trapdoor (not the castles' stairs): where it is and the option that climbs it. */
    class Climb(val at: Location, val option: String) {
        fun scenery(): Scenery? = RegionManager.getObject(at)
    }
    /** The arena's ladders and trapdoors on every floor and in the tunnels (the map's, by floor, x, then y; each with its
     *  first climb option: none has two), as KernelCastleWarsGoldenTest's `climb` lines. */
    val CLIMBS: List<Climb> by lazy {
        val out = ArrayList<Climb>()
        for (z in 0..3) for (x in 2368..2431) for (y in (3072..3135) + (if (z == 0) (9472..9535) else IntRange.EMPTY)) {
            val o = RegionManager.getObject(Location(x, y, z)) ?: continue
            if (o.id in CastleWars.stairFeet || o.id == CastleWars.stairHead) continue
            o.definition.options?.filterNotNull()?.map { it.lowercase() }?.firstOrNull { it == "climb-up" || it == "climb-down" }?.let { out.add(Climb(o.location, it)) }
        }
        out
    }
    /** The ladder or trapdoor within a tile of [p] on its floor that act 10 climbs: the nearest, the first on a tie. */
    fun climbNear(p: Player) = CLIMBS.filter { level(it.at) == level(p.location) && cheb(it.at, p.location) <= 1 }.minByOrNull { cheb(it.at, p.location) }
    /** The tunnels' cave walls (4448: Collapse), in the map's order. */
    val WALLS: List<Location> by lazy { (2352 until 2464).flatMap { x -> (9472..9535).mapNotNull { y -> RegionManager.getObject(x, y, 0, CastleWars.caveWall)?.location } } }
    /** A mouth's rocks: 1 whole, 0.5 loosened, 0 cleared. */
    fun rocks(k: Int) = when (RegionManager.getObject(CastleWars.rockSites[k])?.id) { CastleWars.tunnelRocks -> 1.0; CastleWars.tunnelRocksWeakened -> 0.5; else -> 0.0 }
    /** The rocks (whole or loosened) at a mouth within a tile of [p] (the rocks are 2 by 2 from their tile): the first. */
    private fun rocksNear(p: Player) = CastleWars.rockSites.withIndex().firstOrNull { (k, m) -> inTunnels(p.location) && p.location.x in m.x - 1..m.x + 2 &&
        p.location.y in m.y - 1..m.y + 2 && rocks(k) > 0 }?.let { RegionManager.getObject(it.value) }
    /** The cave wall within a tile of [p]: the nearest, the first on a tie. */
    private fun wallNear(p: Player) = WALLS.filter { inTunnels(p.location) && cheb(it, p.location) <= 1 }.minByOrNull { cheb(it, p.location) }?.let { RegionManager.getObject(it.x, it.y, 0, CastleWars.caveWall) }
    private fun pickaxes(p: Player) = CastleWars.pickaxes.sumOf { p.inventory.getAmount(it) }

    /** What act 11 would do: 2 mine the rocks within a tile, 3 collapse the cave wall within a tile (its mouth not already
     *  blocked; a pickaxe or an explosive potion), 1 take a pickaxe, 0 nothing. */
    fun pickaxeOk(p: Player): Int {
        CastleWarsGame.teamOf(p) ?: return 0
        val pick = content.data.skill.SkillingTool.getPickaxe(p) != null
        if (pick && rocksNear(p) != null) return 2
        val wall = wallNear(p)
        if (wall != null && (pick || p.inventory.contains(CastleWars.cwExplosivePotion, 1)) &&
            RegionManager.getObject(CastleWars.rockSites.minByOrNull { it.getDistance(wall.location) }!!)?.id != CastleWars.tunnelRocks) return 3
        if (pickaxes(p) == 0 && core.api.freeSlots(p) > 0 && supplyNear(p, org.rs09.consts.Items.BRONZE_PICKAXE_1265)) return 1
        return 0
    }

    /** [t]'s barricades up (CastleWarsGame.barricades: active, in the order they went up). */
    fun barricades(t: CastleWarsTeam) = CastleWarsGame.barricades.getValue(t).filter { it.isActive }
    /** The enemy barricade within a tile of [p] that act 7 blows up: the first up, nearest first. */
    private fun enemyBarricadeNear(p: Player) = CastleWarsGame.teamOf(p)?.let { t -> barricades(t.other).filter { it.location.z == p.location.z && cheb(it.location, p.location) <= 1 && !DeathTask.isDead(it) }.minByOrNull { cheb(it.location, p.location) } }

    /** What act 9 would do: 2 set up a barricade where it stands, 1 take one, 0 nothing. */
    fun barricadeOk(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        val have = p.inventory.getAmount(CastleWars.cwBarricade)
        if (have > 0 && barricades(t).size < CastleWars.maxBarricades && CastleWarsListeners.barricadesNear(p.location, 0).none { it.location == p.location } &&
            RegionManager.isTeleportPermitted(p.location) && CastleWarsTeam.values().none { it.respawnRoom.insideBorder(p.location) }) return 2
        if (have == 0 && core.api.freeSlots(p) > 0 && supplyNear(p, CastleWars.cwBarricade)) return 1
        return 0
    }

    /** What act 8 would do: 3 climb the rope over the battlements it stands on, 2 set its rope over them, 1 take a rope, 0 nothing. */
    fun ropeOk(p: Player): Int {
        val ropes = p.inventory.getAmount(CastleWars.cwClimbingRope)
        if (ropeAt(p.location) != null) return 3
        if (ropes > 0 && wallAt(p.location) != null) return 2
        if (ropes == 0 && core.api.freeSlots(p) > 0 && supplyNear(p, CastleWars.cwClimbingRope)) return 1
        return 0
    }

    /** What act 6 would do: 2 fire its own whole catapult within 3 tiles at its focus, 1 take a rock, 0 nothing. */
    fun rockOk(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        val rocks = p.inventory.getAmount(CastleWars.cwRock)
        if (rocks > 0 && (catapult(t)?.id ?: -1) in CastleWars.catapults && p.location.withinDistance(t.catapult, 3) && Duel.partner(p)?.let { inGame(it) } == true) return 2
        if (rocks == 0 && core.api.freeSlots(p) > 0 && supplyNear(p, CastleWars.cwRock)) return 1
        return 0
    }

    /** What act 7 would do: 2 blow up the enemy's catapult within 3 tiles, 3 an enemy barricade within a tile, 4 the
     *  rocks at a tunnel mouth within a tile, 1 take an explosive potion, 0 nothing. */
    fun potionOk(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        val potions = p.inventory.getAmount(CastleWars.cwExplosivePotion)
        if (potions > 0 && (catapult(t.other)?.id ?: -1) in CastleWars.catapults + CastleWars.catapultsBurning && p.location.withinDistance(t.other.catapult, 3)) return 2
        if (potions > 0 && enemyBarricadeNear(p) != null) return 3
        if (potions > 0 && rocksNear(p) != null) return 4
        if (potions == 0 && core.api.freeSlots(p) > 0 && supplyNear(p, CastleWars.cwExplosivePotion)) return 1
        return 0
    }

    /** The tools a player brings (the castles' floors respawn them too): a tinderbox, a bucket of water, an empty bucket. */
    const val TINDERBOX = org.rs09.consts.Items.TINDERBOX_590
    const val WATER = org.rs09.consts.Items.BUCKET_OF_WATER_1929
    const val BUCKET = org.rs09.consts.Items.BUCKET_1925
    fun catapultBurning(t: CastleWarsTeam) = (catapult(t)?.id ?: -1) in CastleWars.catapultsBurning
    /** The first [id] in [p]'s pack, with its slot (what a use-with of it names). */
    private fun held(p: Player, id: Int): Item = p.inventory.get(p.inventory.getSlot(Item(id)))
    /** A barricade within a tile of [p]: its team's ([own]) or the enemy's, on fire ([lit]) or not, standing; the nearest,
     *  the first up on a tie. */
    private fun barricadeNear(p: Player, own: Boolean, lit: Boolean) = CastleWarsGame.teamOf(p)?.let { t ->
        barricades(if (own) t else t.other).filter { it.location.z == p.location.z && cheb(it.location, p.location) <= 1 && !DeathTask.isDead(it) && (it.id == CastleWars.burningBarricade) == lit }
            .minByOrNull { cheb(it.location, p.location) } }

    /** What act 12 would do: 2 set the enemy's whole catapult within 3 tiles alight, 3 an enemy barricade within a tile, 0 nothing. */
    fun tinderboxOk(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        if (!p.inventory.contains(TINDERBOX, 1)) return 0
        if ((catapult(t.other)?.id ?: -1) in CastleWars.catapults && p.location.withinDistance(t.other.catapult, 3)) return 2
        return if (barricadeNear(p, own = false, lit = false) != null) 3 else 0
    }

    /** The castles' taps (a bucket filled at one), in the map's order. */
    val TAPS: List<Location> by lazy { (0..3).flatMap { z -> (2368..2431).flatMap { x -> (3072..3135).mapNotNull { y -> RegionManager.getObject(x, y, z, CastleWars.castleWaterTap)?.location } } } }
    private fun tapNear(p: Player) = TAPS.any { it.z == p.location.z && cheb(it, p.location) <= 1 }

    /** The floors' respawning items in the arena (GroundSpawnLoader's: the castles' tinderboxes and buckets), by x, y and id. */
    val SPAWNS: List<core.game.system.config.GroundSpawnLoader.GroundSpawn> by lazy {
        core.game.node.item.GroundItemManager.getItems().filterIsInstance<core.game.system.config.GroundSpawnLoader.GroundSpawn>()
            .filter { CastleWarsGameArea.borders.any { b -> b.insideBorder(it.location) } }.sortedWith(compareBy({ it.location.x }, { it.location.y }, { it.id })) }
    /** What act 18 picks up: the first floor spawn on the ground within a tile on its floor, with room in the pack for it. */
    fun floorItem(p: Player) = if (core.api.freeSlots(p) == 0) null else SPAWNS.filter { it.location.z == p.location.z && cheb(it.location, p.location) <= 1 }
        .firstNotNullOfOrNull { core.game.node.item.GroundItemManager.get(it.id, it.location, p) }

    /** The field's stepping stones (4411: Jump-to) as the two crossings run, south bank to north. */
    val CROSSINGS = listOf(listOf(2378 to 3084, 2378 to 3085, 2377 to 3085, 2377 to 3086, 2377 to 3087, 2377 to 3088),
        listOf(2420 to 3123, 2419 to 3123, 2419 to 3124, 2419 to 3125, 2418 to 3125))
    val STONES: List<Location> = CROSSINGS.flatten().map { Location(it.first, it.second, 0) }
    /** Where act 17 jumps and the way it goes along its crossing (1 north, -1 south): on a stone, the next one the way it
     *  came on (none at the far end: a step takes it off); off them, onto a crossing's end within a tile. */
    fun stoneTo(g: Game, p: Player): Pair<Int, Scenery>? {
        val l = p.location
        if (l.z != 0 || inTunnels(l)) return null
        fun stone(xy: Pair<Int, Int>) = RegionManager.getObject(xy.first, xy.second, 0, CastleWars.cwSteppingStones)!!
        for (c in CROSSINGS) {
            val k = c.indexOf(l.x to l.y)
            if (k < 0) continue
            val dir = if (g.stoneDir[g.seat(p)] < 0) -1 else 1
            return c.getOrNull(k + dir)?.let { dir to stone(it) }
        }
        for (c in CROSSINGS) for ((end, dir) in listOf(0 to 1, c.size - 1 to -1)) if (max(abs(c[end].first - l.x), abs(c[end].second - l.y)) <= 1) return dir to stone(c[end])
        return null
    }

    /** What act 13 would do: 2 douse its own burning catapult within 3 tiles, 3 its own burning barricade within a tile (a
     *  bucket of water), 4 fill an empty bucket at a tap within a tile, 0 nothing. */
    fun bucketOk(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        val water = p.inventory.contains(WATER, 1)
        if (water && catapultBurning(t) && p.location.withinDistance(t.catapult, 3)) return 2
        if (water && barricadeNear(p, own = true, lit = true) != null) return 3
        return if (p.inventory.contains(BUCKET, 1) && tapNear(p)) 4 else 0
    }

    /** The teammate act 14 bandages: the first of [p]'s entry's slots within a tile on its floor who is hurt or short of run energy. */
    fun mate(g: Game, p: Player): Player? {
        if (bandages(p) == 0) return null
        val t = CastleWarsGame.teamOf(p) ?: return null
        return (g.shown[g.seat(p)] ?: nearest(g, p)).map { g.players[it] }.firstOrNull { o -> CastleWarsGame.teamOf(o) == t && !dying(o) && o.location.z == p.location.z &&
            cheb(o.location, p.location) <= 1 && (o.skills.lifepoints < o.skills.maximumLifepoints || o.settings.runEnergy < 100.0) }
    }

    /** What act 5 would do: 2 mend its own broken large door within a tile, 3 repair its own broken catapult, 1 take a toolkit, 0 nothing. */
    fun toolkitOk(p: Player): Int {
        val t = CastleWarsGame.teamOf(p) ?: return 0
        val kits = p.inventory.getAmount(CastleWars.cwToolkit)
        if (kits > 0 && broken(t) && openLeaf(t) != null && p.location.z == 0 && DOORS.getValue(t).any { cheb(it, p.location) <= 1 }) return 2
        if (kits > 0 && catapultBroken(t) && p.location.withinDistance(t.catapult, 3)) return 3
        if (kits == 0 && core.api.freeSlots(p) > 0 && supplyNear(p, CastleWars.cwToolkit)) return 1
        return 0
    }

    /** A side door's Unlock (its team opens it, the enemy picks the lock: 30% and half its Thieving) or Lock (its team). */
    private fun sideDoor(p: Player, t: CastleWarsTeam) {
        val at = SIDE_DOORS.getValue(t)
        val shutId = if (t == CastleWarsTeam.SARADOMIN) CastleWars.saradominSideDoor else CastleWars.zamorakSideDoor
        val here = RegionManager.getObject(at)
        if (here != null && here.id == shutId) {
            if (CastleWarsGame.teamOf(p) != t && Rolls.with(p) { core.tools.RandomFunction.random(100) } >= 30 + core.api.getStatLevel(p, core.game.node.entity.skill.Skills.THIEVING) / 2) return
            CastleWarsListeners.openSideDoor(here)
            return
        }
        if (CastleWarsGame.teamOf(p) != t) return
        (-1..1).flatMap { dx -> (-1..1).map { dy -> at.transform(dx, dy, 0) } }.firstNotNullOfOrNull { l -> RegionManager.getObject(l)?.takeIf { it.id in CastleWars.sideDoorsOpen } }
            ?.let { CastleWarsListeners.closeSideDoor(it) }
    }

    /** The seats of the other players [p] sees, in its slots: a standard's carriers first, then the enemies before its
     *  teammates, each on its floor first (by Chebyshev distance), then the others (by theirs, floors aside), the lower
     *  seat first on a tie; players out of the game last. */
    fun nearest(g: Game, p: Player): List<Int> = g.players.indices.filter { g.players[it] !== p && sees(p, g.players[it]) }.sortedWith(compareBy<Int>(
        { if (inGame(g.players[it])) 0 else 1 }, { if (CastleWarsGame.carrying(g.players[it]) != null) 0 else 1 }, { if (enemy(p, g.players[it])) 0 else 1 },
        { if (level(g.players[it].location) == level(p.location)) 0 else 1 }, { cheb(g.players[it].location, p.location) }, { it })).take(SLOTS)

    private fun refocus(g: Game, p: Player, s: Duel.Side, o: Player) {
        if (Duel.partner(p) !== o) Duel.refocus(p, s, o, g.eps[g.seat(o)].build!!)
    }

    // ---- what it sees, what it pays ----

    private const val OPPONENT = "opponent"

    /** [length]: the game's clock in minutes, which its minutes left are the share of (the task's: 2009's twenty; a
     *  live game's: the world's, [Live]). */
    fun arrays(e: Episodes.Episode, p: Player, ds: Duel.Side, stepTicks: Int, length: Double = CastleWars.gameTimeMinutes.toDouble()): Map<String, Any?> {
        val g = games[e] ?: return waiting()
        if (!inGame(p)) return waiting()
        val me = g.seat(p); val f = Duel.partner(p)
        val team = CastleWarsGame.teamOf(p)!!
        val others = g.players.filter { it !== p }
        fun rel(l: Location) = listOf((l.x - p.location.x) / SPAN, (flatY(l) - flatY(p.location)) / SPAN, (level(l) - level(p.location)) / 3.0)
        fun state(t: CastleWarsTeam) = CastleWarsGame.flagState.getValue(t).let { s -> listOf(b(s == FlagState.SAFE), b(s == FlagState.TAKEN), b(s == FlagState.DROPPED)) }
        fun sideOpen(t: CastleWarsTeam) = RegionManager.getObject(SIDE_DOORS.getValue(t))?.id != (if (t == CastleWarsTeam.SARADOMIN) CastleWars.saradominSideDoor else CastleWars.zamorakSideDoor)
        val carrying = CastleWarsGame.carrying(p)
        // where a standard is (its stand, where it lies, its carrier), none while its carrier is out of this player's view
        fun flag(t: CastleWarsTeam) = CastleWarsGame.flagCarrier[t]?.takeIf { it !== p && !sees(p, it) }?.let { listOf(0.0, 0.0, 0.0) } ?: rel(flagAt(t))
        val minutes = (max(0, CastleWarsGame.ticksLeft) + core.tools.ticksPerMinute - 1) / core.tools.ticksPerMinute // varp 380, the overlay's clock
        val glob = listOf(b(team == CastleWarsTeam.ZAMORAK), b(team.respawnRoom.insideBorder(p.location)), b(dying(p)), minutes / length,
            CastleWarsGame.score.getValue(team) / 5.0, CastleWarsGame.score.getValue(team.other) / 5.0) + state(team) + state(team.other) +
            listOf(b(carrying == team.other), b(carrying == team), (p.location.x - MIDDLE.x) / SPAN, (flatY(p.location) - MIDDLE.y) / SPAN, level(p.location) / 3.0,
                b(team.castle.insideBorder(p.location.x, p.location.y)), b(team.other.castle.insideBorder(p.location.x, p.location.y))) +
            flag(team) + flag(team.other) + listOf(b(locked(p)), b(doorOpen(team)), b(doorOpen(team.other)), b(sideOpen(team)), b(sideOpen(team.other)),
                others.count { enemy(p, it) && sees(p, it) && attacking(it, p) } / ATTACKERS, b(sees(p, f)), bandages(p) / 10.0) +
            listOf(b(doorHealth(team) <= 0), b(doorHealth(team.other) <= 0), p.inventory.getAmount(CastleWars.cwToolkit).toDouble(),
                p.inventory.getAmount(CastleWars.cwRock).toDouble(), p.inventory.getAmount(CastleWars.cwExplosivePotion).toDouble(),
                b(catapultBroken(team)), b(catapultBroken(team.other)), p.inventory.getAmount(CastleWars.cwClimbingRope).toDouble(), b(ropeAt(p.location) != null),
                p.inventory.getAmount(CastleWars.cwBarricade).toDouble(), b(enemyBarricadeNear(p) != null)) +
            (barricades(team.other).filter { level(it.location) == level(p.location) && Sight.sees(p, it) }.minByOrNull { cheb(it.location, p.location) }
                ?.let { listOf((it.location.x - p.location.x) / SPAN, (it.location.y - p.location.y) / SPAN) } ?: listOf(0.0, 0.0)) +
            listOf(pickaxes(p).toDouble(), b(inTunnels(p.location))) + (0 until 4).map { rocks(it) } +
            (CLIMBS.filter { level(it.at) == level(p.location) }.minByOrNull { cheb(it.at, p.location) }
                ?.let { listOf((it.at.x - p.location.x) / SPAN, (it.at.y - p.location.y) / SPAN) } ?: listOf(0.0, 0.0)) +
            listOf(b(catapultBurning(team)), b(catapultBurning(team.other)), p.inventory.getAmount(TINDERBOX).toDouble(), p.inventory.getAmount(WATER).toDouble(),
                p.inventory.getAmount(BUCKET).toDouble()) +
            (STONES.filter { level(it) == level(p.location) }.minByOrNull { cheb(it, p.location) }
                ?.let { listOf((it.x - p.location.x) / SPAN, (it.y - p.location.y) / SPAN) } ?: listOf(0.0, 0.0)) +
            ROLES.token(g.roles[me])
        val near = nearest(g, p).also { g.shown[me] = it }
        val slots = (0 until SLOTS).flatMap { k ->
            val o = near.getOrNull(k)?.let { g.players[it] }
            if (o == null || !inGame(o)) listOf(b(o != null)) + List(SLOT.size - 1) { 0.0 }
            else listOf(1.0, b(!enemy(p, o)), b(o === f)) + rel(o.location) + listOf(if (level(o.location) == level(p.location)) cheb(o.location, p.location) / SPAN else 1.0,
                o.skills.lifepoints.toDouble() / max(1, o.skills.maximumLifepoints)) + Duel.PROTECT.map { b(o.prayer.get(it)) } + Duel.style(o) +
                listOf(b(attacking(o, p)), b(CastleWarsGame.carrying(o) != null), b(dying(o)), b(Duel.frozen(o) > 0), o.properties.currentCombatLevel / 126.0)
        }
        val obs = LinkedHashMap(DuelMacro.observe(p, ds, e, stepTicks) - DuelMacro.VENGE.name - DuelMacro.CLICKS.name - DuelMacro.GEAR.name)
        if (!sees(p, f)) { // the focus out of this player's view: its opponent and fight entries and what it ate, drank and switched read as none
            obs[OPPONENT] = List(obs[OPPONENT]!!.size) { 0.0 }
            obs["fight"] = List(obs["fight"]!!.size) { 0.0 }
            obs["events"] = obs["events"]!!.mapIndexed { k, x -> if (k in 2..4) 0.0 else x }
        }
        obs[CW.name] = glob + slots
        return linkedMapOf("obs" to obs, "mask" to masks(g, p, ds), "privileged" to Duel.privileged(p, ds))
    }

    fun begin(e: Episodes.Episode, p: Player, ds: Duel.Side): Map<String, Any?> = arrays(e, p, ds, 0)

    /** The game's state at this tick (once a tick, at its first player's settle): the score's change paid, a focus out of
     *  the game, in its death or on another floor replaced by the nearest enemy on this player's floor (ties to the lower seat). */
    private fun update(g: Game): IntArray {
        val paid = IntArray(2)
        if (g.at == GameWorld.ticks) return paid
        g.at = GameWorld.ticks
        for (t in CastleWarsTeam.values()) { paid[t.ordinal] = CastleWarsGame.score.getValue(t) - g.score[t.ordinal]; g.score[t.ordinal] = CastleWarsGame.score.getValue(t) }
        if (!CastleWarsGame.running && !g.over) { g.over = true; if (g.eps[0].params["cw_ticks"] != null) worldClocks() }
        if (g.over) return paid
        for ((i, p) in g.players.withIndex()) {
            if (!inGame(p)) continue
            val f = Duel.partner(p)
            if (f != null && inGame(f) && !dying(f) && sees(p, f)) continue
            g.players.filter { enemy(p, it) && !dying(it) && sees(p, it) }.minWithOrNull(compareBy<Player> { cheb(it.location, p.location) }.thenBy { g.seat(it) })
                ?.let { refocus(g, p, g.eps[i].side!!, it) }
        }
        return paid
    }
    private var lastPaid = IntArray(2)

    /** A step's result (game thread). */
    fun settle(e: Episodes.Episode, p: Player?, ds: Duel.Side?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds)
        val g = games[e]
        if (p == null || g == null || ds == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        if (g.at != GameWorld.ticks) lastPaid = update(g)
        val i = g.seat(p); val t = team(i)
        val reward = (lastPaid[t.ordinal] - lastPaid[t.other.ordinal]).toDouble()
        val truncated = !g.over && e.ticks >= e.task.budget
        e.done = g.over || truncated
        e.returned += reward
        val own = g.score[t.ordinal]; val theirs = g.score[t.other.ordinal]
        info["success"] = g.over && own > theirs; info["return"] = e.returned; info["own_score"] = own; info["their_score"] = theirs
        info["captured"] = g.captured[i]; info["took"] = g.took[i]; info["died"] = "died" in kinds
        g.captured[i] = 0; g.took[i] = 0
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, p, ds, stepTicks) +
            linkedMapOf("reward" to reward, "terminated" to g.over, "truncated" to truncated, "info" to info)
    }
}
