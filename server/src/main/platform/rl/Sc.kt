package platform.rl

import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreation.Kind
import content.minigame.stealingcreation.StealingCreation.Plot
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationGame.Team
import content.minigame.stealingcreation.StealingCreationKiln
import content.minigame.stealingcreation.StealingCreationLayout
import content.minigame.stealingcreation.StealingCreationBarriers
import content.minigame.stealingcreation.StealingCreationObstacles
import content.minigame.stealingcreation.StealingCreationListeners
import content.minigame.stealingcreation.StealingCreationFamiliars
import content.minigame.stealingcreation.ClayFamiliar
import content.skill.summoning.FamiliarSpecial
import core.game.world.map.RegionManager
import core.game.container.impl.EquipmentContainer
import core.game.global.action.PickupHandler
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.net.packet.`in`.Packet
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max

/**
 * Stealing Creation as an RL task: `stealingcreation`, two teams of the set's players (the first half
 * blue, the second red; 2 to [MAX]) in the engine's own game (content.minigame.stealingcreation.StealingCreationGame: the
 * arena generated from its template each game, clay gathered by skill and class, the kilns, the bases' deposit tables,
 * the fog, the safe bases, combat in clay gear, the death that drops the clay and wakes in the base, the score and the
 * clock). Each player's combat levels are a duel_macro_mixed draw (its kit goes to the bank on the way in, as for anyone);
 * the game's skills one level drawn from [LEVELS], every one alike; a seat in a role (env_reset's roles, [ROLES]) has its
 * role's levels, combat and skills, and its role's token in its row.
 *
 * The space is the game's errands as macro heads, as the arena's own bots run them (ScBrains: a walk to the thing, then
 * the game's own call once beside it): go (two tiles a way; toward the focus; the nearest deposit of a class one can
 * work; the nearest kiln; the base's deposit table; the nearest own force field's front; the nearest clay or arrows on
 * the ground; the nearest fog bank, rift or wall one may cross, altar, barrier ring worth a barrier, standing barrier),
 * act (gather the deposit beside; deposit all but the kit, all, the clay or the spare tools; eat; drink; take what lies
 * underfoot; put on the best held; pass through the field one stands at; take the best a take table holds, walking to it
 * first; enter the fog bank beside; jump the rift or climb the wall beside; pray at the altar beside; build a barrier
 * round the ring beside, repair one's own, go through its door, attack the other team's; pickpocket the focus beside),
 * make (one clay at the kiln beside into a kind), fight (attack the focus with the weapon held; cast the best standard
 * spell the runes allow), target (an enemy as the focus) and prayer.
 *
 * Pays the team score's lead: each step (its team's score gained - the other's) / [PAY], and at the game's end 1, -1 or 0
 * for a win, loss or draw. The game is everyone's episode; its clock ([ticks], the game's own 20 minutes unless the reset
 * sets `sc_ticks`) is the budget.
 *
 * The clay familiars: a pouch summoned, the clay carried stored in it, its scroll sending its load home, an
 * enemy's familiar attacked (content.minigame.stealingcreation.StealingCreationFamiliars), its load taken back out
 * (the summoning orb's Take BoB). Left out on purpose: a deposit of one picked item (the four deposits cover it), the
 * base's exit portal (leaving forfeits the game), the mystic's Show-clay (a message).
 */
object Sc {
    const val SPACE = "stealingcreation"
    /** The most players a game takes: the game's own cap a side (StealingCreation.MAX_TEAM, 2009's twenty). */
    const val MAX = 2 * StealingCreation.MAX_TEAM
    const val TEAM = MAX / 2
    /** The other players a row shows: every other player of a full game, those in its view (Sight) only. */
    const val SLOTS = MAX - 1
    /** The game's twenty minutes in the timer's seconds. */
    private const val GAME_SECONDS = 1200.0
    const val PAY = 1000.0
    const val SPAN = 64.0
    /** The gathering and making skills' one level, drawn per player. */
    val LEVELS = intArrayOf(20, 40, 60, 80, 99)
    /** The skills the game reads, at the level drawn: gathering, the kiln's, Agility (the rifts and walls; it also sets run
     *  energy's restore) and Thieving (pickpocketing). */
    val SKILLS = listOf(Skills.MINING, Skills.WOODCUTTING, Skills.FISHING, Skills.HUNTER, Skills.SMITHING, Skills.CRAFTING, Skills.FLETCHING,
        Skills.COOKING, Skills.HERBLORE, Skills.RUNECRAFTING, Skills.CONSTRUCTION, Skills.SUMMONING, Skills.AGILITY, Skills.THIEVING)
    /** The gathering skill of each plot's kind of deposit: rocks, trees, pools, swarms. */
    private val GATHER = listOf(Skills.MINING, Skills.WOODCUTTING, Skills.FISHING, Skills.HUNTER)

    // ---- the roles ----

    /*
     * The roles a Stealing Creation team splits into, from the RuneScape wiki's Stealing Creation page
     * (https://runescape.wiki/w/Stealing_Creation) and its strategy guide (https://runescape.wiki/w/Stealing_Creation/Strategies),
     * both read 2026-12-02 (the OSRS wiki has no page: the game never reached Old School). Quoted there: "No items may be
     * taken into the game, either in inventory or worn, nor any pets or familiars", so a role's kit is its levels alone:
     * its combat stats and the game's skills. "Class 2 items require level 20 in the relevant skill to be
     * collected/transformed/wielded" (40, 60 and 80 for classes 3 to 5); walls "require 60 Agility to jump over", rifts
     * "an Agility level of 40"; "Players can pickpocket opponents up to 20 Thieving levels above their own"; "Higher
     * construction levels allow greater barriers to be built"; "Skillers should collect Clay fragments" and a low-level
     * player should "deposit it for higher level players who can turn it into an item"; "one of the best ways of getting
     * points is to be a suicide fighter"; "If you have a good thieving level, try pickpocketing mages"; "Players can make
     * barriers that serve as blockades around resources"; familiars "are good at dealing high damage on players lower
     * then their combat level". Each gatherer is one gathering skill at 99 (class 5) and the rest at 40; the crafter
     * every kiln skill at 99; the runner Agility 99 for the rifts and walls (the guide names no runner: it is the carrier
     * of clay home the guide describes); the fighter (the guide's player killer and suicide fighter in one) 99 combat and
     * the Summoning for a high familiar; the thief Thieving 99; the builder Construction 99. The levels are the owner's
     * calls where the pages give none.
     */
    /** A role's levels: combat (attack, strength, defence, hitpoints, prayer, ranged, magic), then [SKILLS]' in order. */
    private fun levels(vararg lv: Int): Map<String, Int> {
        val combat = listOf("Attack", "Strength", "Defence", "Hitpoints", "Prayer", "Ranged", "Magic").zip(lv.take(7))
        return (combat + SKILLS.map { Skills.SKILL_NAME[it] }.zip(lv.drop(7))).toMap()
    }
    /** A role's kit: its levels and nothing carried (the game banks a player's items on the way in). */
    private fun kit(name: String, lv: Map<String, Int>) = Duel.Build(name, lv, listOf(emptyList()),
        org.rs09.consts.Items.SHARK_385, 0, org.rs09.consts.Items.COOKED_KARAMBWAN_3144, 0, emptyList(), emptyList(), steps = true, ring = true)
    private val SKILLER = intArrayOf(50, 50, 50, 60, 43, 50, 50)
    private fun skiller(name: String, vararg sk: Int) = kit(name, levels(*SKILLER, *sk))
    //                                       mine wc  fish hunt smith craft fletch cook herb rc  cons summ agil thiev
    val MINER = skiller("sc_miner",           99, 40, 40, 40, 60, 40, 40, 40, 40, 40, 40, 40, 40, 40)
    val WOODCUTTER = skiller("sc_woodcutter", 40, 99, 40, 40, 40, 40, 60, 40, 40, 40, 40, 40, 40, 40)
    val FISHER = skiller("sc_fisher",         40, 40, 99, 40, 40, 40, 40, 60, 40, 40, 40, 40, 40, 40)
    val HUNTER = skiller("sc_hunter",         40, 40, 40, 99, 40, 60, 40, 40, 40, 40, 40, 40, 40, 40)
    val CRAFTER = kit("sc_crafter", levels(60, 60, 60, 70, 52, 60, 60, 60, 60, 60, 60, 99, 99, 99, 99, 99, 99, 60, 80, 40, 40))
    val RUNNER = kit("sc_runner", levels(60, 60, 70, 85, 52, 60, 60, 60, 60, 60, 60, 40, 40, 40, 40, 40, 40, 40, 40, 99, 60))
    val FIGHTER = kit("sc_fighter", levels(99, 99, 99, 99, 70, 99, 99, 40, 40, 40, 40, 60, 60, 60, 60, 60, 60, 40, 80, 60, 40))
    val THIEF = kit("sc_thief", levels(70, 70, 60, 80, 52, 70, 70, 40, 40, 40, 40, 40, 40, 40, 40, 40, 40, 40, 40, 80, 99))
    val BUILDER = kit("sc_builder", levels(60, 60, 70, 80, 52, 60, 60, 60, 60, 60, 60, 60, 40, 40, 40, 40, 40, 99, 40, 60, 40))

