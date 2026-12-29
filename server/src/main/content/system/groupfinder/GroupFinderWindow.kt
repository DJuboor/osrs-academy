package content.system.groupfinder

import content.system.groupfinder.Activities.Activity
import content.system.groupfinder.GroupFinder.Group
import content.system.groupfinder.GroupFinder.Kind
import core.api.LogoutListener
import core.api.TickListener
import core.api.sendMessage
import core.api.setInterfaceText
import core.game.component.Component
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.system.command.PlayerCommands
import core.game.world.repository.Repository
import platform.bots.NameIcon
import platform.rl.Gallery

/**
 * The Group Finder window, on 530's unused 807, laid out by the client's rt4.AcademyGroupFinder from two texts the
 * world sends as the Questing windows do: HEAD (the page and its fields, "|" between) and DATA (rows, "~" between, a
 * row's kind first). The pages:
 *  - LIST: a tab's activities (team, wait, greyed when off here), the selected one's needs, its open groups
 *    with their loot rule and needs and Join, the "Fill empty places with" ticks, Find group and Create;
 *  - CREATE: size, roles, needs, the loot chips, who may fill, people first; Create group and Back;
 *  - GROUP: Your group, the member panel: kind icon, name, combat level, role, Ready, the empty places'
 *    countdowns, the state strip; Ready, Teleport, Leave, and the leader's loot change until the group is in;
 *  - DUELS: the champions' kits with your rating, the fight-against ticks, people first, Find match;
 *  - MATCH: the member panel of a match: searching, then the opponent with their kind icon and tier, your chance, Fight.
 * Opened from the clan chat tab's Group Finder button (589:[CLAN_BUTTON], where Clan Setup was), "Invite ... to your group" on a player and
 * "Find match" on a champion (this client's own menu entries, sent as the player command /groupfinder invite|match <name>).
 */
object GroupFinderWindow {
    const val IFACE = 807
    const val CLOSE = 1
    const val HEAD = 2
    const val DATA = 3
    const val TAB = 10 // 10..13 the tabs, 14 Your group
    const val ROW = 20 // 20..39
    const val GROUP = 40 // 40..47: an open group's Join
    const val KIND = 50 // 50..54 by Kind
    const val FIND = 60
    const val CREATE = 61
    const val BACK = 62
    const val READY = 63
    const val TELEPORT = 64
    const val LEAVE = 65
    const val FIGHT = 66
    const val SIZE = 67 // 67 less, 68 more
    const val ROLE = 70 // 70 Tank, 71 Damage, 72 Any
    const val NEED = 73 // 73 combat, 74 the activity's own
    const val FIRST = 75 // 75..78
    const val LOOT = 80 // 80..82
    /** Your own row in the group, or the Listed-as card at Create: your place, the next free kind of it. */
    const val MY_ROLE = 83
    /** The clan chat tab's buttons: its own second button, once Clan Setup, opens the Group Finder
     *  (the client names it so); the gear the client adds above LootShare opens Clan Setup. */
    const val CLAN_TAB = 589
    const val CLAN_BUTTON = 9
    const val CLAN_SETUP = 40

    const val LIST = 0
    const val CREATE_PAGE = 1
    const val GROUP_PAGE = 2
    const val DUELS = 3
    const val MATCH = 4
    /** The state strip's "in" step, by tab. */
    val IN_LABEL = listOf("In the lair", "In the game", "Working", "Fighting")
    /** Open groups the list shows. */
    const val OPEN_ROWS = 3

    class Draft(val activity: Activity, p: Player) {
        var size = ((activity.min + activity.max + 1) / 2).coerceIn(activity.min, activity.max)
        var tanks = if (activity.tab == Activities.BOSSES && activity.places.isEmpty()) 1 else -1
        var combat = 0
        var needs = true
        var loot = if (activity.loot) GroupFinder.LOOT_SHARE else GroupFinder.LOOT_OFF
        var kinds = GroupFinder.filter(p)
        var first = 30
        /** The leader's own place, chosen on the Listed-as card ([MY_ROLE]); null: a person's default, Damage before Tank. */
        var role: String? = null

