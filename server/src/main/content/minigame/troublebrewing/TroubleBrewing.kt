package content.minigame.troublebrewing

import content.minigame.Minigames
import content.data.skill.SkillingTool
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import kotlin.random.Random

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Object states from id order (no morph data in the cache; these are plain objects): hopper/pipes/bridge base+1..3
 *   = burn stages, base+4..6 = damage 1..3; pump 15936/15937/15938 = intact/burning/broken; jungle trees base+1
 *   burning, base+2 stump; scrapey stump 15971; mound 15947 collapsed; bottle machine 15923 running; conveyor 15926
 *   with rum.
 * - Overlay 415 children: 31-33 boiler logs, 34-38 ingredients, 4-6 hopper/pipe/bridge repair, 41/42 red/blue score,
 *   43 time, 20/22/24/26 production lights. Result 414: 19 title, 22/23 scores, 21 award. Workbench 416 buttons by
 *   column (2/5/9/10 bridge, 3/6/11/12 pipe, 4/7/13/14 planks).
 * - Team hats: 8950 pirate hat (red), 8949 bandana (blue, from San Fan's "blue bandana"). Dyed monkeys:
 *   8946/8947/8948 red, 8943/8944/8945 blue as normal/angry/careful. Monkey NPCs 4372 red, 4371 blue. Rum 8940 red,
 *   8941 blue (from Consumables names).
 * - Waiting rooms from the clipping map: red (3804-3811, 3011-3018), blue (3814-3821, 3011-3018); base spawns
 *   (3816,3001) and (3816,2950).
 * - Animations: 832, 733, 2283, 898, 827, 828, 769, 1248 are generic guesses. Torch 596/594 (not 8987). Rat meat
 *   2134 for the bench (San Fan says rat meat).
 * - Dan's "hatchet-faced harridan" line placed after the player's "So with two stills..." (transcript shows it
 *   without its lead-in).
 */

/**
 * Trouble Brewing on Mos Le'Harmless (2009): Fancy Dan's red crew (the north still, west waiting room) against San Fan's
 * blue crew (the south still, east waiting room). Each team brews 'rum' from five ingredients fed into the hoppers on
 * its still's top floor, while three boilers burn on the ground floor; a bottle rolls off the line every 38 seconds and
 * scores when a contributor packs it in the crate. Torches set the other still alight; buckets, pipe sections, lumber
 * patches and bridge sections put it right. A game lasts 20 minutes with 3 minutes between games; pieces of eight are
 * paid at the end (10 per bottle the team packed, plus up to 100 for what the player put in) and spent at Honest Jimmy's.
 *
 * Ids and tiles are this world's cache and map (dump.json placements). The rules are the OSRS wiki's Trouble Brewing
 * page (held under archive/online/osrs/minigames), which documents the same 2006 game.
 */
object TroubleBrewing {
    // ---- items ----
    const val LOGS = 1511
    const val TINDERBOX = 590
    const val LIT_TORCH = 594
    const val UNLIT_TORCH = 596
    const val BUCKET = 1925
    const val BUCKET_OF_WATER = 1929
    const val BOWL = 1923
    const val KNIFE = 946
    const val BRONZE_AXE = 1351
    const val RAT_MEAT = 2134
    const val PIPE_SECTION = 8930
    const val LUMBER_PATCH = 8932
    const val SCRAPEY_LOGS = 8934
    const val RED_FLOWERS = 8938
    const val BLUE_FLOWERS = 8936
    const val MONKEY = 8942
    const val PIECES_OF_EIGHT = 8951
    const val BOWL_RED_WATER = 8972
    const val BOWL_BLUE_WATER = 8974
    const val BITTERNUT = 8976
    const val SCRAPEY_BARK = 8977
    const val BRIDGE_SECTION = 8979
    const val SWEETGRUBS = 8981
    const val RUM_RED = 8940
    const val RUM_BLUE = 8941

    // ---- npcs ----
    const val SAN_FAN = 4360
    const val FANCY_DAN = 4361
    const val HONEST_JIMMY = 4362
    const val WILD_MONKEY = 4363
    const val SWARM = 4364
    const val BLUE_MONKEY_NPC = 4371
    const val RED_MONKEY_NPC = 4372

    // ---- scenery ----
    const val PIPES_RED = 15837
    const val PIPES_BLUE = 15863
    const val CRATE_RED = 15845
    const val CRATE_BLUE = 15871
    const val HOPPER_RED = 15847
    const val HOPPER_BLUE = 15873
    const val BRIDGE_RED = 15855
    const val BRIDGE_BLUE = 15881
    const val RED_FLOWER_PATCH = 15846
    const val BLUE_FLOWER_PATCH = 15872
    val LADDERS_UP = intArrayOf(15896, 15899)
    val LADDERS_DOWN = intArrayOf(15898, 15901)
    val BOILERS = (15903..15914).toList().toIntArray()
    const val BOTTLE_MACHINE = 15922
    const val CONVEYOR = 15924
    const val CONVEYOR_RUM = 15926
    const val STEAM_PUMP = 15928
    const val LOG_STORE = 15931
    const val CRAFT_BENCH = 15932
    const val TOOL_BENCH = 15934
    const val WATERING_HOLE = 15935
    val WATER_PUMPS = intArrayOf(15936, 15937, 15938)
    const val SWEETGRUB_MOUND = 15946
    const val SWEETGRUB_MOUND_EMPTY = 15947
    val JUNGLE_TREES = intArrayOf(15948, 15951, 15954)
    const val BITTERNUT_TREE = 15961
    const val SCRAPEY_TREE = 15970
    const val SCRAPEY_STUMP = 15971
    const val KETTLE = 15983
    const val WAITING_DOOR = 15984
    const val DEPOSIT_BOX = 15985
    const val EXIT_PORTAL = 15996
    const val STEPPING_LOG = 16005

    // ---- interfaces ----
    const val OVERLAY = 415
    const val RESULT = 414
    const val WORKBENCH = 416

    // ---- timings (ticks of the world clock) ----
    var gameTicks = 2000          // 20 minutes
    var intervalTicks = 300       // 3 minutes between games
    var brewTicks = 67            // 38 s to brew and 2 s before the bottle can be taken
    var bottleLifeTicks = 57      // a bottle left on the line breaks after about 34 s
    var cooldownTicks = 57        // with everything there, the next bottle waits about 34 s unless someone adds to the still
    var fireStageTicks = 25       // each of the three burn states
    var boilerBurnTicks = 50      // a lit boiler eats a log this often, brewing or not
    var halfwayTicks = gameTicks / 2

    val LOBBY = Location(3812, 3023, 0)
    val GAME_AREA = ZoneBorders(3776, 2944, 3839, 3007)

    /** The ingredients, in the overlay's order; [per] of one makes a bottle. */
    enum class Ingredient(val per: Int, val cookXp: Double, val rumXp: Double, val child: Int) {
        BITTERNUT(1, 200.0, 1.0, 34), SWEETGRUBS(1, 100.0, 1.0, 35), WATER(5, 0.0, 0.0, 36), COLOUR(3, 100.0, 1.0 / 3, 37), BARK(1, 100.0, 1.0, 38)
    }

    enum class Team(
        val title: String, val recruiter: Int, val hat: Int, val flowers: Int, val water: Int, val rum: Int,
        val monkeys: IntArray, val monkeyNpc: Int, val room: ZoneBorders, val roomDoorOut: Location, val base: ZoneBorders,
        val spawn: Location, val crates: List<Location>, val conveyor: Location, val machine: Location,
        val boilers: List<Location>, val hoppers: Map<Location, Ingredient>, val pump: Location, val kettle: Location,
        val logStore: Location, val steamPump: Location, val toolBench: Location, val craftBench: Location,
        val portal: Location, val ladder: Location, val crateId: Int,
    ) {
        RED("Fancy Dan's crew", FANCY_DAN, 8950, RED_FLOWERS, BOWL_RED_WATER, RUM_RED, intArrayOf(8946, 8947, 8948), RED_MONKEY_NPC,
            ZoneBorders(3804, 3011, 3811, 3018), Location(3800, 3015, 0), ZoneBorders(3802, 2993, 3827, 3007),
            Location(3816, 3001, 0), listOf(Location(3806, 3002, 0), Location(3822, 3003, 0)), Location(3821, 3003, 0), Location(3820, 3003, 0),
            listOf(Location(3816, 3003, 0), Location(3811, 3003, 0), Location(3811, 2999, 0)),
            mapOf(Location(3817, 3003, 2) to Ingredient.BITTERNUT, Location(3815, 3003, 2) to Ingredient.SWEETGRUBS,
                Location(3813, 3003, 2) to Ingredient.BARK, Location(3811, 3003, 2) to Ingredient.COLOUR, Location(3811, 3000, 2) to Ingredient.WATER),
            Location(3806, 2997, 0), Location(3820, 3005, 0), Location(3809, 2997, 0), Location(3814, 2999, 0), Location(3817, 2997, 0),
            Location(3814, 2997, 0), Location(3829, 2997, 0), Location(3820, 2999, 0), CRATE_RED),
        BLUE("San Fan's crew", SAN_FAN, 8949, BLUE_FLOWERS, BOWL_BLUE_WATER, RUM_BLUE, intArrayOf(8943, 8944, 8945), BLUE_MONKEY_NPC,
            ZoneBorders(3814, 3011, 3821, 3018), Location(3825, 3015, 0), ZoneBorders(3802, 2943, 3827, 2958),
            Location(3816, 2950, 0), listOf(Location(3807, 2949, 0), Location(3811, 2948, 0)), Location(3812, 2948, 0), Location(3813, 2948, 0),
            listOf(Location(3816, 2947, 0), Location(3821, 2947, 0), Location(3821, 2951, 0)),
            mapOf(Location(3816, 2948, 2) to Ingredient.BITTERNUT, Location(3818, 2948, 2) to Ingredient.SWEETGRUBS,
                Location(3820, 2948, 2) to Ingredient.BARK, Location(3822, 2948, 2) to Ingredient.COLOUR, Location(3822, 2951, 2) to Ingredient.WATER),
            Location(3807, 2954, 0), Location(3812, 2946, 0), Location(3810, 2946, 0), Location(3819, 2952, 0), Location(3816, 2954, 0),
            Location(3818, 2954, 0), Location(3800, 2953, 0), Location(3813, 2952, 0), CRATE_BLUE);

        val other: Team get() = if (this == RED) BLUE else RED
    }

    /** Which still's half of the island a tile is on: the north (red) or the south (blue). */
    fun sideOf(loc: Location): Team = if (loc.y >= 2976) Team.RED else Team.BLUE

    // ---- facilities: everything a torch can burn ----
    enum class Kind { HOPPER, PIPE, BRIDGE, PUMP, TREE, SCRAPEY }

    class Facility(val kind: Kind, val base: Int, val loc: Location, val tiles: List<Location>) {
        var fire = 0          // 0 not burning, 1-3 the burn state
        var damage = 0        // repair items still needed (0-3)
        var timer = 0
        var felled = 0        // trees: ticks left as a stump
        val side: Team get() = sideOf(loc)
        val broken: Boolean get() = fire > 0 || damage > 0
        fun visual(): Int = when (kind) {
            Kind.PUMP -> base + when { fire > 0 -> 1; damage > 0 -> 2; else -> 0 }
            Kind.TREE -> base + when { fire > 0 -> 1; felled > 0 || damage > 0 -> 2; else -> 0 }
            Kind.SCRAPEY -> if (felled > 0 || fire > 0 || damage > 0) SCRAPEY_STUMP else base
            else -> base + when { fire > 0 -> fire; damage > 0 -> 3 + damage; else -> 0 }
        }
    }

    /** The two tiles of each bridge; red's three span the north channel, blue's the south. */
    val BRIDGES = listOf(
        listOf(Location(3786, 2981, 0), Location(3787, 2981, 0)), listOf(Location(3805, 2983, 0), Location(3805, 2984, 0)),
        listOf(Location(3826, 2983, 0), Location(3827, 2983, 0)), listOf(Location(3792, 2964, 0), Location(3793, 2964, 0)),
        listOf(Location(3808, 2964, 0), Location(3808, 2965, 0)), listOf(Location(3828, 2959, 0), Location(3829, 2959, 0)))

    val facilities = HashMap<Location, Facility>()

    fun kindOf(id: Int): Pair<Kind, Int>? = when (id) {
        in HOPPER_RED until HOPPER_RED + 8 -> Kind.HOPPER to HOPPER_RED
        in HOPPER_BLUE until HOPPER_BLUE + 8 -> Kind.HOPPER to HOPPER_BLUE
        in PIPES_RED until PIPES_RED + 8 -> Kind.PIPE to PIPES_RED
        in PIPES_BLUE until PIPES_BLUE + 8 -> Kind.PIPE to PIPES_BLUE
        in BRIDGE_RED until BRIDGE_RED + 8 -> Kind.BRIDGE to BRIDGE_RED
        in BRIDGE_BLUE until BRIDGE_BLUE + 8 -> Kind.BRIDGE to BRIDGE_BLUE
        in WATER_PUMPS -> Kind.PUMP to WATER_PUMPS[0]
        in 15948..15950 -> Kind.TREE to 15948
        in 15951..15953 -> Kind.TREE to 15951
        in 15954..15956 -> Kind.TREE to 15954
        SCRAPEY_TREE, SCRAPEY_STUMP -> Kind.SCRAPEY to SCRAPEY_TREE
        else -> null
    }

    fun facility(id: Int, loc: Location): Facility? {
        val (kind, base) = kindOf(id) ?: return null
        val bridge = if (kind == Kind.BRIDGE) BRIDGES.firstOrNull { loc in it } else null
        val key = bridge?.first() ?: loc
        return facilities.getOrPut(key) { Facility(kind, base, key, bridge ?: listOf(key)) }
    }

    fun facilityAt(loc: Location) = facilities[loc] ?: facilities.values.firstOrNull { loc in it.tiles }

    /** A broken bridge can't be crossed at all (San Fan: "the bridges are completely out of commission"). */
    fun bridgeBlocked(loc: Location): Boolean =
        facilities.values.any { it.kind == Kind.BRIDGE && it.broken && it.tiles.any { t -> t.x == loc.x && t.y == loc.y && t.z == loc.z } }

    private fun show(f: Facility) {
        for (t in f.tiles) {
            val s = getScenery(t) ?: continue
            val want = f.visual()
            if (s.id != want) replaceScenery(s, want, -1)
        }
    }

    // ---- team and player state ----
    class Still {
        val stock = IntArray(Ingredient.values().size)
        val boilerLogs = IntArray(3)
        val boilerLit = BooleanArray(3)
        var boilerClock = 0
        var kettle = 0
        var logStore = 75
        var pressure = 0
        var score = 0
        var brewing = 0         // ticks left on the bottle in the machine, 0 when none
        var bottle = 0          // ticks left before the bottle on the line breaks, 0 when none
        var cooldownUntil = 0
        val table = intArrayOf(10, 10, 10) // pipe sections, lumber patches, bridge sections on the tool bench
    }

    class Crew(val team: Team) {
        var contribution = 0
        var rumXp = 0.0
        val given = IntArray(Ingredient.values().size) // what this player put in and has not yet spent on a bottle
        var half = false
        var joinedAt = 0
    }

    val stills = mapOf(Team.RED to Still(), Team.BLUE to Still())
    val crews = HashMap<Player, Crew>()
    val waiting = mapOf(Team.RED to LinkedHashSet<Player>(), Team.BLUE to LinkedHashSet<Player>())
    var running = false
    var elapsed = 0
    var startAt = -1
    var lastEnd = -100000
    val monkeysUp = ArrayList<MonkeyUp>()
    val swarms = HashMap<Location, NPC>()
    val emptyMounds = HashMap<Location, Int>()

    class MonkeyUp(val owner: Player, val team: Team, val tree: Location, val npc: NPC?, var ticks: Int, val style: Int)

    fun teamOf(p: Player): Team? = crews[p]?.team
    fun waitingTeamOf(p: Player): Team? = waiting.entries.firstOrNull { p in it.value }?.key
    fun players(team: Team) = crews.filter { it.value.team == team }.keys
    private fun now() = getWorldTicks()

    // ---- joining ----
    enum class Refusal { HAT, ITEMS, CAT, FOLLOWER, COOKING, FULL }

    private val CATS = (1555..1562) + (1563..1572) + (7581..7585) + (3505..3510)

    fun refusal(p: Player, team: Team?): Refusal? {
        if (getStatLevel(p, Skills.COOKING) < 40) return Refusal.COOKING
        if (p.equipment[EquipmentContainer.SLOT_HAT] != null) return Refusal.HAT
        if (!p.inventory.isEmpty) return Refusal.ITEMS
        val fam = p.familiarManager
        if (fam.hasPet() && fam.familiar != null && fam.familiar.id in CATS) return Refusal.CAT
        if (fam.hasFamiliar() || fam.hasPet()) return Refusal.FOLLOWER
        // M4: a person is balanced against the people; the crews' bots fill around them (TroubleBrewingBots) and never close a side to one
        fun crew(t: Team) = (waiting.getValue(t) + players(t)).count { p.isArtificial || !it.isArtificial }
        if (team != null && crew(team) > crew(team.other)) return Refusal.FULL
        return null
    }

    /** The team with fewer crew (Honest Jimmy's choice); a coin toss when level. */
    fun smallerTeam(): Team {
        val r = waiting.getValue(Team.RED).size + players(Team.RED).size
        val b = waiting.getValue(Team.BLUE).size + players(Team.BLUE).size
        return when { r < b -> Team.RED; b < r -> Team.BLUE; else -> if (Random.nextBoolean()) Team.RED else Team.BLUE }
    }

    /** Into the team's waiting room in the team's hat; true when it worked. */
    fun join(p: Player, team: Team): Boolean {
        if (content.minigame.questing.QuestingRules.closed(p, "Trouble Brewing")) return false // academy
        if (refusal(p, null) != null) return false
        waiting.values.forEach { it.remove(p) }
        waiting.getValue(team).add(p)
        p.equipment.replace(Item(team.hat), EquipmentContainer.SLOT_HAT)
        teleport(p, team.room.randomWalkableLoc)
        sendMessage(p, "You join ${team.title}. Wait here until the next game starts.")
        return true
    }

    /** Out of the waiting room (its door) or the game (the portal, the end, a logout): every game item goes. */
    fun leave(p: Player, toLobby: Boolean = true) {
        waiting.values.forEach { it.remove(p) }
        crews.remove(p)
        p.inventory.clear()
        p.equipment[EquipmentContainer.SLOT_HAT]?.takeIf { it.id == Team.RED.hat || it.id == Team.BLUE.hat }?.let { p.equipment.remove(it) }
        p.properties.isSafeZone = false
        closeOverlay(p)
        if (toLobby) teleport(p, LOBBY)
    }

    private fun enterGame(p: Player, team: Team, half: Boolean) {
        waiting.values.forEach { it.remove(p) }
        crews[p] = Crew(team).also { it.half = half; it.joinedAt = elapsed }
        p.properties.isSafeZone = true
        teleport(p, team.spawn)
        openOverlay(p, OVERLAY)
        updateOverlay(p)
        sendMessage(p, if (half) "You join the game halfway through: your pieces of eight will be halved." else "The game has begun! Brew as much 'rum' as you can.")
    }

    /** Fancy Dan's room is asked every minute whether to join a game in progress; this is the yes. */
    fun joinRunning(p: Player) {
        val team = waitingTeamOf(p) ?: return
        if (!running || platform.live.Update.refuse(p, "Trouble Brewing games")) return
        enterGame(p, team, elapsed in halfwayTicks - 2..halfwayTicks + 2)
    }

    // ---- the clock ----
    fun tick() {
        val t = now()
        waiting.values.forEach { set -> set.removeIf { !it.isActive } }
        crews.keys.filter { !it.isActive }.forEach { crews.remove(it) }
        if (!running) {
            if (waiting.values.all { it.isNotEmpty() }) {
                if (startAt < 0) startAt = maxOf(lastEnd + intervalTicks, t + 10)
                if (t >= startAt) { if (platform.live.Update.draining()) startAt = t + 10 else start() } // academy: none while an update's countdown runs
            } else startAt = -1
        } else {
            elapsed++
            if (elapsed % 100 == 0 && elapsed < gameTicks) {
                for (p in waiting.getValue(Team.RED).toList()) openDialogue(p, JoinRunningDialogue())
            }
            if (elapsed == halfwayTicks) for (p in waiting.getValue(Team.BLUE).toList()) enterGame(p, Team.BLUE, true)
            for (team in Team.values()) still(team)
            burn()
            monkeys()
            swarms()
            if (elapsed % 2 == 0) crews.keys.forEach { updateOverlay(it) }
            if (elapsed >= gameTicks || crews.isEmpty()) end()
        }
        emptyMounds.entries.removeIf { (loc, until) ->
            if (t >= until) { getScenery(loc)?.let { if (it.id == SWEETGRUB_MOUND_EMPTY) replaceScenery(it, SWEETGRUB_MOUND, -1) }; true } else false
        }
    }

    fun start() {
        running = true
        elapsed = 0
        startAt = -1
        reset()
        for (team in Team.values()) for (p in waiting.getValue(team).toList()) enterGame(p, team, false)
    }

    fun reset() {
        for (s in stills.values) {
            s.stock.fill(0); s.boilerLogs.fill(0); s.boilerLit.fill(false); s.kettle = 0; s.logStore = 75; s.pressure = 0
            s.score = 0; s.brewing = 0; s.bottle = 0; s.cooldownUntil = 0; s.table.fill(10); s.boilerClock = 0
        }
        for (f in facilities.values) { f.fire = 0; f.damage = 0; f.felled = 0; f.timer = 0; show(f) }
        facilities.clear()
        for (team in Team.values()) { setConveyor(team, false); setMachine(team, false) }
        monkeysUp.forEach { it.npc?.clear() }; monkeysUp.clear()
        swarms.values.forEach { it.clear() }; swarms.clear()
    }

    fun end() {
        running = false
        lastEnd = now()
        val red = stills.getValue(Team.RED).score
        val blue = stills.getValue(Team.BLUE).score
        for ((p, crew) in crews.toList()) {
            val packed = stills.getValue(crew.team).score
            var pieces = packed * 10 + minOf(100, crew.contribution)
            if (crew.half) pieces /= 2
            val units = minOf(packed.toDouble(), crew.rumXp).toInt()
            leave(p)
            if (units > 0) Minigames.paying(p) {
                rewardXP(p, Skills.CRAFTING, 100.0 * units)
                rewardXP(p, Skills.COOKING, 250.0 * units)
                rewardXP(p, Skills.FIREMAKING, 150.0 * units)
            }
            if (pieces > 0) addItemOrBank(p, PIECES_OF_EIGHT, pieces)
            showResult(p, crew.team, red, blue, pieces)
        }
        crews.clear()
        reset()
    }

    private fun showResult(p: Player, team: Team, red: Int, blue: Int, pieces: Int) {
        val mine = if (team == Team.RED) red else blue
        val theirs = if (team == Team.RED) blue else red
        openInterface(p, RESULT)
        setInterfaceText(p, when { mine > theirs -> "Congratulations!  Your team won!"; mine < theirs -> "Unlucky!  Your team lost."; else -> "The game was a draw!" }, RESULT, 19)
        setInterfaceText(p, "$red", RESULT, 22)
        setInterfaceText(p, "$blue", RESULT, 23)
        setInterfaceText(p, "You were awarded $pieces Pieces of Eight!", RESULT, 21)
        sendMessage(p, "The game is over. Fancy Dan's crew packed $red bottles, San Fan's crew $blue. You get $pieces pieces of eight.")
    }

    // ---- the still ----
    fun canBrew(team: Team): Boolean {
        val s = stills.getValue(team)
        if ((0 until 3).any { !s.boilerLit[it] || s.boilerLogs[it] < 3 }) return false
        if (facilities.values.any { it.side == team && it.kind == Kind.HOPPER && it.broken && it.loc.z == 2 && team.hoppers.containsKey(it.loc) }) return false
        if (facilities.values.any { it.side == team && it.kind == Kind.PIPE && (it.fire > 1 || it.damage > 1) }) return false
        return Ingredient.values().all { s.stock[it.ordinal] >= it.per }
    }

    private fun still(team: Team) {
        val s = stills.getValue(team)
        // boilers eat logs whether or not rum is brewing
        if (++s.boilerClock >= boilerBurnTicks) {
            s.boilerClock = 0
            for (i in 0 until 3) if (s.boilerLit[i]) { s.boilerLogs[i]--; if (s.boilerLogs[i] <= 0) { s.boilerLogs[i] = 0; s.boilerLit[i] = false } }
        }
        if (s.bottle > 0 && --s.bottle == 0) {
            setConveyor(team, false)
            players(team).forEach { sendMessage(it, "A bottle of 'rum' fell off the end of the line and smashed.") }
        }
        if (s.brewing > 0) {
            if (--s.brewing == 0) {
                setMachine(team, false)
                if (s.bottle > 0) players(team).forEach { sendMessage(it, "The new bottle knocked the last one off the line!") }
                s.bottle = bottleLifeTicks
                s.cooldownUntil = now() + cooldownTicks
                setConveyor(team, true)
                players(team).forEach { sendMessage(it, "A bottle of 'rum' has rolled onto the conveyor belt.") }
            }
        } else if (now() >= s.cooldownUntil && canBrew(team)) {
            for (i in Ingredient.values()) s.stock[i.ordinal] -= i.per
            s.brewing = brewTicks
            setMachine(team, true)
        }
    }

    /** The bottle machine runs (its working form) while a bottle brews. */
    private fun setMachine(team: Team, on: Boolean) {
        val s = getScenery(team.machine) ?: return
        val want = if (on) BOTTLE_MACHINE + 1 else BOTTLE_MACHINE
        if (s.id != want) replaceScenery(s, want, -1)
    }

    private fun setConveyor(team: Team, rum: Boolean) {
        val s = getScenery(team.conveyor) ?: return
        val want = if (rum) CONVEYOR_RUM else CONVEYOR
        if (s.id != want) replaceScenery(s, want, -1)
    }

    /** A deposit or a log after a bottle arrives starts the next one at once. */
    private fun nudge(team: Team) { stills.getValue(team).cooldownUntil = 0 }

    private fun contribute(p: Player, n: Int = 1) { crews[p]?.let { it.contribution += n } }

    // ---- hoppers ----
    fun ingredientOf(team: Team, itemId: Int): Ingredient? = when (itemId) {
        BITTERNUT -> Ingredient.BITTERNUT
        SWEETGRUBS -> Ingredient.SWEETGRUBS
        SCRAPEY_BARK -> Ingredient.BARK
        BUCKET_OF_WATER -> Ingredient.WATER
        team.water -> Ingredient.COLOUR
        else -> null
    }

    fun useOnHopper(p: Player, itemId: Int, hopper: Scenery): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        val f = facility(hopper.id, hopper.location)!!
        if (f.side != team) return useOnEnemy(p, itemId, f)
        if (fixOrDouse(p, itemId, f)) return true
        if (f.broken) { sendMessage(p, "The hopper is too badly damaged to use. Repair it first."); return true }
        val want = team.hoppers[hopper.location]
        val ing = ingredientOf(team, itemId)
        if (ing == null || (want != null && want != ing)) {
            sendMessage(p, if (itemId == Team.RED.water || itemId == Team.BLUE.water) "That's the wrong colour of water for this still." else "That doesn't go in this hopper.")
            return true
        }
        val n = amountInInventory(p, itemId)
        if (n <= 0 || !removeItem(p, Item(itemId, n))) return true
        if (ing == Ingredient.WATER) addItem(p, BUCKET, n)
        if (ing == Ingredient.COLOUR) addItem(p, BOWL, n)
        val s = stills.getValue(team)
        s.stock[ing.ordinal] += n
        val crew = crews.getValue(p)
        crew.given[ing.ordinal] += n
        crew.rumXp += ing.rumXp * n
        contribute(p, n)
        if (ing.cookXp > 0) rewardXP(p, Skills.COOKING, ing.cookXp * n)
        p.animate(Animation(832))
        sendMessage(p, "You add ${if (n == 1) "the" else n} ${getItemName(itemId).lowercase()} to the hopper.")
        nudge(team)
        return true
    }

    // ---- boilers ----
    fun boilerIndex(team: Team, loc: Location) = team.boilers.indexOfFirst { it.x == loc.x && it.y == loc.y }

    fun useOnBoiler(p: Player, itemId: Int, boiler: Scenery): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        if (sideOf(boiler.location) != team) { sendMessage(p, "That's the other crew's boiler."); return true }
        val i = boilerIndex(team, boiler.location)
        if (i < 0) return false
        val s = stills.getValue(team)
        when (itemId) {
            LOGS -> {
                if (s.boilerLogs[i] >= 10) { sendMessage(p, "The boiler can't hold any more logs."); return true }
                removeItem(p, Item(LOGS)) || return true
                s.boilerLogs[i]++
                p.animate(Animation(832))
                if (s.boilerLit[i]) {
                    rewardXP(p, Skills.FIREMAKING, 100.0)
                    contribute(p)
                    sendMessage(p, "You throw a log onto the fire.")
                } else sendMessage(p, "You put a log in the boiler. It needs lighting with a tinderbox.")
                nudge(team)
            }
            TINDERBOX -> {
                if (s.boilerLit[i]) { sendMessage(p, "The boiler is already lit."); return true }
                if (s.boilerLogs[i] == 0) { sendMessage(p, "There are no logs in the boiler to light."); return true }
                p.animate(Animation(733))
                s.boilerLit[i] = true
                rewardXP(p, Skills.FIREMAKING, 100.0)
                contribute(p)
                sendMessage(p, "The logs in the boiler catch light.")
                nudge(team)
            }
            else -> sendMessage(p, "Nothing interesting happens.")
        }
        return true
    }

    // ---- logs, kettle, workbench, table ----
    fun takeLog(p: Player): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        val s = stills.getValue(team)
        if (s.logStore <= 0) { sendMessage(p, "The log store is empty. Cut some more from the jungle trees."); return true }
        if (freeSlots(p) == 0) { sendMessage(p, "You don't have enough inventory space."); return true }
        s.logStore--
        addItem(p, LOGS)
        sendMessage(p, "You take a log from the store. (${s.logStore} left)")
        return true
    }

    fun useOnLogStore(p: Player, itemId: Int): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        if (itemId != LOGS) return false
        val n = amountInInventory(p, LOGS)
        if (removeItem(p, Item(LOGS, n))) stills.getValue(team).logStore += n
        sendMessage(p, "You add the logs to the store.")
        return true
    }

    fun useOnKettle(p: Player, itemId: Int): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        val s = stills.getValue(team)
        when (itemId) {
            team.flowers -> {
                if (s.kettle >= 10) { sendMessage(p, "The kettle is full of flowers."); return true }
                val n = minOf(amountInInventory(p, itemId), 10 - s.kettle)
                if (removeItem(p, Item(itemId, n))) s.kettle += n
                sendMessage(p, "You put the flowers in the kettle and the water turns ${if (team == Team.RED) "red" else "blue"}.")
            }
            team.other.flowers -> sendMessage(p, "Those are the wrong colour for this still: the other crew uses them.")
            BOWL -> {
                if (s.kettle <= 0) { sendMessage(p, "There's no coloured water in the kettle. Put some flowers in it first."); return true }
                val n = minOf(amountInInventory(p, BOWL), s.kettle)
                if (removeItem(p, Item(BOWL, n))) { s.kettle -= n; addItem(p, team.water, n) }
                sendMessage(p, "You fill the bowl${if (n > 1) "s" else ""} from the kettle.")
            }
            else -> return false
        }
        return true
    }

    /** The big workbench: logs made into a repair part (interface 416's three choices). */
    fun craft(p: Player, part: Int): Boolean {
        if (teamOf(p) == null) return notInGame(p)
        if (!removeItem(p, Item(LOGS))) { sendMessage(p, "You need a log to make that."); return false }
        addItem(p, part)
        rewardXP(p, Skills.CRAFTING, 12.5)
        p.animate(Animation(898))
        sendMessage(p, "You make a ${getItemName(part).lowercase()}.")
        closeInterface(p)
        return true
    }

    val TOOLS = listOf(BUCKET, BOWL, TINDERBOX, KNIFE, BRONZE_AXE, UNLIT_TORCH, RAT_MEAT, PIPE_SECTION, LUMBER_PATCH, BRIDGE_SECTION)

    /** The tool bench: anything a crew needs, and the still's stock of spare parts. */
    fun takeTool(p: Player, item: Int): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        if (freeSlots(p) == 0) { sendMessage(p, "You don't have enough inventory space."); return false }
        if (item == UNLIT_TORCH && (inInventory(p, UNLIT_TORCH) || inInventory(p, LIT_TORCH))) { sendMessage(p, "You can only carry one torch at a time."); return false }
        val part = intArrayOf(PIPE_SECTION, LUMBER_PATCH, BRIDGE_SECTION).indexOf(item)
        if (part >= 0) {
            val s = stills.getValue(team)
            if (s.table[part] <= 0) { sendMessage(p, "There are none left. Make some at the workbench from logs."); return false }
            s.table[part]--
        }
        addItem(p, item)
        return true
    }

    fun useOnToolBench(p: Player, itemId: Int): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        val part = intArrayOf(PIPE_SECTION, LUMBER_PATCH, BRIDGE_SECTION).indexOf(itemId)
        if (part < 0) return false
        val n = amountInInventory(p, itemId)
        if (removeItem(p, Item(itemId, n))) stills.getValue(team).table[part] += n
        sendMessage(p, "You put the spare parts on the bench for the crew.")
        return true
    }

    // ---- water ----
    /** WaterSourceListener hands Trouble Brewing's pumps here. */
    @JvmStatic
    fun usePump(p: Player, itemId: Int, pump: Scenery): Boolean {
        val team = teamOf(p) ?: run { sendMessage(p, "The pump is for the crews of the stills."); return true }
        val f = facility(pump.id, pump.location)!!
        if (f.side != team) {
            if (itemId == BUCKET) { sendMessage(p, "That's the other crew's pump."); return true }
            return useOnEnemy(p, itemId, f)
        }
        if (f.broken) {
            if (fixOrDouse(p, itemId, f)) return true
            sendMessage(p, "The pump has been damaged. Repair it with a pipe section, or fetch water from the watering hole.")
            return true
        }
        if (fixOrDouse(p, itemId, f)) return true
        if (itemId == LIT_TORCH) { sendMessage(p, "You can't sabotage your own crew's still!"); return true }
        if (itemId != BUCKET) { sendMessage(p, "Nothing interesting happens."); return true }
        val n = amountInInventory(p, BUCKET)
        if (removeItem(p, Item(BUCKET, n))) addItem(p, BUCKET_OF_WATER, n)
        p.animate(Animation(832))
        sendMessage(p, "You fill the bucket${if (n > 1) "s" else ""} from the pump.")
        return true
    }

    fun useOnWateringHole(p: Player, itemId: Int): Boolean {
        if (itemId != BUCKET) return false
        if (removeItem(p, Item(BUCKET))) addItem(p, BUCKET_OF_WATER)
        p.animate(Animation(832))
        sendMessage(p, "You fill the bucket from the watering hole.")
        return true
    }

    // ---- sabotage, dousing and repairs ----
    /** A torch's chance to set something alight: 5% at Firemaking 1 to 44% at 99. */
    fun burnChance(fm: Int): Double = (12 + (112 - 12) * (fm.coerceIn(1, 99) - 1) / 98.0) / 256.0

    fun useOnEnemy(p: Player, itemId: Int, f: Facility): Boolean {
        if (itemId != LIT_TORCH) {
            if (itemId == UNLIT_TORCH) sendMessage(p, "You'll need to light the torch first.")
            else sendMessage(p, "You can only repair your own crew's still.")
            return true
        }
        if (f.fire > 0) { sendMessage(p, "That's already on fire!"); return true }
        if (f.kind == Kind.TREE || f.kind == Kind.SCRAPEY) { if (f.felled > 0) { sendMessage(p, "There's nothing left of it to burn."); return true } }
        p.animate(Animation(832))
        if (Random.nextDouble() < burnChance(getStatLevel(p, Skills.FIREMAKING))) {
            f.fire = 1; f.timer = 0
            show(f)
            if (f.kind != Kind.TREE && f.kind != Kind.SCRAPEY) { rewardXP(p, Skills.FIREMAKING, 50.0); contribute(p) }
            sendMessage(p, "You set the ${name(f)} alight!")
            players(f.side).forEach { sendMessage(it, "<col=ff0000>Your ${name(f)} has been set on fire!") }
        } else sendMessage(p, "You fail to set the ${name(f)} alight.")
        if (Random.nextInt(3) == 0) { removeItem(p, Item(LIT_TORCH)); sendMessage(p, "Your torch burns out.") }
        return true
    }

    fun name(f: Facility) = when (f.kind) { Kind.HOPPER -> "hopper"; Kind.PIPE -> "pipes"; Kind.BRIDGE -> "bridge"; Kind.PUMP -> "water pump"; Kind.TREE -> "tree"; Kind.SCRAPEY -> "scrapey tree" }

    private fun repairItem(f: Facility) = when (f.kind) { Kind.HOPPER -> LUMBER_PATCH; Kind.PIPE, Kind.PUMP -> PIPE_SECTION; Kind.BRIDGE -> BRIDGE_SECTION; else -> -1 }

    /** A bucket on your own fire, or the right part on your own damage: true when the item was for that. */
    fun fixOrDouse(p: Player, itemId: Int, f: Facility): Boolean {
        val team = teamOf(p) ?: return false
        if (f.side != team) return false
        if (f.fire > 0) {
            if (itemId != BUCKET_OF_WATER) { sendMessage(p, "You'll need to put the fire out with a bucket of water first."); return true }
            removeItem(p, Item(BUCKET_OF_WATER)); addItem(p, BUCKET)
            p.animate(Animation(2283))
            val tree = f.kind == Kind.TREE || f.kind == Kind.SCRAPEY
            f.damage = if (tree) 0 else f.fire
            f.fire = 0; f.timer = 0
            show(f)
            if (!tree) { rewardXP(p, Skills.FIREMAKING, 50.0); contribute(p) }
            sendMessage(p, if (f.damage > 0) "You put out the fire. It will take ${f.damage} ${getItemName(repairItem(f)).lowercase()}${if (f.damage > 1) "s" else ""} to repair." else "You put out the fire.")
            return true
        }
        if (f.damage > 0 && itemId == repairItem(f)) {
            removeItem(p, Item(itemId))
            p.animate(Animation(898))
            f.damage--
            show(f)
            rewardXP(p, Skills.CRAFTING, if (f.kind == Kind.PUMP) 50.0 else 12.5)
            contribute(p)
            sendMessage(p, if (f.damage == 0) "You finish repairing the ${name(f)}." else "You patch up some of the damage.")
            if (f.damage == 0) nudge(team)
            return true
        }
        if (f.damage > 0 && itemId in intArrayOf(PIPE_SECTION, LUMBER_PATCH, BRIDGE_SECTION)) { sendMessage(p, "That's not the right part to repair this."); return true }
        return false
    }

    /** Any item on a pipe, bridge or tree: sabotage if it's theirs, fix it if it's ours. */
    fun useOnFacility(p: Player, itemId: Int, s: Scenery): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        val f = facility(s.id, s.location) ?: return false
        if (f.side != team || f.kind == Kind.TREE || f.kind == Kind.SCRAPEY) {
            if (f.side == team && (f.kind == Kind.TREE || f.kind == Kind.SCRAPEY)) {
                if (fixOrDouse(p, itemId, f)) return true
                if (itemId == LIT_TORCH) { sendMessage(p, "You can only burn the trees on the other crew's side of the island."); return true }
                return false
            }
            return useOnEnemy(p, itemId, f)
        }
        if (fixOrDouse(p, itemId, f)) return true
        if (itemId == LIT_TORCH) { sendMessage(p, "You can't sabotage your own crew's still!"); return true }
        sendMessage(p, "Nothing interesting happens.")
        return true
    }

    private fun burn() {
        for (f in facilities.values) {
            if (f.felled > 0 && --f.felled == 0) { f.damage = 0; show(f) }
            if (f.fire == 0) continue
            if (++f.timer < fireStageTicks) continue
            f.timer = 0
            if (f.fire < 3) { f.fire++; show(f); continue }
            // burnt out: the worst damage there is
            f.fire = 0
            if (f.kind == Kind.TREE || f.kind == Kind.SCRAPEY) { f.felled = 100; f.damage = 0 } else f.damage = 3
            show(f)
        }
    }

    // ---- the steam pump ----
    fun pumpSteam(p: Player): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        if (sideOf(p.location) != team) { sendMessage(p, "That's the other crew's pump."); return true }
        val s = stills.getValue(team)
        if (p.settings.runEnergy <= 50.0) { sendMessage(p, "You're too tired to work the pump. Rest a while first."); return true }
        if (s.pressure >= 10) { sendMessage(p, "The boilers are already at full pressure."); return true }
        p.settings.updateRunEnergy(10.0)
        p.animate(Animation(2283))
        s.pressure++
        rewardXP(p, Skills.STRENGTH, 25.0)
        sendMessage(p, "You pump up the pressure in the boilers. (${s.pressure}/10)")
        return true
    }

    /** Vent: steam through the pipes puts our fires out (wrecking those pipes) and scalds the other crew near broken pipe. */
    fun vent(p: Player): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        val s = stills.getValue(team)
        if (s.pressure == 0) { sendMessage(p, "There's no pressure in the boilers to vent."); return true }
        val hit = s.pressure
        s.pressure = 0
        val broken = facilities.values.filter { it.side == team && it.kind == Kind.PIPE && it.broken }
        for (f in broken) { if (f.fire > 0) { f.fire = 0; f.damage = 3; show(f) } }
        for (enemy in players(team.other)) {
            if (broken.any { it.loc.withinDistance(enemy.location, 2) }) {
                impact(enemy, hit)
                sendMessage(enemy, "You are scalded by a jet of steam!")
            }
        }
        sendMessage(p, "You vent the steam through the pipes.")
        return true
    }

    /** Dying in the game is safe: back to your still's ground floor with everything you held. */
    fun respawn(p: Player) {
        val team = teamOf(p) ?: return
        p.fullRestore()
        teleport(p, team.spawn)
        sendMessage(p, "You wake up back at your still.")
    }

    // ---- bottles ----
    /** True when [crew] put in enough for one bottle; spends it (water first, at most ten buckets a bottle). */
    fun spendShare(crew: Crew, take: Boolean): Boolean {
        val g = crew.given
        val water = Ingredient.WATER.ordinal
        val colour = Ingredient.COLOUR.ordinal
        val other = listOf(Ingredient.BITTERNUT, Ingredient.SWEETGRUBS, Ingredient.BARK).map { it.ordinal }
        when {
            g[water] >= 5 -> if (take) g[water] -= minOf(10, g[water] - g[water] % 5)
            g[colour] >= 3 -> if (take) g[colour] -= 3
            other.any { g[it] > 0 } -> if (take) other.first { g[it] > 0 }.let { g[it]-- }
            else -> return false
        }
        return true
    }

    fun takeRum(p: Player): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        val s = stills.getValue(team)
        if (sideOf(p.location) != team) { sendMessage(p, "That's the other crew's 'rum'."); return true }
        if (s.bottle == 0) { sendMessage(p, "There's no 'rum' on the belt yet."); return true }
        val crew = crews.getValue(p)
        if (!spendShare(crew, false)) { sendMessage(p, "You haven't put enough into the hoppers to take a bottle. Help brew some first!"); return true }
        if (freeSlots(p) == 0) { sendMessage(p, "You don't have enough inventory space."); return true }
        spendShare(crew, true)
        s.bottle = 0
        setConveyor(team, false)
        addItem(p, team.rum)
        sendMessage(p, "You take the bottle of 'rum' from the belt. Pack it in the crate.")
        return true
    }

    fun packRum(p: Player, itemId: Int, crate: Scenery): Boolean {
        val team = teamOf(p) ?: return notInGame(p)
        if (crate.id != team.crateId) { sendMessage(p, "That's the other crew's crate!"); return true }
        if (itemId != team.rum) return false
        removeItem(p, Item(itemId)) || return true
        val s = stills.getValue(team)
        s.score++
        p.animate(Animation(832))
        sendMessage(p, "You pack the bottle of 'rum' into the crate.")
        players(team).forEach { updateOverlay(it) }
        return true
    }

    // ---- gathering ----
    fun pickFlower(p: Player, patch: Scenery): Boolean {
        val item = if (patch.id == RED_FLOWER_PATCH) RED_FLOWERS else BLUE_FLOWERS
        if (teamOf(p) == null) { sendMessage(p, "These flowers are for the crews of the stills."); return true }
        if (amountInInventory(p, RED_FLOWERS) + amountInInventory(p, BLUE_FLOWERS) >= 5) { sendMessage(p, "You can't carry any more flowers."); return true }
        if (freeSlots(p) == 0) { sendMessage(p, "You don't have enough inventory space."); return true }
        p.animate(Animation(827))
        addItem(p, item)
        sendMessage(p, "You pick a flower.")
        return true
    }

    fun cutTree(p: Player, tree: Scenery): Boolean {
        teamOf(p) ?: return notInGame(p)
        val f = facility(tree.id, tree.location)!!
        if (f.fire > 0) { sendMessage(p, "The tree is on fire!"); return true }
        if (f.felled > 0 || tree.id == SCRAPEY_STUMP || tree.id == f.base + 2 && f.kind == Kind.TREE) { sendMessage(p, "There's nothing left to cut."); return true }
        val axe = SkillingTool.getHatchet(p) ?: run { sendMessage(p, "You need an axe to cut this tree."); return true }
        if (freeSlots(p) == 0) { sendMessage(p, "You don't have enough inventory space."); return true }
        p.animate(axe.animation)
        val scrapey = f.kind == Kind.SCRAPEY
        val chance = 0.35 + getStatLevel(p, Skills.WOODCUTTING) / 200.0
        if (Random.nextDouble() > chance) { sendMessage(p, "You swing your axe at the tree."); return true }
        addItem(p, if (scrapey) SCRAPEY_LOGS else LOGS)
        rewardXP(p, Skills.WOODCUTTING, if (scrapey) 0.0 else 25.0)
        sendMessage(p, if (scrapey) "You cut down the scrapey tree." else "You get some logs.")
        if (scrapey || Random.nextInt(8) == 0) { f.felled = 100; show(f) }
        return true
    }

    /** Knife on scrapey tree logs: the bark, with a 1 in 50 chance of the sap's sickness. */
    fun scrape(p: Player): Boolean {
        if (!removeItem(p, Item(SCRAPEY_LOGS))) return false
        p.animate(Animation(1248))
        addItem(p, SCRAPEY_BARK)
        rewardXP(p, Skills.FLETCHING, 50.0)
        sendMessage(p, "You carve the bark off the scrapey tree logs.")
        if (Random.nextInt(50) == 0) {
            impact(p, 4, core.game.node.entity.combat.ImpactHandler.HitsplatType.DISEASE)
            sendMessage(p, "The sap gets on your hands and you feel quite ill.")
        }
        return true
    }

    fun useMeatOnMound(p: Player, mound: Scenery): Boolean {
        teamOf(p) ?: return notInGame(p)
        val loc = mound.location
        if (mound.id == SWEETGRUB_MOUND_EMPTY) { sendMessage(p, "The mound has collapsed."); return true }
        if (swarms.containsKey(loc)) { sendMessage(p, "The sweetflies won't let you near the mound."); return true }
        if (!removeItem(p, Item(RAT_MEAT))) return true
        p.animate(Animation(827))
        when {
            Random.nextInt(5) == 0 -> {
                replaceScenery(mound, SWEETGRUB_MOUND_EMPTY, -1)
                emptyMounds[loc] = now() + 100
                sendMessage(p, "The mound collapses as the grubs burrow away.")
            }
            Random.nextInt(5) == 0 -> {
                val swarm = NPC.create(SWARM, loc.transform(0, -1, 0))
                swarm.init()
                swarm.setAttribute("tb:victim", p)
                swarms[loc] = swarm
                sendMessage(p, "A swarm of sweetflies bursts out of the mound!")
            }
            else -> {
                addItem(p, SWEETGRUBS)
                rewardXP(p, Skills.HUNTER, 40.0)
                sendMessage(p, "Some sweetgrubs crawl out after the meat and you grab them.")
            }
        }
        return true
    }

    /** Sweetflies sting their victim until they run off; nobody can fight them. */
    private fun swarms() {
        if (elapsed % 3 != 0) return
        swarms.entries.removeIf { (loc, swarm) ->
            val victim: Player? = swarm.getAttribute("tb:victim")
            if (victim == null || !victim.isActive || !victim.location.withinDistance(loc, 4)) { swarm.clear(); true }
            else { face(swarm, victim); impact(victim, Random.nextInt(0, 3)); false }
        }
    }

    // ---- monkeys and bitternuts ----
    fun catchMonkey(p: Player, monkey: NPC): Boolean {
        teamOf(p) ?: return notInGame(p)
        if (freeSlots(p) == 0) { sendMessage(p, "You don't have enough inventory space."); return true }
        p.animate(Animation(827))
        val chance = 0.4 + (getStatLevel(p, Skills.AGILITY) + getStatLevel(p, Skills.HUNTER)) / 400.0
        if (Random.nextDouble() > chance) { sendMessage(p, "The monkey slips out of your grasp."); return true }
        monkey.isInvisible = true
        runWorldTask(25) { monkey.isInvisible = false }
        addItem(p, MONKEY)
        rewardXP(p, Skills.AGILITY, 15.0)
        rewardXP(p, Skills.HUNTER, 15.0)
        sendMessage(p, "You catch a monkey.")
        return true
    }

    /** Coloured water on a caught monkey dyes it the crew's colour (the bowl of water is used up). */
    fun dyeMonkey(p: Player, bowl: Int): Boolean {
        val team = if (bowl == Team.RED.water) Team.RED else Team.BLUE
        if (!removeItem(p, Item(MONKEY))) return false
        removeItem(p, Item(bowl)); addItem(p, BOWL)
        addItem(p, team.monkeys[0])
        sendMessage(p, "You pour the coloured water over the monkey. It looks very unhappy about it.")
        return true
    }

    /** Monkeyspeak: taunt it (angry, quick up the tree) or caution it (careful, wins its fights). */
    fun setMonkeyStyle(p: Player, itemId: Int, style: Int): Boolean {
        val team = Team.values().firstOrNull { itemId in it.monkeys } ?: return false
        if (!removeItem(p, Item(itemId))) return false
        addItem(p, team.monkeys[style])
        return true
    }

    fun sendMonkeyUp(p: Player, itemId: Int, tree: Scenery): Boolean {
        val myTeam = teamOf(p) ?: return notInGame(p)
        if (itemId == MONKEY) { sendMessage(p, "You'll need to dye the monkey with coloured water first, or nobody will know whose it is."); return true }
        val team = Team.values().firstOrNull { itemId in it.monkeys } ?: return false
        if (team != myTeam) { sendMessage(p, "That monkey is dyed the other crew's colour!"); return true }
        val style = team.monkeys.indexOf(itemId)
        removeItem(p, Item(itemId)) || return true
        val npc = NPC.create(team.monkeyNpc, tree.location.transform(1, 0, 0)).also { it.init() }
        val ticks = when (style) { 1 -> Random.nextInt(6, 11); 2 -> Random.nextInt(15, 21); else -> Random.nextInt(10, 16) }
        monkeysUp.add(MonkeyUp(p, team, tree.location, npc, ticks, style))
        sendMessage(p, "The monkey scampers up the tree.")
        return true
    }

    private fun monkeys() {
        val done = ArrayList<MonkeyUp>()
        for (m in monkeysUp) {
            if (--m.ticks > 0) continue
            done.add(m)
            // another crew's monkey in the same tree: they fight, and the careful one usually wins
            val rival = monkeysUp.firstOrNull { it !== m && it.tree == m.tree && it.team != m.team && it !in done }
            if (rival != null) {
                val mine = if (m.style == 2) 2.0 else 1.0
                val theirs = if (rival.style == 2) 2.0 else 1.0
                val loser = if (Random.nextDouble() * (mine + theirs) < mine) rival else m
                done.add(loser)
                sendMessage(loser.owner, "Your monkey is chased out of the tree by the other crew's monkey!")
                if (loser === m) continue
            }
            if (!m.owner.isActive || teamOf(m.owner) == null) continue
            if (amountInInventory(m.owner, BITTERNUT) >= 2) { sendMessage(m.owner, "The monkey throws a nut at you, but you can't carry any more bitternuts and it rolls away."); continue }
            addItem(m.owner, BITTERNUT)
            rewardXP(m.owner, Skills.HUNTER, 50.0)
            sendMessage(m.owner, "The monkey hurls a bitternut at you from the tree. You catch it.")
        }
        for (m in done) { m.npc?.clear(); monkeysUp.remove(m) }
    }

    // ---- the overlay ----
    fun updateOverlay(p: Player) {
        val team = teamOf(p) ?: return
        val s = stills.getValue(team)
        for (i in 0 until 3) setInterfaceText(p, colour(s.boilerLit[i] && s.boilerLogs[i] >= 3, "${s.boilerLogs[i]}"), OVERLAY, 31 + i)
        for (ing in Ingredient.values()) setInterfaceText(p, colour(s.stock[ing.ordinal] >= ing.per, "${s.stock[ing.ordinal]}"), OVERLAY, ing.child)
        val mine = facilities.values.filter { it.side == team }
        setInterfaceText(p, "${mine.filter { it.kind == Kind.HOPPER }.sumOf { it.damage + it.fire }}", OVERLAY, 4)
        setInterfaceText(p, "${mine.filter { it.kind == Kind.PIPE || it.kind == Kind.PUMP }.sumOf { it.damage + it.fire }}", OVERLAY, 5)
        setInterfaceText(p, "${mine.filter { it.kind == Kind.BRIDGE }.sumOf { it.damage + it.fire }}", OVERLAY, 6)
        setInterfaceText(p, "${stills.getValue(Team.RED).score}", OVERLAY, 41)
        setInterfaceText(p, "${stills.getValue(Team.BLUE).score}", OVERLAY, 42)
        val left = maxOf(0, gameTicks - elapsed) * 6 / 10
        setInterfaceText(p, "Time left: ${left / 60}:${"%02d".format(left % 60)}", OVERLAY, 43)
        // production status: idle, brewing, a bottle waiting, a bottle about to break
        val status = when { s.bottle in 1..15 -> 3; s.bottle > 0 -> 2; s.brewing > 0 -> 1; else -> 0 }
        for ((i, child) in intArrayOf(20, 22, 24, 26).withIndex()) setComponentVisibility(p, OVERLAY, child, i != status)
    }

    private fun colour(ok: Boolean, text: String) = if (ok) "<col=00ff00>$text" else "<col=ff0000>$text"

    private fun notInGame(p: Player): Boolean { sendMessage(p, "You need to be on one of the crews to do that."); return true }

    // ---- prices at Honest Jimmy's House of Stuff ----
    @JvmStatic
    fun price(itemId: Int): Int = when (itemId) {
        in 8952..8958, in 8991..8997 -> 1000   // naval shirts, navy slacks
        in 8959..8965 -> 500                    // tricorn hats
        8966, 8967 -> 2000                      // cutthroat, gilded smile
        8968 -> 3000                            // bronze fist
        8969 -> 4000                            // lucky shot
        8970 -> 5000                            // treasure
        8971 -> 6000                            // Phasmatys
        8988 -> 50                              // the stuff
        RUM_RED, RUM_BLUE -> 20
        else -> 1000
    }

    /** Jimmy's maps: 5000 pieces of eight for a medium clue scroll. */
    fun buyMap(p: Player): Boolean {
        if (!removeItem(p, Item(PIECES_OF_EIGHT, 5000))) return false
        addItemOrDrop(p, content.clue.ClueScrollPlugin.getClue(content.clue.ClueLevel.MEDIUM).id)
        return true
    }

    fun everyone(): List<Player> = Repository.players.filter { teamOf(it) != null || waitingTeamOf(it) != null }
}
