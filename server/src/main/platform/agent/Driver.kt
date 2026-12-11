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
}