        /** The kinds of place the group will have (Group.places, distinct). */
        fun roles(): List<String> = when {
            activity.places.isNotEmpty() -> activity.places.take(size).distinct()
            tanks > 0 -> listOf("Tank", "Damage").filter { it == "Tank" || tanks < size }
            tanks == 0 -> listOf("Damage")
            else -> listOf("Any")
        }

        fun ownRole(): String = role?.takeIf { it in roles() } ?: roles().let { r -> r.firstOrNull { it == "Damage" } ?: r.first() }
    }

    class State {
        var page = LIST
        var tab = 0
        val sel = IntArray(4)
        var draft: Draft? = null
        var duelFirst = 30
        var listed: List<Int> = emptyList()
        var sentAt = 0L
    }

    private const val ATTR = "gf:window"
    fun state(p: Player): State = p.getAttribute<State>(ATTR, null) ?: State().also { p.setAttribute(ATTR, it) }

    fun isOpen(p: Player) = p.interfaceManager.opened?.id == IFACE

    /** Opens the window: Your group while in one (or looking for a match), else the tab last looked at. */
    fun open(p: Player, tab: Int? = null) {
        val s = state(p)
        s.page = when {
            tab != null -> if (tab == Activities.DUELS) DUELS else LIST
            GroupFinder.groupOf(p) != null -> GROUP_PAGE
            Match.searching(p) -> MATCH
            s.page == CREATE_PAGE || s.page == GROUP_PAGE || s.page == MATCH -> if (s.tab == Activities.DUELS) DUELS else LIST
            else -> s.page
        }
        if (tab != null) s.tab = tab
        if (!isOpen(p)) p.interfaceManager.open(Component(IFACE))
        refresh(p)
    }

    /** Opens the window at [a]: its open groups, and a group of one's own to list; or at Your group while in one. */
    fun open(p: Player, a: Activity) {
        if (GroupFinder.groupOf(p) != null) { open(p); return }
        state(p).sel[a.tab] = Activities.tab(a.tab).indexOf(a)
        open(p, a.tab)
    }

    fun refreshIfOpen(p: Player) { if (isOpen(p)) refresh(p) }

    fun refresh(p: Player) {
        val s = state(p)
        // the page follows the group: a member whose group ended, or who was matched, sees where they now are
        if (s.page == GROUP_PAGE && GroupFinder.groupOf(p) == null) s.page = if (Match.searching(p)) MATCH else if (s.tab == Activities.DUELS) DUELS else LIST
        if (s.page == MATCH && !Match.searching(p)) s.page = if (GroupFinder.groupOf(p) != null) GROUP_PAGE else DUELS
        val (head, data) = texts(p)
        s.sentAt = GroupFinder.now()
        setInterfaceText(p, data.joinToString("~"), IFACE, DATA)
        setInterfaceText(p, head, IFACE, HEAD) // last: the client lays out when HEAD changes
    }

    private fun String.clean() = replace("|", "/").replace("~", "-")
    fun row(vararg f: Any?) = f.joinToString("|") { it?.toString()?.clean() ?: "" }

    fun texts(p: Player): Pair<String, List<String>> {
        val s = state(p)
        return when (s.page) {
            CREATE_PAGE -> create(p, s)
            GROUP_PAGE -> group(p, GroupFinder.groupOf(p)!!)
            DUELS -> duels(p, s)
            MATCH -> match(p, Match.search(p)!!)
            else -> list(p, s)
        }
    }

    fun selected(s: State): Activity = Activities.tab(s.tab).let { it[s.sel[s.tab].coerceIn(0, it.size - 1)] }

    /** An activity's needs as the list says them: "70 Strength", "Combat 40", "none". */
    fun needs(a: Activity): String = (listOfNotNull(Activities.COMBAT_NEED[a.key]?.let { "Combat $it" }) + a.needs.map { it.text }).joinToString(", ").ifEmpty { "none" }

