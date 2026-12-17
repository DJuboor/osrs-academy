package platform.rl

import content.area.tzhaar.TzhaarFightPitsPlugin
import core.game.activity.ActivityManager
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Location
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The TzHaar Fight Pit as an RL task: `pit`, a free-for-all of the set's players (2 to [MAX]) in the
 * engine's own pit (content.area.tzhaar.TzhaarFightPitsPlugin: multi-combat, a safe death, the round won by the last
 * one standing, the champion's skull and Tokkul). Kits are duel_macro_mixed draws, kept whole (the pit has no carry
 * rule). The round starts as the plugin's does (each player to one of the pit's spawn areas, getZoneDestination), with
 * the fight already called ("FIGHT!"): no minute of waiting.
 *
 * The space is duel_macro's fight against one of the others, the side's focus (Duel.partner, the opponent its rows,
 * masks and clicks are about), with a walk in place of the move as Bounty's, a target head that chooses the focus, and
 * a `pit` entry that sees every other player. A focus that leaves the round is replaced by the nearest one still in it.
 *
 * The round is the episode of all its players: it ends for everyone when one is left (the plugin's victor) or at the
 * budget. A death is out once its death sequence is over (the plugin takes the player out of the round then); it pays
 * its place, -1 + 2k / (n - 1) for the k players out before it, and the victor +1 (zero-sum, 1 to 2 apart as a duel's).
 * A player out waits in the lobby to the round's end with every head shut but its first. [BUDGET] ends the round
 * before the plugin's fifth minute, its first wave of TzHaar (the waves, and the hurt after them, are not reached).
 */
object Pit {
    const val SPACE = "pit"
    const val BUDGET = 400
    /** The most players a round takes here, and so the pit entry's slots for the others. */
    const val MAX = 8
    const val SLOTS = MAX - 1
    /** A walk's leg toward or away from the focus, in tiles. */
    const val LEG = 16
    /** The pit's middle (TzhaarFightPitsPlugin.WAR_ZONE's), which the pit entry's tiles count from. */
    val MIDDLE: Location = Location.create(2394, 5144, 0)
    const val SPAN = 26.0
    /** Where a round's players are kitted: outside the door (FightPitsBots' spawn area), a row of five a line. */
    val OUTSIDE: Location = Location.create(2397, 5178, 0)

    val task = Episodes.Task("pit", "The TzHaar Fight Pit: a free-for-all of the set's players (2 to $MAX) in the engine's pit, multi-combat " +
        "and safe, the round won by the last one standing. Kits are duel_macro_mixed draws. The round is everyone's episode: it ends when " +
        "one is left or at the budget; a death pays its place (-1 + 2k / (n - 1), k the players out before it) once its death is over, " +
        "the victor +1. The space is `$SPACE`.", OUTSIDE, 50, BUDGET, emptyMap(), success = { _, _ -> false }, failure = { false },
        reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, spaceName = SPACE)

    fun owns(task: Episodes.Task) = task.space == SPACE

    internal fun ready() {
        if (ActivityManager.getActivity("fight pits") == null) ActivityManager.register(TzhaarFightPitsPlugin())
    }

    /** [b]'s fixture for the round outside the pit's door, the set's [i]th player. */
    fun fixture(b: Duel.Build, i: Int): Map<String, Any?> {
        ready()
        return b.fixture(OUTSIDE.transform(i % 5, i / 5, 0))
    }

    /** A round: its players in seat order, how it went. */
    class Round(val players: List<Player>, val eps: List<Episodes.Episode>) {
        /** each seat's place (the players out before it), -1 while in the round; the victor's is n - 1 */
        val place = IntArray(players.size) { -1 }
        /** each seat's place paid */
        val paid = BooleanArray(players.size)
        var out = 0
        var at = -1
        var over = false
        fun seat(p: Player) = players.indexOf(p)
    }
    private val rounds = java.util.WeakHashMap<Episodes.Episode, Round>()
    fun round(e: Episodes.Episode): Round? = rounds[e]

    /** The seat whose player a round's seat [i] starts focused on (Env makes each side with it as the partner). */
    fun first(i: Int, n: Int) = (i + 1) % n

    /** Starts a round of [players] (game thread, their fixtures on, each episode's side made with its [first] focus):
     *  into the pit. */
    fun start(players: List<Player>, eps: List<Episodes.Episode>) {
        ready()
        val r = Round(players, eps)
        for ((i, p) in players.withIndex()) {
            p.setAttribute("fight_pits", true)
            p.setAttribute(ATTR, true)
            p.settings.setRunToggled(true)
            rounds[eps[i]] = r
        }
        Rolls.with(players[0]) { TzhaarFightPitsPlugin.academyRound(players) }
    }

    /** A set's player, apart from the pit's own "fight_pits" (which a person in the pit has too). */
    private const val ATTR = "rl:pit"

    /** The people other than [names] in the pit's round (a bot is the world's crowd), or a set's whose episode [live]
     *  says stands: a set left without its logout landing yet is no one's. */
    fun others(names: List<String>, live: (String) -> Boolean): List<String> =
        TzhaarFightPitsPlugin.fighters().filter { !it.isArtificial }.map { it to it.username.lowercase().replace(' ', '_') }
            .filter { (p, n) -> n !in names && (live(n) || p.getAttribute(ATTR, false) != true) }.map { it.second }

    /** A player put back before its next round: out of the pit's lists (leave), its attributes gone. */
    fun clear(p: Player) {
        p.removeAttribute("fight_pits")
        p.removeAttribute(ATTR)
    }

    // ---- a live round's seat ----

    /**
     * A person's character in the pit's own round, handed to the policy by its own AI (platform.agent.Fights,
     * Seats.playPerson): its rows in this space and its acts through [act], in its own gear as it stands, from "FIGHT!"
     * to its death or the round's end. The round it sees is itself and up to [SLOTS] others, the task's most: the round's
     * players in the order they came in, each keeping its slot while the seat lasts; in a round of more than [MAX] a
     * slot whose player is out goes to one not held yet. Its focus out of the round is replaced by the nearest one in
     * it, as [update] keeps a set's. A live round has no budget (the row's time left starts again at [BUDGET]) and its
     * later minutes bring the TzHaar waves, which the space does not see.
     */
    class Live(val p: Player) : Seats.Play {
        override val space = SPACE
        private val fight = Seats.Fight(p, task)
        private val others = ArrayList<Player>()
        private val eps = HashMap<Player, Episodes.Episode>()
        private var round: Round? = null

        private fun roster(): Round {
            var changed = round == null
            for (o in TzhaarFightPitsPlugin.battle()) if (o !== p && o !in others) {
                val k = if (others.size < SLOTS) others.size else others.indexOfFirst { !inRound(it) }
                if (k < 0) continue
                if (k == others.size) others.add(o) else others[k] = o
                changed = true
            }
            if (changed) round = Round(listOf(p) + others, listOf(fight.e) + others.map { o ->
                eps.getOrPut(o) { Episodes.Episode(o.username, task, 0L, 1.0, null).also { it.build = Duel.read(o) } } }).also { rounds[fight.e] = it }
            return round!!
        }

        override fun row(): Map<String, Any?>? {
            if (!inRound(p) || !TzhaarFightPitsPlugin.fighting()) return null
            val r = roster()
            fight.step()
            val f = Duel.partner(p)
            if (f == null || !inRound(f) || dying(f)) r.players.filter { it !== p && inRound(it) && !dying(it) }
                .minWithOrNull(compareBy<Player> { cheb(it.location, p.location) }.thenBy { r.seat(it) })?.let { fight.focus(it, r.eps[r.seat(it)].build!!) }
            val side = fight.side ?: return waiting()
            return arrays(fight.e, p, side, 1)
        }

        override fun act(a: Agent, act: List<Int>): String = fight.side?.let { Pit.act(a, p, it, fight.e, act) } ?: "nobody to fight"

        override fun release() = fight.release()
    }

    // ---- the space ----

    val GLOBAL = listOf("in_round", "dying", "foes_left", "time_left", "x", "y", "attackers", "focus_in_round")
    val SLOT = listOf("present", "in_round", "focus", "dx", "dy", "distance", "hitpoints", "protect_melee", "protect_missiles", "protect_magic",
        "weapon_melee", "weapon_ranged", "weapon_magic", "attacking_me", "attacking_focus", "dying", "frozen", "combat")
    val PIT_COLS = GLOBAL + (0 until SLOTS).flatMap { k -> SLOT.map { "foe${k}_$it" } }
    internal val PIT = Duel.Entry("pit", PIT_COLS.size, "the round as this player sees it: in the round, in its death, the others in the round / $SLOTS, " +
        "the budget's ticks left / $BUDGET, its tile from the pit's middle / ${SPAN.toInt()}, the others attacking it / $SLOTS, its focus in the round; " +
        "then each other player (slot k the kth other seat in seat order): there is one, in the round, this player's focus, its dx, dy and distance / " +
        "${SPAN.toInt()}, hitpoints fraction, protect from melee, missiles, magic on, its weapon's style (melee, ranged, magic), attacking this player, " +
        "attacking this player's focus, in its death, frozen, combat level / 126", PIT_COLS)
    internal val PLAYERS = PlayerBuilds.entry("pit", (0 until SLOTS).flatMap { k -> PlayerBuilds.SHOWN.map { "foe${k}_$it" } }, mates = false)
    val HEADS = linkedMapOf("attack" to 4, "melee" to 6, "mage" to 3, "potion" to 7, "food" to 2, "karambwan" to 2, "prayer" to 5, "walk" to 12, "target" to 1 + SLOTS)
    private val OBS get() = DuelMacro.observation() + PIT + PLAYERS + DuelMacro.BUILD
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
                    "pit's middle, 11 away from the focus (a leg of at most $LEG tiles); a walk breaks off an attack. target: 0 keep the focus, k the " +
                    "pit entry's slot k - 1 (another player in the round) as the focus from this step's clicks on. Masks close what the game would refuse."),
            "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })
    }

    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(Duel.PRIVILEGED.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun dying(p: Player) = DeathTask.isDead(p) || p.skills.lifepoints <= 0
    fun inRound(p: Player) = TzhaarFightPitsPlugin.inBattle(p)
    /** The pit's floor (the plugin's WAR_ZONE): a round's player acts once its start has landed it there. */
    val WAR = core.game.world.map.zone.ZoneBorders(2368, 5120, 2420, 5168)
    /** Whether [p] can act this step: in the round and on the pit's floor, not dying, the round not over. */
    private fun live(r: Round, p: Player) = !r.over && inRound(p) && !dying(p) && WAR.insideBorder(p.location)
    /** Seat [i]'s slot k: the kth other seat. */
    fun other(i: Int, k: Int) = if (k < i) k else k + 1
    private fun attacking(o: Player, v: Player?) = v != null && o.properties.combatPulse.let { it.isAttacking && it.getVictim() === v }

    /** A leg toward ([sign] 1) or away from (-1) [o], at most [LEG] tiles. */
    private fun leg(p: Player, o: Location, sign: Int): Location {
        val dx = (o.x - p.location.x) * sign; val dy = (o.y - p.location.y) * sign
        val d = max(abs(dx), abs(dy))
        if (d <= LEG) return p.location.transform(dx, dy, 0)
        return p.location.transform((dx * LEG.toDouble() / d).roundToInt(), (dy * LEG.toDouble() / d).roundToInt(), 0)
    }

    /** [p]'s focus from now on (game thread). */
    private fun refocus(r: Round, p: Player, s: Duel.Side, o: Player) {
        if (Duel.partner(p) !== o) Duel.refocus(p, s, o, r.eps[r.seat(o)].build!!)
    }

    fun masks(r: Round, p: Player, ds: Duel.Side): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        if (!inRound(p)) return HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } }
        val live = live(r, p)
        val m = DuelMacro.masks(p, ds)
        val out = linkedMapOf<String, List<Int>>()
        for (h in listOf("attack", "melee", "mage", "potion", "food", "karambwan", "prayer")) out[h] = if (live) m[h]!!.take(HEADS[h]!!) else List(HEADS[h]!!) { if (it == 0) 1 else 0 }
        if (live) { val a = out["attack"]!!.toMutableList(); a[0] = 1; out["attack"] = a }
        val walk = live && Duel.frozen(p) == 0
        out["walk"] = listOf(1) + List(11) { i(walk) }
        val me = r.seat(p)
        out["target"] = listOf(1) + (0 until SLOTS).map { k -> val j = other(me, k); i(live && j < r.players.size && r.players[j].let { inRound(it) && !dying(it) }) }
        return out
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, ds: Duel.Side, e: Episodes.Episode, act: List<Int>): String {
        val r = rounds[e] ?: return "no round"
        if (!live(r, p)) return "waiting"
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        val t = head("target")
        if (t in 1..SLOTS) {
            val j = other(r.seat(p), t - 1)
            r.players.getOrNull(j)?.takeIf { inRound(it) && !dying(it) }?.let { refocus(r, p, ds, it); did.add("focus $j") }
        }
        val o = Duel.partner(p)!!
        val w = head("walk")
        val to = when {
            Duel.frozen(p) > 0 -> null
            w in 1..8 -> DIRS[w - 1].let { (dx, dy) -> p.location.transform(dx, dy, 0) }
            w == 9 -> leg(p, o.location, 1)
            w == 10 -> leg(p, MIDDLE, 1)
            w == 11 -> leg(p, o.location, -1)
            else -> null
        }
        val macro = DuelMacro.HEADS.keys.map { k -> if (k == "move" || k == "farcast") 0 else head(k) }
        did.add(DuelMacro.act(a, p, ds, macro, walk = to))
        return did.joinToString(", ")
    }

    // ---- what it sees, what it pays ----

    fun arrays(e: Episodes.Episode, p: Player, ds: Duel.Side, stepTicks: Int): Map<String, Any?> {
        val r = rounds[e] ?: return waiting()
        if (!inRound(p)) return waiting()
        val me = r.seat(p); val f = Duel.partner(p)
        val others = r.players.filter { it !== p }
        val g = listOf(b(inRound(p)), b(dying(p)), others.count { inRound(it) } / SLOTS.toDouble(), (BUDGET - e.ticks).coerceAtLeast(0) / BUDGET.toDouble(),
            (p.location.x - MIDDLE.x) / SPAN, (p.location.y - MIDDLE.y) / SPAN, others.count { inRound(it) && attacking(it, p) } / SLOTS.toDouble(),
            b(f != null && inRound(f)))
        val slots = (0 until SLOTS).flatMap { k ->
            val o = r.players.getOrNull(other(me, k))
            if (o == null || !inRound(o)) listOf(b(o != null)) + List(SLOT.size - 1) { 0.0 }
            else listOf(1.0, 1.0, b(o === f), (o.location.x - p.location.x) / SPAN, (o.location.y - p.location.y) / SPAN, cheb(o.location, p.location) / SPAN,
                o.skills.lifepoints.toDouble() / max(1, o.skills.maximumLifepoints)) + Duel.PROTECT.map { b(o.prayer.get(it)) } + Duel.style(o) +
                listOf(b(attacking(o, p)), b(attacking(o, f)), b(dying(o)), b(Duel.frozen(o) > 0), o.properties.currentCombatLevel / 126.0)
        }
        val builds = (0 until SLOTS).flatMap { k -> r.players.getOrNull(other(me, k))?.takeIf { inRound(it) }?.let { PlayerBuilds.shown(it) } ?: List(PlayerBuilds.SHOWN.size) { 0.0 } }
        return linkedMapOf("obs" to DuelMacro.observe0(p, ds, e, stepTicks) + (PIT.name to g + slots) + (PLAYERS.name to builds) + (DuelMacro.BUILD.name to DuelMacro.build(p, ds, f)),
            "mask" to masks(r, p, ds), "privileged" to Duel.privileged(p, ds))
    }

    fun begin(e: Episodes.Episode, p: Player, ds: Duel.Side): Map<String, Any?> = arrays(e, p, ds, 0)

    /** The round's state at this tick (once a tick, at its first player's settle): who is out, each one's place, a focus
     *  out of the round replaced by the nearest one in it, whether the round is over. */
    private fun update(r: Round) {
        if (r.at == GameWorld.ticks) return
        r.at = GameWorld.ticks
        val n = r.players.size
        val gone = r.players.indices.filter { r.place[it] < 0 && !inRound(r.players[it]) }
        for (i in gone) r.place[i] = r.out
        r.out += gone.size
        val left = r.players.indices.filter { r.place[it] < 0 }
        if (left.size <= 1) { left.forEach { r.place[it] = n - 1 }; r.over = true }
        if (r.over) return
        for ((i, p) in r.players.withIndex()) {
            if (!inRound(p)) continue
            val f = Duel.partner(p)
            if (f != null && inRound(f) && !dying(f)) continue
            r.players.filter { it !== p && inRound(it) && !dying(it) }.minWithOrNull(compareBy<Player> { cheb(it.location, p.location) }.thenBy { r.seat(it) })
                ?.let { refocus(r, p, r.eps[i].side!!, it) }
        }
    }

    /** A step's result (game thread). */
    fun settle(e: Episodes.Episode, p: Player?, ds: Duel.Side?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds)
        val r = rounds[e]
        if (p == null || r == null || ds == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        update(r)
        Duel.watch(p, ds, dealt, taken)
        val i = r.seat(p); val n = r.players.size
        var reward = 0.0
        if (r.place[i] >= 0 && !r.paid[i]) {
            reward = if (r.place[i] == n - 1) 1.0 else -1.0 + 2.0 * r.place[i] / (n - 1)
            r.paid[i] = true
        }
        val truncated = !r.over && e.ticks >= e.task.budget
        e.done = r.over || truncated
        e.returned += reward
        info["success"] = r.place[i] == n - 1; info["return"] = e.returned; info["place"] = r.place[i]; info["died"] = r.place[i] in 0 until n - 1
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, p, ds, stepTicks) +
            linkedMapOf("reward" to reward, "terminated" to r.over, "truncated" to truncated, "info" to info)
    }
}
