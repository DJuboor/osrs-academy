package platform.rl

import content.minigame.clanwars.ClanWarSettings
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsArena
import content.minigame.clanwars.ClanWarsVictory
import core.game.activity.ActivityManager
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.system.communication.ClanEntry
import core.game.system.communication.ClanRepository
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Clan Wars as an RL task: `clanwars`, the set's players (2 to [MAX], seats alternating the challenger's clan, south,
 * and the challenged clan, north) at war in the engine's own Clan Wars (content.minigame.clanwars.ClanWarsActivityPlugin):
 * two clans of their own, the war started as two bot leaders' is (ClanWarsSetup.accepted: the rotation's arena,
 * knock-out, the size they agreed), on [ARENA] (the rotation's first, Plateau: multi-combat over its whole field) at
 * [VICTORY] (knock-out: a death is out, to its side's viewing room; the last clan standing wins) with every seat a
 * fighter. Kits are duel_macro_mixed draws, kept whole (a war keeps every item). The war starts as the countdown's end
 * would have it (ClanWarsActivityPlugin.beginNow), every fighter at its side's start: no two minutes of waiting, so no
 * wall to fall.
 *
 * The space is the Fight Pit's over two clans: duel_macro's fight against one enemy, the side's focus, a walk in place
 * of the move (its legs kept to the arena's multi-combat field), a target head choosing the focus among the enemies in
 * view and a `clanwars` entry: the war's overlay and what this player sees, then the enemies and the clanmates in its
 * view (those its client would show: [Sight]), each nearest first (then the lower seat). A focus out of the war or out of
 * view is replaced by the nearest enemy in view still in it.
 *
 * The war is the episode of all its players: it ends for everyone when a clan has no fighter left (the war's end) or at
 * the budget. The winning clan's seats are paid +1 and the other's -1 at the war's end. A seat knocked out waits in its
 * viewing room to the war's end with every head shut but its first.
 */
object ClanWarsRl {
    const val SPACE = "clanwars"
    /** A war's budget: a knock-out war has no clock of its own. */
    const val BUDGET = 1000
    /** The most seats a war takes: twenty a side, the largest of ClanWarSettings.SIZES' numbered sizes. */
    const val MAX = 40
    const val SIDE = MAX / 2
    /** The entry's slots: every enemy (the target head's choices) and every clanmate a war holds, those in view filling them. */
    const val FOES = SIDE
    const val ALLIES = SIDE - 1
    /** The attackers column's scale. */
    const val ATTACKERS = 7.0
    /** A walk's leg toward or away from the focus, in tiles. */
    const val LEG = 16
    val ARENA = ClanWarsArena.PLATEAU
    val VICTORY = ClanWarsVictory.KNOCK_OUT
    /** The field the walk's legs stay on: the arena's multi-combat part (on the original map; a war's copy moves it). */
    val FIELD: ZoneBorders = ARENA.multi!!
    /** The field's middle (midway between the two starts), which the entry's tiles count from, and their scale. */
    val MIDDLE: Location = Location.create(2882, 5920, 0)
    const val SPAN = 32.0
    /** Where a war's players are kitted, ten a row: the arena's own map (the original the wars' copies are made from,
     *  outside the Wilderness the Challenge Hall stands in), by its south-west corner. */
    val KIT: Location = Location.create(2818, 5890, 0)

    val task = Episodes.Task("clanwars", "Clan Wars: the set's players (2 to $MAX, seats alternating the challenger's clan and the " +
        "challenged clan) at war on ${ARENA.title}, ${VICTORY.title.lowercase()}: multi-combat, a death is out, the last clan standing wins. " +
        "Kits are duel_macro_mixed draws. The war is everyone's episode: it ends at its end or at the budget; the winners' seats are paid " +
        "+1 and the losers' -1. The space is `$SPACE`.", KIT, 50, BUDGET, emptyMap(), success = { _, _ -> false }, failure = { false },
        reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, spaceName = SPACE)

    fun owns(task: Episodes.Task) = task.space == SPACE

    internal fun ready() {
        if (ActivityManager.getActivity("Clan wars") == null) ActivityManager.register(ClanWarsActivityPlugin())
    }

    /** [b]'s fixture on the hall's floor, the set's [i]th player. */
    fun fixture(b: Duel.Build, i: Int): Map<String, Any?> {
        ready()
        return b.fixture(KIT.transform(i % 10, i / 10, 0))
    }

    fun side(i: Int) = i % 2
    fun first(i: Int, n: Int) = (i + 1) % n

    /** A war: its players in seat order, how it went. */
    class War(val players: List<Player>, val eps: List<Episodes.Episode>, val war: ClanWarsActivityPlugin) {
        /** the order each seat was knocked out in (-1 while it fights) */
        val out = IntArray(players.size) { -1 }
        var outs = 0
        /** each side's fighters as the war last stood (its end's: ClanWarsActivityPlugin.standing) */
        val standing = IntArray(2)
        val paid = BooleanArray(players.size)
        var at = -1
        val over get() = war.ended
        fun seat(p: Player) = players.indexOf(p)
        /** the war's copy of the original map's [l] and back */
        val base: Location get() = war.box(ARENA.copy).let { Location.create(it.southWestX, it.southWestY, 0) }
        fun here(l: Location): Location = l.transform(base.x - ARENA.copy.southWestX, base.y - ARENA.copy.southWestY, 0)
        /** [l] on the original map: a tile of the war's copy moved back, any other as it is (a fixture's) */
        fun orig(l: Location): Location = if (war.box(ARENA.copy).insideBorder(l)) l.transform(ARENA.copy.southWestX - base.x, ARENA.copy.southWestY - base.y, 0) else l
    }
    private val wars = java.util.WeakHashMap<Episodes.Episode, War>()
    fun war(e: Episodes.Episode): War? = wars[e]

    private var clans = 0
    private const val OWNER = "rl-clanwars-"

    /** Starts a war of [players] (game thread, their fixtures on, each episode's side made with its [first] focus): two
     *  clans of the seats' sides, the war as two bot leaders start one at [players]' size, every seat a fighter, the
     *  battle begun. */
    fun start(players: List<Player>, eps: List<Episodes.Episode>) {
        ready()
        val n = clans++
        val cs = (0..1).map { s -> ClanRepository(OWNER + "$n-$s").also { it.name = "Clan ${n * 2 + s}"; ClanRepository.getClans()[it.owner] = it } }
        for ((i, p) in players.withIndex()) {
            p.communication.clan = cs[side(i)]
            cs[side(i)].enter(p)
            p.settings.setRunToggled(true)
            Sight.watch(p)
        }
        val keep = ClanWarsActivityPlugin.countdownSeconds
        ClanWarsActivityPlugin.countdownSeconds = 0
        try {
            Rolls.with(players[0]) {
                players[0].setAttribute(ClanWarsActivityPlugin.SETTINGS, ClanWarSettings(ARENA, VICTORY, (players.size + 1) / 2))
                try { ActivityManager.start(players[0], "Clan wars", false, players[1]) } finally { players[0].removeAttribute(ClanWarsActivityPlugin.SETTINGS) }
                val war = cs[0].clanWar as ClanWarsActivityPlugin
                for (p in players.drop(2)) war.join(p)
                war.beginNow()
                val w = War(players, eps, war)
                for (e in eps) wars[e] = w
            }
        } finally {
            ClanWarsActivityPlugin.countdownSeconds = keep
        }
    }

    /** A player put back before its next war: a war still going ends (a draw) and its clan lets it go. */
    fun clear(p: Player) {
        Sight.forget(p)
        val c = p.communication.clan?.takeIf { it.owner.startsWith(OWNER) } ?: return
        (c.clanWar as? ClanWarsActivityPlugin)?.takeIf { !it.ended }?.finish(null, 2, 2)
        c.players.remove(ClanEntry(p))
        if (c.players.isEmpty()) ClanRepository.getClans().remove(c.owner)
        p.communication.clan = null
    }

    // ---- the space ----

    val GLOBAL = listOf("fighting", "dying", "allies_left", "foes_left", "own_kills", "their_kills", "time_left", "x", "y", "attackers", "focus_seen",
        "allies_on_focus")
    val SLOT = listOf("present", "focus", "dx", "dy", "distance", "hitpoints", "protect_melee", "protect_missiles", "protect_magic",
        "weapon_melee", "weapon_ranged", "weapon_magic", "attacking_me", "attacking_focus", "dying", "frozen", "combat", "attacked")
    val CW_COLS = GLOBAL + (0 until FOES).flatMap { k -> SLOT.map { "foe${k}_$it" } } + (0 until ALLIES).flatMap { k -> SLOT.map { "ally${k}_$it" } }
    internal val ENTRY = Duel.Entry("clanwars", CW_COLS.size, "the war as this player sees it: still fighting (not knocked out), in its death; the " +
        "overlay's numbers: its clan's and the enemy's fighters left / $SIDE, its clan's and the enemy's kills / $SIDE; the budget's ticks left / " +
        "$BUDGET, its tile from the field's middle / ${SPAN.toInt()}, the enemies in view attacking it / ${ATTACKERS.toInt()}, its focus fighting and " +
        "in view, its clanmates in view attacking its focus / $SIDE; then the enemies ($FOES slots) and the clanmates ($ALLIES) still fighting in " +
        "its view, those its client would show within 15 tiles (each nearest first, then the lower seat; the rest zero): there is one, this " +
        "player's focus, its dx, dy and distance / ${SPAN.toInt()}, hitpoints fraction, protect from melee, missiles, magic on, its weapon's style " +
        "(melee, ranged, magic), attacking this player, attacking this player's focus, in its death, frozen, combat level / 126, the players in view " +
        "attacking it / $SIDE", CW_COLS)
    private val MATE = PlayerBuilds.MATE + "can_freeze"
    internal val PLAYERS = PlayerBuilds.entry("clanwars", (0 until FOES).flatMap { k -> PlayerBuilds.SHOWN.map { "foe${k}_$it" } } +
        (0 until ALLIES).flatMap { k -> MATE.map { "ally${k}_$it" } }, mates = true, more = "can_freeze: a clanmate could cast a freeze now (the spell, its level and runes). ")
    val HEADS = linkedMapOf("attack" to 4, "melee" to 6, "mage" to 3, "potion" to 7, "food" to 2, "karambwan" to 2, "prayer" to 5, "walk" to 12, "target" to 1 + FOES)
    private val OBS get() = DuelMacro.observation() + ENTRY + PLAYERS + DuelMacro.BUILD
    val sizes: Pair<Int, Int> get() = (OBS.sumOf { it.n } + Duel.PRIVILEGED.n) to HEADS.values.sum()
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)

    fun contract(): Map<String, Any?> {
        val macro = DuelMacro.contract()
        return linkedMapOf(
            "observation" to DuelMacro.rows(OBS),
            "privileged" to macro["privileged"],
            "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
                "dependencies" to DuelMacro.DEPENDENCIES.filterKeys { it != "farcast" && it != "move" }.mapValues { (h, opts) -> opts.filterKeys { it < HEADS[h]!! }.entries.associate { (k, req) -> k.toString() to req.mapValues { (_, l) -> l.map { listOf(it.first, it.second) } } } },
                "doc" to "act is one integer per head. attack, melee, mage, potion, food, karambwan and prayer are duel_macro's, against the focus. " +
                    "walk: 1-8 two tiles north, north-east, east, south-east, south, south-west, west, north-west; 9 toward the focus, 10 to the " +
                    "field's middle, 11 away from the focus (a leg of at most $LEG tiles, kept to the field); a walk breaks off an attack. target: 0 " +
                    "keep the focus, k the clanwars entry's enemy k - 1 as the focus from this step's clicks on. Masks close what the game would refuse."),
            "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })
    }

    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(Duel.PRIVILEGED.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun dying(p: Player) = DeathTask.isDead(p) || p.skills.lifepoints <= 0
    /** Whether [p] is one of the war's fighters (not knocked out), the war not over. */
    fun fighting(w: War, p: Player) = !w.over && p in w.war.fighters[side(w.seat(p))]
    /** Whether [p] can act this step: fighting on the war's map, not dying. */
    private fun live(w: War, p: Player) = fighting(w, p) && !dying(p) && w.war.box(ARENA.copy).insideBorder(p.location)
    private fun attacking(o: Player, v: Player?) = v != null && o.properties.combatPulse.let { it.isAttacking && it.getVictim() === v }

    private fun sees(p: Player, o: Player?) = Sight.sees(p, o)

    /** The fighters of side [s] in seat [i]'s view other than itself, nearest first (then the lower seat), at most [k]. */
    fun nearest(w: War, i: Int, s: Int, k: Int): List<Int> {
        val me = w.players[i].location
        return w.players.indices.filter { it != i && side(it) == s && fighting(w, w.players[it]) && sees(w.players[i], w.players[it]) }
            .sortedWith(compareBy<Int> { cheb(w.players[it].location, me) }.thenBy { it }).take(k)
    }

    /** A leg toward ([sign] 1) or away from (-1) [o], at most [LEG] tiles, kept to the field. */
    private fun leg(w: War, p: Player, o: Location, sign: Int): Location {
        val dx = (o.x - p.location.x) * sign; val dy = (o.y - p.location.y) * sign
        val d = max(abs(dx), abs(dy))
        val to = if (d <= LEG) p.location.transform(dx, dy, 0) else p.location.transform((dx * LEG.toDouble() / d).roundToInt(), (dy * LEG.toDouble() / d).roundToInt(), 0)
        return field(w, to)
    }
    /** [l] moved onto the field (the war's copy of [FIELD]). */
    private fun field(w: War, l: Location): Location {
        val f = w.war.box(FIELD)
        return Location.create(l.x.coerceIn(f.southWestX, f.northEastX), l.y.coerceIn(f.southWestY, f.northEastY), l.z)
    }

    private fun refocus(w: War, p: Player, s: Duel.Side, o: Player) {
        if (Duel.partner(p) !== o) Duel.refocus(p, s, o, w.eps[w.seat(o)].build!!)
    }

    fun masks(w: War, p: Player, ds: Duel.Side): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        if (!fighting(w, p)) return HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } }
        val live = live(w, p)
        val seen = sees(p, Duel.partner(p)) // an attack and a leg at the focus need it in view
        val m = DuelMacro.masks(p, ds)
        val out = linkedMapOf<String, List<Int>>()
        for (h in listOf("attack", "melee", "mage", "potion", "food", "karambwan", "prayer")) {
            val open = live && (seen || h !in listOf("attack", "melee", "mage"))
            out[h] = if (open) m[h]!!.take(HEADS[h]!!) else List(HEADS[h]!!) { if (it == 0) 1 else 0 }
        }
        if (live && seen) { val a = out["attack"]!!.toMutableList(); a[0] = 1; out["attack"] = a }
        val walk = live && Duel.frozen(p) == 0
        out["walk"] = listOf(1) + (1..11).map { i(walk && (seen || (it != 9 && it != 11))) }
        val me = w.seat(p)
        val foes = nearest(w, me, 1 - side(me), FOES)
        out["target"] = listOf(1) + (0 until FOES).map { k -> i(live && foes.getOrNull(k)?.let { !dying(w.players[it]) } == true) }
        return out
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, ds: Duel.Side, e: Episodes.Episode, act: List<Int>): String {
        val w = wars[e] ?: return "no war"
        if (!live(w, p)) return "waiting"
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        val t = head("target")
        if (t in 1..FOES) {
            val me = w.seat(p)
            nearest(w, me, 1 - side(me), FOES).getOrNull(t - 1)?.let { w.players[it] }?.takeIf { !dying(it) }?.let { refocus(w, p, ds, it); did.add("focus ${w.seat(it)}") }
        }
        val o = Duel.partner(p)!!
        val seen = sees(p, o)
        val wk = head("walk")
        val to = when {
            Duel.frozen(p) > 0 -> null
            wk in 1..8 -> DIRS[wk - 1].let { (dx, dy) -> field(w, p.location.transform(dx, dy, 0)) }
            wk == 9 && seen -> leg(w, p, o.location, 1)
            wk == 10 -> leg(w, p, w.here(MIDDLE), 1)
            wk == 11 && seen -> leg(w, p, o.location, -1)
            else -> null
        }
        val macro = DuelMacro.HEADS.keys.map { k -> if (k == "move" || k == "farcast" || (!seen && k in listOf("attack", "melee", "mage"))) 0 else head(k) }
        did.add(DuelMacro.act(a, p, ds, macro, walk = to))
        return did.joinToString(", ")
    }

    // ---- what it sees, what it pays ----

    private fun slot(w: War, j: Int?, p: Player, f: Player?): List<Double> {
        val o = j?.let { w.players[it] } ?: return List(SLOT.size) { 0.0 }
        val attacked = w.players.count { it !== o && fighting(w, it) && (it === p || sees(p, it)) && attacking(it, o) }
        return listOf(1.0, b(o === f), (o.location.x - p.location.x) / SPAN, (o.location.y - p.location.y) / SPAN, cheb(o.location, p.location) / SPAN,
            o.skills.lifepoints.toDouble() / max(1, o.skills.maximumLifepoints)) + Duel.PROTECT.map { b(o.prayer.get(it)) } + Duel.style(o) +
            listOf(b(attacking(o, p)), b(attacking(o, f)), b(dying(o)), b(Duel.frozen(o) > 0), o.properties.currentCombatLevel / 126.0, attacked / SIDE.toDouble())
    }

    fun arrays(e: Episodes.Episode, p: Player, ds: Duel.Side, stepTicks: Int): Map<String, Any?> {
        val w = wars[e] ?: return waiting()
        if (!fighting(w, p)) return waiting()
        val me = w.seat(p); val f = Duel.partner(p); val s = side(me)
        val seen = sees(p, f)
        // the overlay's numbers (varcs 261-264): each clan's fighters left, each clan's kills
        val mine = w.players.indices.filter { side(it) == s && fighting(w, w.players[it]) }
        val theirs = w.players.indices.filter { side(it) != s && fighting(w, w.players[it]) }
        val at = w.orig(p.location)
        // what its view shows: the enemies attacking it, its focus, its clanmates on its focus
        val inView = { j: Int -> sees(p, w.players[j]) }
        val g = listOf(1.0, b(dying(p)), mine.size / SIDE.toDouble(), theirs.size / SIDE.toDouble(), w.war.kills[s] / SIDE.toDouble(), w.war.kills[1 - s] / SIDE.toDouble(),
            (BUDGET - e.ticks).coerceAtLeast(0) / BUDGET.toDouble(), (at.x - MIDDLE.x) / SPAN, (at.y - MIDDLE.y) / SPAN,
            theirs.count { inView(it) && attacking(w.players[it], p) } / ATTACKERS, b(f != null && fighting(w, f) && seen),
            if (seen) mine.count { it != me && inView(it) && attacking(w.players[it], f) } / SIDE.toDouble() else 0.0)
        val foes = nearest(w, me, 1 - s, FOES); val allies = nearest(w, me, s, ALLIES)
        val slots = (0 until FOES).flatMap { slot(w, foes.getOrNull(it), p, f) } + (0 until ALLIES).flatMap { slot(w, allies.getOrNull(it), p, f) }
        val obs = DuelMacro.observe0(p, ds, e, stepTicks)
        if (!seen) { // the focus out of this player's view: its opponent and fight entries and what it ate, drank and switched read as none
            obs["opponent"] = List(obs["opponent"]!!.size) { 0.0 }
            obs["fight"] = List(obs["fight"]!!.size) { 0.0 }
            obs["events"] = obs["events"]!!.mapIndexed { k, x -> if (k in 2..4) 0.0 else x }
        }
        obs[ENTRY.name] = g + slots
        obs[PLAYERS.name] = (0 until FOES).flatMap { k -> foes.getOrNull(k)?.let { PlayerBuilds.shown(w.players[it]) } ?: List(PlayerBuilds.SHOWN.size) { 0.0 } } +
            (0 until ALLIES).flatMap { k -> allies.getOrNull(k)?.let { DuelMacro.mate(w.players[it], w.eps[it].build!!) } ?: List(MATE.size) { 0.0 } }
        obs[DuelMacro.BUILD.name] = DuelMacro.build(p, ds, f.takeIf { seen })
        return linkedMapOf("obs" to obs, "mask" to masks(w, p, ds), "privileged" to Duel.privileged(p, ds))
    }

    fun begin(e: Episodes.Episode, p: Player, ds: Duel.Side): Map<String, Any?> = arrays(e, p, ds, 0)

    /** The war at this tick (once a tick, at its first player's settle): who is out and in what order, each side's
     *  fighters, a focus out of the war or in its death replaced by the nearest enemy still in it (ties to the lower seat). */
    private fun update(w: War) {
        if (w.at == GameWorld.ticks) return
        w.at = GameWorld.ticks
        val gone = w.players.indices.filter { w.out[it] < 0 && w.players[it] in w.war.knockedOut }
        for (i in gone) w.out[i] = w.outs
        w.outs += gone.size
        if (w.over) { w.war.standing.copyInto(w.standing); return }
        for (s in 0..1) w.standing[s] = w.war.fighters[s].size
        for ((i, p) in w.players.withIndex()) {
            if (!fighting(w, p)) continue
            val f = Duel.partner(p)
            if (f != null && fighting(w, f) && !dying(f) && sees(p, f)) continue
            w.players.indices.filter { side(it) != side(i) && fighting(w, w.players[it]) && !dying(w.players[it]) && sees(p, w.players[it]) }
                .minWithOrNull(compareBy<Int> { cheb(w.players[it].location, p.location) }.thenBy { it })
                ?.let { refocus(w, p, w.eps[i].side!!, w.players[it]) }
        }
    }

    /** A step's result (game thread). */
    fun settle(e: Episodes.Episode, p: Player?, ds: Duel.Side?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds)
        val w = wars[e]
        if (p == null || w == null || ds == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        update(w)
        Duel.watch(p, ds, dealt, taken)
        val i = w.seat(p); val s = side(i)
        val winner = w.war.winner
        var reward = 0.0
        if (w.over && !w.paid[i]) {
            reward = if (winner == null) 0.0 else if (winner == s) 1.0 else -1.0
            w.paid[i] = true
        }
        val truncated = !w.over && e.ticks >= e.task.budget
        e.done = w.over || truncated
        e.returned += reward
        info["success"] = w.over && winner == s; info["return"] = e.returned; info["out"] = w.out[i]; info["died"] = w.out[i] >= 0
        info["standing"] = listOf(w.standing[s], w.standing[1 - s]); info["kills"] = listOf(w.war.kills[s], w.war.kills[1 - s])
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, p, ds, stepTicks) +
            linkedMapOf("reward" to reward, "terminated" to w.over, "truncated" to truncated, "info" to info)
    }
}