    /** Stealing Creation's role table (research/rl/kernel's kit ids 24-32, in this order) and the team mixes rosters come from:
     *  the pages' roles weighed into four team shapes (the owner's call: no source gives counts), a balanced team the
     *  most often. */
    val ROLES = Roles.Table(SPACE, listOf(
        Roles.Role("miner", MINER, "mines the rocks' clay (Mining 99)"),
        Roles.Role("woodcutter", WOODCUTTER, "chops the trees' clay (Woodcutting 99)"),
        Roles.Role("fisher", FISHER, "harpoons the pools' clay (Fishing 99)"),
        Roles.Role("hunter", HUNTER, "nets the swarms' clay (Hunter 99)"),
        Roles.Role("crafter", CRAFTER, "shapes high-class clay at the kilns into the team's weapons, armour and supplies"),
        Roles.Role("runner", RUNNER, "carries clay home over the rifts and walls (Agility 99)"),
        Roles.Role("fighter", FIGHTER, "kills the other team's gatherers and carriers"),
        Roles.Role("thief", THIEF, "pickpockets the other team's clay (Thieving 99)"),
        Roles.Role("builder", BUILDER, "builds barriers round the team's deposits and kilns (Construction 99)")),
        listOf(Roles.Mix("balanced", 4, listOf(0.1, 0.1, 0.1, 0.1, 0.15, 0.1, 0.15, 0.05, 0.15)),
            Roles.Mix("gatherers", 2, listOf(0.15, 0.15, 0.15, 0.15, 0.15, 0.1, 0.05, 0.0, 0.1)),
            Roles.Mix("raiders", 2, listOf(0.05, 0.05, 0.05, 0.05, 0.1, 0.1, 0.35, 0.2, 0.05)),
            Roles.Mix("turtle", 2, listOf(0.1, 0.1, 0.1, 0.1, 0.15, 0.05, 0.1, 0.0, 0.3))))

    /** The take tables in the act head's order: the clay table, then StealingCreation.ITEM_TABLES' order. */
    val TABLES = listOf(StealingCreation.CLAY_TABLE) + StealingCreation.ITEM_TABLES.keys
    private val TABLE_NAMES = listOf("clay", "barrier", "tool", "melee_weapon", "melee_armour", "bow", "ranger_armour", "mage_weapon", "mage_armour", "potion", "food")
    /** act's first take table, and its first act after them */
    const val TAKE = 11
    const val FOG = TAKE + 11
    /** act's familiar acts after the pickpocket: summon, store the clay, its scroll, attack an enemy's familiar, take its load back */
    const val SUMMON = FOG + 8
    /** the most tiles off an enemy's familiar may be for the attack on it (the spells' fifteen) */
    const val FAMILIAR_REACH = 15
    /** Where a game's players are kitted: the camp, five a row. */
    val OUTSIDE: Location = Location.create(3132, 3633, 0)

    val task = Episodes.Task(SPACE, "Stealing Creation: two teams of the set's players (the first half blue, the second red; 2 to $MAX) in the engine's own " +
        "game, the arena generated each game; gather sacred clay by skill and class, shape it at the kilns, deposit it at the base for points, fight " +
        "the other team in clay gear. Combat levels are duel_macro_mixed draws, the gathering and making skills one level a player. Pays the team " +
        "score's lead (gained - the other team's) / ${PAY.toInt()} a step and 1 / -1 / 0 at the game's end. The space is `$SPACE`.",
        OUTSIDE, 50, StealingCreation.GAME_MINUTES * 100 + 10, emptyMap(), success = { _, _ -> false }, failure = { false },
        reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, spaceName = SPACE)

    fun owns(task: Episodes.Task) = task.space == SPACE

    /** The game's listeners (the force fields, the clay food...), once: a lean world has no class scan to load them. */
    private fun ready() {
        if (core.game.interaction.InteractionListeners.get(StealingCreationLayout.BLUE_FIELDS[0], core.game.interaction.IntType.SCENERY.ordinal, "pass-through") == null)
            content.minigame.stealingcreation.StealingCreationListeners().defineListeners()
    }

    /** [b]'s fixture for the game in the camp, the set's [i]th player, its skills at a level drawn from [LEVELS] (after the
     *  build, from the set's rolls) but where [b] names one (a role's kit); the Ancient book for a mage with the level for
     *  one of its spells ([ANCIENT_LEVEL]), else the standard one. */
    fun fixture(b: Duel.Build, i: Int): Map<String, Any?> {
        ready()
        val level = LEVELS[core.tools.RandomFunction.random(LEVELS.size)]
        val f = b.fixture(OUTSIDE.transform(i % 5, i / 5, 0)).toMutableMap()
        @Suppress("UNCHECKED_CAST") val stats = (f["stats"] as Map<String, Int>).toMutableMap()
        for (s in SKILLS) stats[Skills.SKILL_NAME[s]] = b.stats[Skills.SKILL_NAME[s]] ?: level
        f["stats"] = stats
        f["spellbook"] = if (stats.getValue(Skills.SKILL_NAME[Skills.MAGIC]) >= ANCIENT_LEVEL) "ancient" else "modern"
        return f
    }

    /** One game: its players in seat order, the first [blue] of them blue (half in a set's game), the engine's game, the
     *  arena's things (read once: a live game's round rebuilt for a changed roster takes them [from] the last), what each
     *  was paid. */
    class Round(val players: List<Player>, val eps: List<Episodes.Episode>, val game: StealingCreationGame, val blue: Int = players.size / 2, from: Round? = null) {
        val n = players.size
        /** each seat's role ([ROLES]' index, -1 none), as env_reset's roles name them */
        val roles = IntArray(players.size) { i -> ROLES.index((eps[i].params["roles"] as? List<*>)?.getOrNull(i) as? String) }
        val base: Location = game.base
        /** the deposits (fragments included) by their tiles, in (x, y) order: the object at the start, its class */
        val deposits = ArrayList<Scenery>()
        val kilns = ArrayList<Scenery>()
        /** each team's deposit table, and its force fields */
        val tables = HashMap<Team, Scenery>()
        val fields = HashMap<Team, List<Scenery>>()
        /** the fog banks, the rifts and walls, the altars, in (x, y) order; each base's take tables in [TABLES]' order */
        val fogs = ArrayList<Scenery>()
        val obstacles = ArrayList<Scenery>()
        val altars = ArrayList<Scenery>()
        val takeTables = HashMap<Team, List<Scenery?>>()
        /** the barrier rings by their chunk's corner, each one's bases in StealingCreationBarriers' order (x, then y) */
        val rings = LinkedHashMap<Location, ArrayList<Scenery>>()
        val length = game.length
        /** each seat's team lead as last paid */
        val scored = IntArray(players.size)
        var over = false
        /** the tick it was last brought up to date ([update]; a live game's: its roster checked, [live]) */
        var at = -1
        fun seat(p: Player) = players.indexOf(p)
        fun team(i: Int) = if (i < blue) Team.BLUE else Team.RED
        init {
            if (from != null) {
                deposits.addAll(from.deposits); kilns.addAll(from.kilns); tables.putAll(from.tables); fields.putAll(from.fields)
                fogs.addAll(from.fogs); obstacles.addAll(from.obstacles); altars.addAll(from.altars); takeTables.putAll(from.takeTables); rings.putAll(from.rings)
            } else scan()
        }
        private fun scan() {
            val objs = game.regions.flatMap { it.assembleObjectList(0) }.filter { game.borders.insideBorder(it.location) }.sortedWith(compareBy({ it.location.x }, { it.location.y }))
            for (o in objs) when {
                o.id in Plot.ALL_FULL -> deposits.add(o)
                o.id == StealingCreation.KILN -> kilns.add(o)
                o.id == StealingCreation.DEPOSIT_TABLE -> game.teamAt(o.location)?.let { tables[it] = o }
                o.id == StealingCreationLayout.FOG_LOC -> fogs.add(o)
                o.id == StealingCreationObstacles.RIFT || o.id in StealingCreationObstacles.WALLS -> obstacles.add(o)
                o.id == StealingCreation.ALTAR -> altars.add(o)
                o.id in StealingCreationBarriers.BASES -> rings.getOrPut(Location(o.location.x and 7.inv(), o.location.y and 7.inv(), 0)) { ArrayList() }.add(o)
            }
            fields[Team.BLUE] = objs.filter { it.id in StealingCreationLayout.BLUE_FIELDS && game.baseOf(Team.BLUE).insideBorder(it.location) }
            fields[Team.RED] = objs.filter { it.id in StealingCreationLayout.RED_FIELDS && game.baseOf(Team.RED).insideBorder(it.location) }
            for (t in Team.values()) takeTables[t] = TABLES.map { id -> objs.firstOrNull { it.id == id && game.baseOf(t).insideBorder(it.location) } }
        }
    }
    private val rounds = java.util.WeakHashMap<Episodes.Episode, Round>()
    fun round(e: Episodes.Episode): Round? = rounds[e]

    /** The seat seat [i] starts focused on: the first of the other team. */
    fun first(i: Int, n: Int) = if (i < n / 2) n / 2 else 0

    /** Starts a game of [players] (game thread, their fixtures on, each side made with its [first] focus): the teams
     *  into a fresh arena; [ticks] the clock, 0 for the game's own. Its map and start tiles from the set's rolls. */
    fun start(players: List<Player>, eps: List<Episodes.Episode>, ticks: Int) {
        val n = players.size
        val game = Rolls.with(players[0]) {
            StealingCreationGame(players.take(n / 2), players.drop(n / 2), (eps[0].params["sc_plan"] as? List<*>)?.map { it as Int }).also { g -> if (ticks > 0) g.ticksLeft = ticks; g.start() }
        }
        val r = Round(players, eps, game)
        for ((i, p) in players.withIndex()) {
            p.settings.setRunToggled(true)
            rounds[eps[i]] = r
            Sight.watch(p)
        }
    }

