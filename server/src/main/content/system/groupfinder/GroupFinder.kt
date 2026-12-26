package content.system.groupfinder

import content.minigame.dungeoneering.Parties
import content.system.CoinShare
import content.system.groupfinder.Activities.Activity
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.setVarp
import core.api.getVarp
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.TeleportManager
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.repository.Repository
import platform.agent.AgentSession
import platform.bots.NameIcon
import org.json.simple.JSONObject

/**
 * The Group Finder's groups (content.system.groupfinder.GroupFinderWindow draws them on 807). A group
 * is a clan channel of its own, `group <n>` (Group 41), so the leader's own channel is untouched and LootShare and
 * CoinShare work on it as on any channel: the loot rule chosen at Create is that channel's "Who can LootShare" and
 * CoinShare (the same setting Clan Setup's CoinShare row sets). Members are ranked Recruit in it and nobody else can join
 * it by name; each goes back to the channel they were in when they leave.
 *
 * Places: a person joins from Open groups (People ticked), by Find group, or by the leader's invite (whatever the
 * ticks). After the group's people-first time an empty place is filled every [FILL_EVERY_MS] from the ticked kinds
 * ([fill]): an idle scripted bot of the activity's minigame, or an invite to a resident or co-pilot online, which its
 * agent takes with the `group` tool (the place is held for it [INVITE_MS]). An agent's invite holds its place from people
 * and from more invites only: while one waits, the next fill is a kind that joins at once (an RL agent, a scripted bot),
 * which takes the waiting invite's place when no other is free, so agents that never answer (most residents) never
 * keep a group from filling. A group with no person left ends (M3).
 *
 * State, shown on the member panel's strip: forming, all ready (every place taken and ready), in (the first kill by a
 * member), done. The leader may change the loot rule until the group is in. Teleport goes to the activity, once every
 * [TELEPORT_WAIT_MS] (OSRS's grouping teleport's 20 minutes).
 */
object GroupFinder {
    /** The kinds a place can be filled with: the name icons' kinds, grouped (platform.bots.NameIcon). */
    enum class Kind(private val name0: String) {
        PEOPLE("People"), COPILOT("Co-pilots"), RESIDENT("Residents"), RL("RL agents"), BOT("Scripted bots");
        /** As players read it: the trained fighters are trained bots where the world has AI play off (platform.agent.AiPlay). */
        val label: String get() = platform.agent.AiPlay.shown(name0)
        val bit: Int get() = 1 shl ordinal
    }

    /** varp 3465: the fill filter a player last chose (bits by [Kind]); 3466: their group's state (bits 0-2), activity
     *  (3-10), leader (11) and room (12), which the client reads for Invite; 3467 bit 0: their clan tab is a group's. */
    const val VARP_FILTER = 3465
    const val VARP_STATE = 3466
    const val VARP_CLAN = 3467

    const val NONE = 0
    const val FORMING = 1
    const val READY = 2
    const val IN = 3
    const val DONE = 4
    const val SEARCHING = 5
    const val MATCHED = 6
    val STATES = listOf("", "Forming", "All ready", "In", "Done", "Searching", "Match found")

    const val FILL_EVERY_MS = 10_000L
    const val INVITE_MS = 60_000L
    const val TELEPORT_WAIT_MS = 20 * 60_000L
    /** People first: the seconds a place waits for a person before a ticked kind may take it; -1 Always (never). */
    val FIRSTS = listOf(0, 30, 120, -1)
    /** The leader's combat level need, in steps: none, 70+ ... 120+. */
    val COMBATS = listOf(0, 70, 90, 100, 110, 120)
    const val LOOT_OFF = 0
    const val LOOT_SHARE = 1
    const val LOOT_COIN = 2
    val LOOTS = listOf("FFA", "LootShare", "CoinShare")
    /** A player's last grouping teleport, wall time. */
    const val TELEPORTED = "/save:gf:teleported"
    /** The kinds a new player's filter ticks: People, Residents, RL agents and Scripted bots (Co-pilots asked for). */
    val DEFAULT_FILTER = Kind.PEOPLE.bit or Kind.RESIDENT.bit or Kind.RL.bit or Kind.BOT.bit

    /** The clock the timers read; tests set it. Wall time (GameClock.wallMillis): a person waits in real seconds on every world, and the teleport's saved wait outlives a restart. */
    var now: () -> Long = platform.clock.GameClock::wallMillis

    class Member(val name: String, var player: Player?, val kind: Kind, var role: String, val home: String?, val lootShare: Boolean, scripted: Boolean = false) {
        var ready = false
        /** A minigame's bot its controller runs (a scripted bot, or one whose fighting is RL): it sits in the group's
         *  channel unless it has one of its own (Clan Wars' bots live in theirs), and never leaves the group for that. */
        val bot: Boolean = kind == Kind.BOT || scripted
        /** What the window says of an RL member beside "RL agent": its policy's label (checked, untested, a note). */
        var tier: String? = null
    }

