package platform.live

import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.repository.Repository
import platform.accounts.Characters
import java.util.WeakHashMap

/**
 * The Fleet's alert lines: what happens to an account's characters in this world, said as game messages to the
 * account's own sessions here, the characters its person plays at a client and the clients watching one of its
 * characters (Watch). A level-up, hitpoints falling into danger (under a third of the most, or under a half in the
 * Wilderness, as the Agents panel colours it), a death and a rare drop (announceIfRare's) are told; never to the
 * character it happened to, nor to a client watching that character, which sees its own chat.
 */
object FleetAlerts {
    /** The game's text colours of the lines: a danger's red, a drop's News orange; a level-up is black. */
    private const val RED = "<col=ff0000>"
    private const val ORANGE = "<col=cc6600>"

    private class Seen(var hp: Int, var low: Boolean, val levels: IntArray)

    /** Each character's state as the last tick saw it (game thread only). */
    private val seen = WeakHashMap<Player, Seen>()

    /** Once a tick: each character with somebody of its account here to tell, compared with the last tick. */
    @JvmStatic fun tick() {
        val listening = listeners()
        if (listening.isEmpty()) { seen.clear(); return }
        for (p in Repository.players) {
            if (!p.isActive || p.isArtificial || owner(p) !in listening) continue
            val s = p.skills
            val levels = IntArray(Skills.NUM_SKILLS) { s.getStaticLevel(it) }
            val hp = s.lifepoints
            val low = hp > 0 && danger(hp, s.maximumLifepoints, p.skullManager.isWilderness)
            val was = seen[p]
            seen[p] = Seen(hp, low, levels)
            if (was == null) continue
            for (i in levels.indices) if (levels[i] > was.levels[i])
                tell(p, "${shown(p)} advanced ${article(Skills.SKILL_NAME[i])} ${Skills.SKILL_NAME[i]} level: ${levels[i]}.")
            when {
                hp == 0 && was.hp > 0 -> tell(p, "$RED${shown(p)} has died.")
                low && !was.low -> tell(p, "$RED${shown(p)}'s hitpoints are low: $hp/${s.maximumLifepoints}" +
                    (if (p.skullManager.isWilderness) ", Wilderness level ${p.skullManager.level}." else "."))
            }
        }
    }

    /** A rare drop [item] of [p]'s (announceIfRare), told to its account's sessions here. */
    @JvmStatic fun drop(p: Player, item: Item) {
        if (p.isArtificial) return
        tell(p, "$ORANGE${shown(p)} received a drop: ${if (item.amount > 1) "${item.amount} x " else ""}${item.name}.")
    }

    /** Whether [hp] of [max] is in danger: under a third, or under a half in the Wilderness. */
    fun danger(hp: Int, max: Int, wilderness: Boolean): Boolean = max > 0 && if (wilderness) hp * 2 < max else hp * 3 < max

    /** [text] to [about]'s account's sessions here but its own and its watchers'. */
    private fun tell(about: Player, text: String) {
        val account = owner(about)
        for (q in Repository.players) if (q !== about && person(q) && owner(q) == account) q.packetDispatch.sendMessage(text)
        for (w in Watch.watchers()) if (w.account == account && w.target !== about && w.live && w.session.isActive) Watch.say(w, text)
    }

    /** The accounts with a session here to tell: a character its person plays, or a client watching. */
    private fun listeners(): Set<String> {
        val out = HashSet<String>()
        for (q in Repository.players) if (person(q)) out.add(owner(q))
        for (w in Watch.watchers()) if (w.session.isActive) out.add(w.account)
        return out
    }

    /** A character a person plays at a client: no scripted bot, and no AI's. */
    private fun person(q: Player) = q.isActive && !q.isArtificial && !Watch.aiPlays(q)

    private fun owner(p: Player) = Characters.accountOf(p)

    private fun shown(p: Player) = p.username.split('_', ' ').filter { it.isNotEmpty() }.joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }

    private fun article(word: String) = if (word.first().uppercaseChar() in "AEIOU") "an" else "a"
}
