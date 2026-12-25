package platform.live

import content.minigame.duel.DuelSession
import core.api.TickListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tool
import platform.agent.ToolError
import platform.rl.Duel
import platform.rl.Seat
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Duel Tournaments: the Ladder's matches played as timed brackets in the tournament lobby under the Duel Arena (on a
 * world with world.ladder: Express and the dev world). content.minigame.duel.Tournament is the lobby itself (the ladder
 * down, the registrars, the rules boards and the overlay); these are its rules.
 *
 * As 2009 had them (the Duel Tournaments update of 20 November 2007 and the rework of 20 October 2009): five
 * registrars, each a band of tournament rank ([CAPS]: 1999, 2499, 2999, 3499, none); a rank that a loss never takes
 * below the last multiple of 500 it rose past (Ladder.MILESTONE); an entry fee into a pot that pays first and second,
 * second 20% of the fees ([FIRST]: first the other 80%); and a tournament's rules fixed for its bracket and shown on its
 * registrar's board. Here a tournament rank is the Ladder's live rating on the bracket's ladder plus Ladder.RANK_OFFSET,
 * every entrant is a Ladder version (a person's, made at the registrar, or one an AI registered with ladder_enter), and
 * each match is a Ladder match ([Ladder.bracketMatch]), rated as any: the same rating, entrants and versions.
 *
 * Each registrar holds a bracket every [PERIOD_MS], the five staggered ([startOf]); [format] sets its ladder (duel-kits
 * in one kit for the whole bracket, or a bring-your-own-kit bracket) and its size (8 or 16; one that fills before its
 * start doubles, to [MAX_SIZE], each entrant paying the fee of the size it registers at). At its start the entrants
 * in the world are seeded by rank, and empty seats go to house entrants ([house]): the latest RL release (the model
 * anchor, Ladder.MODEL, played by the seat server as its anytime matches are) and the Bench's duel bots (Ladder.benchBots,
 * played by rs_rl.ladderbots through ladder_step) at one priority, by rating on the bracket's ladder; then the scripted
 * anchor's characters, then byes. With no entrant a bracket runs as the house's own, one at a time: every model's bot
 * that is free (the RL release and the Bench's) in the smallest bracket that seats them all, the best ranked taking its
 * byes and no seat the scripted anchor's, when they fill half of it ([MODELS_TO_RUN]). A bracket takes a number only when
 * it counts: one somebody entered, or one of the house's own with a bot in it that has sat in fewer than [PLACEMENT]
 * numbered brackets (a new model's first few, with the whole field in them). The rest are exhibitions, played and rated
 * the same and unnumbered, of which the replays' list keeps the latest (LeagueReplays.EXHIBITIONS). A house entrant pays nothing and wins nothing, and while still in its bracket the
 * Ladder's queue holds it for its rounds ([holds]); two anchors meeting fight it out as any pair, each side played as it
 * plays a person, and unrated (Ladder.close); a Bench bot's rounds are rated as any. Both
 * sides of a round are set down in the lobby after its duel ([respawn]), the winner to play on and the loser to wait for
 * the next, not in the arena's hospital where a plain duel's go. A match that ends
 * with no result goes to the side that dealt more damage, then the higher seed (2009's judge after three minutes, the
 * Duel Tournament Changes of 29 November 2007); a side not in the world, or not free within [WAIT_TICKS], gives a
 * walkover.
 *
 * The pot is coins and every coin is accounted for: a fee leaves the backpack when its entrant registers and goes into
 * the bracket's pot; when the bracket ends the pot is owed to the two best-placed paying entrants (all of it to one
 * when only one paid); a withdrawal before the start, an entrant not in the world at it, and every bracket a restart
 * cut off owe their fees back. What is owed ([owed], kept in data/logs/live/tournaments.json) is paid into the
 * backpack whenever its character is in the world and not in a duel or a kit (a kit's backpack goes when the kit does).
 * A payout is written to the file as an intent before its coins go in ([intend]), its mark ([PAID]) goes into the
 * character's own save with the coins, written at once ([land]), and the intent leaves the file only once that save is
 * on disk; an intent still in the file at the start was cut off by a stop, and is owed again unless the character's save
 * holds its mark ([settle]): paid once, whichever save a stop beat.
 */
object Tournaments {
    /** The registrars' rank caps, Registrar 1 to 5 (the fifth has none). */
    val CAPS = listOf(1999, 2499, 2999, 3499, null)
    /** Registrar 1 to 5 and the Head Registrar, as this cache holds them. */
    val REGISTRARS = intArrayOf(6506, 6507, 6508, 6509, 6536)
    const val HEAD = 6520
    /** A 64-seat tournament's fee by registrar; a bracket's is its share by seats ([fee]). 2009: the fifth registrar's,
     *  "up to 1 million coins for a 64 player tournament"; the others' are not recorded, and go down by registrar. */
    val FEES = listOf(10_000L, 50_000L, 100_000L, 500_000L, 1_000_000L)
    /** First place's share of the pot, in percent; second takes the rest (2009's rework: 20% of the fees). */
    const val FIRST = 80
    /** A registrar's brackets start this far apart; the five are staggered across it. */
    const val PERIOD_MS = 15 * 60_000L
    /** The share of a bracket's seats the models' bots (the RL release and the Bench's) must fill for it to run with no
     *  entrant: half (4 of 8). */
    const val MODELS_TO_RUN = 0.5
    /** Ticks a match's side may take to be free before it gives a walkover. */
    const val WAIT_TICKS = 100
    /** The kits a duel-kits bracket is fought in. */
    val KITS = listOf("pure", "tribrid", "nh", "main")
    /** The Ladder's bring-your-own-kit bracket (Ladder.BRACKETS, the Bench's) of each registrar's own-kit tournaments:
     *  <1M for Registrars 1 and 2, then one each. */
    private val BRACKETS = Ladder.BRACKETS.keys.toList().let { k -> listOf(k[0]) + k }

    /** The tournament lobby (inside its walls), where a character registers. */
    val LOBBY = ZoneBorders(3216, 5075, 3249, 5108)

    /** The time now (tests set it). */
    @Volatile internal var clock: () -> Long = { System.currentTimeMillis() }

    /** The registrar (1-5) whose band holds [rank]. */
    fun registrar(rank: Int): Int = CAPS.indexOfFirst { it == null || rank <= it } + 1

    /** Registrar [r]'s band, as said: "up to 1999", "2000-2499", "3500 and up". */
    fun band(r: Int): String = when (r) { 1 -> "up to ${CAPS[0]}"; 5 -> "${CAPS[3]!! + 1} and up"; else -> "${CAPS[r - 2]!! + 1}-${CAPS[r - 1]}" }

    /** Registrar [r]'s fee for a bracket of [size] seats. */
    fun fee(r: Int, size: Int): Long = FEES[r - 1] * size / 64

    /** A bracket's seats at most: 2009's tournaments were up to 64 players. */
    const val MAX_SIZE = 64

    /** What a bracket is fought as: its ladder, its seats (doubled as it fills: [register]) and, for duel-kits, its kit. */
    class Format(val ladder: String, var size: Int, val kit: String?) {
        fun about(): String = if (kit != null) "Duel kits: ${Ladder.kitName(kit)} for everyone" else "Your own kit: ${Ladder.bracketName(ladder)}"
        /** Its short name: "Tribrid kits", or an own-kit bracket's tab ("<10M"). */
        fun short(): String = if (kit != null) "${Ladder.kitName(kit)} kits" else Ladder.tab(ladder)
    }

    /** Registrar [r]'s [n]th bracket's format: duel-kits of 8, duel-kits of 16, then a bring-your-own-kit bracket of 8. */
    fun format(r: Int, n: Long): Format {
        val turn = (n / 3).toInt()
        return when (Math.floorMod(n, 3L).toInt()) {
            0 -> Format(Ladder.KITS, 8, KITS[Math.floorMod(turn + r, KITS.size)])
            1 -> Format(Ladder.KITS, 16, KITS[Math.floorMod(turn + r + 2, KITS.size)])
            else -> Format("${Ladder.BYOK}/${BRACKETS[r - 1]}", 8, null)
        }
    }

    fun startOf(r: Int, n: Long): Long = n * PERIOD_MS + (r - 1) * (PERIOD_MS / 5)
    /** Registrar [r]'s first bracket starting after [now]. */
    fun slotAfter(r: Int, now: Long): Long = Math.floorDiv(now - startOf(r, 0), PERIOD_MS) + 1

    /** One seat: who sits in it (a version's id or an anchor's), the character playing it, its rank at the start, the
     *  fee it paid (0 for the house) and, on a bring-your-own-kit bracket, its sealed kit and that kit's worth. */
    class Place(val character: String, val entrant: String, val rank: Int, val fee: Long, val kit: Duel.Build?, val worth: Long?) {
        val house get() = fee == 0L
        fun name() = if (house) Ladder.name(entrant) else character
    }

    class Bracket(val registrar: Int, val n: Long, val start: Long, val format: Format) {
        val id get() = "r$registrar-$n"
        /** its number among the tournaments played, from its start (0 before) */
        var no = 0
        /** the fee at its size now (each entrant keeps the fee it paid: Place.fee) */
        val fee get() = fee(registrar, format.size)
        /** registered, by character */
        val entries = LinkedHashMap<String, Place>()
        var pot = 0L
        var state = "open"
        /** the seats at the start, best rank first (null: a bye) */
        var seeds: List<Place?> = emptyList()
        /** this round's seats in bracket order, two a match; and who goes through from each pair */
        var alive: List<Place?> = emptyList()
        var through: Array<Place?> = emptyArray()
        var decided: BooleanArray = BooleanArray(0)
        var round = 0
        /** a seat's character -> the round it went out in */
        val out = HashMap<String, Int>()
        val matches = HashMap<Int, Ladder.Match>()
        val since = HashMap<Int, Int>()
        /** each decided pair: its round, its sides, who went through and how */
        val log = ArrayList<Map<String, Any?>>()
        var placed: List<Place> = emptyList()
        val paid = LinkedHashMap<String, Long>()
        var ended = 0L
    }

    private val open = HashMap<Int, Bracket>()
    private val running = ArrayList<Bracket>()
    private val history = ArrayList<Map<String, Any?>>()
    /** The finished brackets kept ([KEEP]), readable from any thread. */
    @Volatile private var past: List<Map<String, Any?>> = emptyList()
    private const val KEEP = 50
    /** the numbered tournaments played so far: the next one's number is one more */
    private var played = 0
    /** the numbered brackets each house entrant has sat in */
    private val counted = HashMap<String, Int>()
    /** A house entrant's first numbered brackets: while a bot in one of the house's own has sat in fewer, it counts. */
    const val PLACEMENT = 3
    /** The count's series: a file of another starts from tournament #1 with no bracket behind it (what is owed stays). */
    const val SERIES = 2
    /** coins the registrars owe, by character */
    private val owed = HashMap<String, Long>()
    /** fees taken and coins paid out since the world started (the audit's books) */
    @Volatile internal var taken = 0L
    @Volatile internal var paidOut = 0L

    @Volatile internal var file = File("data/logs/live/tournaments.json")
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "tournaments").apply { isDaemon = true } }

    /** A payout under way: its id ([PAID] in the character's save once its coins are there), its coins, and once they
     *  are in the backpack the character's save that holds them ([land]). */
    private class Payout(val id: Long, val n: Long, val saved: java.util.concurrent.Future<*>? = null)
    /** The character's save written now, done once it is on disk (tests hold it back). */
    @Volatile internal var characterSave: (Player) -> java.util.concurrent.Future<*>? = { core.game.node.entity.player.info.login.PlayerSaver(it).saveLater() }
    /** payouts written and not yet known to have landed, by character */
    private val paying = HashMap<String, Payout>()
    private var lastId = 0L
    private var saves = 0L
    private var written = 0L
    private val writing = Any()

    init { load() }

    /** Registrar [r]'s next bracket, made when first asked. On the game thread. */
    fun next(r: Int): Bracket = open.getOrPut(r) { slotAfter(r, clock()).let { n -> Bracket(r, n, startOf(r, n), format(r, n)) } }

    /** The bracket [character] is registered for or playing in, if any. */
    fun of(character: String): Bracket? = Live.key(character).let { c -> (open.values + running).firstOrNull { c in it.entries } }

    /** [p] registers [e] with registrar [r] (its next bracket), in [kit] on a bring-your-own-kit bracket (sealed, with its
     *  worth): the fee leaves the backpack into the pot. Why not: a [ToolError]. On the game thread. */
    fun register(p: Player, e: Ladder.Entrant, r: Int, kit: Pair<Duel.Build, Long>? = null): Bracket {
        if (!Ladder.on) throw ToolError("Duel Tournaments are held on Express, not on this world")
        if (r !in 1..5) throw ToolError("a registrar is 1 to 5")
        val c = Live.key(p)
        if (!LOBBY.insideBorder(p.location)) throw ToolError("register in the tournament lobby: down the ladder at 3366,3268 in the Duel Arena's hospital (travel_to 3232,5090)")
        of(c)?.let { throw ToolError("you are registered with Registrar ${it.registrar} already") }
        if (Ladder.matchOf(c) != null || Seat.seated(p) || p.getExtension<DuelSession>(DuelSession::class.java) != null) throw ToolError("finish your duel first")
        val b = next(r)
        val rank = Ladder.rankOf(b.format.ladder, e.id)
        if (registrar(rank) != r) throw ToolError("your tournament rank on ${b.format.ladder} is $rank: Registrar ${registrar(rank)} takes it (Registrar $r takes ${band(r)})")
        if (!Ladder.mayPlay(b.format.ladder, e)) throw ToolError("${e.name} has played ${Ladder.MAX_VERSIONS} versions on ${b.format.ladder} this season")
        // a full bracket doubles for the next entrant, up to [MAX_SIZE]
        val size = if (b.entries.size < b.format.size) b.format.size else b.format.size * 2
        if (size > MAX_SIZE) throw ToolError("Registrar $r's tournament is full: the next one starts after it")
        if ((kit != null) != (b.format.kit == null)) throw ToolError(if (kit == null) "kit: this tournament is fought in your own kit, sealed (${Ladder.bracketName(b.format.ladder)})" else "kit: this tournament hands out its kit")
        val fee = fee(r, size)
        if (!p.inventory.remove(Item(Items.COINS_995, fee.toInt()))) throw ToolError("the entry fee is ${"%,d".format(fee)} coins, carried")
        b.format.size = size
        b.entries[c] = Place(c, e.id, rank, fee, kit?.first, kit?.second)
        b.pot += fee; taken += fee
        Ladder.leave(c)
        save()
        return b
    }

    /** [p] withdraws before its bracket starts: its fee is owed back and paid. On the game thread. */
    fun withdraw(p: Player): Long {
        val c = Live.key(p)
        val b = open.values.firstOrNull { c in it.entries } ?: throw ToolError(if (of(c) != null) "your tournament has started" else "you are not registered")
        val s = b.entries.remove(c)!!
        b.pot -= s.fee
        owe(c, s.fee)
        save()
        pay(p)
        return s.fee
    }

    private fun owe(c: String, n: Long) { if (n > 0) owed.merge(c, n, Long::plus) }

    /** What the registrars owe [character]. */
    fun owing(character: String): Long = owed[Live.key(character)] ?: 0L

    /** Pays [p] what it is owed, as much as its backpack holds, unless it is in a duel or a kit. On the game thread. */
    fun pay(p: Player) {
        if (!settle(p)) return
        val c = Live.key(p)
        val due = owed[c] ?: return
        if (!p.isActive || Seat.seated(p) || p.getExtension<DuelSession>(DuelSession::class.java) != null) return
        val n = minOf(due, p.inventory.getMaximumAdd(Item(Items.COINS_995, Int.MAX_VALUE)).toLong(), Int.MAX_VALUE.toLong())
        if (n <= 0) return
        land(p, intend(c, n), n)
    }

    /** The latest payout whose coins went into the character's backpack, saved with it. */
    const val PAID = "/save:tournament:paid"

    /** [n] of [character]'s debt becomes a payout, written to the file before any coin moves; its id. */
    internal fun intend(character: String, n: Long): Long {
        val c = Live.key(character)
        val due = owed[c] ?: 0L
        if (due - n > 0) owed[c] = due - n else owed.remove(c)
        val id = maxOf(System.currentTimeMillis(), lastId + 1).also { lastId = it }
        paying[c] = Payout(id, n)
        save(now = true)
        return id
    }

    /** Payout [id]'s [n] coins go into [p]'s backpack with its mark, in one save of the character written now. Its intent
     *  stays in the file until that save is on disk ([settle]): a stop before it owes the coins again. */
    internal fun land(p: Player, id: Long, n: Long) {
        val c = Live.key(p)
        if (!p.inventory.add(Item(Items.COINS_995, n.toInt()))) { paying.remove(c); owe(c, n); save(); return }
        p.setAttribute(PAID, id)
        paidOut += n
        EconomyWatch.passed(p, Items.COINS_995, n) // the entrants' fees
        paying[c] = Payout(id, n, characterSave(p) ?: java.util.concurrent.CompletableFuture.completedFuture(Unit))
        save()
        p.sendMessage("The registrars pay you ${"%,d".format(n)} coins.")
    }

    /** [p]'s payout under way: one that landed leaves the file once the character's save holding it is on disk; one a
     *  stop cut off (read from the file at the start) is landed if the save holds its mark, else owed again. False
     *  while a landed one's save is still being written: no next payout until it is. */
    private fun settle(p: Player): Boolean {
        val c = Live.key(p)
        val x = paying[c] ?: return true
        if (x.saved != null && !x.saved.isDone) return false
        paying.remove(c)
        if (x.saved == null && ((p.getAttribute<Any?>(PAID, null) as? Number)?.toLong() ?: 0L) < x.id) owe(c, x.n)
        save()
        return true
    }

    // ---- the brackets (game thread) ----

    private var lastPay = 0

    fun tick() {
        if (!Ladder.on) return
        val now = clock()
        for (r in 1..5) {
            val b = next(r)
            if (now < b.start) continue
            open.remove(r)
            begin(b)
            next(r)
        }
        for (b in running.toList()) step(b)
        snapshot = made()
        if (GameWorld.ticks - lastPay >= 5) {
            lastPay = GameWorld.ticks
            for (c in (owed.keys + paying.keys).toList()) Repository.getPlayerByName(c)?.let { pay(it) }
            for (p in Repository.players) if (p != null && p.isActive && p.interfaceManager.overlay?.id == content.minigame.duel.Tournament.OVERLAY) content.minigame.duel.Tournament.overlay(p)
        }
    }

    /** The seats [b]'s entrants leave empty, filled by the house: the latest RL release (one seat, one of the model
     *  anchor's bodies, while the seat server answers and seats one more) and the Bench's duel bots (rs_rl.ladderbots:
     *  each one a model's, in the world and playing the bracket's ladder, in its own kit sealed there, else the anchor
     *  kit), at one priority, the best rated on the bracket's ladder first; then the scripted anchor's first characters
     *  (on a bring-your-own-kit bracket in its frozen kit there, as the RL release), each anchor's body brought into the
     *  world for its match ([ready]). */
    internal fun house(b: Bracket, n: Int): List<Place> {
        if (n <= 0 || !Ladder.anchoring) return emptyList()
        val ladder = b.format.ladder
        fun place(c: String, id: String, kit: Pair<Duel.Build, Long>? = null) = Place(c, id, Ladder.rankOf(ladder, id), 0, kit?.first, kit?.second)
        val kit = if (b.format.kit == null) Ladder.anchorKit(ladder) else null
        val rl = if (!Ladder.modelOpen() || (b.format.kit == null && kit == null)) emptyList()
            else listOfNotNull(Ladder.ANCHORS.first { it.id == Ladder.MODEL }.bodies().firstOrNull { Ladder.matchOf(it) == null && !holds(it) }?.let { place(it, Ladder.MODEL, kit) })
        // one seat at a time: a bot still in another running bracket is held there
        val bench = Ladder.benchBots().filter { (c, x) -> ladder in x.kits && Repository.getPlayerByName(c)?.isActive == true && !holds(c) }.mapNotNull { (c, x) ->
            if (b.format.kit != null) place(c, x.entrant) else (x.kits[ladder] ?: Ladder.anchorKit(ladder))?.let { place(c, x.entrant, it) }
        }
        val out = (rl + bench).sortedByDescending { it.rank }.toMutableList()
        if (b.format.kit != null || kit != null) Ladder.ANCHORS.first { it.id == Ladder.SCRIPTED }.characters.filter { Ladder.matchOf(it) == null }
            .forEach { ch -> out += place(ch, Ladder.SCRIPTED, kit) }
        return out.take(n)
    }

    /** Whether [character] sits in a running bracket as a house entrant still in it: the Ladder's queue holds it for its
     *  next round rather than pair it in a match of its own. */
    fun holds(character: String): Boolean = Live.key(character).let { c ->
        running.any { b -> c !in b.out && b.seeds.any { it != null && it.house && it.character == c } }
    }

    /** [b] starts: entrants not in the world are owed their fees back, the rest seeded with the house, round 1 drawn.
     *  With no entrant it runs as the house's own while no other such bracket does: every model's bot that is free (the
     *  RL release and the Bench's) in the smallest bracket that seats them all, when they fill at least half of it
     *  ([MODELS_TO_RUN]); else it is skipped. It takes a number when it counts ([PLACEMENT]). */
    private fun begin(b: Bracket) {
        for ((c, s) in b.entries.toList()) if (Repository.getPlayerByName(c)?.isActive != true) { b.entries.remove(c); b.pot -= s.fee; owe(c, s.fee) }
        val own = b.entries.isEmpty()
        if (own && running.any { it.entries.isEmpty() }) { save(); return }
        val house = if (own) house(b, MAX_SIZE).filter { it.entrant != Ladder.SCRIPTED }.also { b.format.size = maxOf(8, Integer.highestOneBit(maxOf(1, 2 * it.size - 1))) }
            else house(b, b.format.size - b.entries.size)
        if (own && house.size < b.format.size * MODELS_TO_RUN) { save(); return }
        val seats = (b.entries.values + house).sortedByDescending { it.rank }
        b.seeds = seats + List(b.format.size - seats.size) { null }
        b.alive = order(b.format.size).map { b.seeds[it - 1] }
        val models = house.map { it.entrant }.filter { it != Ladder.SCRIPTED }
        b.state = "running"; b.round = 1; b.no = if (!own || models.any { (counted[it] ?: 0) < PLACEMENT }) ++played else 0
        if (b.no > 0) for (e in models) counted.merge(e, 1, Int::plus)
        newRound(b)
        running += b
        for (s in b.entries.values) Repository.getPlayerByName(s.character)?.sendMessage(
            "Registrar ${b.registrar}'s tournament begins: ${b.format.about()}, ${seats.size} entrants. Your first match starts when your opponent is free.")
        save()
    }

    /** Seeds in bracket order for [size] seats: 1 meets [size], and the top two can meet only in the final. */
    fun order(size: Int): List<Int> {
        var o = listOf(1)
        while (o.size < size) { val n = o.size * 2; o = o.flatMap { listOf(it, n + 1 - it) } }
        return o
    }

    private fun newRound(b: Bracket) {
        b.through = arrayOfNulls(b.alive.size / 2); b.decided = BooleanArray(b.alive.size / 2)
        b.matches.clear(); b.since.clear()
    }

    private fun online(s: Place): Player? = Repository.getPlayerByName(s.character)?.takeIf { it.isActive }

    /** Whether [s]'s character can start a match now. An open interface (the last round's victory screen) does not
     *  hold it back: the match closes it as a Ladder match does. */
    private fun ready(s: Place): Boolean {
        // an anchor's body (the scripted one's, the RL release's) is in the world only for its match: called in when its pair is due
        if (s.house && !Ladder.bench(s.entrant) && !Ladder.summon(s.character, "tournament")) return false
        val p = online(s) ?: return false
        return Ladder.free(p) && Ladder.mayTake(p) && Ladder.matchOf(s.character) == null
    }

    private fun step(b: Bracket) {
        for (i in b.through.indices) {
            if (b.decided[i] || i in b.matches) continue
            val x = b.alive[2 * i]; val y = b.alive[2 * i + 1]
            if (x == null || y == null) { decide(b, i, x ?: y, "a bye"); continue }
            val gone = listOf(x, y).filter { !it.house && online(it) == null }
            if (gone.size == 2) { decide(b, i, seed(b, x, y), "neither was in the world: the higher seed goes through"); continue }
            if (gone.size == 1) { decide(b, i, if (gone[0] === x) y else x, "a walkover: ${gone[0].name()} was not in the world"); continue }
            if (ready(x) && ready(y)) {
                if (start(b, i, x, y)) continue
            }
            val waited = GameWorld.ticks - b.since.getOrPut(i) { GameWorld.ticks }
            if (waited < WAIT_TICKS) continue
            val late = listOf(x, y).filter { !ready(it) }
            when (late.size) {
                1 -> decide(b, i, if (late[0] === x) y else x, "a walkover: ${late[0].name()} was not free to fight")
                else -> decide(b, i, seed(b, x, y), "neither was free to fight: the higher seed goes through")
            }
        }
        if (b.decided.all { it }) {
            if (b.through.size == 1) return finish(b)
            b.alive = b.through.toList(); b.round++
            newRound(b)
            save()
        }
    }

    /** The better seed of [x] and [y]. */
    private fun seed(b: Bracket, x: Place, y: Place): Place = if (b.seeds.indexOf(y) < b.seeds.indexOf(x)) y else x

    /** [x] against [y] as a Ladder match: in the bracket's kit on duel-kits, each one's own sealed kit else. False when it
     *  could not start. */
    private fun start(b: Bracket, i: Int, x: Place, y: Place): Boolean {
        val kit = b.format.kit?.let { Duel.kit(it) }
        fun side(s: Place) = Ladder.Side(s.entrant, s.character, kit ?: s.kit!!, if (kit != null) null else s.worth)
        return try {
            b.matches[i] = Ladder.bracketMatch(b.format.ladder, side(x), side(y)) { m -> result(b, i, x, y, m) }
            LeagueReplays.tournament(b.matches[i]!!.id, b.id, b.no, if (b.alive.size == 2) "final" else "round ${b.round}", i, b.format.size)
            true
        } catch (e: Exception) {
            System.err.println("tournament ${b.id}: a match did not start: ${e.message}")
            false
        }
    }

    /** [b]'s match [i] of [x] and [y] is over: its winner goes through; with none, the side that dealt more damage, then
     *  the higher seed. */
    private fun result(b: Bracket, i: Int, x: Place, y: Place, m: Ladder.Match) {
        if (b.decided.getOrNull(i) != false || b.matches[i] !== m) return
        val w = listOf(x, y).firstOrNull { it.character == m.won }
        val replay = m.fight?.takeIf { it["replay"] == true }?.get("id")?.toString()
        if (w != null) return decide(b, i, w, "won", replay)
        val gone = listOf(x, y).filter { !it.house && online(it) == null }
        if (gone.size == 1) return decide(b, i, if (gone[0] === x) y else x, "a walkover: ${gone[0].name()} left the world", replay)
        @Suppress("UNCHECKED_CAST") val hits = (m.fight?.get("hits") as? List<Map<String, Any?>>).orEmpty()
        fun dealt(s: Place) = hits.filter { it["who"] == s.character }.sumOf { (it["d"] as? Number)?.toInt() ?: 0 }
        val dx = dealt(x); val dy = dealt(y)
        if (dx != dy) decide(b, i, if (dx > dy) x else y, "no result (${m.unrated ?: "a draw"}): more damage dealt, $dx to $dy", replay)
        else decide(b, i, seed(b, x, y), "no result (${m.unrated ?: "a draw"}): the higher seed goes through", replay)
    }

    /** [b]'s pair [i] decided: [w] goes through, [how], and its duel's [replay] where one was kept. */
    private fun decide(b: Bracket, i: Int, w: Place?, how: String, replay: String? = null) {
        b.through[i] = w; b.decided[i] = true
        val x = b.alive[2 * i]; val y = b.alive[2 * i + 1]
        listOfNotNull(x, y).filter { it !== w }.forEach { b.out[it.character] = b.round }
        b.log += linkedMapOf("round" to b.round, "slot" to i, "a" to x?.name(), "b" to y?.name(), "through" to w?.name(), "how" to how, "replay" to replay)
        for (s in listOfNotNull(x, y)) if (!s.house) online(s)?.sendMessage(
            if (s === w) "Tournament: you go through to ${if (b.through.size == 1) "win it" else "the next round"} ($how)." else "Tournament: you are out in round ${b.round} ($how).")
    }

    /** [b] is over: placed, and its pot owed to its two best-placed paying entrants. */
    private fun finish(b: Bracket) {
        val winner = b.through[0]
        val all = b.seeds.filterNotNull()
        val runnerUp = all.firstOrNull { it !== winner && b.out[it.character] == b.round }
        b.placed = listOfNotNull(winner, runnerUp) + all.filter { it !== winner && it !== runnerUp }
            .sortedWith(compareBy({ -(b.out[it.character] ?: 0) }, { b.seeds.indexOf(it) }))
        val paying = b.placed.filter { !it.house }
        val first = if (paying.size >= 2) b.pot * FIRST / 100 else b.pot
        listOf(paying.getOrNull(0) to first, paying.getOrNull(1) to b.pot - first).forEach { (s, n) ->
            if (s != null && n > 0) { owe(s.character, n); b.paid[s.character] = n }
        }
        b.pot = 0; b.state = "done"; b.ended = clock()
        running.remove(b)
        history += view(b); while (history.size > KEEP) history.removeAt(0)
        past = history.toList()
        for (s in b.entries.values) online(s)?.let { p ->
            p.sendMessage("Registrar ${b.registrar}'s tournament is over: ${winner?.name() ?: "nobody"} wins" + (b.paid[s.character]?.let { ", and you take ${"%,d".format(it)} coins" } ?: "") + ".")
            pay(p)
        }
        save()
    }

    /** Where a tournament round's sides are set down after its duel, winner and loser (content.minigame.duel.DuelArea):
     *  the lobby; null for anyone not in a round, who goes to the arena's hospital. */
    fun respawn(p: Player): Location? = if (Ladder.matchOf(p.username)?.then != null) content.minigame.duel.Tournament.LOBBY_LANDING else null

    // ---- views ----

    private fun seatView(s: Place): Map<String, Any?> = linkedMapOf("name" to s.name(), "entrant" to s.entrant, "rank" to s.rank, "house" to s.house)

    fun view(b: Bracket, now: Long = clock()): Map<String, Any?> = linkedMapOf("id" to b.id, "no" to b.no.takeIf { it > 0 }, "registrar" to b.registrar, "band" to band(b.registrar),
        "state" to b.state, "starts_at" to b.start, "starts_in_s" to ((b.start - now) / 1000).coerceAtLeast(0), "ladder" to b.format.ladder,
        "kit" to b.format.kit, "about" to b.format.about(), "format" to b.format.short(), "size" to b.format.size, "fee" to b.fee, "pot" to b.pot,
        "prizes" to listOf(FIRST, 100 - FIRST), "registered" to b.entries.size,
        "entrants" to b.entries.values.map { seatView(it) }, "round" to b.round.takeIf { b.state != "open" },
        "seeds" to b.seeds.takeIf { it.isNotEmpty() }?.map { it?.let(::seatView) },
        "matches" to b.log.toList(), "placed" to b.placed.map { it.name() }.ifEmpty { null }, "winner" to b.placed.firstOrNull()?.entrant, "paid" to b.paid.toMap().ifEmpty { null },
        "ended" to b.ended.takeIf { it > 0 })

    /** /api/ladder's tournaments: each registrar's next bracket, those running, the latest finished, and the rules that
     *  rank them; made on the game thread each tick, read from any. */
    fun view(): Map<String, Any?> = snapshot ?: made()

    @Volatile private var snapshot: Map<String, Any?>? = null

    /** Bracket [id] as [view] gives it, running or among the last [KEEP] finished; null when neither holds it. */
    @Suppress("UNCHECKED_CAST")
    fun find(id: String): Map<String, Any?>? = (view()["running"] as? List<Map<String, Any?>>).orEmpty().firstOrNull { it["id"] == id }
        ?: past.lastOrNull { it["id"] == id }

    private fun made(): Map<String, Any?> =
        linkedMapOf("schedule" to (1..5).map { open[it]?.let { b -> view(b) } ?: slotAfter(it, clock()).let { n -> view(Bracket(it, n, startOf(it, n), format(it, n))) } },
            "running" to running.map { view(it) }, "recent" to history.takeLast(10).reversed(),
            "rules" to linkedMapOf("rank" to "the live rating on the bracket's ladder + ${Ladder.RANK_OFFSET}", "milestone" to Ladder.MILESTONE,
                "registrars" to (1..5).map { linkedMapOf("registrar" to it, "band" to band(it), "fee_64" to FEES[it - 1]) },
                "prizes" to "first $FIRST% of the fees, second ${100 - FIRST}%", "period_s" to PERIOD_MS / 1000))

    /** Where [character] stands: its rank and registrar, its bracket, its Ladder match, what it is owed, the schedule. */
    fun state(character: String, e: Ladder.Entrant?): Map<String, Any?> {
        val c = Live.key(character)
        val b = of(c)
        return linkedMapOf("you" to e?.let { en -> linkedMapOf("entrant" to en.id, "ranks" to Ladder.ladders().associateWith { l ->
                Ladder.rankOf(l, en.id).let { r -> linkedMapOf("rank" to r, "registrar" to registrar(r), "milestone" to Ladder.milestone(l, en.id)) } }) },
            "registered" to b?.let { view(it) }, "match" to Ladder.state(c)["match"], "owed" to owing(c),
            "schedule" to (1..5).map { view(next(it)) })
    }

    // ---- the file ----

    private fun entriesJson(b: Bracket) = b.entries.values.map { mapOf("character" to it.character, "fee" to it.fee) }

    /** The file as things stand, written by the saver thread, or [now] on this one (a payout's intent); a save made
     *  before one already written is dropped, so a late one never puts an older state back. */
    private fun save(now: Boolean = false) {
        val body = JSONValue.toJSONString(mapOf("owed" to HashMap(owed), "history" to history.toList(), "played" to played, "counted" to HashMap(counted), "series" to SERIES,
            "unfinished" to (open.values + running).map { mapOf("id" to it.id, "entries" to entriesJson(it)) },
            "paying" to paying.mapValues { (_, x) -> mapOf("id" to x.id, "n" to x.n) }))
        val n = ++saves
        if (now) write(body, n) else saver.execute { write(body, n) }
    }

    private fun write(body: String, n: Long) = synchronized(writing) {
        if (n <= written) return@synchronized
        try {
            file.parentFile.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            java.io.FileOutputStream(tmp).use { it.write(body.toByteArray()); it.fd.sync() }
            tmp.renameTo(file)
            written = n
        } catch (e: Exception) { e.printStackTrace() }
    }

    /** The file read at start: what is owed, the latest brackets, every fee a bracket the world stopped in held, owed
     *  back, and the payouts a stop cut off, settled when their characters are next in the world ([settle]). */
    @Suppress("UNCHECKED_CAST")
    private fun load() {
        try {
            if (!file.isFile) return
            val d = JSONValue.parse(file.readText()) as Map<String, Any?>
            (d["owed"] as? Map<String, Number>)?.forEach { (c, n) -> owe(c, n.toLong()) }
            val counts = (d["series"] as? Number)?.toInt() == SERIES
            // a bracket a lobby champion sat in is dropped: champions are no Ladder entrants
            (d["history"] as? List<Map<String, Any?>>)?.takeIf { counts }?.let { h -> history.addAll(h.filter { t ->
                (t["seeds"] as? List<Map<String, Any?>?>).orEmpty().none { Ladder.champion(it?.get("entrant")?.toString() ?: "") } }.takeLast(KEEP)) }
            past = history.toList()
            played = (d["played"] as? Number)?.toInt()?.takeIf { counts } ?: 0
            (d["counted"] as? Map<String, Number>)?.takeIf { counts }?.forEach { (e, n) -> counted[e] = n.toInt() }
            (d["unfinished"] as? List<Map<String, Any?>>)?.forEach { b -> (b["entries"] as? List<Map<String, Any?>>)?.forEach { owe(it["character"].toString(), (it["fee"] as Number).toLong()) } }
            (d["paying"] as? Map<String, Map<String, Number>>)?.forEach { (c, x) -> paying[c] = Payout(x["id"]!!.toLong(), x["n"]!!.toLong()); lastId = maxOf(lastId, x["id"]!!.toLong()) }
        } catch (e: Exception) { e.printStackTrace() }
    }

    /** Everything forgotten (tests): the brackets, the debts and the books. */
    internal fun clear() { open.clear(); running.clear(); history.clear(); owed.clear(); paying.clear(); taken = 0; paidOut = 0; played = 0; counted.clear(); snapshot = null; past = emptyList() }

    /** Every fee now in a pot (the audit: taken = paid out + owed + in pots). */
    internal fun inPots(): Long = (open.values + running).sumOf { it.pot }
    internal fun owedTotal(): Long = owed.values.sum()

    // ---- the tool ----

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(10, TimeUnit.SECONDS)
    private fun s(d: String) = mapOf("type" to "string", "description" to d)

    val tools: List<Tool> = listOf(
        Tool("tournament", "Duel Tournaments in the lobby under the Duel Arena (Express): timed brackets of the Ladder's rated matches (8 or 16 seats, doubled as one fills before its start, up to $MAX_SIZE), a registrar's every ${PERIOD_MS / 60_000} minutes. With no other argument: your tournament rank on each ladder (the Ladder's live rating + ${Ladder.RANK_OFFSET}; a loss never takes it below the last multiple of ${Ladder.MILESTONE} it rose past) and so your registrar (1: up to 1999, 2: 2000-2499, 3: 2500-2999, 4: 3000-3499, 5: 3500 and up), each registrar's next bracket (its start, ladder, kit, size, fee and pot), your bracket (its seeds and every match so far), your current match and the coins you are owed. `register` (1-5, your rank's registrar) enters `entrant` (one of your account's, ladder_enter; its latest version unless `version` says) in that registrar's next bracket, standing in the lobby (down the ladder at 3366,3268, travel_to 3232,5090) with the entry fee in your backpack; a bring-your-own-kit bracket takes `kit` as ladder_queue does. `withdraw`: out before the start, the fee back. Each round is a Ladder match: fight it with ${Ladder.STEP} (a bot or policy), your tools (a live model) or the game client. Empty seats go to the latest RL release and the Bench's duel bots (the best rated first), then the scripted anchor, who pay and win nothing (a bracket nobody entered runs with them alone when the RL release and Bench bots fill half its seats); first takes $FIRST% of the fees and second ${100 - FIRST}%, paid into your backpack.",
            mapOf("player" to s("your character"), "register" to mapOf("type" to "integer", "description" to "the registrar, 1-5, whose next bracket you enter"),
                "entrant" to s("your entrant's name (ladder_enter); default: you at the client"), "version" to mapOf("type" to "integer", "description" to "which version (default its latest)"),
                "kit" to s("a bring-your-own-kit bracket's kit, as Build::text writes it"), "withdraw" to mapOf("type" to "boolean", "description" to "leave your bracket before it starts")),
            listOf("player")) { args ->
            if (!Ladder.on) throw ToolError("the Ladder's tournaments are played on Express, not on this world")
            val who = args["player"].toString()
            val e = args["entrant"]?.toString()?.let { Ladder.mine(who, it, (args["version"] as? Number)?.toInt()) }
                ?: if (args["register"] != null) Ladder.person(who) else Ladder.personOf(who)
            val r = (args["register"] as? Number)?.toInt() ?: args["register"]?.toString()?.toIntOrNull()
            val ladder = r?.let { game { next(it.coerceIn(1, 5)).format } }
            val sealed = if (ladder != null && ladder.kit == null) Ladder.seal(args["kit"]?.toString() ?: throw ToolError("kit: this bracket is fought in your own kit, as Build::text writes it"), ladder.ladder) else null
            game {
                val p = Repository.getPlayerByName(Live.key(who))?.takeIf { it.isActive } ?: throw ToolError("your character is not in the world: call login", "not_logged_in")
                if (args["withdraw"] == true) withdraw(p)
                if (r != null) register(p, e!!, r, sealed)
                state(who, e)
            }
        },
    )
}

/** The tournaments' tick: brackets started, played and paid. */
class TournamentTicker : TickListener {
    override fun tick() { Tournaments.tick() }
}