    /** An open group's line under its leader: the loot rule, and what it wants (its free places, the leader's combat). */
    fun rules(g: Group): String {
        val free = g.places().toMutableList().also { l -> g.members.forEach { l.remove(it.role) } }.filter { it != "Any" }.distinct()
        val want = when {
            free.isEmpty() -> ""
            g.activity.places.isNotEmpty() -> "wants " + free.joinToString(", ")
            else -> free.joinToString(", ") { "$it wanted" }
        }
        return listOf(lootLabel(g.activity, g.loot), want, if (g.combat > 0) "combat ${g.combat}+" else "").filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /** The loot rule as a listing says it: the bosses' rule, "own" for team skilling, nothing for a minigame (its rewards). */
    fun lootLabel(a: Activity, loot: Int) = if (a.loot) GroupFinder.LOOTS[loot] else if (a.tab == Activities.SKILLING) "own" else ""

    private fun kinds(a: Activity?, mask: Int, order: List<Kind> = Kind.values().toList()) =
        order.map { k -> val why = GroupFinder.why(a, k); row("K", k.ordinal, if ((mask and k.bit) != 0 && why.isEmpty()) 1 else 0, why) }

    private fun kindIcon(p: Player?) = p?.let { NameIcon.kind(it) } ?: NameIcon.HUMAN

    // ---- LIST ----
    private fun list(p: Player, s: State): Pair<String, List<String>> {
        val a = selected(s)
        val rows = ArrayList<String>()
        Activities.tab(s.tab).forEachIndexed { i, x -> rows.add(row("A", x.name, x.team, if (x.isOff()) "off" else GroupFinder.wait(x), x.icon, if (x.isOff()) 1 else 0, if (x === a) 1 else 0)) }
        val open = GroupFinder.open(a).sortedByDescending { it.asked.contains(p.name) || it.invited.containsKey(p.name) }.take(OPEN_ROWS)
        s.listed = open.map { it.id }
        for (g in open) {
            val leader = g.members.firstOrNull { it.name == g.leader }?.player
            rows.add(row("G", leader?.username ?: g.leader, kindIcon(leader), "${g.members.size}/${g.size}", rules(g),
                if (g.asked.contains(p.name) || g.invited.containsKey(p.name)) 1 else 0, g.loot))
        }
        rows += kinds(a, GroupFinder.filter(p))
        val busy = GroupFinder.groupOf(p) != null || Match.searching(p)
        return row(LIST, s.tab, a.name, needs(a), if (busy) 1 else 0, if (a.isOff()) 1 else 0) to rows
    }

    // ---- CREATE ----
    private fun create(p: Player, s: State): Pair<String, List<String>> {
        val d = s.draft ?: Draft(selected(s), p).also { s.draft = it }
        val a = d.activity
        val places = if (a.places.isNotEmpty()) a.places.take(d.size).joinToString(", ") else ""
        val listed = row("L", p.username, kindIcon(p), "1/${d.size}",
            listOf(lootLabel(a, d.loot), if (d.tanks > 0) "Tank" else "", if (d.roles().size > 1) "you: ${d.ownRole()}" else "", if (d.combat > 0) "${d.combat}+" else "").filter { it.isNotEmpty() }.joinToString(" · "), d.loot)
        val ownNeed = (listOfNotNull(Activities.COMBAT_NEED[a.key]?.let { "Combat $it" }) + a.needs.map { it.text }).joinToString(", ")
        return row(CREATE_PAGE, s.tab, a.name, a.icon, d.size, a.min, a.max, d.tanks, d.combat, if (d.needs) 1 else 0, ownNeed,
            d.loot, if (a.loot) 1 else 0, d.first, places) to (kinds(a, d.kinds) + listed)
    }

    // ---- GROUP ----
    private fun group(p: Player, g: Group): Pair<String, List<String>> {
        val rows = ArrayList<String>()
        for (m in g.members) {
            val q = m.player
            val note = listOfNotNull(if (m.player === p) "you" else null, if (q != null && (NameIcon.attributes(q) and NameIcon.ATTR_MOBILE) != 0) "on mobile" else null,
                when (m.kind) { Kind.RESIDENT -> "resident"; Kind.COPILOT -> "co-pilot"; Kind.BOT -> "scripted bot"; Kind.RL -> listOfNotNull(platform.agent.AiPlay.shown("RL agent"), m.tier).joinToString(", "); else -> null }).joinToString(", ")
            rows.add(row("M", kindIcon(q), q?.username ?: m.name, q?.properties?.currentCombatLevel ?: 0, m.role, note, if (m.ready || m.bot) 1 else 0,
                if (m.name == g.leader) 1 else 0, GroupFinder.share(g, m.name)?.let { "$it%" } ?: ""))
        }
        for ((name, until) in g.invited) rows.add(row("I", name, ((until - GroupFinder.now()) / 1000).coerceAtLeast(0)))
        val left = g.firstLeft()
        val fill = Kind.values().filter { it != Kind.PEOPLE && g.has(it) && !(it == Kind.COPILOT && platform.agent.AiPlay.off()) }.map { it.label.lowercase().removeSuffix("s") }
        repeat(g.room.coerceAtLeast(0)) {
            rows.add(row("E", left, when {
                fill.isEmpty() || left < 0 -> "A person may take it."
                // one line of the row's width: the group's Fills names who takes it after
                left > 0 -> "A person may take it for ${GroupFinder.clock(left)}, then it fills."
                else -> "Filling now."
            }))
        }
        val isLeader = g.leader == p.name
        val tp = when {
            g.activity.at == null -> "none"
            GroupFinder.teleportLeft(p) > 0 -> GroupFinder.clock(GroupFinder.teleportLeft(p) / 1000)
            else -> ""
        }
        val me = g.member(p)
        val elapsed = if (g.inSince > 0) GroupFinder.clock((GroupFinder.now() - g.inSince) / 1000) else ""
        return row(GROUP_PAGE, g.name, g.activity.name, g.members.firstOrNull { it.name == g.leader }?.player?.username ?: g.leader, g.loot, g.state, g.members.size, g.size, if (isLeader) 1 else 0, tp,
            if (me?.ready == true) 1 else 0, g.kinds, if (isLeader && g.state < GroupFinder.IN && g.activity.loot) 1 else 0, g.kills, elapsed,
            if (g.activity.loot) 1 else 0, g.activity.icon, IN_LABEL[g.activity.tab], g.activity.min, g.activity.max, g.members.size + g.invited.size) to rows
    }

    // ---- DUELS ----
    private fun duels(p: Player, s: State): Pair<String, List<String>> {
        val k = s.sel[Activities.DUELS].coerceIn(0, Gallery.KITS.size - 1)
        val kit = Gallery.KITS[k]
        val rows = ArrayList<String>()
        Gallery.KITS.forEachIndexed { i, x ->
            val (r, games) = Match.rating(p, x)
            rows.add(row("D", "${Gallery.kit(x)} 1v1", r?.let { "%,d".format(it) } ?: "Novice ${games.coerceAtMost(Match.NOVICE_GAMES)}/${Match.NOVICE_GAMES}", "-", if (i == k) 1 else 0))
        }
        rows += kinds(null, GroupFinder.filter(p), listOf(Kind.PEOPLE, Kind.RL, Kind.RESIDENT, Kind.COPILOT, Kind.BOT))
        val (r, _) = Match.rating(p, kit)
        val tiers = Match.champions().filter { it.kit == kit }.mapNotNull { it.tier }.distinct().size
        return row(DUELS, k, "${Gallery.kit(kit)} 1v1", r?.let { "%,d".format(it) } ?: "Novice", r?.let { "%,d to %,d".format(it - Match.RANGE, it + Match.RANGE) } ?: "other Novices",
            s.duelFirst, if (Match.searching(p)) 1 else 0, if (tiers > 0) "$tiers tier${if (tiers > 1) "s" else ""}" else "") to rows
    }

    // ---- MATCH ----
    private fun match(p: Player, m: Match.Search): Pair<String, List<String>> {
        val rows = ArrayList<String>()
        rows.add(row("M", kindIcon(p), p.username, p.properties.currentCombatLevel, m.rating?.let { "%,d".format(it) } ?: "Novice", "you", if (m.fight) 1 else 0, 0, ""))
        var chance = ""
        m.champ?.let { c ->
            rows.add(row("M", NameIcon.RL_AGENT, c.player.username, c.player.properties.currentCombatLevel, listOfNotNull(c.tier, c.rating?.let { "%,d".format(it) }).joinToString(" "), "champion", 1, 0, ""))
            chance = "${Match.chance(m.rating, c.rating)}%"
        }
        m.person?.let { o ->
            rows.add(row("M", kindIcon(o.player), o.player.username, o.player.properties.currentCombatLevel, o.rating?.let { "%,d".format(it) } ?: "Novice", "", if (o.fight) 1 else 0, 0, ""))
            chance = "${Match.chance(m.rating ?: Match.NOVICE_RATING, o.rating ?: Match.NOVICE_RATING)}%"
        }
        val waited = GroupFinder.clock((GroupFinder.now() - m.since) / 1000)
        val left = if ((m.kinds and Kind.RL.bit) == 0 || m.first < 0) -1 else ((m.since + m.first * 1000L - GroupFinder.now()) / 1000).coerceAtLeast(0)
        return row(MATCH, "${Gallery.kit(m.kit)} 1v1", if (m.found) GroupFinder.MATCHED else GroupFinder.SEARCHING, waited, chance, left, if (m.fight) 1 else 0) to rows
    }

    // ---- clicks ----

    fun click(p: Player, opcode: Int, button: Int): Boolean {
        if (!isOpen(p)) return true
        val s = state(p)
        val g = GroupFinder.groupOf(p)
        fun say(why: String?) { why?.let { sendMessage(p, it) } }
        when (button) {
            CLOSE -> { p.interfaceManager.close(); return true }
            in TAB until TAB + 4 -> { s.tab = button - TAB; s.page = if (s.tab == Activities.DUELS) DUELS else LIST }
            TAB + 4 -> s.page = if (g != null) GROUP_PAGE else if (Match.searching(p)) MATCH else s.page
            in ROW until ROW + 20 -> {
                val i = button - ROW
                if (s.page == DUELS) { if (i < Gallery.KITS.size) s.sel[Activities.DUELS] = i }
                else if (s.page == LIST) Activities.tab(s.tab).getOrNull(i)?.let { a -> s.sel[s.tab] = i; if (a.isOff()) say("${a.name} is off on this world.") }
            }
            in GROUP until GROUP + OPEN_ROWS -> s.listed.getOrNull(button - GROUP)?.let { GroupFinder.groups[it] }?.let { say(GroupFinder.join(p, it)) }
            in KIND until KIND + 5 -> {
                val k = Kind.values()[button - KIND]
                val a = if (s.page == DUELS) null else s.draft?.activity?.takeIf { s.page == CREATE_PAGE } ?: selected(s)
                val why = GroupFinder.why(a, k)
                when {
                    k == Kind.PEOPLE && s.page != CREATE_PAGE -> say("People may always take a place.")
                    why.isNotEmpty() -> say("${k.label}: $why${if (why == "off") " on this world" else ""}.")
                    s.page == CREATE_PAGE -> s.draft?.let { it.kinds = it.kinds xor k.bit }
                    else -> GroupFinder.setFilter(p, GroupFinder.filter(p) xor k.bit)
                }
            }
            FIND -> if (s.page == DUELS) { say(Match.find(p, Gallery.KITS[s.sel[Activities.DUELS].coerceIn(0, 3)], GroupFinder.filter(p), s.duelFirst)) ; if (Match.searching(p)) s.page = MATCH }
                else if (s.page == LIST) { say(GroupFinder.find(p, selected(s), GroupFinder.filter(p))); if (GroupFinder.groupOf(p) != null) s.page = GROUP_PAGE }
            CREATE -> if (s.page == LIST) {
                    val a = selected(s)
                    if (a.isOff()) say("${a.name} is off on this world.") else if (g != null) say("You are in a group already: leave it first.") else { s.draft = Draft(a, p); s.page = CREATE_PAGE }
                } else if (s.page == CREATE_PAGE) s.draft?.let { d ->
                    if (GroupFinder.create(p, d.activity, d.size, d.tanks, d.combat, d.needs, d.loot, d.kinds, d.first, d.ownRole()) != null) { s.page = GROUP_PAGE; s.draft = null }
                    else say(if (Match.searching(p)) "You are looking for a duel: leave that first." else if (g != null) "You are in a group already: leave it first." else "${d.activity.name} is off on this world.")
                }
            BACK -> { s.page = LIST; s.draft = null }
            READY -> g?.member(p)?.let { GroupFinder.ready(g, it) }
            MY_ROLE -> if (s.page == CREATE_PAGE) s.draft?.let { d -> d.roles().let { r -> if (r.size < 2) say("${d.activity.name} has one kind of place here.") else d.role = r[(r.indexOf(d.ownRole()) + 1) % r.size] } }
                else if (g != null) g.member(p)?.let { say(GroupFinder.cycleRole(g, it)) }
            TELEPORT -> if (g != null) { say(GroupFinder.teleport(p)); if (GroupFinder.groupOf(p) != null && GroupFinder.teleportLeft(p) > 0) p.interfaceManager.close() }
            LEAVE -> if (g != null) g.member(p)?.let { GroupFinder.leave(g, it) } else if (Match.searching(p)) Match.cancel(p)
            FIGHT -> { say(Match.fight(p)); if (!isOpen(p)) return true }
            SIZE, SIZE + 1 -> {
                val step = if (button == SIZE) -1 else 1
                if (s.page == GROUP_PAGE && g != null) say(GroupFinder.resize(g, p, g.size + step))
                else if (s.page == CREATE_PAGE) s.draft?.let {
                    it.size = (it.size + step).coerceIn(it.activity.min, it.activity.max)
                    if (it.tanks > it.size) it.tanks = it.size
                }
            }
            ROLE -> s.draft?.let { if (it.activity.places.isEmpty()) it.tanks = if (it.tanks < 0) 1 else (it.tanks + 1) % (minOf(2, it.size) + 1) }
            ROLE + 1 -> s.draft?.let { if (it.activity.places.isEmpty()) it.tanks = 0 }
            ROLE + 2 -> s.draft?.let { it.tanks = -1 }
            NEED -> s.draft?.let { it.combat = GroupFinder.COMBATS[(GroupFinder.COMBATS.indexOf(it.combat) + 1) % GroupFinder.COMBATS.size] }
            NEED + 1 -> s.draft?.let { it.needs = !it.needs }
            in FIRST until FIRST + 4 -> GroupFinder.FIRSTS[button - FIRST].let { f -> if (s.page == DUELS) s.duelFirst = f else s.draft?.let { it.first = f } }
            in LOOT until LOOT + 3 -> {
                val loot = button - LOOT
                if (s.page == CREATE_PAGE) s.draft?.let { if (it.activity.loot) it.loot = loot else say("Nothing drops in ${it.activity.name}: everyone keeps what they make.") }
                else if (g != null) say(GroupFinder.setLoot(g, loot, p))
            }
            else -> return false
        }
        if (isOpen(p)) refresh(p)
        return true
    }

    /** "Invite <name> to your group" (this client's entry on a player, while leading with room). */
    fun invite(p: Player, name: String) {
        val t = Repository.getPlayerByName(name.trim().lowercase().replace(' ', '_'))
        if (t == null || t === p || !t.location.withinDistance(p.location, 16)) { sendMessage(p, "They are not here."); return }
        GroupFinder.invite(p, t)?.let { sendMessage(p, it) }
    }

    /** "Find match" on a champion: the Duels tab on its kit. */
    fun findMatch(p: Player, name: String) {
        val c = Repository.getPlayerByName(name.trim().lowercase().replace(' ', '_'))
        val kit = c?.getAttribute<String?>(platform.rl.Env.CHAMPION, null)
        if (c == null || kit == null) { sendMessage(p, "${name.ifBlank { "That" }} is not one of the arena's champions waiting now."); return }
        if (!c.location.withinDistance(p.location, 16)) { sendMessage(p, "${c.username} waits in the Duel Arena lobby: find a match standing near it."); return }
        state(p).sel[Activities.DUELS] = Gallery.KITS.indexOf(kit).coerceAtLeast(0)
        open(p, Activities.DUELS)
    }

    /** Once a second, the pages with a clock on them again (the countdowns, the match's wait). */
    fun tick() {
        val now = GroupFinder.now()
        for (m in GroupFinder.groups.values.flatMap { it.members }.mapNotNull { it.player } + Match.searches.values.map { it.player }) {
            val s = m.getAttribute<State>(ATTR, null) ?: continue
            if ((s.page == GROUP_PAGE || s.page == MATCH) && now - s.sentAt >= 1000 && isOpen(m)) refresh(m)
        }
    }
}

class GroupFinderListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(GroupFinderWindow.IFACE) { player, _, opcode, button, _, _ -> GroupFinderWindow.click(player, opcode, button) }
        on(GroupFinderWindow.CLAN_TAB, GroupFinderWindow.CLAN_BUTTON) { player, _, _, _, _, _ ->
            if (player.interfaceManager.opened != null && !GroupFinderWindow.isOpen(player)) sendMessage(player, "Close the window you have open first.")
            else GroupFinderWindow.open(player)
            true
        }
        on(GroupFinderWindow.CLAN_TAB, GroupFinderWindow.CLAN_SETUP) { player, _, _, _, _, _ ->
            if (player.interfaceManager.opened != null) sendMessage(player, "Please close the interface you have open before using 'Clan Setup'")
            else core.game.system.communication.ClanRepository.openSettings(player)
            true
        }
    }
}

