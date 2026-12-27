package platform.bots

import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.IronmanMode
import platform.agent.AgentSession
import platform.agent.Copilot

/**
 * The name icon before a player's name (the client's AcademyNameIcons draws it in public chat and the right-click menu): one
 * icon a player, by priority: a staff crown, the machine at the controls (a scripted bot, an RL agent, a resident),
 * the ironman mode (Group Iron Man's helm too), the co-pilot holding the controls, the mobile client, else a person. The appearance block ends
 * with the [kind] and the [attributes] (every one of them, for the client's hover label, so one icon loses nothing, and
 * for the ironman's helm after a crown); public chat's icon byte is the kind. Clan, private and global lines carry the
 * crown, and who is at the controls when it is no person, else the helm ([line]).
 */
object NameIcon {
    // the kind; 530's chat icon byte keeps its 0 none, 1 mod crown, 2 admin crown
    const val MOD = 1
    const val ADMIN = 2
    const val HUMAN = 3
    const val MOBILE = 4
    const val COPILOT = 5
    const val IRONMAN = 6
    const val HARDCORE = 7
    const val ULTIMATE = 8
    const val BOT = 9
    const val RL_AGENT = 10
    const val RESIDENT = 11
    const val GROUP_IRONMAN = 12

    // the attributes byte: bits 0-1 the ironman mode (0 none, 1 standard, 2 hardcore, 3 ultimate), then these
    const val ATTR_COPILOT = 0x4
    const val ATTR_MOBILE = 0x8
    /** Group Iron Man (bits 0-1 then 0) */
    const val ATTR_GROUP = 0x10

    fun kind(p: Player): Int {
        val crown = Rights.getChatIcon(p)
        if (crown != 0) return crown
        val machine = machine(p)
        if (machine != 0) return machine
        val helm = helm(p)
        return if (helm != 0) helm else if (copilot(p)) COPILOT else if (mobile(p)) MOBILE else HUMAN
    }

    /** The kind of [p]'s ironman helm, 0 for none. */
    private fun helm(p: Player): Int = when (p.ironmanManager.mode) {
        IronmanMode.STANDARD -> IRONMAN
        IronmanMode.HARDCORE -> HARDCORE
        IronmanMode.ULTIMATE -> ULTIMATE
        IronmanMode.GROUP -> GROUP_IRONMAN
        else -> 0
    }

    /** What stands before [p]'s name in a clan, private or global line: the crown in the low byte, as 530's lines have it
     *  (a world of before the helm sends that byte alone), above it the machine's kind or the co-pilot's when one is at the
     *  controls, so a reader knows whether a person is talking, else the helm's. */
    @JvmStatic fun line(p: Player): Int = Rights.getChatIcon(p) or ((machine(p).takeIf { it != 0 } ?: if (copilot(p)) COPILOT else helm(p)) shl 8)

    /** Who is at [p]'s controls, before any crown or helm: the machine's kind, the co-pilot's, else [kind]. The clan list shows it. */
    @JvmStatic fun controls(p: Player): Int = machine(p).takeIf { it != 0 } ?: if (copilot(p)) COPILOT else kind(p)

    /** The game cache's own name icons (sprite group name_icons); the client puts HUMAN's and the rest after them. */
    const val CACHE_ICONS = 7

    /** A [line]'s icons as a game message's tags. */
    fun tags(line: Int): String {
        val crown = line and 0xFF; val helm = line shr 8
        return (if (crown > 0) "<img=${crown - 1}>" else "") + (if (helm > 0) "<img=${CACHE_ICONS + helm - HUMAN}>" else "")
    }

    fun attributes(p: Player): Int =
        (if (p.ironmanManager.mode == IronmanMode.GROUP) ATTR_GROUP else p.ironmanManager.mode.ordinal) or (if (copilot(p)) ATTR_COPILOT else 0) or (if (mobile(p)) ATTR_MOBILE else 0)

    /** Whether [p] is a filler the world runs (a scripted bot or an RL agent), not a person or a person's own AI. */
    @JvmStatic fun filler(p: Player): Boolean = machine(p).let { it == BOT || it == RL_AGENT }

    /** The machine at [p]'s controls: an AIPlayer, an RL agent (an env episode's or the arena's character), a resident, or 0 for a person. */
    fun machine(p: Player): Int = when {
        p.isArtificial -> BOT
        platform.rl.Duel.arenaCharacter(p) -> RL_AGENT
        p.session !is AgentSession -> 0
        p.username.lowercase().replace(' ', '_').let { it.startsWith("rl_") || platform.rl.Env.episode(it) != null } -> RL_AGENT
        else -> RESIDENT
    }

    /** As platform.live.Actor: a paused session is the person again. */
    private fun copilot(p: Player) = Copilot.session(p.username)?.state == "running"

    private fun mobile(p: Player) = p.session?.clientInfo?.isMobile == true
}
