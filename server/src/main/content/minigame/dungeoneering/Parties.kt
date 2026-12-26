package content.minigame.dungeoneering

import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders
import core.tools.END_DIALOGUE

/**
 * Daemonheim's parties (the 2010 wiki's Dungeoneering and Ring of kinship pages): formed, joined and left through the
 * ring of kinship, up to five, the leader picking the floor and complexity. A party is a Group Finder group of the
 * Dungeoneering activity ([ACTIVITY]), so the Group Finder lists it for others to find and gives it its own channel; the
 * ring forms it with five places and people only, so nothing fills it but the leader's invites and those who join.
 */
object Parties {
    const val ACTIVITY = "dg"

    /** The Daemonheim peninsula: 601's six surface squares (13625-13627, 13881-13883). */
    val PENINSULA = ZoneBorders(3392, 3648, 3519, 3839)

    /** Floor and complexity the leader has set, by group id; unset, the party's deepest and highest. */
    private val chosen = HashMap<Int, Pair<Int, Int>>()
    /** The parties whose leader has turned guide mode on, by group id. */
    private val guided = HashSet<Int>()

    fun group(p: Player): GroupFinder.Group? = GroupFinder.groupOf(p)?.takeIf { it.activity.key == ACTIVITY }
    fun members(g: GroupFinder.Group): List<Player> = g.members.mapNotNull { it.player }
    fun isLeader(p: Player): Boolean = group(p)?.leader?.let { it == p.name } ?: true

    /** The party's own limits ([DungeonParty]) with every member's level and progress as they are now. */
    fun of(players: List<Player>): DungeonParty =
        DungeonParty(Dungeoneering.member(players.first())).apply { players.drop(1).forEach { join(Dungeoneering.member(it)) } }

    /** The limits of [p]'s party, or of [p] alone. */
    fun mine(p: Player): DungeonParty = of(group(p)?.let { members(it) } ?: listOf(p))

    /** [p]'s party's floor and complexity: the leader's choice where still open to all, else the deepest and highest. */
    fun floorAndComplexity(p: Player): Pair<Int, Int> {
        val g = group(p)
        val party = of(g?.let { members(it) } ?: listOf(p))
        val (f, c) = g?.let { chosen[it.id] } ?: (party.deepest to party.complexity)
        return f.coerceIn(1, party.deepest) to c.coerceIn(1, party.complexity)
    }

    /** The floor and complexity [p]'s party's leader chose, or null. */
    fun picked(p: Player): Pair<Int, Int>? = group(p)?.let { chosen[it.id] }

    /** Why [p]'s party would play another floor or complexity than its leader chose: a member it is shut to has joined since. Null if it would not. */
    fun lowered(p: Player): String? {
        val g = group(p) ?: return null
        val (f, c) = picked(p) ?: return null
        val party = of(members(g))
        return listOfNotNull(party.floorShut(f, p.username), party.complexityShut(c, p.username)).joinToString("<br>").ifEmpty { null }
    }

    /** The leader sets the floor or complexity: null, or why not. */
    fun choose(p: Player, floor: Int? = null, complexity: Int? = null): String? {
        val g = group(p) ?: form(p) ?: return "You cannot form a party now."
        if (g.leader != p.name) return "Only the party leader can change that."
        val party = of(members(g))
        val (f, c) = floorAndComplexity(p)
        val nf = floor ?: f; val nc = complexity ?: c
        party.floorShut(nf, p.username)?.let { return it }
        party.complexityShut(nc, p.username)?.let { return it }
        chosen[g.id] = nf to nc
        GroupFinder.changed(g)
        return null
    }

    /**
     * Guide mode (the Party Details' toggle, RuneHQ's 2010 guide): the leader's, as floor and complexity are (601's dark
     * overlay dims its box for the rest); on, the map marks the way to the boss and the floor pays 10% less.
     */
    fun guide(p: Player): Boolean = group(p)?.let { it.id in guided } == true

