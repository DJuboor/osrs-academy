package platform.live

import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.castlewars.CastleWarsGame
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsFreeForAll
import content.minigame.fistofguthix.FogMatch
import content.minigame.soulwars.SoulWarsGame
import content.minigame.stealingcreation.StealingCreationGame
import core.game.node.entity.player.Player

/**
 * The minigames as the page's watchers need them: which game a fight belongs to and which war or match of it
 * ([of], on every fight record), and each game's result as one line on the rail ([result]: event "game_result" with
 * the game, the match, the sides, the score and the winner). A game makes its match's id with [newId] when it starts.
 */
object Games {
    val LABEL = mapOf("clan_wars" to "Clan Wars", "clan_wars_ffa" to "Clan Wars free-for-all", "castle_wars" to "Castle Wars",
        "stealing_creation" to "Stealing Creation", "fist_of_guthix" to "Fist of Guthix", "bounty_hunter" to "Bounty Hunter", "soul_wars" to "Soul Wars")
    private var made = 0

    /** An id for one war or match of [game], unique across restarts. */
    @JvmStatic @Synchronized fun newId(game: String): String = "$game-${java.lang.Long.toString(System.currentTimeMillis(), 36)}-${made++}"

    /** The game [p] is inside and its war or match (a crater or a free-for-all arena has no matches: the place is the id); null outside every game. */
    fun of(p: Player): Pair<String, String>? {
        (p.communication.clan?.clanWar as? ClanWarsActivityPlugin)?.let { war -> if (war.fighters.any { p in it }) return "clan_wars" to war.id }
        if (CastleWarsGame.running && CastleWarsGame.teamOf(p) != null) return "castle_wars" to CastleWarsGame.matchId
        if (SoulWarsGame.running && SoulWarsGame.teamOf(p) != null) return "soul_wars" to SoulWarsGame.matchId
        StealingCreationGame.of(p)?.let { return "stealing_creation" to it.id }
        FogMatch.of(p)?.let { return "fist_of_guthix" to it.id }
        for (z in p.zoneMonitor.zones) when (val zone = z.zone) {
            is BountyHunterActivity -> return "bounty_hunter" to zone.type.name.lowercase()
            is ClanWarsFreeForAll.Arena -> return "clan_wars_ffa" to if (zone.dangerous) "dangerous" else "safe"
        }
        return null
    }

    /**
     * A finished game on the rail: "[text]" said of [game] (its name is the line's speaker), with the [sides]' names,
     * their [score] in the same order, the [winner] (a side's name, null for a draw) and who played, as kinds.
     */
    fun result(game: String, match: String, text: String, sides: List<String>, score: List<Int>, winner: String?, players: Collection<Player>): Map<String, Any?> {
        // a draw that only bots played says nothing: Fist of Guthix's bot pairs put a tie on the rail every second
        if (winner == null && players.isNotEmpty() && players.all { it.isArtificial }) return emptyMap()
        // a game only bots played is quiet: it stays in the results and the rail's Events, not in its All (Fist of Guthix's
        // bot pairs finish a game every few seconds)
        val quiet = players.isNotEmpty() && players.all { it.isArtificial }
        return Lines.add("event", LABEL.getValue(game), text, mapOf("event" to "game_result", "game" to game, "match" to match, "sides" to sides, "score" to score,
            "winner" to winner, "actors" to players.map { Actor.of(it) }.distinct().sorted()) + (if (quiet) mapOf("quiet" to true) else emptyMap()))
    }
}