class GroupFinderTicker : TickListener {
    override fun tick() {
        GroupFinder.tick()
        GroupFinderWindow.tick()
    }
}

/** A logout leaves the group (its next login joins the player's own channel again) or the match search. */
class GroupFinderLogout : LogoutListener {
    override fun logout(player: Player) {
        GroupFinder.groupOf(player)?.let { g -> g.member(player)?.let { GroupFinder.leave(g, it, home = false) } }
        Match.cancel(player, "")
    }
}

/** `/groupfinder` opens it, a player command ([PlayerCommands]); the client's own menu entries send /groupfinder invite <name>
 *  and /groupfinder match <name>. As a `::` command a player without rights could not use those on a world with
 *  player_commands off. */
class GroupFinderCommands : core.api.Commands {
    override fun defineCommands() {
        PlayerCommands.register("groupfinder", "/groupfinder", "open the Group Finder") { player, args ->
            val name = args.drop(1).joinToString(" ").lowercase()
            // not over a bank, a trade or any other window (it would open on top of one)
            if (player.interfaceManager.opened != null && !GroupFinderWindow.isOpen(player)) return@register sendMessage(player, "Close what you have open first.")
            when (args.getOrNull(0)) {
                "invite" -> GroupFinderWindow.invite(player, name)
                "match" -> GroupFinderWindow.findMatch(player, name)
                else -> GroupFinderWindow.open(player)
            }
        }
    }
}