    /** The leader turns guide mode on or off: null, or why not. */
    fun toggleGuide(p: Player): String? {
        val g = group(p) ?: form(p) ?: return "You cannot form a party now."
        if (g.leader != p.name) return "Only the party leader can change that."
        if (!guided.remove(g.id)) guided += g.id
        return null
    }

    /** [p] forms a party of their own: they lead it. */
    fun form(p: Player): GroupFinder.Group? {
        group(p)?.let { return it }
        val a = Activities.get(ACTIVITY) ?: return null
        return GroupFinder.create(p, a, size = Floors.MAX_PARTY, kinds = GroupFinder.Kind.PEOPLE.bit, first = -1)
    }

    /** The leader invites [target]: they are asked, and join on yes. Null, or why not. */
    fun invite(leader: Player, target: Player): String? {
        if (target === leader) return "You want to party with yourself?"
        if (!PENINSULA.insideBorder(target.location) || Dungeon.of(target) != null)
            return "${target.username} is not on the Daemonheim peninsula and cannot be invited."
        val g = form(leader) ?: return "You cannot form a party now."
        GroupFinder.invite(leader, target)?.let { return it }
        openDialogue(target, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> { options("Join ${leader.username}'s party.", "Decline.", title = "${leader.username} invites you to a party"); stage = 1 }
                    1 -> { end(); stage = END_DIALOGUE; if (buttonID == 1) accept(target, g) else sendMessage(leader, "${target.username} declines your invitation.") }
                }
            }
        })
        return null
    }

    /** [p] takes an invitation to [g]. */
    fun accept(p: Player, g: GroupFinder.Group): String? = GroupFinder.join(p, g)?.also { sendMessage(p, it) }

    /** [p] leaves their party; inside a dungeon they leave it too, unfinished (2011: "Leave Party" ends your floor). */
    fun leave(p: Player) {
        Dungeon.of(p)?.let { it.reward(p, false); it.leave(p, false) }
        val g = group(p) ?: return
        g.member(p)?.let { GroupFinder.leave(g, it, why = "You leave the party.") }
        if (!GroupFinder.groups.containsKey(g.id)) { chosen.remove(g.id); guided.remove(g.id) }
        PartyPanel.close(p)
    }

    /** The leader removes [name] from the party. */
    fun kick(leader: Player, name: String): String? {
        val g = group(leader) ?: return "You are not in a party."
        if (g.leader != leader.name) return "Only the party leader can do that."
        val m = g.members.firstOrNull { it.name == name && it.name != leader.name } ?: return "$name is not in your party."
        m.player?.let { Dungeon.of(it)?.let { d -> d.reward(it, false); d.leave(it, false) } }
        GroupFinder.leave(g, m, why = "You have been removed from the party.")
        m.player?.let { PartyPanel.close(it) }
        return null
    }

    /** The leader hands the lead to [name]. */
    fun promote(leader: Player, name: String): String? {
        val g = group(leader) ?: return "You are not in a party."
        if (g.leader != leader.name) return "Only the party leader can do that."
        val m = g.members.firstOrNull { it.name == name && it.name != leader.name } ?: return "$name is not in your party."
        g.leader = m.name
        members(g).forEach { sendMessage(it, "${m.player?.username ?: m.name} now leads the party.") }
        GroupFinder.changed(g)
        return null
    }

    /** What the leader of [g] set, for the server the party goes to: floor, complexity, guide mode ([GroupFinder.carried]). */
    fun carried(g: GroupFinder.Group): List<Any?> = listOf(chosen[g.id]?.first, chosen[g.id]?.second, g.id in guided)
    fun arrived(g: GroupFinder.Group, set: List<*>?) {
        chosen.remove(g.id); guided.remove(g.id)
        if (set == null) return
        (set[0] as Number?)?.let { chosen[g.id] = it.toInt() to (set[1] as Number).toInt() }
        if (set[2] == true) guided += g.id
    }

    /** Tests: every party gone. */
    fun clear() { chosen.clear(); guided.clear() }
}
