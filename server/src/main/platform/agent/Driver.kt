package platform.agent

import core.game.node.entity.player.Player

/**
 * Who holds a character's controls, for the hiscores' "% AI": the one test of "driven by AI" in the tree. XP is the AI's
 * when it is granted while this says so ([Copilot.gained], from Skills.addExperience).
 */
object Driver {
    /** Whether an AI plays [p] now: a character logged in through the agent layer, or a person's while their co-pilot's
     *  session is running (paused, it is the person again). A scripted bot is not asked: it has no account. */
    @JvmStatic fun isAi(p: Player): Boolean = p.session is AgentSession || Copilot.session(p.username)?.state == "running"

    private val toolAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** A tool call is acting on [name]'s character: an AI may play a person's character through the tools with no co-pilot session. */
    fun toolActed(name: String) { toolAt[platform.live.Live.key(name)] = System.currentTimeMillis() }
    /** Whether a tool acted on [p] within the client's five idle minutes: their mouse is still because their AI is playing. */
    @JvmStatic fun recentlyPlayed(p: Player): Boolean = toolAt[platform.live.Live.key(p.username)]?.let { System.currentTimeMillis() - it < 5 * 60_000L } == true
}
