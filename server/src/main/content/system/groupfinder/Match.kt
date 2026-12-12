package content.system.groupfinder

import content.system.groupfinder.GroupFinder.Kind
import core.game.node.entity.player.Player
import platform.live.Live
import platform.live.Ratings
import platform.rl.Duel
import platform.rl.Env
import platform.rl.Gallery

/**
 * The Duels tab: matchmaking for the champions' kits (no duel options window).
 * Find match looks for a person searching the same kit within [RANGE] of your rating first (or, while you are a
 * Novice, another Novice), then, once your people-first time is over and RL agents are ticked, the champion of that kit
 * whose rating is nearest yours (a Novice's: the Novice tier). The match shows in the member panel; Fight goes straight
 * into the kit duel: a champion's through Env.matched (the challenge's "Its kit" path), two people's in the kit's build
 * on both sides (Seat), under its rules.
 *
 * A rating is the kit's own duels' ([task]: Ratings' `duel[<rules>]/kit:<kit>`, which the champions' fights in their
 * kit are rated in): Novice until [NOVICE_GAMES] of them.
 */
object Match {
    const val RANGE = 150
    const val NOVICE_GAMES = 5
    /** Where a Novice is placed against another searcher. */
    const val NOVICE_RATING = 1000
    val TIERS = listOf("Novice", "Adept", "Expert", "Champion")
    /** How long a found champion keeps its next fight for the person, in ticks. */
    const val HOLD_TICKS = 150

    class Champ(val player: Player, val kit: String, val tier: String?, val rating: Int?)

    class Search(val player: Player, val kit: String, val rating: Int?, val kinds: Int, val first: Int, val since: Long) {
        var champ: Champ? = null
        var person: Search? = null
        var fight = false
        val found: Boolean get() = champ != null || person != null
    }

    val searches = LinkedHashMap<String, Search>()

    /** The champions standing for a kit (tests set it). */
    var champions: () -> List<Champ> = {
        Env.champions().mapNotNull { c ->
            val kit = c.getAttribute<String?>(Env.CHAMPION, null) ?: return@mapNotNull null
            Champ(c, kit, c.getAttribute<String?>(Env.TIER, null), championRating(c, kit))
        }
    }
    /** Fight with a champion: the kit duel (tests set it). */
    var start: (Champ, Player) -> Boolean = { c, p -> Env.matched(c.player, p) }
    var free: (Champ, Player) -> Boolean = { c, p -> Env.freeFor(c.player, p) }
    var hold: (Champ, Player) -> Unit = { c, p -> Env.hold(c.player, p, HOLD_TICKS) }

    fun searching(p: Player) = searches.containsKey(p.name)
    fun search(p: Player): Search? = searches[p.name]

    fun build(kit: String): Duel.Build? = Duel.builds[kit.removePrefix("duel_")]

    /** The kit's rated task, as Ratings names a duel fought in it: its rules and its name (`duel[<rules>]/kit:<kit>`). */
    fun task(kit: String): String? {
        val b = build(kit) ?: return null
        return Ratings.task(mapOf("kind" to "duel", "rules" to b.arenaRules.map { platform.live.Fights.ruleName(it) }, "kit" to "task", "kit_name" to b.name))
    }

    private fun row(kit: String, entrant: String): Map<*, *>? {
        val t = task(kit) ?: return null
        return (Ratings.fit(t)["entrants"] as? List<*>)?.map { it as Map<*, *> }?.firstOrNull { it["entrant"] == entrant }
    }

    /** [p]'s kit duels: (rating, games); the rating null while a Novice. */
    fun rating(p: Player, kit: String): Pair<Int?, Int> {
        val r = row(kit, "person:${Live.key(p)}") ?: return null to 0
        val games = (r["games"] as Number).toInt()
        return (if (games < NOVICE_GAMES) null else (r["elo"] as Number).toDouble().let(Math::round).toInt()) to games
    }

    /** A champion's rating in its kit: its fit among the kit duels when it has fought them, else its ladder's. */
    fun championRating(c: Player, kit: String): Int? {
        c.getAttribute<String?>(platform.live.Fights.PLAYS, null)?.let { plays -> row(kit, "rl:$plays")?.let { return (it["elo"] as Number).toDouble().let(Math::round).toInt() } }
        return c.getAttribute<String?>(Env.LADDER, null)?.let { Gallery.rating(it) }
    }

    /** The chance of [mine] beating [theirs] (Elo); 50% when either is unknown. */
    fun chance(mine: Int?, theirs: Int?): Int =
        if (mine == null || theirs == null) 50 else Math.round(100.0 / (1 + Math.pow(10.0, (theirs - mine) / 400.0))).toInt()

    /** Find match: [p] searches [kit] with [kinds] ticked and [first] seconds for people first; null, or why not. */
    fun find(p: Player, kit: String, kinds: Int, first: Int): String? {
        if (GroupFinder.groupOf(p) != null) return "You are in a group: leave it first."
        if (searching(p)) return "You are looking for a match already."
        if (build(kit) == null) return "No champion fights in that kit."
        val s = Search(p, kit, rating(p, kit).first, kinds or Kind.PEOPLE.bit, first, GroupFinder.now())
        searches[p.name] = s
        p.sendMessage("Looking for a ${Gallery.kit(kit)} match: a person in your range first" + if ((kinds and Kind.RL.bit) != 0) ", then a champion." else ".")
        pair(s)
        changed(s)
        return null
    }