    class Group(val id: Int, val activity: Activity, var leader: String, val clan: ClanRepository) {
        var size = activity.min
        /** Tanks wanted (the rest Damage), or -1: any role. Activities with places of their own ignore it. */
        var tanks = -1
        var combat = 0
        /** The activity's own needs are checked on Join. */
        var needs = true
        var loot = LOOT_OFF
        var kinds = Kind.PEOPLE.bit
        var first = 30
        val created = now()
        var nextFill = 0L
        var state = FORMING
        var kills = 0
        var inSince = 0L
        val members = ArrayList<Member>()
        /** Agents (residents, co-pilots) invited by a fill, and until when their place is held. People's invites: [asked]. */
        val invited = LinkedHashMap<String, Long>()
        /** People the leader invited: they may join whatever the ticks say. */
        val asked = HashSet<String>()
        /** Each member's share of the fights so far: damage dealt plus half the damage taken (CoinShare.weight). */
        val shares = LinkedHashMap<String, Double>()
        /** People of a group on its way from one server to the next, there or not yet ([crossed], [arrived]): their places are kept meanwhile. */
        var coming = emptyList<String>()
        /** The bars the Party Panel last had of each of them ([PartyStatus.bars]). */
        val bars = HashMap<String, Map<String, Any?>>()
        /** Who led it when the first of them went. */
        var led: String? = null

        val room: Int get() = size - members.size - invited.size
        fun member(p: Player): Member? = members.firstOrNull { it.player === p || it.name == p.name }
        fun has(kind: Kind) = (kinds and kind.bit) != 0
        val name: String get() = "Group $id"

        /** The places in order (roles, jobs, or Tank/Damage), [size] of them. */
        fun places(): List<String> = when {
            activity.places.isNotEmpty() -> List(size) { activity.places.getOrElse(it) { "Any" } }
            tanks >= 0 -> List(size) { if (it < tanks) "Tank" else "Damage" }
            else -> List(size) { "Any" }
        }

        /** The first place no member holds; [prefer] first when one of it is free (a person takes Damage before Tank). */
        fun freePlace(prefer: String? = null): String {
            val taken = members.map { it.role }.toMutableList()
            val free = places().filter { !taken.remove(it) }
            return free.firstOrNull { it == prefer } ?: free.firstOrNull() ?: "Any"
        }

        /** The people-first time left, in seconds; 0 once a ticked kind may fill; -1 never (Always, or no kind ticked). */
        fun firstLeft(): Long {
            if (first < 0 || (kinds and Kind.PEOPLE.bit.inv()) == 0) return -1
            return ((created + first * 1000L - now()) / 1000).coerceAtLeast(0)
        }
    }

    val groups = LinkedHashMap<Int, Group>()
    private var nextId = 1
    /** How long recent groups took to fill, per activity: the list's Wait column. */
    private val waits = HashMap<String, ArrayDeque<Long>>()

    fun groupOf(p: Player): Group? = groups.values.firstOrNull { it.member(p) != null }
    fun byClan(clan: ClanRepository?): Group? = if (clan == null) null else groups.values.firstOrNull { it.clan === clan }
    /** The groups of [a] taking members: with room, or a place a person may take from a bot, an RL member or a resident ([yields]). */
    fun open(a: Activity): List<Group> = groups.values.filter { it.activity === a && it.state == FORMING && (it.room > 0 || yields(it) != null) }

    /** People first: nothing but a person keeps a place a person wants. The member a person
     *  joining [g] full takes the place of, while a person is in it: the last scripted bot to join, else the last RL
     *  member (a boss's character or a minigame's bot), else the last resident; null when every member is a person. */
    fun yields(g: Group): Member? = if (g.members.none { human(it) }) null else
        listOf(Kind.BOT, Kind.RL, Kind.RESIDENT).firstNotNullOfOrNull { k -> g.members.lastOrNull { it.kind == k } }

    /** The list's Wait: the mean time recent groups of [a] took to fill, "-" when none has. */
    fun wait(a: Activity): String = waits[a.key]?.takeIf { it.isNotEmpty() }?.let { clock(it.average().toLong() / 1000) } ?: "-"

