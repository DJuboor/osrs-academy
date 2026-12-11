package content.minigame.dungeoneering

import core.api.*
import core.game.component.Component
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild

/**
 * The ring of kinship's party interface: 601's 939 ("Party Details"), ported whole to our 804 by the cache tool
 * (Rs601.kt's DG_IFACES), its components keeping 601's numbers. It opens in the side panel, as 2010's did. Without 601's
 * scripts the world fills it: the five member rows, the buttons a player may use (Form party alone; Leave party and,
 * for the leader, Invite player once in one), floor and complexity with their Change buttons, the progress values with
 * Reset, the guide mode toggle, and each member's shared experience button (SharedXp).
 */
object PartyPanel {
    const val IFACE = 804
    const val LEAVE_BOX = 31; const val LEAVE = 33; const val REJOIN_BOX = 36; const val REJOIN = 38
    const val INVITE_BOX = 35; const val INVITE = 40; const val FORM_BOX = 34; const val FORM = 42
    val NAMES = intArrayOf(56, 59, 62, 65, 68)
    val SHARED = intArrayOf(57, 60, 63, 66, 69)
    const val LEADER_ICON = 71
    const val CURRENT = 80; const val PREVIOUS = 81; const val RESET = 84
    const val GUIDE_ON = 90; const val GUIDE = 91
    const val FLOOR = 103; const val CHANGE_FLOOR = 105; const val COMPLEXITY = 97; const val CHANGE_COMPLEXITY = 99
    const val CLOSE = 109
    /** The dark overlays 601's scripts hid over the guide box and the two Change buttons; without the scripts they sit over what they dim. */
    val DIMS = intArrayOf(92, 102, 108)
    /** The side tab the panel takes while open: the quest journal's (academy: 2010 opened it in the side panel; which tab it covered is not recorded). */
    const val TAB = 2

    /** Opens the panel in [TAB]'s place, the other tab stones kept. */
    fun open(p: Player) {
        p.interfaceManager.openTab(TAB, Component(IFACE))
        p.interfaceManager.setViewedTab(TAB)
        refresh(p)
    }

    /** Puts back the tab the panel took. */
    fun close(p: Player) {
        if (isOpen(p)) p.interfaceManager.openTab(TAB, Component(core.game.node.entity.player.link.InterfaceManager.DEFAULT_TABS[TAB]))
    }

    fun isOpen(p: Player) = p.interfaceManager.tabs[TAB]?.id == IFACE

    /** Draws [p]'s panel as their party stands. */
    fun refresh(p: Player) {
        val g = Parties.group(p)
        val members = g?.members.orEmpty()
        for (i in NAMES.indices) {
            val m = members.getOrNull(i)
            setComponentVisibility(p, IFACE, NAMES[i], m == null)
            setComponentVisibility(p, IFACE, SHARED[i], m == null) // each member's XP button (SharedXp); 601's scripts drew its on and off
            if (m != null) setInterfaceText(p, (m.player?.username ?: m.name) + "  (${m.player?.let { getStatLevel(it, core.game.node.entity.skill.Skills.DUNGEONEERING) } ?: "-"})", IFACE, NAMES[i])
        }
        setComponentVisibility(p, IFACE, LEADER_ICON, g == null)
        val leader = g?.leader == p.name
        setComponentVisibility(p, IFACE, FORM_BOX, g != null)
        setComponentVisibility(p, IFACE, LEAVE_BOX, g == null)
        setComponentVisibility(p, IFACE, INVITE_BOX, g == null || !leader)
        setComponentVisibility(p, IFACE, REJOIN_BOX, true)
        // 601's script set the two half-width buttons side by side; both start at the left
        PacketRepository.send(RepositionChild::class.java, ChildPositionContext(p, IFACE, INVITE_BOX, 96, 18))
        val (floor, complexity) = Parties.floorAndComplexity(p)
        setInterfaceText(p, "$floor", IFACE, FLOOR)
        setInterfaceText(p, "$complexity", IFACE, COMPLEXITY)
        val progress = Dungeoneering.progress(p)
        setInterfaceText(p, "${progress.current}", IFACE, CURRENT)
        setInterfaceText(p, "${progress.previous}", IFACE, PREVIOUS)
        setComponentVisibility(p, IFACE, GUIDE_ON, !Parties.guide(p)) // the tick
        DIMS.forEach { setComponentVisibility(p, IFACE, it, true) }
    }

    /** Every member's open panel, after a change to [p]'s party. */
    fun refreshParty(p: Player) {
        val g = Parties.group(p)
        (g?.let { Parties.members(it) } ?: listOf(p)).forEach { if (isOpen(it)) refresh(it) }
    }

    /** A click on [component] with [opcode] (155 the first option, 196 the second, 124 the third). */
    fun click(p: Player, component: Int, opcode: Int) {
        when (component) {
            CLOSE -> close(p)
            FORM -> if (Parties.form(p) != null) sendMessage(p, "You form a party.") else sendMessage(p, "Leave your Group Finder group first.")
            LEAVE -> Parties.leave(p)
            INVITE -> sendInputDialogue(p, false, "Enter the name of the player to invite:") { v ->
                val target = Repository.getPlayerByName(v.toString().trim().lowercase().replace(' ', '_'))
                val why = if (target == null) "${v.toString().trim()} is not online." else Parties.invite(p, target)
                why?.let { sendMessage(p, it) }
            }
            CHANGE_FLOOR -> FloorSelect.open(p)
            CHANGE_COMPLEXITY -> ComplexitySelect.open(p)
            RESET -> resetProgress(p)
            GUIDE -> Parties.toggleGuide(p)?.let { sendMessage(p, it) }
            in SHARED -> {
                val m = Parties.group(p)?.members?.getOrNull(SHARED.indexOf(component))
                val who = m?.player
                when {
                    m == null || m.name == p.name -> SharedXp.toggle(p)
                    who != null -> sendMessage(p, "${who.username} " + (if (SharedXp.on(who)) "receives" else "does not receive") + " shared experience.")
                }
            }
            in NAMES -> {
                val i = NAMES.indexOf(component)
                val m = Parties.group(p)?.members?.getOrNull(i) ?: return
                when (opcode) {
                    196 -> Parties.kick(p, m.name)?.let { sendMessage(p, it) }
                    124 -> Parties.promote(p, m.name)?.let { sendMessage(p, it) }
                    else -> m.player?.let { sendMessage(p, "${it.username}: Dungeoneering ${getStatLevel(it, core.game.node.entity.skill.Skills.DUNGEONEERING)}, combat ${it.properties.currentCombatLevel}.") }
                }
            }
        }
        refreshParty(p)
    }

    /** Reset: the current progress becomes the previous, so prestige is kept (Prestige page, 2010-04). */
    fun resetProgress(p: Player) {
        if (Dungeon.of(p) != null) { sendMessage(p, "You can't reset your progress inside a dungeon."); return }
        val g = Dungeoneering.progress(p)
        if (g.current == 0) { sendMessage(p, "You have no progress to reset."); return }
        g.reset()
        Dungeoneering.save(p, g)
        DaemonheimTasks.complete(p, DaemonheimTasks.Task.FROM_THE_TOP)
        sendMessage(p, "Your progress has been reset. Your prestige stays ${g.prestige} until you pass it.")
    }
}