    /** A player put back before its next game: out of a game still running (a truncated one ends there). */
    fun clear(p: Player) {
        Sight.forget(p)
        StealingCreationGame.of(p)?.let { g -> if (g.active) g.end() }
    }

    // ---- a live game's RL member ----

    /** Each live game's round as its roster last stood: a player joining or leaving builds a new one, the arena kept. */
    private val lives = java.util.WeakHashMap<StealingCreationGame, Round>()

    /** [game]'s round as it stands (game thread, once a tick): its players blue first, each with an episode of this task
     *  (its own role kept from the last round); null once the game is over. */
    fun live(game: StealingCreationGame): Round? {
        if (!game.active) { lives.remove(game)?.players?.forEach(Sight::forget); return null }
        val cur = lives[game]
        if (cur != null && cur.at == GameWorld.ticks) return cur
        val blue = game.teams.filterValues { it == Team.BLUE }.keys.toList()
        val players = blue + game.teams.filterValues { it == Team.RED }.keys
        players.forEach(Sight::keep) // a member has no client to render for it: each player's view kept as a seat's
        if (cur != null && cur.players == players) { cur.at = GameWorld.ticks; return cur }
        cur?.players?.filter { it !in players }?.forEach(Sight::forget)
        val r = Round(players, players.map { Episodes.Episode(it.username, task, 0L, 1.0, null) }, game, blue.size, cur)
        if (cur != null) for ((i, p) in players.withIndex()) cur.seat(p).takeIf { it >= 0 }?.let { r.roles[i] = cur.roles[it] }
        for (e in r.eps) rounds[e] = r
        r.at = GameWorld.ticks
        lives[game] = r
        return r
    }

    /**
     * A live game's RL member (a Group Finder place filled by RL, Seats.play): its rows in this space as env_step
     * reads them (its role's token among them, [role]: [ROLES]' index) and its acts through [act], as a set's seat plays.
     * Its focus is the duel machinery's partner (Duel.begin, as a set's seat's), first the nearest of the other team.
     */
    class Live(val p: Player, val game: StealingCreationGame, val role: Int) : Seats.Play {
        override val space = SPACE
        private var side: Duel.Side? = null
        private fun mine(): Pair<Round, Int>? = live(game)?.let { r -> r.seat(p).takeIf { it >= 0 }?.let { r to it } }

        override fun row(): Map<String, Any?>? {
            val (r, i) = mine() ?: return null
            r.roles[i] = role
            val e = r.eps[i]
            if (Duel.partner(p) == null) enemies(r, i).minByOrNull { cheb(r.players[it].location, p.location) }?.let { j ->
                side = Duel.begin(p, r.players[j], e.build!!, r.eps[j].build!!, p.location, roam = true)
            }
            return arrays(e, p)
        }

        override fun act(a: Agent, act: List<Int>): String {
            val (r, i) = mine() ?: return "out of the game"
            // with nobody of the other team in the game yet there is no focus: its target head is shut, the rest plays
            val s = side ?: Duel.Side(r.eps[i].build!!, 0, 0.0, 0).also { side = it }
            return Sc.act(a, p, s, r.eps[i], act)
        }

        override fun release() = Duel.release(p)
    }

    // ---- the space ----

