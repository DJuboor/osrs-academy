package platform.bots.minigames.castlewars

import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsTeam
import content.minigame.castlewars.FlagState
import core.game.node.entity.player.Player
import platform.bots.minigames.MinigameBot
import kotlin.random.Random

/**
 * The team calls of a 2009 game, in public chat: a runner's "Follow me to victory!", the escort's answer, the other
 * side's "Kill the runner!", and a word after a capture. Read from the game's flags once a tick; a person carrying a
 * standard is called for like a bot.
 */
object CwCalls {
    private var carriers = emptyMap<CastleWarsTeam, Player>()
    private var dropped = emptySet<CastleWarsTeam>()
    private var score = emptyMap<CastleWarsTeam, Int>()
    private var nextNag = 0

    fun tick(bots: List<MinigameBot>, now: Int) {
        if (!CastleWarsGame.running) { carriers = emptyMap(); dropped = emptySet(); score = emptyMap(); return }
        val inGame = bots.filter { it.player.isActive && CastleWarsGame.teamOf(it.player) != null }
        for (flagTeam in CastleWarsTeam.values()) {
            val c = CastleWarsGame.flagCarrier[flagTeam]
            if (c != null && carriers[flagTeam] !== c) taken(flagTeam, c, inGame)
            if (CastleWarsGame.flagState[flagTeam] == FlagState.DROPPED && flagTeam !in dropped) {
                speakers(inGame, flagTeam, null, 1).forEach { say(it, listOf("Flag's down!", "Get the flag!", "Our flag is on the floor!", "Pick up the flag!").random()) }
            }
        }
        for (team in CastleWarsTeam.values()) {
            val s = CastleWarsGame.score.getValue(team)
            if (score[team] != null && s > score.getValue(team)) {
                speakers(inGame, team, null, 2).forEach { say(it, listOf("gj!", "Nice cap!", "Another one!", "Yes!!", "gj runner").random()) }
                speakers(inGame, team.other, null, 1).forEach { say(it, listOf("Wake up defenders!", "Def better!", "Come on guys", "Need more on def!").random()) }
            }
        }
        // while a standard is out, the carrier keeps calling and the other side keeps hunting
        if (now >= nextNag) {
            nextNag = now + 20 + Random.nextInt(15)
            for ((flagTeam, c) in CastleWarsGame.flagCarrier) {
                val side = CastleWarsGame.teamOf(c) ?: continue
                if (side == flagTeam) continue
                inGame.firstOrNull { it.player === c }?.let { say(it, listOf("Follow me!", "Cover me!", "Escort!", "Almost there!", "Need help!").random()) }
                speakers(inGame, flagTeam, c, 1).forEach { say(it, listOf("Kill the runner!", "Get ${c.username}!", "Runner coming through!", "Stop ${c.username}!").random()) }
            }
        }
        carriers = HashMap(CastleWarsGame.flagCarrier)
        dropped = CastleWarsTeam.values().filter { CastleWarsGame.flagState[it] == FlagState.DROPPED }.toSet()
        score = HashMap(CastleWarsGame.score)
    }

    private fun taken(flagTeam: CastleWarsTeam, carrier: Player, inGame: List<MinigameBot>) {
        val side = CastleWarsGame.teamOf(carrier) ?: return
        if (side == flagTeam) return
        val bot = inGame.firstOrNull { it.player === carrier }
        if (bot != null) say(bot, listOf("Follow me to victory!", "Follow me to victory!", "Got their flag! Follow me!", "Escort me!").random(), force = true)
        val name = carrier.username
        speakers(inGame, side, carrier, 2).forEach {
            say(it, (if (bot == null) listOf("Follow $name!", "Escort $name!", "Protect $name!", "Cover $name!") else listOf("Escort the runner!", "Follow $name!", "Cover him!", "Go go go!")).random())
        }
        speakers(inGame, flagTeam, carrier, 2).forEach { say(it, listOf("They've got our flag!", "Kill the runner!", "Get $name!", "Flag's gone!", "Stop $name!").random()) }
    }

    /** Up to [n] of [team]'s bots, those nearest [near] first (any of them when null). */
    private fun speakers(inGame: List<MinigameBot>, team: CastleWarsTeam, near: Player?, n: Int): List<MinigameBot> {
        val mine = inGame.filter { CastleWarsGame.teamOf(it.player) == team && it.player !== near }
        val sorted = if (near == null) mine.shuffled() else mine.sortedBy { if (it.player.location.z == near.location.z) it.player.location.getDistance(near.location) else 999.0 }
        return sorted.take(n)
    }

    /** Public chat, no more than once every few ticks per bot. */
    fun say(bot: MinigameBot, text: String, force: Boolean = false) {
        val last = bot.memory["saidAt"] as? Int ?: -100
        if (!force && bot.now - last < 8) return
        bot.memory["saidAt"] = bot.now
        bot.say(text)
    }
}