    fun clock(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

    /** The kind a player's places count as. */
    fun kindOf(p: Player): Kind = when (if (p.details.rank == Rights.REGULAR_PLAYER) NameIcon.machine(p) else NameIcon.kind(p)) { // past a crown that is only shown (platform.live.Staff.crown)
        NameIcon.BOT -> Kind.BOT
        NameIcon.RL_AGENT -> Kind.RL
        NameIcon.RESIDENT -> Kind.RESIDENT
        else -> if ((NameIcon.attributes(p) and NameIcon.ATTR_COPILOT) != 0) Kind.COPILOT else Kind.PEOPLE
    }

    /** A person at the controls (people and co-pilots' owners): a group with none of them left ends. */
    private fun human(m: Member) = human(m.kind)
    private fun human(k: Kind) = k == Kind.PEOPLE || k == Kind.COPILOT

    // ---- the filter: which kinds exist for an activity ----

    /** Why [kind] cannot fill places of [a] here ("" when it can): nobody trained or taught for it, or switched off. */
    fun why(a: Activity?, kind: Kind): String = when (kind) {
        Kind.PEOPLE, Kind.COPILOT -> ""
        Kind.RESIDENT -> if (a != null && !a.taught) "not taught" else if (agents(Kind.RESIDENT).isEmpty()) "off" else ""
        Kind.RL -> if (a != null) RlMembers.why(a) else if (Match.champions().isEmpty()) "off" else ""
        Kind.BOT -> if (a == null) "no kit" else if (a.bots == null) "none here" else if (!Activities.hasBots(a)) "off" else ""
    }

    /** A player's fill filter (varp 3465), defaulting to [DEFAULT_FILTER] until they choose. */
    fun filter(p: Player): Int = getVarp(p, VARP_FILTER).let { if ((it and 0x40) == 0) DEFAULT_FILTER else it and 0x1f }

    fun setFilter(p: Player, mask: Int) = setVarp(p, VARP_FILTER, (mask and 0x1f) or 0x40, true)

    /** The filter as it applies to [a]: People always, and only the kinds that can fill its places. */
    fun usable(a: Activity?, mask: Int): Int = Kind.values().filter { (mask and it.bit) != 0 && why(a, it).isEmpty() }.fold(Kind.PEOPLE.bit) { m, k -> m or k.bit }

    // ---- needs ----

    /** What [p] lacks for [g] ("" when nothing): the leader's combat level and, while ticked, the activity's own needs. */
    fun lacks(p: Player, g: Group): String {
        val cb = p.properties.currentCombatLevel
        if (g.combat > 0 && cb < g.combat) return "combat ${g.combat}+"
        if (!g.needs) return ""
        Activities.COMBAT_NEED[g.activity.key]?.let { if (cb < it) return "combat $it" }
        for (n in g.activity.needs) {
            if (n.quest != null && !isQuestComplete(p, n.quest)) return n.quest.questName
            if (n.skill >= 0 && p.skills.getStaticLevel(n.skill) < n.level) return n.text
        }
        return ""
    }

    // ---- the lifecycle ----

    /** [leader] creates a group for [a]; null with the reason in [refused] when they cannot. */
    fun create(leader: Player, a: Activity, size: Int = a.min, tanks: Int = -1, combat: Int = 0, needs: Boolean = true, loot: Int = LOOT_OFF,
               kinds: Int = Kind.PEOPLE.bit, first: Int = 30, role: String? = null): Group? {
        if (refuse(leader, a) != null) return null
        val id = nextId++
        val g = Group(id, a, leader.name, channel(id))
        g.size = size.coerceIn(a.min, a.max)
        g.tanks = if (a.places.isEmpty() && tanks >= 0) tanks.coerceAtMost(g.size) else -1
        g.combat = combat
        g.needs = needs
        g.kinds = usable(a, kinds)
        g.first = first
        groups[id] = g
        add(g, leader, kindOf(leader)).let { m -> if (role != null && role in g.places()) m.role = role } // the place chosen at Create
        setLoot(g, if (a.loot) loot else LOOT_OFF, null)
        leader.sendMessage("You lead ${g.name}: ${a.name}, ${g.size} places. It is listed under Open groups.")
        return g
    }

    private fun channel(id: Int) = ClanRepository("group $id").also {
        it.name = "Group $id"
        it.joinRequirement = ClanRank.RECRUIT // members only: nobody joins it by typing its name
        it.kickRequirement = ClanRank.OWNER
        ClanRepository.getClans()[it.owner] = it
    }

    /** Why [p] cannot start or join a group for [a], or null. */
    private fun refuse(p: Player, a: Activity): String? = when {
        groupOf(p) != null -> "You are in a group already: leave it first."
        Match.searching(p) -> "You are looking for a duel: leave that first."
        a.isOff() -> "${a.name} is off on this world."
        else -> null
    }

    /** [p] joins [g] from Open groups (or an invite, or an agent's `group` tool); null, or why not. */
    fun join(p: Player, g: Group): String? {
        if (g.member(p) != null) return "You are in this group."
        refuse(p, g.activity)?.let { return it }
        if (g.state != FORMING) return "${g.name} is no longer taking members."
        val kind = kindOf(p)
        if (human(kind) && (g.room <= 0 || g.members.size >= g.size) && lacks(p, g).isEmpty() && (g.has(kind) || p.name in g.asked)) {
            val held = g.invited.keys.firstOrNull { RlMembers.runs.containsKey(it) } // a member still logging in: its hold goes
            if (held != null) g.invited.remove(held) else yields(g)?.let { m -> RlMembers.say(m.name, "${p.username} takes my place: leaving."); leave(g, m, why = "${p.username} takes your place.") }
        }
        val invited = g.invited.remove(p.name) != null || g.asked.remove(p.name)
        if (!invited && !g.has(kind)) return "${g.name} is not taking ${kind.label.lowercase()}."
        if (!invited && g.room <= 0) return "${g.name} is full."
        if (g.members.size >= g.size) return "${g.name} is full."
        lacks(p, g).takeIf { it.isNotEmpty() }?.let { return "${g.name} needs $it." }
        add(g, p, kind)
        g.members.forEach { it.player?.takeIf { q -> q !== p }?.sendMessage("${p.username} joins ${g.name} (${g.members.size}/${g.size}).") }
        p.sendMessage("You join ${g.name}: ${g.activity.name}. Talking in its clan channel.")
        changed(g)
        return null
    }

    /** Find group: the first open group of [a] that takes [p] and that [p] meets the needs of, else a new one led by [p]. */
    fun find(p: Player, a: Activity, mask: Int, size: Int = a.min): String? {
        refuse(p, a)?.let { return it }
        val kind = kindOf(p)
        val g = open(a).firstOrNull { it.has(kind) && lacks(p, it).isEmpty() && (it.room > 0 || human(kind)) }
        if (g != null) return join(p, g)
        create(p, a, size, kinds = mask) ?: return "You cannot start a group now."
        p.sendMessage("No open group of ${a.name} had room for you: you lead a new one, listed for others to join.")
        return null
    }

    private fun add(g: Group, p: Player, kind: Kind, scripted: Boolean = false): Member {
        val bot = kind == Kind.BOT || scripted
        val home = if (bot) null else p.communication.clan?.owner
        // a person is not made the tank by joining first: Damage when one is free, Tank only when nothing else is
        val m = Member(p.name, p, kind, g.freePlace(if (kind == Kind.PEOPLE) "Damage" else null), home, p.communication.isLootShare, scripted)
        g.members.add(m)
        if (bot) { if (p.communication.clan == null) talkIn(g, p); return m }
        p.communication.clan?.takeIf { it !== g.clan }?.leave(p, true, "You have left the channel.:clan:")
        talkIn(g, p)
        lootShare(p, g.loot != LOOT_OFF)
        if (g.members.size == g.size) waits.getOrPut(g.activity.key) { ArrayDeque() }.apply { addLast(now() - g.created); if (size > 10) removeFirst() }
        return m
    }

    private fun talkIn(g: Group, p: Player) {
        g.clan.rank(p.name, ClanRank.RECRUIT)
        g.clan.enter(p)
        p.communication.clan = g.clan
    }

    /** A bot of the group [g] was on the server before, here with the rest of the world's (platform.bots.Along), sits in it again; one in a game of its own by now does not. */
    private fun seat(g: Group, was: List<*>) {
        val c = g.activity.bots?.invoke() ?: return
        val bot = c.bots.firstOrNull { it.name == was[0] && !c.inGame(it) }?.player ?: return
        if (g.members.size >= g.size) return
        groupOf(bot)?.let { o -> if (o.members.any { !it.bot }) return; leave(o, o.member(bot)!!) }
        val kind = Kind.values().firstOrNull { it.name == was[1] } ?: return
        add(g, bot, kind, scripted = true).let { it.role = was[2] as String; it.tier = was[3] as String? }
    }

    /** The name others see: a bot's own has its number on this server in it. */
    private val Member.shown get() = player?.username ?: name

    /** A bot out of [g]'s channel, if it sat in it. */
    private fun botOut(g: Group, p: Player) {
        if (p.communication.clan !== g.clan) return
        g.clan.leave(p, true, "")
        g.clan.rank(p.name, ClanRank.NONE)
        p.communication.clan = null
    }

    /** [m] leaves [g]: back to the channel they were in ([home] false: a logout, which only clears it). */
    fun leave(g: Group, m: Member, home: Boolean = true, why: String = "You have left ${g.name}.") {
        if (!g.members.remove(m)) return
        g.shares.remove(m.name)
        if (m.kind == Kind.RL && !m.bot) RlMembers.gone(m.name)
        val p = m.player
        if (p != null && m.bot) botOut(g, p)
        if (p != null && !m.bot) {
            if (p.communication.clan === g.clan) g.clan.leave(p, true, why + ":clan:") else p.sendMessage(why)
            g.clan.rank(m.name, ClanRank.NONE)
            p.communication.clan = null
            lootShare(p, m.lootShare)
            if (home) m.home?.let { ClanRepository.get(it) }?.let { c -> if (c.enter(p)) p.communication.clan = c }
            else p.communication.currentClan = m.home // a logout: the next login joins their own channel again
            state(p, null)
        }
        if (g.state == READY) g.state = FORMING
        if (g.members.none { human(it) }) { end(g, "${g.name} has ended: no person is left in it."); return }
        if (m.name == g.leader) {
            g.leader = (g.members.firstOrNull { human(it) } ?: g.members.first()).name
            g.members.forEach { it.player?.sendMessage("${g.leader} now leads ${g.name}.") }
        }
        changed(g)
    }

    /** [m] takes the next of [g]'s kinds of place that is free (a player picks their own role, by a click on
     *  their row); null, or why not. Places are set once the group is in. */
    fun cycleRole(g: Group, m: Member): String? {
        if (g.state >= IN) return "Your place is set once ${g.name} is in."
        val roles = g.places().distinct()
        if (roles.size < 2) return "${g.name} has one kind of place."
        val taken = g.members.filter { it !== m }.map { it.role }.toMutableList()
        val free = g.places().filter { !taken.remove(it) }
        val at = roles.indexOf(m.role)
        val next = (1 until roles.size).map { roles[(at + it).mod(roles.size)] }.firstOrNull { it in free } ?: return "No other place in ${g.name} is free."
        m.role = next
        changed(g)
        return null
    }

    /** The group ends: everyone back to their own channel, the channel gone. */
    fun end(g: Group, why: String) {
        g.state = DONE
        for (m in g.members.toList()) {
            g.members.remove(m)
            if (m.kind == Kind.RL && !m.bot) RlMembers.gone(m.name, "The group ended")
            val p = m.player ?: continue
            if (m.bot) { botOut(g, p); continue }
            if (p.communication.clan === g.clan) g.clan.leave(p, true, "$why:clan:") else p.sendMessage(why)
            p.communication.clan = null
            lootShare(p, m.lootShare)
            m.home?.let { ClanRepository.get(it) }?.let { c -> if (c.enter(p)) p.communication.clan = c }
            state(p, null)
            GroupFinderWindow.refreshIfOpen(p)
        }
        groups.remove(g.id)
        ClanRepository.getClans().remove(g.clan.owner)
    }

    /** The leader can resize a forming party, including one started through Find group. */
    fun resize(g: Group, leader: Player, size: Int): String? {
        if (groupOf(leader) !== g || g.leader != leader.name) return "Only the leader can change the group size."
        if (g.state != FORMING) return "You can only change the size while forming a group."
        if (size !in g.activity.min..g.activity.max) return "That size is unavailable for this activity."
        if (size < g.members.size + g.invited.size) return "That would remove a member or a reserved place."
        if (size == g.size) return null
        val places = g.places()
        if (size < g.size) {
            val kept = places.take(size).toMutableList()
            if (g.members.any { !kept.remove(it.role) }) return "A member needs that role. Change roles first."
        }
        g.size = size
        if (g.tanks > size) g.tanks = size
        g.members.filterNot { it.bot }.forEach { it.ready = false }
        changed(g)
        return null
    }

    fun ready(g: Group, m: Member, ready: Boolean = !m.ready) {
        m.ready = ready
        g.state = if (g.state == FORMING && g.members.size == g.size && g.members.all { it.ready || it.bot }) READY
            else if (g.state == READY && !ready) FORMING else g.state
        if (g.state == READY) g.members.forEach { it.player?.sendMessage("${g.name} is all ready.") }
        changed(g)
    }

    /** The leader invites [target]: a person may join whatever the ticks say; an agent hears it as a request. */
    fun invite(leader: Player, target: Player): String? {
        val g = groupOf(leader) ?: return "You are not in a group."
        if (g.leader != leader.name) return "Only ${g.leader}, the leader, can invite."
        if (g.state != FORMING || g.room <= 0) return "${g.name} has no room."
        if (groupOf(target) != null) return "${target.username} is in a group already."
        lacks(target, g).takeIf { it.isNotEmpty() }?.let { return "${target.username} lacks $it for ${g.name}." }
        // an invite is a line to another player: never to one who ignores the leader, and muted or flooding it is not sent
        if (target.communication.blocked.contains(leader.name)) return "${target.username} is not taking invites from you."
        platform.live.Moderation.refuses(leader)?.let { return it }
        if (target.session is AgentSession) g.invited[target.name] = now() + INVITE_MS else g.asked.add(target.name)
        ask(target, leader.username, g)
        leader.sendMessage("You invite ${target.username} to ${g.name}.")
        changed(g)
        return null
    }

    /** The invite's line: a person opens the Group Finder to take it; an agent's layer hears it as a request (Agents). */
    private fun ask(target: Player, from: String, g: Group) {
        target.sendMessage("$from invites you to ${g.name}: ${g.activity.name}. Open the Group Finder from the Clan Chat tab to join.")
    }

    /** The leader's loot rule: the channel's LootShare ("Who can LootShare": its members, or no-one) and CoinShare. */
    fun setLoot(g: Group, loot: Int, by: Player?): String? {
        if (by != null && g.leader != by.name) return "Only ${g.leader}, the leader, sets the loot rule."
        if (g.state >= IN) return "The loot rule is set once the group is in."
        if (!g.activity.loot && loot != LOOT_OFF) return "Nothing drops in ${g.activity.name}: everyone keeps what they make."
        g.loot = loot
        g.clan.lootRequirement = if (loot == LOOT_OFF) ClanRank.ADMINISTRATOR else ClanRank.RECRUIT
        g.clan.isCoinShare = loot == LOOT_COIN
        for (m in g.members) {
            val p = m.player ?: continue
            if (m.bot) continue
            lootShare(p, loot != LOOT_OFF || m.lootShare)
            setVarbit(p, CoinShare.VARBIT_CHANNEL, if (loot == LOOT_COIN) 1 else 0)
            if (by != null) p.sendMessage("${g.name}'s loot rule is ${LOOTS[loot]}.:clan:")
        }
        changed(g)
        return null
    }

    /** A member's own LootShare, as the clan tab's button sets it (varp 1083's low bits: 1 on). */
    private fun lootShare(p: Player, on: Boolean) {
        p.communication.isLootShare = on
        setVarp(p, 1083, (getVarp(p, 1083) and 7.inv()) or if (on) 1 else 0)
    }

    /** Teleport to the activity, once every [TELEPORT_WAIT_MS]. */
    fun teleport(p: Player): String? {
        val g = groupOf(p) ?: return "You are not in a group."
        val at = g.activity.at ?: return "The Group Finder has no teleport to ${g.activity.name}."
        val left = teleportLeft(p)
        if (left > 0) return "You can use the Group Finder's teleport again in ${(left + 59_999) / 60_000} minutes."
        if (!core.api.teleport(p, at, TeleportManager.TeleportType.MINIGAME)) return "You cannot teleport from here."
        p.setAttribute(TELEPORTED, now())
        return null
    }

    fun teleportLeft(p: Player): Long = (p.getAttribute(TELEPORTED, 0L) + TELEPORT_WAIT_MS - now()).coerceAtLeast(0)

    // ---- filling ----

    /** Every tick: members who logged out or left the channel are gone; due groups fill a place from a ticked kind. */
    fun tick() {
        RlMembers.targets() // the RL table kept warm from the world's start: a group made before its first read would never take RL
        for (g in groups.values.toList()) {
            for (m in g.members.toList()) {
                val p = m.player
                val gone = p == null || !p.isActive || (!m.bot && p.communication.clan !== g.clan)
                if (gone) leave(g, m, home = false, why = "You have left ${g.name}.")
            }
            if (!groups.containsKey(g.id)) continue
            if (g.invited.values.removeIf { it < now() }) changed(g)
            if (g.state == FORMING && unheld(g) > 0 && g.firstLeft() == 0L && now() >= g.nextFill && g.coming.none { platform.relay.Crossing.elsewhere(it) }) {
                g.nextFill = now() + FILL_EVERY_MS
                fill(g)
            }
            PartyStatus.tick(g)
        }
        Match.tick()
    }

    /** One empty place filled from the first ticked kind that has someone: a scripted bot joins; an agent is invited; an
     *  RL agent (RlMembers) is a boss's character of the world's own, its place held while it logs in, or a minigame's
     *  bot whose fighting is RL. */
    fun fill(g: Group): Kind? {
        val asked = waiting(g)
        // an agent's invite out: the kinds that join at once go first, and take its place when no other is free
        val order = if (asked.isEmpty()) listOf(Kind.RESIDENT, Kind.COPILOT, Kind.RL, Kind.BOT) else listOf(Kind.RL, Kind.BOT, Kind.RESIDENT, Kind.COPILOT)
        fun taken() { if (g.room < 0) asked.firstOrNull()?.let { g.invited.remove(it) } }
        for (kind in order) {
            if (!g.has(kind) || why(g.activity, kind).isNotEmpty()) continue
            if (kind == Kind.RL) {
                if (g.activity.tab == Activities.BOSSES) { if (RlMembers.spawn(g)) { taken(); changed(g); return kind }; continue }
                val (bot, tier) = RlMembers.minigameBot(g.activity, idleBots(g.activity).filter { b -> groupOf(b) == null }) ?: continue
                add(g, bot, Kind.RL, scripted = true).tier = tier
                taken()
                g.members.forEach { it.player?.sendMessage("${bot.username} (${platform.agent.AiPlay.shown("RL agent")}, $tier) takes a place in ${g.name}.") }
                changed(g)
                return kind
            }
            if (kind == Kind.BOT) {
                val free = idleBots(g.activity).filter { b -> groupOf(b) == null }
                val bot = g.activity.bots?.invoke()?.companion(free, g.members.mapNotNull { it.player }) ?: continue
                add(g, bot, Kind.BOT)
                taken()
                g.members.forEach { it.player?.sendMessage("${bot.username} (scripted bot) takes a place in ${g.name}.") }
                changed(g)
                return kind
            }
            if (g.room <= 0) continue // an invite only into a place nobody holds
            val agent = agents(kind).firstOrNull { a -> groupOf(a) == null && a.name !in g.invited && lacks(a, g).isEmpty() } ?: continue
            g.invited[agent.name] = now() + INVITE_MS
            ask(agent, g.members.firstOrNull { it.name == g.leader }?.player?.username ?: g.leader, g) // the leader as they are named
            changed(g)
            return kind
        }
        return null
    }

    /** The agents (residents, co-pilots) whose invite from a fill still holds a place in [g], oldest first; an RL member
     *  logging in holds its own ([RlMembers.runs]). */
    fun waiting(g: Group): List<String> = g.invited.keys.filter { !RlMembers.runs.containsKey(it) }

    /** [g]'s places no member holds, nor an RL member logging in: an agent's waiting invite holds its place from people only. */
    fun unheld(g: Group): Int = g.room + waiting(g).size

    /** The agents of [kind] online (residents, or people's characters under co-pilot); tests set it. */
    var agents: (Kind) -> List<Player> = { kind -> Repository.players.filter { it.isActive && !it.isArtificial && it.session is AgentSession && kindOf(it) == kind } }

    /** The activity's scripted bots that are free (in the lobby, not retiring); tests set it. */
    var idleBots: (Activity) -> List<Player> = { a -> a.bots?.invoke()?.bots?.filter { !it.retiring && it.player.isActive }?.map { it.player } ?: emptyList() }

    // ---- from one server to the next (platform.relay.Passage) ----

    /** [p]'s group and their place in it, for the server they go to; null in none. Its bots and agents stay behind. */
    fun carried(p: Player): JSONObject? {
        val g = groupOf(p) ?: return null
        val m = g.member(p)!!
        return JSONObject(mapOf("id" to g.id, "activity" to g.activity.key, "leader" to (g.led ?: g.leader), "size" to g.size, "tanks" to g.tanks, "combat" to g.combat, "needs" to g.needs,
            "loot" to g.loot, "kinds" to g.kinds, "first" to g.first, "people" to (g.coming + g.members.filter { human(it) }.map { it.name }).distinct(), "role" to m.role, "home" to m.home, "own" to m.lootShare, "bars" to PartyStatus.bars(g),
            "seats" to g.members.map { it.shown }, "bots" to g.members.filter { it.bot }.map { listOf(it.shown, it.kind.name, it.role, it.tier) }, "dungeon" to Parties.carried(g)))
    }

    /** [p] has gone to the next server: out of their group here without a word, the others of it to follow. */
    fun crossed(p: Player) {
        val g = groupOf(p) ?: return
        g.led = g.led ?: g.leader
        g.coming += p.name
        g.bars[p.name] = PartyStatus.bars(p)
        g.members.remove(g.member(p))
        g.clan.rank(p.name, ClanRank.NONE)
        val next = g.members.firstOrNull { human(it) } ?: return end(g, "")
        if (g.leader == p.name) g.leader = next.name
    }

    /** [p] is here with what [carried] wrote: in the same group with those who came before them, its leader leading it. */
    fun arrived(p: Player, o: JSONObject) {
        fun int(k: String) = (o[k] as Number).toInt()
        val a = Activities.get(o["activity"] as String) ?: return
        val people = (o["people"] as List<*>).map { it as String }
        val id = int("id")
        val here = groups[id]?.takeIf { it.activity === a && p.name in it.coming }
        val g = here ?: (if (id in groups) nextId else id).let { n ->
            nextId = maxOf(nextId, n + 1)
            Group(n, a, o["leader"] as String, channel(n)).also {
                it.size = int("size"); it.tanks = int("tanks"); it.combat = int("combat"); it.needs = o["needs"] as Boolean
                it.kinds = int("kinds"); it.first = int("first"); it.coming = people
                groups[n] = it
                Parties.arrived(it, o["dungeon"] as? List<*>)
            }
        }
        @Suppress("UNCHECKED_CAST") (o["bars"] as? Map<String, Map<String, Any?>>)?.let { g.bars += it }
        if (g.members.size >= g.size) return p.sendMessage("${g.name} is full.")
        val m = Member(p.name, p, kindOf(p), (o["role"] as String).takeIf { it in g.places() } ?: g.freePlace(), o["home"] as String?, o["own"] as Boolean)
        g.members.add(m)
        if (o["leader"] == p.name || g.members.none { it.name == g.leader } && !platform.relay.Crossing.elsewhere(g.leader)) g.leader = p.name
        talkIn(g, p)
        for (b in (o["bots"] as? List<*>).orEmpty()) seat(g, b as List<*>)
        (o["seats"] as? List<*>)?.let { s -> g.members.sortBy { m -> s.indexOf(m.shown).let { if (it < 0) s.size else it } } } // each where they sat
        if (here == null) setLoot(g, int("loot"), null) else { lootShare(p, g.loot != LOOT_OFF || m.lootShare); changed(g) }
    }

    /** [p] is here and their group is not: what their client shows of it goes, and they are back in a channel of their own. */
    fun lost(p: Player) {
        if (groupOf(p) != null) return
        if (getVarp(p, VARP_STATE) != 0) state(p, null)
        val was = p.communication.clan?.takeIf { it.owner.startsWith("group ") } ?: return
        was.leave(p, true, "Your group has ended.:clan:")
        if (was.players.isEmpty()) ClanRepository.getClans().remove(was.owner)
        p.communication.clan = null
        val own = p.communication.currentClan.takeIf { it.isNotEmpty() && !it.startsWith("group ") }
        val c = own?.let { ClanRepository.get(it) } ?: ClanRepository.getDefault() ?: return
        if (c.enter(p)) p.communication.clan = c
    }

    // ---- kills, and the clan tab's share column ----

    /** An NPC died (NPC.finalizeDeath): every member's share of it accrues; a boss group's kill count is its boss's kills
     *  only (its last form: the Queen's second; each Dagannoth King), not the bodyguards' or the stronghold's minions'
     *  (the owner's call); another activity's counts every NPC a member kills. */
    @JvmStatic fun killed(npc: NPC, killer: Player?) {
        if (killer == null || groups.isEmpty()) return
        val g = groupOf(killer) ?: return
        for (m in g.members) {
            val p = m.player ?: continue
            val w = CoinShare.weight(npc, p)
            if (w > 0) g.shares[m.name] = (g.shares[m.name] ?: 0.0) + w
        }
        val boss = if (g.activity.tab == Activities.BOSSES) platform.rl.Boss.general(g.activity.key) else null
        if (boss != null && npc.id !in (if (boss.kings > 1) boss.killIds else setOf(boss.forms.last()))) { changed(g); return }
        g.kills++
        if (g.state < IN) { g.state = IN; g.inSince = now() }
        changed(g)
    }

    /** A member's share of the group's fights so far, in percent; null before any. */
    fun share(g: Group, name: String): Int? {
        val total = g.shares.values.sum()
        if (total <= 0) return null
        return Math.round(100 * (g.shares[name] ?: 0.0) / total).toInt()
    }

    /** What the clan list shows where the world was, for a group's channel (UpdateClanChat): the member's kind icon
     *  ("@k<kind>@", which the client turns into the icon) and their share of the fight, or their place before one. */
    @JvmStatic fun column(clan: ClanRepository, name: String): String? {
        val g = byClan(clan) ?: return null
        val m = g.members.firstOrNull { it.name == name } ?: return null
        val kind = m.player?.let { NameIcon.kind(it) } ?: NameIcon.HUMAN
        return "@k$kind@ " + (share(g, name)?.let { "$it%" } ?: m.role)
    }

    /** The owner the clan tab names for a group's channel: its leader. */
    @JvmStatic fun owner(clan: ClanRepository): String? = byClan(clan)?.leader

    // ---- what each member's client is told ----

    fun changed(g: Group) {
        for (m in g.members) {
            val p = m.player ?: continue
            if (m.bot) continue
            state(p, g)
            GroupFinderWindow.refreshIfOpen(p)
            content.minigame.dungeoneering.PartyPanel.let { if (it.isOpen(p)) it.refresh(p) }
        }
        if (groups.containsKey(g.id)) g.clan.update()
    }

    /** varps 3466 and 3467 for [p] in [g] (null: none). */
    fun state(p: Player, g: Group?) {
        val v = if (g == null) 0 else g.state or (g.activity.index shl 3) or (if (g.leader == p.name) 1 shl 11 else 0) or (if (g.room > 0 && g.state == FORMING) 1 shl 12 else 0)
        setVarp(p, VARP_STATE, v)
        setVarp(p, VARP_CLAN, if (g == null) 0 else 1)
        if (g == null) PartyStatus.gone(p)
    }

    /** Tests: every group gone. */
    fun clear() {
        RlMembers.runs.clear()
        for (g in groups.values.toList()) end(g, "")
        groups.clear()
        waits.clear()
    }
}