    val GLOBAL = listOf("in_game", "hitpoints", "prayer", "run", "x", "y", "in_base", "in_fog", "frozen", "time_left", "score",
        "free", "clay1", "clay2", "clay3", "clay4", "clay5", "food", "potions", "arrows", "elemental", "catalytic",
        "weapon_melee", "weapon_ranged", "weapon_magic", "weapon_class", "armour", "level", "attack", "strength", "defence", "ranged", "magic",
        "pickaxe", "hatchet", "harpoon", "net", "dying", "attackers", "focus", "protect_magic", "protect_missiles", "protect_melee",
        "at_deposit", "at_kiln", "at_table", "gathering",
        "in_combat", "barriers", "summoning", "at_fog", "at_obstacle", "at_altar", "at_ring", "at_barrier", "bashing",
        "familiar", "familiar_class", "familiar_hp", "familiar_load", "familiar_fighting", "pouch", "scrolls") + ROLES.columns()
    val PLACE = listOf("present", "dx", "dy", "distance", "stock")
    private fun place(name: String, vararg more: String) = (listOf("present", "dx", "dy", "distance") + more).map { "${name}_$it" }
    val SITES = (1..5).flatMap { c -> PLACE.map { "class${c}_$it" } } + listOf("kiln_dx", "kiln_dy", "kiln_distance", "table_dx", "table_dy", "table_distance",
        "clay_present", "clay_dx", "clay_dy", "clay_distance") +
        place("fog") + place("obstacle", "rift") + place("altar") + place("ring", "site") + place("barrier", "own", "hp", "class") +
        TABLE_NAMES.map { "store_$it" } + listOf("own_barriers", "other_barriers") + place("familiar", "hp", "class")
    val SLOT = listOf("present", "enemy", "focus", "dx", "dy", "distance", "hitpoints", "weapon_melee", "weapon_ranged", "weapon_magic", "weapon_class",
        "armour", "in_base", "in_fog", "attacking_me", "dying", "clay", "familiar")
    val PLAYERS = (0 until SLOTS).flatMap { k -> SLOT.map { "p${k}_$it" } }
    val COLS = GLOBAL + SITES + PLAYERS
    internal val SELF = Duel.Entry("self", GLOBAL.size, "this player: in the game, hitpoints, prayer / 99, run energy / 100, its tile from the arena's " +
        "corner / 64, in its base, in fog, frozen, the timer's seconds left / 1,200, its score (the game's messages tell it) / 10,000, free slots, clay by class, food, potions " +
        "/ 28, arrows, elemental and catalytic runes / 300, its weapon's style and class, its armour's classes / 15, its best gathering skill's level, attack, " +
        "strength, defence, ranged, magic / 99, its best tool of each gathering kind / 5, dying, enemies in its view attacking it / $TEAM, its focus in " +
        "the game and in its view, its protection prayers, beside a deposit it can work, a kiln, its deposit table, gathering; in combat (no pickpocketing), the " +
        "barriers it carries / 28, its summoning points / 99, beside a fog bank (out of it), a rift or wall it may cross, an altar, a free barrier " +
        "ring, a standing barrier, attacking a barrier; its clay familiar (there is one, its class / 5, its hitpoints' share, what it carries / 24, " +
        "fighting), the best pouch class it may summon / 5, its scrolls / 28; ${ROLES.doc()}", GLOBAL)
    internal val ARENA = Duel.Entry("sc", SITES.size, "the arena as this player sees it: the nearest deposit with clay of each class its skills " +
        "work (there is one, dx, dy, distance / 64, clay left / 50), the nearest kiln, its deposit table, the nearest clay or arrows on the ground it " +
        "may take; then the nearest fog bank's nearest tile, rift or wall it may cross (a rift), altar, free barrier ring with a site " +
        "(its class / 5), standing barrier (its own team's, its hitpoints' share, its class / 5), each (there is one, dx, dy, distance / 64); the best " +
        "class its team's store holds for each take table / 5; the barriers standing, its team's and the other's / 10; the nearest familiar of " +
        "the other team's in its view (there is one, dx, dy, distance / 64, its hitpoints' share, its class / 5)", SITES)
    internal val OTHERS = Duel.Entry("players", PLAYERS.size, "the other players in the game in its view (the world's render: on its plane " +
        "within 15 tiles, kept to 17, none while either stands in fog), the other team's first, each nearest first (ties to the lower seat), from " +
        "slot 0 on: there is one, on the other team, " +
        "the focus, dx, dy, distance / 64, hitpoints, weapon style and class, armour / 15, in a base, in fog, attacking this player, dying, clay " +
        "carried / 28, has a familiar", PLAYERS)
    private val MATE = PlayerBuilds.MATE + listOf("combat_level", "overhead_melee", "overhead_missiles", "overhead_magic")
    internal val BUILDS = PlayerBuilds.entry("players", (0 until SLOTS).flatMap { k -> MATE.map { "p${k}_$it" } }, mates = true,
        more = "Here a teammate's styles are those of the melee weapon, or the bow and arrows, it wears or carries and of a spell it has the staff, level and runes for. " +
            "combat_level: an enemy's combat level / 126; overhead_melee, overhead_missiles, overhead_magic: the protection prayer over an enemy's head. ")
    private val BUILD = Duel.Entry(BuildView.ENTRY, BuildView.COLUMNS.size, BuildView.DOC + ". Here the gear is what it wears now and magic the best spell " +
        "its runes and level pay for; nothing freezes or heals another player", BuildView.COLUMNS)
    private val OBS = listOf(SELF, ARENA, OTHERS, BUILDS, BUILD)
    internal val PRIV = Duel.Entry("privileged", 2, "for a critic only: the clay each team carries / 50, this player's team first")
    val HEADS = linkedMapOf("go" to 24, "act" to SUMMON + 5, "make" to 27, "fight" to 3, "target" to 1 + SLOTS, "prayer" to 5)
    /** what make 1..26 shapes */
    val MAKES = listOf(Kind.SCIMITAR, Kind.WARHAMMER, Kind.DAGGER, Kind.BOW, Kind.ARROWS, Kind.STAFF, Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES,
        Kind.HELM, Kind.PLATEBODY, Kind.PLATELEGS, Kind.COIF, Kind.LEATHER_BODY, Kind.CHAPS, Kind.HAT, Kind.ROBE_TOP, Kind.ROBE_BOTTOM,
        Kind.FOOD, Kind.POTION, Kind.PICKAXE, Kind.HATCHET, Kind.HARPOON, Kind.NET, Kind.BARRIER, Kind.POUCH, Kind.SCROLL)
    val sizes: Pair<Int, Int> get() = (OBS.sumOf { it.n } + PRIV.n) to HEADS.values.sum()
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)
    private val OVERHEADS = listOf(PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MELEE)
    /** the Ancient book's spells the cast tries, best first (Pvp.ANCIENT), and the level its weakest ice asks */
    private val ANCIENT = intArrayOf(3, 7, 1, 5, 2, 6, 0, 4)
    private const val ANCIENT_LEVEL = 58
    /** the standard book's (Pvp.MODERN) */
    private val MODERN = intArrayOf(55, 48, 38, 27, 20, 14, 8, 4)
    val WEAPONS = listOf(Kind.SCIMITAR, Kind.WARHAMMER, Kind.DAGGER, Kind.BOW, Kind.STAFF)
    private val ARMOUR = listOf(Kind.HELM, Kind.PLATEBODY, Kind.PLATELEGS, Kind.COIF, Kind.LEATHER_BODY, Kind.CHAPS, Kind.HAT, Kind.ROBE_TOP, Kind.ROBE_BOTTOM)

    fun contract(): Map<String, Any?> = linkedMapOf(
        "observation" to OBS.map { linkedMapOf("name" to it.name, "shape" to listOf(it.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to it.doc, "columns" to it.columns) },
        "privileged" to listOf(linkedMapOf("name" to PRIV.name, "shape" to listOf(PRIV.n), "doc" to PRIV.doc)),
        "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) }, "dependencies" to emptyMap<String, Any>(),
            "doc" to "act is one integer per head. go: 1-8 two tiles north, north-east, east, south-east, south, south-west, west, north-west; 9 toward " +
                "the focus; 10-14 to the nearest deposit with clay of class 1-5 its skills work; 15 the nearest kiln; 16 its deposit table; 17 the front " +
                "of its nearest force field (inside when in its base, else out); 18 the nearest clay or arrows on the ground it may take; 19 the nearest " +
                "fog bank's nearest tile; 20 the nearest rift or wall its Agility crosses; 21 the nearest altar; 22 the nearest free barrier ring with a " +
                "site; 23 the nearest standing barrier. act: 1 gather the deposit " +
                "beside; 2 deposit all but the kit (the best tools, food, potions, its weapon's ammunition); 3 deposit all but the best tools; 4 eat; 5 " +
                "drink; 6 take what lies underfoot; 7 put on the best it holds; 8 pass through the force field it stands at; 9 deposit the clay; 10 " +
                "deposit the tools it won't use; ${TAKE}-${FOG - 1} take the best its team's store holds at the ${TABLE_NAMES.joinToString()} table (all " +
                "of a stack), walking there first; $FOG enter the fog bank beside; ${FOG + 1} jump the rift or climb the wall beside; ${FOG + 2} pray at " +
                "the altar beside; ${FOG + 3} build a barrier round the free ring beside; ${FOG + 4} repair its team's barrier beside; ${FOG + 5} go " +
                "through its team's barrier door beside; ${FOG + 6} attack the other team's barrier beside; ${FOG + 7} pickpocket the focus beside; $SUMMON " +
                "summon a clay familiar from the best pouch it may; ${SUMMON + 1} store the clay it carries in its familiar, the highest class " +
                "first; ${SUMMON + 2} its familiar's scroll (its load to the base's store); ${SUMMON + 3} attack the nearest familiar of the other " +
                "team's it may, within $FAMILIAR_REACH tiles; ${SUMMON + 4} take everything its familiar carries back into its pack (the summoning " +
                "orb's Take BoB: the familiar in sight within ${core.game.world.map.MapDistance.RENDERING.distance} tiles). make: k shapes one clay " +
                "at the kiln beside into ${MAKES.joinToString { it.label.lowercase() }}. fight: 1 attack the focus; 2 cast the best spell of its book (the Ancient one from 58 Magic, with a staff in hand) the " +
                "runes allow at it. target: k the players entry's slot k - 1 (one of the other team) as the focus. prayer: 1-3 protect from magic, missiles, melee; 4 off. Masks " +
                "close what the game would refuse."),
        "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })

    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(PRIV.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    // ---- reading the game ----

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun dying(p: Player) = DeathTask.isDead(p) || p.skills.lifepoints <= 0
    fun inGame(r: Round, p: Player) = r.game.active && r.game.teamOf(p) != null
    /** Whether [p] can act this step: in the game, not dying, not mid-crossing. */
    private fun live(r: Round, p: Player) = !r.over && inGame(r, p) && !dying(p) && !p.locks.isMovementLocked() && p.scripts.delay <= GameWorld.ticks
    private fun count(p: Player, kind: Kind) = (1..5).sumOf { c -> p.inventory.getAmount(kind.item(c)) }.let { if (kind.step == 0) p.inventory.getAmount(kind.first) else it }
    private fun clay(p: Player, c: Int) = p.inventory.getAmount(Kind.CLAY.item(c))
    private fun carried(p: Player) = p.inventory.toArray().count { it != null && Kind.of(it.id) != null }
    /** The worn weapon's kind (null: none) and class. */
    private fun weapon(p: Player): Pair<Kind, Int>? = p.equipment[EquipmentContainer.SLOT_WEAPON]?.let { Kind.of(it.id) }?.takeIf { it.first in WEAPONS }
    private fun styleCols(p: Player): List<Double> {
        val w = weapon(p)?.first
        return listOf(b(w == Kind.SCIMITAR || w == Kind.WARHAMMER || w == Kind.DAGGER), b(w == Kind.BOW), b(w == Kind.STAFF))
    }
    /** The styles [p] could attack in with what it wears and carries: a melee weapon, a bow with arrows, a spell of its book its staff, runes and level pay for. */
    private fun styles(p: Player): List<Boolean> {
        fun has(k: Kind) = weapon(p)?.first == k || count(p, k) > 0
        val quiver = p.equipment[EquipmentContainer.SLOT_ARROWS]?.let { Kind.of(it.id)?.first } == Kind.ARROWS
        return listOf(has(Kind.SCIMITAR) || has(Kind.WARHAMMER) || has(Kind.DAGGER), has(Kind.BOW) && (quiver || count(p, Kind.ARROWS) > 0), castable(p) != null)
    }
    private fun armour(p: Player) = p.equipment.toArray().filterNotNull().sumOf { item -> Kind.of(item.id)?.takeIf { it.first in ARMOUR }?.second ?: 0 }
    /** A team's score: its seats' scores in the game (StealingCreationGame.teamScore while it runs, kept after). */
    private fun teamScore(r: Round, t: Team) = r.players.indices.filter { r.team(it) == t }.sumOf { r.game.scores[r.players[it]] ?: 0 }
    private fun local(r: Round, l: Location) = (l.x - r.base.x) to (l.y - r.base.y)
    /** Seat [i]'s level in [skill]. */
    private fun level(r: Round, i: Int, skill: Int) = r.players[i].skills.getStaticLevel(skill)
    /** A deposit with clay its plot's skill works (the fragments' class 1 asks none). */
    private fun workable(r: Round, i: Int, o: Scenery) = (r.game.stock[o.location] ?: 0) > 0 &&
        StealingCreation.levelFor(StealingCreation.depositClass(o.id)) <= (Plot.of(o.id)?.let { level(r, i, it.skill) } ?: 99)
    /** The deposit object's footprint's chebyshev distance from [l] (0: on it). */
    private fun reach(o: Scenery, l: Location): Int {
        val sx = o.definition.sizeX; val sy = o.definition.sizeY
        val (w, h) = if (o.rotation % 2 == 1) sy to sx else sx to sy
        val dx = if (l.x < o.location.x) o.location.x - l.x else if (l.x >= o.location.x + w) l.x - (o.location.x + w - 1) else 0
        val dy = if (l.y < o.location.y) o.location.y - l.y else if (l.y >= o.location.y + h) l.y - (o.location.y + h - 1) else 0
        return max(dx, dy)
    }
    private fun <T> nearest(at: Location, xs: List<T>, loc: (T) -> Location): T? = xs.minWithOrNull(compareBy { cheb(loc(it), at) })
    private fun nearDeposit(r: Round, i: Int, c: Int): Scenery? {
        val p = r.players[i]
        return nearest(p.location, r.deposits.filter { StealingCreation.depositClass(it.id) == c && workable(r, i, it) }) { it.location }
    }
    private fun besideDeposit(r: Round, i: Int): Scenery? {
        val p = r.players[i]
        return r.deposits.firstOrNull { workable(r, i, it) && reach(it, p.location) == 1 }
    }
    private fun besideKiln(r: Round, p: Player) = r.kilns.firstOrNull { reach(it, p.location) == 1 }
    private fun besideTable(r: Round, i: Int) = r.tables[r.team(i)]?.takeIf { reach(it, r.players[i].location) == 1 }
    /** The game's items on the ground [p] may take (clay, what it makes, arrows shot), nearest first: not a base's table's,
     *  which are its store's. */
    private fun grounds(r: Round, p: Player): List<GroundItem> = GroundItemManager.getItems().filter { g ->
        g.isActive && !g.isRemoved && r.game.borders.insideBorder(g.location) && Kind.of(g.id) != null && r.game.tableTeam(g) == null &&
            (!g.isPrivate || g.droppedBy(p))
    }.sortedWith(compareBy({ cheb(it.location, p.location) }, { it.location.x }, { it.location.y }, { it.id }))
    /** The front tile of a force field: inside the base its own tile, outside the tile across its wall. */
    private fun front(f: Scenery, inside: Boolean): Location = if (inside) f.location else when (f.rotation) {
        0 -> f.location.transform(-1, 0, 0); 1 -> f.location.transform(0, 1, 0); 2 -> f.location.transform(1, 0, 0); else -> f.location.transform(0, -1, 0)
    }
    private fun nearField(r: Round, i: Int): Scenery? {
        val p = r.players[i]
        val inside = r.game.teamAt(p.location) == r.team(i)
        return nearest(p.location, r.fields[r.team(i)]!!) { front(it, inside) }
    }
    /** The field [p] stands at the front of, inside or out. */
    private fun atField(r: Round, i: Int): Scenery? {
        val p = r.players[i]
        return r.fields[r.team(i)]!!.firstOrNull { front(it, true) == p.location || front(it, false) == p.location }
    }
    /** The best item of each kind [p] holds that beats what it wears: a weapon (the best class, ties by [WEAPONS]' order),
     *  armour slot by slot, arrows once a bow is held. In inventory order. */
    private fun better(p: Player): List<Item> {
        val held = p.inventory.toArray().filterNotNull().mapNotNull { item -> Kind.of(item.id)?.let { Triple(item, it.first, it.second) } }
        val out = ArrayList<Item>()
        val weapon = held.filter { it.second in WEAPONS }.maxWithOrNull(compareBy<Triple<Item, Kind, Int>> { it.third }.thenByDescending { WEAPONS.indexOf(it.second) })
        if (weapon != null && weapon.third > (weapon(p)?.second ?: 0)) out.add(weapon.first)
        for (k in ARMOUR) {
            val best = held.filter { it.second == k }.maxByOrNull { it.third } ?: continue
            val slot = best.first.definition.handlers["equipment_slot"] as? Int ?: continue
            val worn = p.equipment[slot]?.let { Kind.of(it.id)?.second } ?: 0
            if (best.third > worn && out.none { it.definition.handlers["equipment_slot"] == slot }) out.add(best.first)
        }
        val bow = (weapon?.takeIf { out.contains(it.first) }?.second ?: weapon(p)?.first) == Kind.BOW
        if (bow) held.filter { it.second == Kind.ARROWS }.maxByOrNull { it.third }?.let { out.add(it.first) }
        return out.sortedBy { it.slot }
    }
    /** Whether [p]'s pulse is the game's gather (StealingCreationGame.gather's). */
    private fun gathering(p: Player) = p.pulseManager.current?.let { it.isRunning && it.javaClass.name.startsWith(StealingCreationGame::class.java.name + "\$gather") } == true
    private fun food(p: Player) = p.inventory.toArray().filterNotNull().filter { Kind.of(it.id)?.first == Kind.FOOD }.maxByOrNull { Kind.of(it.id)!!.second }
    private fun potion(p: Player) = p.inventory.toArray().filterNotNull().firstOrNull { Kind.of(it.id)?.first == Kind.POTION }
    /** Whether seat [p]'s view holds [o] (Sight). */
    private fun sees(p: Player, o: Player?) = Sight.sees(p, o)
    /** The seats a row's slots show: the others in the game in seat [i]'s view, the other team's first, each nearest first
     *  (ties to the lower seat). */
    fun nearest(r: Round, i: Int): List<Int> {
        val p = r.players[i]; val me = p.location
        return (0 until r.n).filter { it != i && inGame(r, r.players[it]) && sees(p, r.players[it]) }
            .sortedWith(compareBy({ r.team(it) == r.team(i) }, { cheb(r.players[it].location, me) }, { it })).take(SLOTS)
    }
    private fun enemies(r: Round, i: Int) = if (i < r.blue) (r.blue until r.n).toList() else (0 until r.blue).toList()
    private fun attacking(o: Player, v: Player?) = v != null && o.properties.combatPulse.let { it.isAttacking && it.getVictim() === v }
    /** Whether [p] may attack [o] (StealingCreationGame.Arena.continueAttack, and both in the game and standing). */
    private fun attackable(r: Round, p: Player, o: Player) = inGame(r, o) && !dying(o) && r.game.teamOf(o) != r.game.teamOf(p) &&
        r.game.borders.insideBorder(p.location) && r.game.borders.insideBorder(o.location) && // the camp (before the start lands) is no place to fight
        !r.game.inFog(p.location) && !r.game.inFog(o.location) && r.game.teamAt(o.location) == null
    private fun book(p: Player) = if (p.spellBookManager.spellBook == SpellBookManager.SpellBook.ANCIENT.interfaceId) SpellBookManager.SpellBook.ANCIENT else SpellBookManager.SpellBook.MODERN
    /** The best spell of [p]'s book its level and runes pay for; an Ancient one only with a staff in hand that autocasts them (the game's all do). */
    private fun castable(p: Player): Int? {
        val book = book(p)
        val ancient = book == SpellBookManager.SpellBook.ANCIENT
        if (ancient && weapon(p)?.first != Kind.STAFF) return null
        return (if (ancient) ANCIENT else MODERN).firstOrNull { (book.getSpell(it) as? core.game.node.entity.combat.spell.CombatSpell)?.meetsRequirements(p, false, false) == true }
    }

    // ---- the fog, the obstacles, the altar, the barriers, the take tables, pickpocketing ----

    /** A box's chebyshev distance from [l] (0: inside). */
    private fun boxDist(x0: Int, y0: Int, x1: Int, y1: Int, l: Location) =
        max(if (l.x < x0) x0 - l.x else if (l.x > x1) l.x - x1 else 0, if (l.y < y0) y0 - l.y else if (l.y > y1) l.y - y1 else 0)
    private fun fogBox(f: Scenery) = core.game.world.map.zone.ZoneBorders(f.location.x, f.location.y, f.location.x + StealingCreationLayout.FOG_SIZE - 1, f.location.y + StealingCreationLayout.FOG_SIZE - 1)
    private fun fogDist(f: Scenery, l: Location) = fogBox(f).let { boxDist(it.southWestX, it.southWestY, it.northEastX, it.northEastY, l) }
    private fun nearFog(r: Round, p: Player) = r.fogs.minWithOrNull(compareBy { fogDist(it, p.location) })
    /** The fog bank [p] stands beside, out of every fog. */
    private fun besideFog(r: Round, p: Player) = if (r.game.inFog(p.location)) null else r.fogs.firstOrNull { fogDist(it, p.location) == 1 }
    private fun crossable(r: Round, i: Int, o: Scenery) = level(r, i, Skills.AGILITY) >= if (o.id == StealingCreationObstacles.RIFT) StealingCreationObstacles.RIFT_LEVEL else StealingCreationObstacles.WALL_LEVEL
    private fun nearObstacle(r: Round, i: Int) = nearest(r.players[i].location, r.obstacles.filter { crossable(r, i, it) }) { it.location }
    private fun besideObstacle(r: Round, i: Int) = r.obstacles.firstOrNull { crossable(r, i, it) && reach(it, r.players[i].location) == 1 }
    private fun besideAltar(r: Round, p: Player) = r.altars.firstOrNull { reach(it, p.location) == 1 }
    /** The altar would restore something: prayer, summoning points or run energy (StealingCreationListeners.pray's own check). */
    private fun prayable(p: Player) = p.skills.prayerPoints < p.skills.getStaticLevel(Skills.PRAYER) || p.skills.getLevel(Skills.SUMMONING) < p.skills.getStaticLevel(Skills.SUMMONING) || p.settings.runEnergy < 100.0
    private fun free(r: Round, origin: Location) = origin !in r.game.barriers
    /** The nearest base of a free ring that guards something (its site's class above 0). */
    private fun nearRing(r: Round, p: Player): Scenery? = nearest(p.location, r.rings.filter { (o, _) -> free(r, o) && StealingCreationBarriers.siteClass(r.game, o) > 0 }.values.flatten()) { it.location }
    /** The first free ring with a base within a tile of [p], and that base. */
    private fun ringAt(r: Round, p: Player): Scenery? = r.rings.entries.firstOrNull { (o, bases) -> free(r, o) && bases.any { cheb(it.location, p.location) <= 1 } }?.value?.first { cheb(it.location, p.location) <= 1 }
    /** The barrier classes [p] could build with: four of the class carried and the Construction for it. */
    private fun buildable(p: Player) = (5 downTo 1).filter { p.inventory.getAmount(Kind.BARRIER.item(it)) >= StealingCreationBarriers.PIECES && p.skills.getStaticLevel(Skills.CONSTRUCTION) >= StealingCreation.levelFor(it) }
    /** The barriers standing, by their ring's corner (x, then y). */
    private fun standing(r: Round) = r.game.barriers.values.sortedWith(compareBy({ it.origin.x }, { it.origin.y }))
    private fun barrierAt(r: Round, i: Int, own: Boolean) = standing(r).firstOrNull { (it.team == r.team(i)) == own && it.pieces.keys.any { l -> cheb(l, r.players[i].location) <= 1 } }
    /** The nearest door of [b] to [p] (ties in its pieces' order). */
    private fun doorOf(b: StealingCreationBarriers.Barrier, p: Player) = b.pieces.values.filter { it.id != StealingCreationBarriers.CORNER }.minWithOrNull(compareBy { cheb(it.location, p.location) })
    private fun nearBarrier(r: Round, p: Player) = nearest(p.location, standing(r).flatMap { b -> b.pieces.keys.map { b to it } }) { it.second }
    private fun repairable(r: Round, i: Int) = barrierAt(r, i, true)?.takeIf { it.hp < StealingCreationBarriers.maxHp(it.clazz) && r.players[i].inventory.getAmount(Kind.BARRIER.item(it.clazz)) > 0 }
    private fun ownDoor(r: Round, i: Int): Scenery? {
        val p = r.players[i]
        return nearest(p.location, standing(r).filter { it.team == r.team(i) }.flatMap { b -> b.pieces.values.filter { it.id != StealingCreationBarriers.CORNER && cheb(it.location, p.location) <= 1 } }) { it.location }
    }
    /** Whether [p]'s pulse is a barrier's attack (StealingCreationBarriers.attack's). */
    private fun bashing(p: Player) = p.pulseManager.current?.let { it.isRunning && it.javaClass.name.startsWith(StealingCreationBarriers::class.java.name + "\$attack") } == true
    /** The best item its team's store holds for take table [k] (the highest class, then the table's kind order), or null. */
    private fun storeBest(r: Round, i: Int, k: Int): Int? {
        val kinds = StealingCreationGame.TABLE_KINDS[TABLES[k]]!!
        return r.game.stores[r.team(i)]!!.filter { (id, n) -> n > 0 && Kind.of(id)?.first in kinds }.keys
            .maxWithOrNull(compareBy<Int> { Kind.of(it)!!.second }.thenByDescending { kinds.indexOf(Kind.of(it)!!.first) })
    }
    private fun besideTake(r: Round, i: Int, k: Int) = r.takeTables[r.team(i)]!![k]?.takeIf { reach(it, r.players[i].location) == 1 && r.game.teamAt(r.players[i].location) == r.team(i) }
    /** The focus [p] may pickpocket now (StealingCreationListeners' pickpocket's checks, and beside it). */
    private fun pickable(r: Round, i: Int): Player? {
        val p = r.players[i]
        val f = Duel.partner(p) ?: return null
        val j = r.seat(f)
        if (j < 0 || !inGame(r, f) || dying(f) || !sees(p, f) || r.team(j) == r.team(i) || r.game.teamAt(f.location) != null || cheb(f.location, p.location) > 1) return null
        if (f.skills.getStaticLevel(Skills.THIEVING) > p.skills.getStaticLevel(Skills.THIEVING) + 20 || p.inCombat() || p.inventory.freeSlots() == 0) return null
        return f
    }

    // ---- the clay familiars (StealingCreationFamiliars) ----

    /** [p]'s clay familiar while it stands (not in its death). */
    private fun familiar(p: Player): ClayFamiliar? = (p.familiarManager.familiar as? ClayFamiliar)?.takeIf { it.isActive && !DeathTask.isDead(it) }
    private fun famClass(f: ClayFamiliar) = StealingCreationFamiliars.classOfNpc(f.originalId)
    private fun load(f: ClayFamiliar) = f.container.toArray().count { it != null }
    /** The best pouch class [p] carries and may summon: its Summoning, the level and the points (StealingCreationFamiliars.summon). */
    private fun pouchClass(p: Player) = (5 downTo 1).firstOrNull { c ->
        p.inventory.contains(Kind.POUCH.item(c), 1) && StealingCreation.levelFor(c).let { p.skills.getStaticLevel(Skills.SUMMONING) >= it && p.skills.getLevel(Skills.SUMMONING) >= it }
    } ?: 0
    /** A summon would go through: no follower, out of the fog, a pouch it may, a tile beside it for the familiar. */
    private fun summonable(r: Round, p: Player) = !p.familiarManager.hasFamiliar() && !r.game.inFog(p.location) && pouchClass(p) > 0 && StealingCreationFamiliars.spawnTile(p) != null
    private fun storable(p: Player) = familiar(p)?.let { f -> f.container.freeSlots() > 0 && (1..5).any { clay(p, it) > 0 } } == true
    private fun scrollable(p: Player) = familiar(p)?.let { f -> !f.container.isEmpty && p.inventory.contains(StealingCreationFamiliars.SCROLL, 1) } == true
    /** The summoning orb's Take BoB would move something (SummoningTabListener: the familiar seen and within sight, carrying
     *  something; BurdenBeast.withdrawAll fills the pack's free slots in the load's order). */
    private fun withdrawable(p: Player) = familiar(p)?.let { f -> !f.isInvisible && f.location.withinDistance(p.location) && !f.container.isEmpty } == true &&
        p.inventory.freeSlots() > 0
    /** The other team's familiars standing in [i]'s view (Sight), with their owners' seats, nearest [p] first (ties to the lower seat). */
    private fun enemyFamiliars(r: Round, i: Int): List<Pair<Int, ClayFamiliar>> {
        val p = r.players[i]; val me = p.location
        return enemies(r, i).mapNotNull { j -> familiar(r.players[j])?.takeIf { Sight.sees(p, it) }?.let { j to it } }.sortedWith(compareBy({ cheb(it.second.location, me) }, { it.first }))
    }
    /** The nearest familiar of the other team's [i] may attack now (ClayFamiliar.isAttackable), within [FAMILIAR_REACH]. */
    private fun famTarget(r: Round, i: Int): ClayFamiliar? {
        val p = r.players[i]
        return enemyFamiliars(r, i).firstOrNull { (_, f) -> cheb(f.location, p.location) <= FAMILIAR_REACH && f.isAttackable(p, p.properties.combatPulse.style, false) }?.second
    }
    /** Stores the clay [p] carries in its familiar, the highest class first, each in its pack's order (BurdenBeast.transfer's Store-1). */
    private fun store(p: Player, f: ClayFamiliar): Int {
        var n = 0
        for (c in 5 downTo 1) for (item in p.inventory.toArray()) {
            if (item == null || item.id != Kind.CLAY.item(c) || f.container.freeSlots() == 0) continue
            f.transfer(item, 1, false); n++
        }
        return n
    }

    fun masks(r: Round, i: Int): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        val p = r.players[i]
        if (!live(r, p)) return HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } }
        val walk = Duel.frozen(p) == 0
        val f = Duel.partner(p)
        val focus = f != null && inGame(r, f) && !dying(f) && sees(p, f)
        val ground = grounds(r, p)
        val go = listOf(1) + List(8) { i(walk) } + listOf(i(walk && focus)) + (1..5).map { c -> i(walk && nearDeposit(r, i, c) != null) } +
            listOf(i(walk && r.kilns.isNotEmpty()), i(walk), i(walk), i(walk && ground.isNotEmpty()), i(walk && r.fogs.isNotEmpty()), i(walk && nearObstacle(r, i) != null),
                i(walk && r.altars.isNotEmpty()), i(walk && nearRing(r, p) != null), i(walk && r.game.barriers.isNotEmpty()))
        val free = p.inventory.freeSlots()
        val atTable = besideTable(r, i) != null && r.game.teamAt(p.location) == r.team(i)
        val any = p.inventory.toArray().any { it != null && Kind.of(it.id) != null }
        val under = ground.firstOrNull { it.location == p.location }
        val held = p.inventory.toArray().filterNotNull().mapNotNull { Kind.of(it.id)?.first }
        val act = listOf(1, i(besideDeposit(r, i) != null && free > 0), i(atTable && any), i(atTable && any),
            i(food(p) != null && p.skills.lifepoints < p.skills.maximumLifepoints), i(potion(p) != null),
            i(under != null && p.inventory.hasSpaceFor(Item(under.id, under.amount))), i(better(p).isNotEmpty()), i(atField(r, i) != null),
            i(atTable && Kind.CLAY in held), i(atTable && held.any { it in Kind.GATHER_TOOLS })) +
            TABLES.indices.map { k -> i(storeBest(r, i, k) != null && (walk || besideTake(r, i, k) != null)) } +
            listOf(i(besideFog(r, p) != null), i(besideObstacle(r, i) != null), i(besideAltar(r, p) != null && prayable(p)),
                i(ringAt(r, p)?.let { !StealingCreationBarriers.enemyInside(r.game, Location(it.location.x and 7.inv(), it.location.y and 7.inv(), 0), r.team(i)) } == true && buildable(p).isNotEmpty()), i(repairable(r, i) != null), i(ownDoor(r, i) != null), i(barrierAt(r, i, false) != null),
                i(pickable(r, i) != null), i(summonable(r, p)), i(storable(p)), i(scrollable(p)), i(famTarget(r, i) != null), i(withdrawable(p)))
        val kiln = besideKiln(r, p) != null
        val make = listOf(1) + MAKES.map { k -> i(kiln && StealingCreationKiln.usableClass(p, k) > 0) }
        val o = f?.takeIf { focus && attackable(r, p, it) }
        val fight = listOf(1, i(o != null), i(o != null && castable(p) != null))
        val near = nearest(r, i)
        val target = listOf(1) + (0 until SLOTS).map { k -> val j = near.getOrNull(k); i(j != null && r.team(j) != r.team(i) && !dying(r.players[j])) }
        val pts = p.skills.prayerPoints > 0; val pl = p.skills.getStaticLevel(Skills.PRAYER)
        val prayer = listOf(1) + OVERHEADS.map { i(pts && pl >= it.level) } + 1
        return linkedMapOf("go" to go, "act" to act, "make" to make, "fight" to fight, "target" to target, "prayer" to prayer)
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, ds: Duel.Side, e: Episodes.Episode, act: List<Int>): String {
        val r = rounds[e] ?: return "no game"
        if (!live(r, p)) return "waiting"
        val i = r.seat(p)
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        var wore = false
        val t = head("target")
        val j = if (t in 1..SLOTS) nearest(r, i).getOrNull(t - 1) ?: -1 else -1
        if (j >= 0 && r.team(j) != r.team(i)) r.players[j].takeIf { inGame(r, it) && !dying(it) }?.let { if (Duel.partner(p) !== it) Duel.refocus(p, ds, it, r.eps[j].build!!); did.add("focus $j") }
        when (val pr = head("prayer")) {
            in 1..3 -> OVERHEADS[pr - 1].let { if (!p.prayer.get(it) && p.skills.prayerPoints > 0 && p.skills.getStaticLevel(Skills.PRAYER) >= it.level) p.prayer.toggle(it); did.add("prayer $pr") }
            4 -> { OVERHEADS.filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }; did.add("prayer off") }
        }
        val game = r.game
        when (head("act")) {
            1 -> besideDeposit(r, i)?.let { if (p.inventory.freeSlots() > 0) { game.gather(p, it); did.add("gather") } }
            2 -> if (besideTable(r, i) != null && game.teamAt(p.location) == r.team(i)) { game.deposit(p, mode = StealingCreationGame.Deposit.ALL_BUT_KIT); did.add("deposit kit") }
            3 -> if (besideTable(r, i) != null && game.teamAt(p.location) == r.team(i)) { game.deposit(p, mode = StealingCreationGame.Deposit.ALL); did.add("deposit all") }
            4 -> food(p)?.let { if (Duel.click(a, p, listOf(it.id), "Eat")) did.add("eat") }
            5 -> potion(p)?.let { if (Duel.click(a, p, listOf(it.id), "Drink")) did.add("drink") }
            6 -> grounds(r, p).firstOrNull { it.location == p.location }?.let { PickupHandler.take(p, it); did.add("take") }
            7 -> for (item in better(p)) if (Duel.click(a, p, listOf(item.id), "Wield", "Wear")) { wore = true; did.add("wear ${item.id}") }
            8 -> atField(r, i)?.let { f -> core.game.interaction.InteractionListeners.get(f.id, core.game.interaction.IntType.SCENERY.ordinal, "pass-through")?.invoke(p, f); did.add("pass") }
            9 -> if (besideTable(r, i) != null && game.teamAt(p.location) == r.team(i)) { game.deposit(p, mode = StealingCreationGame.Deposit.CLAY); did.add("deposit clay") }
            10 -> if (besideTable(r, i) != null && game.teamAt(p.location) == r.team(i)) { game.deposit(p, mode = StealingCreationGame.Deposit.TOOLS); did.add("deposit tools") }
            in TAKE until FOG -> {
                val k = head("act") - TAKE
                val id = storeBest(r, i, k)
                val table = r.takeTables[r.team(i)]!![k]
                if (id != null && besideTake(r, i, k) != null) { game.withdraw(p, id, if (Kind.of(id)!!.first.stackable) Int.MAX_VALUE else 1); did.add("take $id") }
                else if (id != null && table != null && Duel.frozen(p) == 0) { a.send(Packet.WorldspaceWalk(p, table.location.x, table.location.y, false)); did.add("to table $k"); return did.joinToString(", ") }
            }
            FOG -> besideFog(r, p)?.let { StealingCreationObstacles.enterFog(p, game, it); did.add("enter fog") }
            FOG + 1 -> besideObstacle(r, i)?.let { if (StealingCreationObstacles.cross(p, it)) did.add("cross") }
            FOG + 2 -> besideAltar(r, p)?.let { if (StealingCreationListeners.pray(p)) did.add("pray") }
            FOG + 3 -> ringAt(r, p)?.let { if (StealingCreationBarriers.build(p, game, it) != null) did.add("build") }
            FOG + 4 -> repairable(r, i)?.let { if (StealingCreationBarriers.repair(p, game, it)) did.add("repair") }
            FOG + 5 -> ownDoor(r, i)?.let { door -> game.barrierPieces[door.location]?.let { if (StealingCreationBarriers.goThrough(p, game, it, door)) did.add("through") } }
            FOG + 6 -> barrierAt(r, i, false)?.let { b ->
                // the door nearest it as the world holds it now (a pillar is swapped as the barrier cracks, which would end the attack)
                val d = doorOf(b, p)!!
                RegionManager.getObject(d.location.x, d.location.y, d.location.z, b.idOf(d), -1)?.let { StealingCreationBarriers.attack(p, game, b, it); did.add("bash") }
            }
            FOG + 7 -> pickable(r, i)?.let { f -> core.game.interaction.InteractionListeners.get("pickpocket", core.game.interaction.IntType.PLAYER.ordinal)?.invoke(p, f); did.add("pickpocket") }
            SUMMON -> if (summonable(r, p)) { StealingCreationFamiliars.summon(p, Item(Kind.POUCH.item(pouchClass(p)), 1)); if (familiar(p) != null) did.add("summon") }
            SUMMON + 1 -> familiar(p)?.let { f -> if (storable(p) && store(p, f) > 0) did.add("store") }
            SUMMON + 2 -> familiar(p)?.let { f -> if (scrollable(p) && f.executeSpecialMove(FamiliarSpecial(f))) did.add("scroll") }
            SUMMON + 3 -> famTarget(r, i)?.let { f -> p.attack(f); did.add("attack familiar") }
            SUMMON + 4 -> familiar(p)?.let { f -> if (withdrawable(p)) { f.withdrawAll(); did.add("withdraw") } }
        }
        val mk = head("make")
        if (mk in 1..MAKES.size && besideKiln(r, p) != null) { if (StealingCreationKiln.makeMany(p, game, MAKES[mk - 1], 1) > 0) did.add("make ${MAKES[mk - 1].label}") }
        // a crossing under way (the force field's, the fog's, a rift's or wall's) or a door gone through: no walk, no attack
        if (did.any { it == "pass" || it == "enter fog" || it == "cross" || it == "through" }) return did.joinToString(", ")
        val o = Duel.partner(p)?.takeIf { sees(p, it) } // a walk to and an attack on the focus need it in view
        val go = head("go")
        val to = when {
            Duel.frozen(p) > 0 -> null
            go in 1..8 -> DIRS[go - 1].let { (dx, dy) -> p.location.transform(dx, dy, 0) }
            go == 9 -> o?.takeIf { inGame(r, it) }?.location
            go in 10..14 -> nearDeposit(r, i, go - 9)?.location
            go == 15 -> nearest(p.location, r.kilns) { it.location }?.location
            go == 16 -> r.tables[r.team(i)]?.location
            go == 17 -> nearField(r, i)?.let { front(it, game.teamAt(p.location) == r.team(i)) }
            go == 18 -> grounds(r, p).firstOrNull()?.location
            go == 19 -> nearFog(r, p)?.let { StealingCreationObstacles.entry(fogBox(it), p.location) }
            go == 20 -> nearObstacle(r, i)?.location
            go == 21 -> nearest(p.location, r.altars) { it.location }?.location
            go == 22 -> nearRing(r, p)?.location
            go == 23 -> nearBarrier(r, p)?.second
            else -> null
        }
        if (to != null) {
            a.send(Packet.WorldspaceWalk(p, to.x, to.y, false))
            did.add("go $go")
            return did.joinToString(", ") // the walk breaks off an attack and a gather
        }
        val fighting = o != null && attacking(p, o)
        when (head("fight")) {
            1 -> if (o != null && attackable(r, p, o) && (wore || !fighting)) { a.send(Packet.PlayerAttack(p, o)); did.add("attack") } // behind the wields that clear it
            2 -> if (o != null && attackable(r, p, o)) castable(p)?.let { k -> a.send(Packet.ComponentPlayerAction(p, o.index, book(p).interfaceId, k)); did.add("cast $k") }
        }
        return if (did.isEmpty()) "noop" else did.joinToString(", ")
    }

    // ---- what it sees, what it pays ----

    fun arrays(e: Episodes.Episode, p: Player): Map<String, Any?> {
        val r = rounds[e] ?: return waiting()
        if (!inGame(r, p)) return waiting()
        val i = r.seat(p); val game = r.game; val me = p.location
        val team = r.team(i); val f = Duel.partner(p)
        val (lx, ly) = local(r, me)
        val w = weapon(p)
        val g = listOf(1.0, p.skills.lifepoints.toDouble() / max(1, p.skills.maximumLifepoints), p.skills.prayerPoints / 99.0, p.settings.runEnergy / 100.0,
            lx / SPAN, ly / SPAN, b(game.teamAt(me) == team), b(game.inFog(me)), b(Duel.frozen(p) > 0), game.gameSeconds() / GAME_SECONDS,
            game.score(p) / 10000.0, p.inventory.freeSlots() / 28.0) + (1..5).map { clay(p, it) / 28.0 } +
            listOf(count(p, Kind.FOOD) / 28.0, count(p, Kind.POTION) / 28.0,
                (count(p, Kind.ARROWS) + (p.equipment[EquipmentContainer.SLOT_ARROWS]?.takeIf { Kind.of(it.id)?.first == Kind.ARROWS }?.amount ?: 0)) / 300.0,
                count(p, Kind.ELEMENTAL_RUNES) / 300.0, count(p, Kind.CATALYTIC_RUNES) / 300.0) + styleCols(p) + listOf((w?.second ?: 0) / 5.0, armour(p) / 15.0,
            GATHER.maxOf { level(r, i, it) } / 99.0) + listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC).map { p.skills.getStaticLevel(it) / 99.0 } +
            listOf(Kind.PICKAXE, Kind.HATCHET, Kind.HARPOON, Kind.NET).map { StealingCreation.toolClass(p, it) / 5.0 } +
            listOf(b(dying(p)), enemies(r, i).count { inGame(r, r.players[it]) && sees(p, r.players[it]) && attacking(r.players[it], p) } / TEAM.toDouble(),
                b(f != null && inGame(r, f) && !dying(f) && sees(p, f))) + OVERHEADS.map { b(p.prayer.get(it)) } +
            listOf(b(besideDeposit(r, i) != null), b(besideKiln(r, p) != null), b(besideTable(r, i) != null && game.teamAt(me) == team),
                b(gathering(p))) +
            listOf(b(p.inCombat()), count(p, Kind.BARRIER) / 28.0, p.skills.getLevel(Skills.SUMMONING) / 99.0, b(besideFog(r, p) != null), b(besideObstacle(r, i) != null),
                b(besideAltar(r, p) != null), b(ringAt(r, p) != null), b(barrierAt(r, i, true) != null || barrierAt(r, i, false) != null), b(bashing(p))) +
            (familiar(p)?.let { fm -> listOf(1.0, famClass(fm) / 5.0, fm.skills.lifepoints.toDouble() / max(1, fm.skills.maximumLifepoints), load(fm) / 24.0,
                b(fm.properties.combatPulse.isAttacking)) } ?: List(5) { 0.0 }) + listOf(pouchClass(p) / 5.0, p.inventory.getAmount(StealingCreationFamiliars.SCROLL) / 28.0) +
            ROLES.token(r.roles[i])
        val sites = ArrayList<Double>()
        for (c in 1..5) {
            val d = nearDeposit(r, i, c)
            sites += if (d == null) List(PLACE.size) { 0.0 } else listOf(1.0, (d.location.x - me.x) / SPAN, (d.location.y - me.y) / SPAN, cheb(d.location, me) / SPAN, (game.stock[d.location] ?: 0) / 50.0)
        }
        for (s in listOf(nearest(me, r.kilns) { it.location }, r.tables[team])) sites += if (s == null) listOf(0.0, 0.0, 0.0) else listOf((s.location.x - me.x) / SPAN, (s.location.y - me.y) / SPAN, cheb(s.location, me) / SPAN)
        val gi = grounds(r, p).firstOrNull()
        sites += if (gi == null) listOf(0.0, 0.0, 0.0, 0.0) else listOf(1.0, (gi.location.x - me.x) / SPAN, (gi.location.y - me.y) / SPAN, cheb(gi.location, me) / SPAN)
        fun at(l: Location?, d: Int, vararg more: Double) = if (l == null) List(4 + more.size) { 0.0 } else listOf(1.0, (l.x - me.x) / SPAN, (l.y - me.y) / SPAN, d / SPAN) + more.toList()
        val fog = nearFog(r, p)
        sites += at(fog?.let { StealingCreationObstacles.entry(fogBox(it), me) }, fog?.let { fogDist(it, me) } ?: 0)
        val ob = nearObstacle(r, i)
        sites += at(ob?.location, ob?.let { cheb(it.location, me) } ?: 0, b(ob?.id == StealingCreationObstacles.RIFT))
        val altar = nearest(me, r.altars) { it.location }
        sites += at(altar?.location, altar?.let { cheb(it.location, me) } ?: 0)
        val ring = nearRing(r, p)
        sites += at(ring?.location, ring?.let { cheb(it.location, me) } ?: 0, (ring?.let { StealingCreationBarriers.siteClass(game, Location(it.location.x and 7.inv(), it.location.y and 7.inv(), 0)) } ?: 0) / 5.0)
        val bar = nearBarrier(r, p)
        sites += at(bar?.second, bar?.let { cheb(it.second, me) } ?: 0, b(bar?.first?.team == team), (bar?.first?.let { it.hp.toDouble() / StealingCreationBarriers.maxHp(it.clazz) } ?: 0.0),
            (bar?.first?.clazz ?: 0) / 5.0)
        sites += TABLES.indices.map { k -> (storeBest(r, i, k)?.let { Kind.of(it)!!.second } ?: 0) / 5.0 }
        sites += listOf(game.barriers.values.count { it.team == team } / 10.0, game.barriers.values.count { it.team != team } / 10.0)
        val foeFam = enemyFamiliars(r, i).firstOrNull()?.second
        sites += at(foeFam?.location, foeFam?.let { cheb(it.location, me) } ?: 0, (foeFam?.let { it.skills.lifepoints.toDouble() / max(1, it.skills.maximumLifepoints) } ?: 0.0),
            (foeFam?.let { famClass(it) } ?: 0) / 5.0)
        val near = nearest(r, i)
        val slots = (0 until SLOTS).flatMap { k ->
            val j = near.getOrNull(k)
            val o = j?.let { r.players[it] }
            if (j == null || o == null) List(SLOT.size) { 0.0 }
            else listOf(1.0, b(r.team(j) != team), b(o === f), (o.location.x - me.x) / SPAN, (o.location.y - me.y) / SPAN, cheb(o.location, me) / SPAN,
                o.skills.lifepoints.toDouble() / max(1, o.skills.maximumLifepoints)) + styleCols(o) + listOf((weapon(o)?.second ?: 0) / 5.0, armour(o) / 15.0,
                b(game.teamAt(o.location) != null), b(game.inFog(o.location)), b(attacking(o, p)), b(dying(o)), carried(o) / 28.0, b(familiar(o) != null))
        }
        val builds = (0 until SLOTS).flatMap { k ->
            val j = near.getOrNull(k)
            val o = j?.let { r.players[it] }
            if (j == null || o == null) List(MATE.size) { 0.0 }
            else if (r.team(j) == team) PlayerBuilds.mate(o, styles(o)) + List(4) { 0.0 }
            else PlayerBuilds.shown(o) + List(PlayerBuilds.MATE.size - PlayerBuilds.SHOWN.size) { 0.0 } + o.properties.currentCombatLevel / 126.0 + Duel.PROTECT.map { b(o.prayer.get(it)) }
        }
        // what it wears and the spell it could cast, against its focus in view, else the nearest of the other team in view
        val foe = f?.takeIf { inGame(r, it) && !dying(it) && sees(p, it) } ?: near.firstOrNull { r.team(it) != team && !dying(r.players[it]) }?.let { r.players[it] }
        val none = 0.0 to 0
        val spell = castable(p)?.let { k -> (book(p).getSpell(k) as core.game.node.entity.combat.spell.CombatSpell).getMaximumImpact(p, p, core.game.node.entity.combat.BattleState(p, p)) }
        val own = if (foe == null) List(3) { none } else listOf(
            if (w == null || w.first == Kind.BOW) none else DuelMacro.asWorn(p, foe, 0),
            if (w?.first == Kind.BOW) DuelMacro.asWorn(p, foe, 1) else none,
            if (spell == null) none else DuelMacro.asWorn(p, foe, 2, spell))
        val teamClay = { t: Team -> r.players.filter { game.teamOf(it) == t }.sumOf { carried(it) } / 50.0 }
        return linkedMapOf("obs" to mapOf(SELF.name to g, ARENA.name to sites, OTHERS.name to slots, BUILDS.name to builds, BUILD.name to BuildView.of(p, own, freeze = false, heal = false)), "mask" to masks(r, i),
            "privileged" to listOf(teamClay(team), teamClay(if (team == Team.BLUE) Team.RED else Team.BLUE)))
    }

    fun begin(e: Episodes.Episode, p: Player): Map<String, Any?> = arrays(e, p)

    /** The game's state at this tick (once a tick, at its first player's settle): over once the game has ended. */
    private fun update(r: Round) {
        if (r.at == GameWorld.ticks) return
        r.at = GameWorld.ticks
        if (!r.game.active) r.over = true
    }

    /** A step's result (game thread). */
    fun settle(e: Episodes.Episode, p: Player?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds)
        val r = rounds[e]
        if (p == null || r == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        update(r)
        val i = r.seat(p); val team = r.team(i); val game = r.game
        // the game's own scores by seat (kept once it is over and its players are gone from its teams)
        val mine = teamScore(r, team); val theirs = teamScore(r, if (team == Team.BLUE) Team.RED else Team.BLUE)
        val lead = mine - theirs
        var reward = (lead - r.scored[i]) / PAY
        r.scored[i] = lead
        if (r.over && !e.done) reward += if (mine > theirs) 1.0 else if (mine < theirs) -1.0 else 0.0
        val truncated = !r.over && e.ticks >= r.length + 10
        e.done = r.over || truncated
        e.returned += reward
        info["success"] = r.over && mine > theirs; info["return"] = e.returned; info["score"] = game.scores[p] ?: 0; info["team_score"] = mine; info["other_score"] = theirs
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, p) + linkedMapOf("reward" to reward, "terminated" to r.over, "truncated" to truncated, "info" to info)
    }
}
