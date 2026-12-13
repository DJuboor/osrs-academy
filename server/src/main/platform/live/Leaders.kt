package platform.live

import core.game.node.entity.player.Player
import core.game.world.repository.Repository

/**
 * Who leads the Duel Arena: the RL champions standing in the tournament lobby (the arena's rl_champ and rl_tribrid, each the best
 * checkpoint of its kind of duel, replaced as better ones come, or a gallery of them in a row across the lobby,
 * weakest to strongest; Env marks them) and every fighter's rating (Ratings).
 * The arena's scoreboard opens with the champions, and duel_standings gives a player the champions, each kind of
 * duel's best, and its own place, so it knows whom it has to beat.
 */
object Leaders {
    private const val MIN_GAMES = 5

    /** The champions in the world now, by kit and then place in the gallery's row (weakest first): name, task, kit,
     *  label ("Tribrid · 1505": the kit and its ladder rating), its tile (spot: x, y and its place in the kit's row),
     *  the checkpoint it plays and its rating from live duels where it has one. */
    fun champions(): List<Map<String, Any?>> = Repository.players.filterNotNull().filter { it.isActive }.mapNotNull { p ->
        val task = p.getAttribute<String?>(platform.rl.Env.CHAMPION, null) ?: return@mapNotNull null
        val plays = p.getAttribute<String?>(Fights.PLAYS, null)
        val row = plays?.let { rated("rl:$it") }
        val place = p.getAttribute(platform.rl.Env.SPOT, 0)
        val at = platform.rl.Gallery.spot(task, place)
        mapOf("name" to p.username, "task" to task, "kit" to platform.rl.Gallery.kit(task), "label" to platform.rl.Env.label(p),
            "spot" to mapOf("x" to at.x, "y" to at.y, "place" to place + 1), "plays" to plays, "as" to plays?.let { Arena.pretty(it) }, "styles" to
            if (task == "duel_pure") "melee only" else "melee, ranged and magic", "where" to "the Duel Tournament lobby under the Duel Arena (down the ladder in the hospital), at its spot: right-click it, Challenge") +
            (row?.let { mapOf("fight" to it.first, "rating" to it.second["elo"], "low" to it.second["lo"], "high" to it.second["hi"], "fights" to it.second["games"]) } ?: emptyMap())
    }.sortedWith(compareBy({ platform.rl.Gallery.KITS.indexOf(it["task"]).let { i -> if (i < 0) 99 else i } }, { (it["spot"] as Map<*, *>)["place"] as Int }))

    /** An entrant's row in the duel task it has fought most, with that task's name. */
    @Suppress("UNCHECKED_CAST")
    private fun rated(entrant: String): Pair<String, Map<String, Any?>>? =
        duelTasks().mapNotNull { t -> (Ratings.fit(t)["entrants"] as List<Map<String, Any?>>).firstOrNull { it["entrant"] == entrant }?.let { t to it } }
            .maxByOrNull { (it.second["games"] as Int) }

    @Suppress("UNCHECKED_CAST")
    private fun duelTasks(): List<String> = (Ratings.view(null, null)["tasks"] as List<Map<String, Any?>>).map { it["task"] as String }.filter { it.startsWith("duel") }

    /** For duel_standings: the champions, each kind of duel's best (with enough fights) and [p]'s own place. */
    @Suppress("UNCHECKED_CAST")
    fun standings(p: Player?): Map<String, Any?> {
        val me = p?.let { Ratings.entrant(mapOf("actors" to mapOf(Live.key(it) to Actor.of(it))), Live.key(it)) }
        val tasks = duelTasks().map { t ->
            val rows = (Ratings.fit(t)["entrants"] as List<Map<String, Any?>>).filter { (it["games"] as Int) >= MIN_GAMES }
            val named = rows.map { r -> r + ("name" to name(r["entrant"] as String)) }
            val mine = (Ratings.fit(t)["entrants"] as List<Map<String, Any?>>).indexOfFirst { it["entrant"] == me }
            mapOf("fight" to t, "top" to named.take(10).map { it - "lo" - "hi" + mapOf("range" to listOf(it["lo"], it["hi"])) },
                "you" to if (mine < 0) null else (Ratings.fit(t)["entrants"] as List<Map<String, Any?>>)[mine] + ("rank" to mine + 1))
        }
        return mapOf("champions" to champions(), "duels" to tasks,
            "note" to "Ratings are Bradley-Terry on the Elo scale from every finished duel; 'range' is a 95% interval. Beat a champion to rise past it.")
    }

    private fun name(entrant: String): String = if (entrant.startsWith("rl:")) Arena.pretty(entrant.removePrefix("rl:")) else entrant.substringAfter(':')

    /** The scoreboard's opening lines: each champion with its label, its place in its kit's row and its rating from
     *  live duels (a line is at most 40 characters). */
    fun scoreboard(): List<String> {
        val champs = champions()
        if (champs.isEmpty()) return emptyList()
        val out = mutableListOf("Champions: in the tournament lobby below")
        for (c in champs) {
            out += "${c["name"]}: ${c["label"]}".take(40)
            out += ("  ${c["kit"]} row, #${(c["spot"] as Map<*, *>)["place"]}" + (c["rating"]?.let { ", live ${(it as Double).toInt()}" } ?: "")).take(40)
        }
        out += ""
        return out
    }
}