    fun cancel(p: Player, why: String = "You stop looking for a match.") {
        val s = searches.remove(p.name) ?: return
        s.person?.let { o -> o.person = null; o.fight = false; o.player.sendMessage("${p.username} left the match: looking again."); changed(o) }
        if (why.isNotEmpty()) p.sendMessage(why)
        changed(s)
    }

    /** A person searching the same kit, in range, each of a kind the other ticked. */
    private fun pair(s: Search): Boolean {
        val mine = GroupFinder.kindOf(s.player)
        val o = searches.values.firstOrNull { o ->
            o !== s && !o.found && o.kit == s.kit && o.player.isActive && (o.kinds and mine.bit) != 0 &&
                (s.kinds and GroupFinder.kindOf(o.player).bit) != 0 && inRange(s.rating, o.rating)
        } ?: return false
        s.person = o; o.person = s
        for (x in listOf(s, o)) x.player.sendMessage("Match found: ${x.person!!.player.username}, ${Gallery.kit(s.kit)}. Press Fight in the Group Finder.")
        changed(o)
        return true
    }

    private fun inRange(a: Int?, b: Int?): Boolean = if (a == null || b == null) a == b else Math.abs(a - b) <= RANGE

    /** The champion of [kit] nearest [rating] that is free for [p]: a Novice's, the Novice tier (else the weakest). */
    fun nearest(p: Player, kit: String, rating: Int?): Champ? {
        val all = champions().filter { it.kit == kit && free(it, p) }
        if (rating == null) return all.firstOrNull { it.tier == TIERS[0] } ?: all.minByOrNull { it.rating ?: Int.MAX_VALUE }
        return all.minByOrNull { c -> c.rating?.let { Math.abs(it - rating) } ?: (100_000 + TIERS.indexOf(c.tier)) }
    }

    /** Every tick: searchers who left are dropped; one past their people-first time with RL ticked gets a champion. */
    fun tick() {
        for (s in searches.values.toList()) {
            if (!s.player.isActive) { searches.remove(s.player.name); s.person?.let { it.person = null; changed(it) }; continue }
            if (s.found) continue
            if (pair(s)) { changed(s); continue }
            if ((s.kinds and Kind.RL.bit) == 0 || s.first < 0 || GroupFinder.now() - s.since < s.first * 1000L) continue
            val c = nearest(s.player, s.kit, s.rating) ?: continue
            s.champ = c
            hold(c, s.player)
            s.player.sendMessage("Match found: ${c.player.username}, ${c.tier ?: ""} ${Gallery.kit(c.kit)}".replace("  ", " ") + ". Press Fight in the Group Finder.")
            changed(s)
        }
    }

    /** A side already in a duel (a stake under way, a Ladder match) or in a kit: a new duel would replace its session,
     *  and a stake with it. */
    private fun busy(p: Player) = p.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null || platform.rl.Seat.seated(p)
    private const val BUSY = "One of you is already in a duel."

    /** Fight: into the kit duel, no duel window. */
    fun fight(p: Player): String? {
        val s = searches[p.name] ?: return "You have no match."
        if (busy(p)) return BUSY
        s.champ?.let { c ->
            p.interfaceManager.close()
            if (!start(c, p)) { s.champ = null; changed(s); return null } // Env said why; the search goes on
            searches.remove(p.name)
            changed(s)
            return null
        }
        val o = s.person ?: return "No match yet."
        s.fight = true
        if (!o.fight) { p.sendMessage("Waiting for ${o.player.username} to press Fight."); changed(s); changed(o); return null }
        val b = build(s.kit) ?: return "No such kit."
        if (busy(o.player)) return BUSY
        for (x in listOf(s, o)) { x.player.interfaceManager.close(); searches.remove(x.player.name) }
        platform.rl.Seat.take(s.player, b); platform.rl.Seat.take(o.player, b)
        try { content.minigame.duel.DuelSession.academyStart(s.player, o.player, *b.arenaRules) }
        catch (t: Throwable) { platform.rl.Seat.leave(s.player); platform.rl.Seat.leave(o.player); throw t }
        for (x in listOf(s, o)) { x.player.sendMessage("A friendly ${Gallery.kit(s.kit)} duel in the kit: yours comes back when it ends."); changed(x) }
        return null
    }

    private fun changed(s: Search) {
        val st = if (!searches.containsKey(s.player.name)) GroupFinder.NONE else if (s.found) GroupFinder.MATCHED else GroupFinder.SEARCHING
        core.api.setVarp(s.player, GroupFinder.VARP_STATE, st or ((Gallery.KITS.indexOf(s.kit) + Activities.ALL.size) shl 3))
        GroupFinderWindow.refreshIfOpen(s.player)
    }

    fun clear() { searches.clear() }
}
