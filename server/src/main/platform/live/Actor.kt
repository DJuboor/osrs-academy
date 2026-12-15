package platform.live

import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import platform.agent.AgentSession
import platform.agent.Copilot
import platform.accounts.Characters

/**
 * Who is at a character's controls, the one classification the page filters and tags by. Every row the page gets
 * carries it as `actor` (a fight as `actors`, one per side; a game's result as the kinds that played): `kind` was
 * already the chat line's kind ("agent", "public", "bots", "copilot", "event") and stays that.
 */
object Actor {
    /** A human at the client. */
    const val PERSON = "person"
    /** A person's character while an LLM co-pilot holds the controls (a paused session is the person again). */
    const val COPILOT = "copilot"
    /** An LLM agent logged in through the agent layer. */
    const val RESIDENT = "resident"
    /** A scripted bot. */
    const val BOT = "bot"

    fun of(p: Player): String = when {
        p.isArtificial || platform.rl.Duel.arenaCharacter(p) -> BOT // academy: the RL arena's duellists play as bots
        p.session is AgentSession -> RESIDENT
        Copilot.session(p.username)?.state == "running" -> COPILOT
        else -> PERSON
    }

    /** Who is playing now, by kind (/api/world's `actors`, the map's counts): `humans`, the people at a game client or
     *  watching one of their characters in one (Watch), each once however many characters and AIs they have; and the
     *  characters by [kind]: `ai`, `rl` and `bots` (a character at a client with its co-pilot playing is an AI's, its
     *  person a human). */
    fun counts(players: Iterable<Player?> = Repository.players, watchers: Iterable<Watch.Watcher> = Watch.watchers()): Map<String, Int> {
        val n = linkedMapOf(HUMANS to 0, AI to 0, RL to 0, BOTS to 0)
        val humans = HashSet<String>()
        for (p in players) if (p != null && p.isActive) {
            val k = kind(p)
            if (k != HUMANS) n[k] = n.getValue(k) + 1
            if (!p.isArtificial && p.session !is AgentSession) humans.add(Characters.accountOf(p))
        }
        for (w in watchers) if (w.session.isActive) humans.add(w.account)
        n[HUMANS] = humans.size
        return n
    }

    const val HUMANS = "humans"
    const val AI = "ai"
    const val RL = "rl"
    const val BOTS = "bots"

    /**
     * Which of [counts]' kinds plays the character [p]: `rl` our RL model (the arena's fighters, a seat the seat server
     * plays this tick, a fight a player's AI handed to the policy, and the world's own characters logged in with the RL
     * password: the wall's champions, the env's, the Group Finder's members, the Ladder's model anchor); `bots` the world's
     * scripted bots and the Ladder's other house characters (its scripted anchor, the Bench bots); `ai` a character the
     * agent layer plays (a resident, a player's own AI or script) or a co-pilot holds; else `humans`, a person at a client.
     */
    fun kind(p: Player): String = when {
        platform.rl.Duel.arenaCharacter(p) || platform.rl.Seats.driven(p) ||
            platform.agent.Fights.sessions[Live.key(p.username)]?.let { it.ended == null && it.policy } == true -> RL
        p.isArtificial -> BOTS
        p.session is AgentSession -> when {
            platform.agent.Agents.get(p.username)?.byWorld != true -> AI
            Ladder.house(p.username) && Ladder.anchorOf(Live.key(p.username))?.id != Ladder.MODEL -> BOTS
            else -> RL
        }
        Copilot.session(p.username)?.state == "running" -> AI
        else -> HUMANS
    }

    /** By name: as it plays now when online; offline, a name that has been an agent is a resident and any other a
     *  person (a scripted bot has no account and no name of its own in the engine: classify it from its Player). */
    fun of(name: String): String = Repository.getPlayerByName(name)?.let { of(it) } ?: if (Academy.kind(name.lowercase().replace(' ', '_')) == "resident") RESIDENT else PERSON
}
