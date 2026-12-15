package platform.live

import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import platform.agent.AgentSession
import platform.agent.Copilot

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

    /** Who is playing now, by kind (/api/world's `actors`): people at a client, co-pilots (a person's character with an
     *  LLM at the controls), residents (the world's LLM agents), players' own AIs playing with no client (PlayerMcp),
     *  RL agents (the Duel Arena's and the Group Finder's trained fighters) and scripted bots. */
    fun counts(players: Iterable<Player?> = Repository.players): Map<String, Int> {
        val n = linkedMapOf("people" to 0, "copilots" to 0, "residents" to 0, "own" to 0, "rl" to 0, "bots" to 0)
        for (p in players) if (p != null && p.isActive) kind(p).let { k -> n[k] = n.getValue(k) + 1 }
        return n
    }

    /** Which of [counts]' kinds plays [p]. */
    fun kind(p: Player): String = when {
        platform.rl.Duel.arenaCharacter(p) -> "rl"
        // the world's own (logged in with its RL password): the arena's characters by their names, the Ladder's house bots
        platform.agent.Agents.get(p.username)?.byWorld == true -> if (platform.rl.Duel.arenaName(p.username)) "rl" else "bots"
        p.isArtificial -> "bots"
        p.session is AgentSession -> if (platform.agent.PlayerMcp.headless(p.username)) "own" else "residents"
        Copilot.session(p.username)?.state == "running" -> "copilots"
        else -> "people"
    }

    /** By name: as it plays now when online; offline, a name that has been an agent is a resident and any other a
     *  person (a scripted bot has no account and no name of its own in the engine: classify it from its Player). */
    fun of(name: String): String = Repository.getPlayerByName(name)?.let { of(it) } ?: if (Academy.kind(name.lowercase().replace(' ', '_')) == "resident") RESIDENT else PERSON
}
