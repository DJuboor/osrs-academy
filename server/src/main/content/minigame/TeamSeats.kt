package content.minigame

import core.game.node.entity.player.Player
import platform.accounts.Characters

/**
 * academy: the seats of the team minigames (Castle Wars, Soul Wars, Stealing Creation) for a player's own AI characters
 * (Characters.aiDriven: played by their account's AI with no client), so one account's AIs can't crowd people out or
 * throw a game. Server bots are not AI characters here (they make way by each game's own rules), and these rules never
 * refuse a person at a client.
 * - People first: a person gets a seat over an AI character. Where the side they want would turn them away, its last AI
 *   character to arrive gives them its waiting place ([yielder]); an AI character already playing plays on, and a
 *   game seats its people before its AI characters ([rank]).
 * - One account, one side: an account's characters in a game play for one side. Its first picks or is given a side
 *   by the game's own rules; the rest follow it, and one that would put that side ahead of the other by more than the
 *   account's characters on it is refused ([refusal]).
 * - A cap per account per game ([refusal]).
 */
object TeamSeats {
    fun ai(p: Player) = Characters.aiDriven(p)

    /** The order a game seats players in: people, then AI characters, then bots. */
    fun rank(p: Player) = when { p.isArtificial -> 2; ai(p) -> 1; else -> 0 }

    private fun mine(account: String, p: Player, except: Player?) = p !== except && !p.isArtificial && Characters.accountOf(p) == account

    /** The side [player]'s account's other characters play for in a game whose sides hold [sides] (waiting and
     *  playing), the side of its AI characters first; null when [player] is not an AI character or is its account's first. */
    fun <T> sideOf(player: Player, sides: Map<T, Collection<Player>>): T? {
        if (!ai(player)) return null
        val account = Characters.accountOf(player)
        return sides.entries.firstOrNull { (_, ps) -> ps.any { ai(it) && mine(account, it, player) } }?.key
            ?: sides.entries.firstOrNull { (_, ps) -> ps.any { mine(account, it, player) } }?.key
    }

    /**
     * Why [player], an AI character, may not join [team] in a game whose sides hold [sides], or null (anyone else, or
     * allowed). [cap]: an account's characters in one game of [game]. [people]: a side's people for the game's balance
     * rule (a person may join a side unless it already has more people than the other), null where sides aren't balanced.
     */
    fun <T> refusal(player: Player, team: T, sides: Map<T, Collection<Player>>, cap: Int, game: String, name: (T) -> String, people: ((T) -> Int)?): String? {
        if (!ai(player)) return null
        val account = Characters.accountOf(player)
        if (sides.values.sumOf { side -> side.count { mine(account, it, player) } } >= cap)
            return "At most $cap of one account's characters play in a game of $game: this one can't join."
        val side = sideOf(player, sides) ?: return null
        if (side != team) return "Your account's characters play for ${name(side)} in this game: this one joins them or none."
        if (people == null) return null
        val ahead = people(side) + 1 - sides.keys.filter { it != side }.minOf { people(it) }
        val swarm = sides.getValue(side).count { mine(account, it, player) } + 1
        if (ahead > swarm) return "${name(side)} would have $ahead more people than the other side, more than your account's $swarm characters on it: this one can't join until the sides even out."
        return null
    }

    /** The AI character among [waiting] that gives its place to [person]: the last to arrive; none for an AI character or a bot. */
    fun yielder(person: Player, waiting: Collection<Player>): Player? =
        if (person.isArtificial || ai(person)) null else waiting.lastOrNull { ai(it) }

    /** What [yielder]'s character is told as it leaves the room. */
    const val GIVE_WAY = "A person takes your place: you leave the waiting room."
}
